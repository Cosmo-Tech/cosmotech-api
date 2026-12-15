// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.api.home.runner

import com.cosmotech.api.home.Constants.ORGANIZATION_USER_EMAIL
import com.cosmotech.api.home.Constants.PLATFORM_ADMIN_EMAIL
import com.cosmotech.api.home.Constants.PRIVATE_GROUP_NAME
import com.cosmotech.api.home.Constants.PUBLIC_GROUP_NAME
import com.cosmotech.api.home.Constants.UNKNOWN_IDENTITY
import com.cosmotech.api.home.ControllerTestBase
import com.cosmotech.api.home.ControllerTestUtils.DatasetUtils.constructDatasetCreateRequest
import com.cosmotech.api.home.ControllerTestUtils.OrganizationUtils.constructOrganizationCreateRequest
import com.cosmotech.api.home.ControllerTestUtils.RunnerUtils.constructRunnerObject
import com.cosmotech.api.home.ControllerTestUtils.RunnerUtils.constructUpdateRunnerObject
import com.cosmotech.api.home.ControllerTestUtils.SolutionUtils.constructSolutionCreateRequest
import com.cosmotech.api.home.ControllerTestUtils.WorkspaceUtils.constructWorkspaceCreateRequest
import com.cosmotech.api.home.dataset.DatasetConstants.TEST_FILE_NAME
import com.cosmotech.api.home.organization.OrganizationConstants
import com.cosmotech.api.home.runner.RunnerConstants.NEW_USER_ID
import com.cosmotech.api.home.runner.RunnerConstants.NEW_USER_ROLE
import com.cosmotech.api.home.runner.RunnerConstants.RUNNER_NAME
import com.cosmotech.api.home.runner.RunnerConstants.RUNNER_RUN_TEMPLATE
import com.cosmotech.common.config.CsmPlatformProperties
import com.cosmotech.common.events.CsmEventPublisher
import com.cosmotech.common.events.RunStart
import com.cosmotech.common.events.UpdateRunnerStatus
import com.cosmotech.common.rbac.ROLE_ADMIN
import com.cosmotech.common.rbac.ROLE_EDITOR
import com.cosmotech.common.rbac.ROLE_NONE
import com.cosmotech.common.rbac.ROLE_VIEWER
import com.cosmotech.dataset.domain.DatasetPartTypeEnum
import com.cosmotech.runner.domain.*
import com.cosmotech.runner.service.DATASET_PART_VARTYPE_FILE
import com.cosmotech.solution.domain.RunTemplateCreateRequest
import com.cosmotech.solution.domain.RunTemplateParameterCreateRequest
import com.cosmotech.solution.domain.RunTemplateParameterGroupCreateRequest
import com.cosmotech.solution.domain.RunTemplateResourceSizing
import com.cosmotech.workspace.domain.WorkspaceSolution
import com.cosmotech.workspace.domain.WorkspaceUpdateRequest
import com.ninjasquad.springmockk.MockkSpyBean
import io.mockk.every
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import org.hamcrest.Matchers.hasItem
import org.hamcrest.core.StringContains.containsString
import org.json.JSONObject
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultHandlers
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.CreateBucketRequest
import software.amazon.awssdk.services.s3.model.DeleteBucketRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request
import software.amazon.awssdk.services.s3.model.PutObjectRequest

@ActiveProfiles(profiles = ["test"])
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RunnerControllerTests : ControllerTestBase() {

  private lateinit var organizationId: String
  private lateinit var workspaceId: String
  private lateinit var solutionId: String
  private lateinit var datasetId: String
  private val logger = LoggerFactory.getLogger(RunnerControllerTests::class.java)

  @MockkSpyBean @Autowired private lateinit var eventPublisher: CsmEventPublisher

  @Autowired
  @Qualifier("csm-runner-results-archive-executor")
  private lateinit var runnerResultsArchiveExecutor: Executor

  @Autowired private lateinit var s3Client: S3Client

  @Autowired private lateinit var csmPlatformProperties: CsmPlatformProperties

  private val solutionParameterId1 = "param1"
  private val solutionParameterDefaultValue1 = "this_is_a_default_value"
  private val solutionParameterVarType1 = "string"
  private val solutionParameterId2 = "param2"
  private val solutionParameterDefaultValue2 = "ignored_value_with_this_varType"

  @BeforeEach
  fun beforeEach() {
    val tags = mutableListOf("tag1", "tag2")
    val description = "this_is_a_description"
    val parameterGroupId = "parameterGroup1"
    val runTemplateName = "this_is_a_name"
    val runTemplateComputeSize = "this_is_a_compute_size"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val runTemplateRunSizing =
        RunTemplateResourceSizing(
            com.cosmotech.solution.domain.ResourceSizeInfo("1", "2G"),
            com.cosmotech.solution.domain.ResourceSizeInfo("1", "2G"),
        )

    val parametersList =
        mutableListOf(
            RunTemplateParameterCreateRequest(
                id = solutionParameterId1,
                varType = solutionParameterVarType1,
                defaultValue = solutionParameterDefaultValue1,
            ),
            RunTemplateParameterCreateRequest(
                id = solutionParameterId2,
                varType = DATASET_PART_VARTYPE_FILE,
                defaultValue = solutionParameterDefaultValue2,
            ),
        )

    val parameterGroups =
        mutableListOf(
            RunTemplateParameterGroupCreateRequest(
                id = parameterGroupId,
                parameters = mutableListOf(solutionParameterId1, solutionParameterId2),
            ),
        )
    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                RUNNER_RUN_TEMPLATE,
                runTemplateName,
                parameterLabels,
                description,
                tags,
                runTemplateComputeSize,
                runTemplateRunSizing,
                mutableListOf(parameterGroupId),
                10,
            ),
        )

    organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())
    solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(
                parameters = parametersList,
                parameterGroups = parameterGroups,
                runTemplates = runTemplates,
            ),
        )
    workspaceId =
        createWorkspaceAndReturnId(
            mvc,
            organizationId,
            constructWorkspaceCreateRequest(solutionId = solutionId),
        )

    datasetId =
        createDatasetAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructDatasetCreateRequest(datasetPartName = solutionParameterId2),
        )

    val datasetParts = getDatasetPartsId(mvc, organizationId, workspaceId, datasetId)

    mvc.perform(
            patch("/organizations/$organizationId/workspaces/$workspaceId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    JSONObject(
                            WorkspaceUpdateRequest(
                                solution =
                                    WorkspaceSolution(
                                        solutionId = solutionId,
                                        datasetId = datasetId,
                                        defaultParameterValues =
                                            mutableMapOf(solutionParameterId2 to datasetParts[0]),
                                    ),
                            ),
                        )
                        .toString(),
                )
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
  }

  @Test
  fun get_runner_with_wrong_ids_format() {
    mvc.perform(
            get("/organizations/wrong-orgId/workspaces/wrong-workspaceId/runners/wrong-runnerId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail", containsString("wrong-orgId:must match \"^o-\\w{10,20}\"")))
        .andExpect(
            jsonPath("$.detail", containsString("wrong-workspaceId:must match \"^w-\\w{10,20}\"")),
        )
        .andExpect(
            jsonPath("$.detail", containsString("wrong-runnerId:must match \"^(r|s)-\\w{10,20}\"")),
        )

    mvc.perform(
            get("/organizations/wrong-orgId/workspaces/w-123456abcdef/runners/r-123456azerty")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail", containsString("wrong-orgId:must match \"^o-\\w{10,20}\"")))

    mvc.perform(
            get("/organizations/wrong-orgId/workspaces/w-123456abcdef/runners/s-123456azerty")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail", containsString("wrong-orgId:must match \"^o-\\w{10,20}\"")))

    mvc.perform(
            get("/organizations/o-1233456azer/workspaces/wrong-workspaceId/runners/r-123456azerty")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(
            jsonPath("$.detail", containsString("wrong-workspaceId:must match \"^w-\\w{10,20}\"")),
        )

    mvc.perform(
            get("/organizations/o-1233456azer/workspaces/wrong-workspaceId/runners/s-123456azerty")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(
            jsonPath("$.detail", containsString("wrong-workspaceId:must match \"^w-\\w{10,20}\"")),
        )

    mvc.perform(
            get("/organizations/o-1233456azer/workspaces/w-123456abcdef/runners/wrong-runnerId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(
            jsonPath("$.detail", containsString("wrong-runnerId:must match \"^(r|s)-\\w{10,20}\"")),
        )
  }

  @Test
  fun create_runner() {

    val solutionName = "solution_name"
    val runTemplateName = "run_template_name"
    val description = "this_is_a_description"
    val tags = mutableListOf("tags1", "tags2")
    val datasetList = mutableListOf(datasetId)
    val runnerParameterValue = "parameter_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to mapOf("object" to "if_you_want"),
        )

    val parentId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val constructRunnerRequest =
        constructRunnerObject(
            name = RUNNER_NAME,
            solutionId = solutionId,
            runTemplateId = RUNNER_RUN_TEMPLATE,
            parentId = parentId,
            solutionName = solutionName,
            runTemplateName = runTemplateName,
            security =
                RunnerSecurity(
                    default = ROLE_NONE,
                    accessControlList =
                        mutableListOf(RunnerAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE)),
                ),
            runSizing =
                RunnerResourceSizing(
                    requests =
                        ResourceSizeInfo(
                            cpu = "1",
                            memory = "2G",
                        ),
                    limits =
                        ResourceSizeInfo(
                            cpu = "1",
                            memory = "2G",
                        ),
                ),
            additionalData = additionalData,
            description = description,
            tags = tags,
            datasetList = datasetList,
            parametersValues =
                mutableListOf(
                    RunnerRunTemplateParameterValue(
                        parameterId = solutionParameterId1,
                        value = runnerParameterValue,
                        varType = solutionParameterVarType1,
                        isInherited = false,
                    ),
                ),
        )

    mvc.perform(
            post("/organizations/$organizationId/workspaces/$workspaceId/runners")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(constructRunnerRequest).toString())
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.name").value(RUNNER_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.additionalData").value(additionalData))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.parentId").value(parentId))
        .andExpect(jsonPath("$.solutionName").value(solutionName))
        .andExpect(jsonPath("$.runTemplateName").value(runTemplateName))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.datasets.bases").value(datasetList))
        .andExpect(jsonPath("$.datasets.parameters[0].name").value(solutionParameterId2))
        .andExpect(jsonPath("$.datasets.parameters[0].sourceName").value(TEST_FILE_NAME))
        .andExpect(jsonPath("$.datasets.parameters[0].type").value(DatasetPartTypeEnum.File.name))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.limits.memory").value("2G"))
        .andExpect(jsonPath("$.parametersValues[0].parameterId").value(solutionParameterId1))
        .andExpect(jsonPath("$.parametersValues[0].value").value(runnerParameterValue))
        .andExpect(jsonPath("$.parametersValues[0].varType").value(solutionParameterVarType1))
        .andExpect(jsonPath("$.parametersValues[0].isInherited").value(false))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/workspaces/{workspace_id}/runners/POST"))
  }

  @Test
  fun create_runner_with_blank_access_control_id_is_rejected() {
    val runnerRequest =
        constructRunnerObject(
            solutionId = solutionId,
            runTemplateId = RUNNER_RUN_TEMPLATE,
            security =
                RunnerSecurity(
                    default = ROLE_NONE,
                    accessControlList =
                        mutableListOf(RunnerAccessControl(id = "", role = ROLE_VIEWER)),
                ),
        )

    mvc.perform(
            post("/organizations/$organizationId/workspaces/$workspaceId/runners")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(runnerRequest).toString())
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().isBadRequest)
  }

  @Test
  fun get_runner() {

    val solutionName = "solution_name"
    val runTemplateName = "run_template_name"
    val description = "this_is_a_description"
    val tags = mutableListOf("tags1", "tags2")
    val datasetList = mutableListOf(datasetId)
    val runnerParameterId = "parameterId1"
    val runnerParameterValue = "parameter_value"
    val runnerParameterVarType = "this_is_a_vartype"

    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to mapOf("object" to "if_you_want"),
        )

    val parentId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                name = RUNNER_NAME,
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                parentId = parentId,
                solutionName = solutionName,
                runTemplateName = runTemplateName,
                security =
                    RunnerSecurity(
                        default = ROLE_NONE,
                        accessControlList =
                            mutableListOf(
                                RunnerAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE),
                            ),
                    ),
                runSizing =
                    RunnerResourceSizing(
                        requests =
                            ResourceSizeInfo(
                                cpu = "1",
                                memory = "2G",
                            ),
                        limits =
                            ResourceSizeInfo(
                                cpu = "1",
                                memory = "2G",
                            ),
                    ),
                additionalData = additionalData,
                description = description,
                tags = tags,
                datasetList = datasetList,
                parametersValues =
                    mutableListOf(
                        RunnerRunTemplateParameterValue(
                            parameterId = runnerParameterId,
                            value = runnerParameterValue,
                            varType = runnerParameterVarType,
                            isInherited = false,
                        ),
                    ),
            ),
        )

    mvc.perform(
            get("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(runnerId))
        .andExpect(jsonPath("$.name").value(RUNNER_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.additionalData").value(additionalData))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.parentId").value(parentId))
        .andExpect(jsonPath("$.solutionName").value(solutionName))
        .andExpect(jsonPath("$.runTemplateName").value(runTemplateName))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.datasets.bases").value(datasetList))
        .andExpect(jsonPath("$.datasets.parameters[0].name").value(solutionParameterId2))
        .andExpect(jsonPath("$.datasets.parameters[0].type").value(DatasetPartTypeEnum.File.name))
        .andExpect(jsonPath("$.datasets.parameters[0].sourceName").value(TEST_FILE_NAME))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.limits.memory").value("2G"))
        .andExpect(jsonPath("$.parametersValues[0].parameterId").value(solutionParameterId1))
        .andExpect(jsonPath("$.parametersValues[0].value").value(solutionParameterDefaultValue1))
        .andExpect(jsonPath("$.parametersValues[0].varType").value(solutionParameterVarType1))
        .andExpect(jsonPath("$.parametersValues[0].isInherited").value(true))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/GET",
            ),
        )
  }

  @Test
  fun update_runner() {

    val solutionName = "solution_name"
    val runTemplateName = "run_template_name"
    val description = "this_is_a_description"
    val tags = mutableListOf("tags1", "tags2")
    val datasetList = mutableListOf(datasetId)
    val runnerParameterValue = "parameter_value"
    val runnerParameterVarType = "this_is_a_vartype"
    val validationStatus = RunnerValidationStatus.Validated

    val additionalData =
        mutableMapOf(
            "you_can_put_also" to "whatever_you_want_here",
            "even" to mapOf("object" to "if_you_want_too"),
        )

    val baseRunnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val updateRunnerObject =
        constructUpdateRunnerObject(
            name = RUNNER_NAME,
            runTemplateId = RUNNER_RUN_TEMPLATE,
            solutionName = solutionName,
            runTemplateName = runTemplateName,
            runSizing =
                RunnerResourceSizing(
                    requests =
                        ResourceSizeInfo(
                            cpu = "1",
                            memory = "2G",
                        ),
                    limits =
                        ResourceSizeInfo(
                            cpu = "1",
                            memory = "2G",
                        ),
                ),
            additionalData = additionalData,
            description = description,
            tags = tags,
            datasetList = datasetList,
            parametersValues =
                mutableListOf(
                    RunnerRunTemplateParameterValue(
                        parameterId = solutionParameterId1,
                        value = runnerParameterValue,
                        varType = runnerParameterVarType,
                        isInherited = false,
                    ),
                ),
            validationStatus = validationStatus,
        )

    mvc.perform(
            patch("/organizations/$organizationId/workspaces/$workspaceId/runners/$baseRunnerId")
                .withPlatformAdminHeader()
                .content(JSONObject(updateRunnerObject).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(baseRunnerId))
        .andExpect(jsonPath("$.name").value(RUNNER_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.additionalData").value(additionalData))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.parentId").doesNotExist())
        .andExpect(jsonPath("$.solutionName").value(solutionName))
        .andExpect(jsonPath("$.runTemplateName").value(runTemplateName))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.datasets.bases").value(datasetList))
        .andExpect(jsonPath("$.datasets.parameters[0].name").value(solutionParameterId2))
        .andExpect(jsonPath("$.datasets.parameters[0].sourceName").value(TEST_FILE_NAME))
        .andExpect(jsonPath("$.datasets.parameters[0].type").value(DatasetPartTypeEnum.File.name))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.limits.memory").value("2G"))
        .andExpect(jsonPath("$.parametersValues[0].parameterId").value(solutionParameterId1))
        .andExpect(jsonPath("$.parametersValues[0].value").value(runnerParameterValue))
        .andExpect(jsonPath("$.parametersValues[0].varType").value(solutionParameterVarType1))
        .andExpect(jsonPath("$.parametersValues[0].isInherited").value(false))
        .andExpect(jsonPath("$.validationStatus").value(validationStatus.name))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/PATCH",
            ),
        )
  }

  @Test
  fun list_runners() {

    val firstRunnerName = "my_first_runner"
    val firstRunnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                name = firstRunnerName,
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
            ),
        )

    val secondRunnerName = "my_second_runner"
    val secondRunnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                name = secondRunnerName,
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
            ),
        )

    mvc.perform(
            get("/organizations/$organizationId/workspaces/$workspaceId/runners")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0].id").value(firstRunnerId))
        .andExpect(jsonPath("$[0].name").value(firstRunnerName))
        .andExpect(jsonPath("$[0].createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].parentId").doesNotExist())
        .andExpect(jsonPath("$[0].security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$[0].security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$[0].security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].datasets.parameters[0].name").value(solutionParameterId2))
        .andExpect(jsonPath("$[0].datasets.parameters[0].sourceName").value(TEST_FILE_NAME))
        .andExpect(
            jsonPath("$[0].datasets.parameters[0].type").value(DatasetPartTypeEnum.File.name),
        )
        .andExpect(jsonPath("$[1].id").value(secondRunnerId))
        .andExpect(jsonPath("$[1].name").value(secondRunnerName))
        .andExpect(jsonPath("$[1].createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].parentId").doesNotExist())
        .andExpect(jsonPath("$[1].security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$[1].security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$[1].security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].datasets.parameters[0].name").value(solutionParameterId2))
        .andExpect(jsonPath("$[1].datasets.parameters[0].sourceName").value(TEST_FILE_NAME))
        .andExpect(
            jsonPath("$[1].datasets.parameters[0].type").value(DatasetPartTypeEnum.File.name),
        )
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/workspaces/{workspace_id}/runners/GET"))
  }

  @Test
  fun delete_runner() {
    val expectedRunId = "run-genid12345"
    every { eventPublisher.publishEvent(any<RunStart>()) } answers
        {
          firstArg<RunStart>().response = expectedRunId
        }

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    mvc.perform(
            delete("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/DELETE",
            ),
        )
  }

  @Test
  fun delete_runner_with_no_delete_permission() {
    val expectedRunId = "run-genid12345"
    every { eventPublisher.publishEvent(any<RunStart>()) } answers
        {
          firstArg<RunStart>().response = expectedRunId
        }

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                security =
                    RunnerSecurity(
                        default = ROLE_NONE,
                        accessControlList =
                            mutableListOf(
                                RunnerAccessControl(
                                    id = ORGANIZATION_USER_EMAIL,
                                    role = ROLE_VIEWER,
                                ),
                                RunnerAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                            ),
                    ),
            ),
        )

    mvc.perform(
            delete("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId")
                .withOrganizationUserHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is4xxClientError)
        .andExpect(status().isForbidden)
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun get_runner_security() {

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    mvc.perform(
            get("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security")
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/GET",
            ),
        )
  }

  @Test
  fun add_runner_security_access() {

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    mvc.perform(
            post(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/access",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                        {
                        "id": "${OrganizationConstants.NEW_USER_ID}",
                        "role": "${OrganizationConstants.NEW_USER_ROLE}"
                        }
                    """
                        .trimMargin(),
                )
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(OrganizationConstants.NEW_USER_ROLE))
        .andExpect(jsonPath("$.id").value(OrganizationConstants.NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/access/POST",
            ),
        )
  }

  @Test
  fun add_runner_security_access_with_blank_id_is_rejected() {
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    mvc.perform(
            post(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/access",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(RunnerAccessControl(id = "", role = ROLE_VIEWER)).toString())
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().isBadRequest)
  }

  @Test
  fun get_runner_security_access() {

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    mvc.perform(
            get(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/access/$PLATFORM_ADMIN_EMAIL",
                )
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/access/{identity_id}/GET",
            ),
        )
  }

  @Test
  fun update_runner_security_access() {

    val runnerSecurity =
        RunnerSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    RunnerAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    RunnerAccessControl(
                        id = OrganizationConstants.NEW_USER_ID,
                        role = OrganizationConstants.NEW_USER_ROLE,
                    ),
                ),
        )
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                security = runnerSecurity,
            ),
        )

    mvc.perform(
            patch(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/access/${OrganizationConstants.NEW_USER_ID}",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"role":"$ROLE_VIEWER"}""")
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(ROLE_VIEWER))
        .andExpect(jsonPath("$.id").value(OrganizationConstants.NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/access/{identity_id}/PATCH",
            ),
        )
  }

  @Test
  fun delete_runner_security_access() {

    val runnerSecurity =
        RunnerSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    RunnerAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    RunnerAccessControl(
                        id = OrganizationConstants.NEW_USER_ID,
                        role = OrganizationConstants.NEW_USER_ROLE,
                    ),
                ),
        )
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                security = runnerSecurity,
            ),
        )

    mvc.perform(
            delete(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/access/${OrganizationConstants.NEW_USER_ID}",
                )
                .withPlatformAdminHeader()
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/access/{identity_id}/DELETE",
            ),
        )
  }

  @Test
  fun update_runner_security_default() {

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    mvc.perform(
            patch(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/default",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"role":"$ROLE_VIEWER"}""")
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.default").value(ROLE_VIEWER))
        .andExpect(jsonPath("$.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.accessControlList[0].role").value(ROLE_ADMIN))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/default/POST",
            ),
        )
  }

  @Test
  fun list_runner_users() {

    val runnerSecurity =
        RunnerSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    RunnerAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    RunnerAccessControl(
                        id = OrganizationConstants.NEW_USER_ID,
                        role = OrganizationConstants.NEW_USER_ROLE,
                    ),
                ),
        )
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                security = runnerSecurity,
            ),
        )

    mvc.perform(
            get(
                    "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/security/users",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0]").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1]").value(OrganizationConstants.NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/security/users/GET",
            ),
        )
  }

  @Test
  fun start_runner() {
    val expectedRunId = "run-genid12345"
    every { eventPublisher.publishEvent(any<RunStart>()) } answers
        {
          firstArg<RunStart>().response = expectedRunId
        }

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                runSizing =
                    RunnerResourceSizing(
                        requests =
                            ResourceSizeInfo(
                                cpu = "1Gi",
                                memory = "1Gi",
                            ),
                        limits =
                            ResourceSizeInfo(
                                cpu = "1Gi",
                                memory = "1Gi",
                            ),
                    ),
            ),
        )

    mvc.perform(
            post("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/start")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/start/POST",
            ),
        )
  }

  @Test
  fun stop_runner() {
    val expectedRunId = "run-genid12345"

    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                runSizing =
                    RunnerResourceSizing(
                        requests =
                            ResourceSizeInfo(
                                cpu = "1Gi",
                                memory = "1Gi",
                            ),
                        limits =
                            ResourceSizeInfo(
                                cpu = "1Gi",
                                memory = "1Gi",
                            ),
                    ),
            ),
        )
    every { eventPublisher.publishEvent(any()) } answers
        {
          firstArg<RunStart>().response = expectedRunId
        } andThenAnswer
        {
          firstArg<UpdateRunnerStatus>().response = "Running"
        } andThenAnswer
        {}

    mvc.perform(
            post("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/start")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)

    mvc.perform(
            post("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/stop")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/stop/POST",
            ),
        )
  }

  @Test
  fun get_runner_members() {
    val runnerSecurity =
        RunnerSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    RunnerAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    RunnerAccessControl(id = ORGANIZATION_USER_EMAIL, role = ROLE_EDITOR),
                    RunnerAccessControl(id = PUBLIC_GROUP_NAME, role = ROLE_VIEWER),
                    RunnerAccessControl(id = UNKNOWN_IDENTITY, role = ROLE_EDITOR),
                    RunnerAccessControl(id = PRIVATE_GROUP_NAME, role = ROLE_VIEWER),
                ),
        )
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(
                solutionId = solutionId,
                runTemplateId = RUNNER_RUN_TEMPLATE,
                security = runnerSecurity,
            ),
        )

    mvc.perform(
            get("/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/members")
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        // users known by Keycloak are returned with their RBAC role
        .andExpect(jsonPath("$.users").isArray)
        .andExpect(jsonPath("$.users[?(@.id == '%s')]", PLATFORM_ADMIN_EMAIL).exists())
        .andExpect(
            jsonPath("$.users[?(@.id == '%s')].role", PLATFORM_ADMIN_EMAIL).value(ROLE_ADMIN),
        )
        .andExpect(jsonPath("$.users[?(@.id == '%s')]", ORGANIZATION_USER_EMAIL).exists())
        .andExpect(
            jsonPath("$.users[?(@.id == '%s')].role", ORGANIZATION_USER_EMAIL).value(ROLE_EDITOR),
        )
        // an identity unknown to Keycloak is never exposed, neither as user nor as group
        .andExpect(jsonPath("$.users[?(@.id == '%s')]", UNKNOWN_IDENTITY).doesNotExist())
        .andExpect(jsonPath("$.groups[?(@.id == '%s')]", UNKNOWN_IDENTITY).doesNotExist())
        // only groups flagged `public=true` are returned, with their role and their members
        .andExpect(jsonPath("$.groups").isArray)
        .andExpect(jsonPath("$.groups[?(@.id == '%s')]", PUBLIC_GROUP_NAME).exists())
        .andExpect(jsonPath("$.groups[?(@.id == '%s')].role", PUBLIC_GROUP_NAME).value(ROLE_VIEWER))
        .andExpect(
            jsonPath("$.groups[?(@.id == '%s')].users[*]", PUBLIC_GROUP_NAME)
                .value(hasItem<String>(PLATFORM_ADMIN_EMAIL)),
        )
        .andExpect(
            jsonPath("$.groups[?(@.id == '%s')].users[*]", PUBLIC_GROUP_NAME)
                .value(hasItem<String>(ORGANIZATION_USER_EMAIL)),
        )
        // a group without the `public=true` attribute is filtered out
        .andExpect(jsonPath("$.groups[?(@.id == '%s')]", PRIVATE_GROUP_NAME).doesNotExist())
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/workspaces/{workspace_id}/runners/{runner_id}/members/GET",
            ),
        )
  }

  @Test
  fun download_runner_results_archive_returns_service_unavailable_when_archive_executor_is_saturated() {
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val blockedTasks = 20
    val releaseLatch = CountDownLatch(1)

    repeat(blockedTasks) {
      runnerResultsArchiveExecutor.execute { releaseLatch.await(30, TimeUnit.SECONDS) }
    }

    try {
      mvc.perform(
              get(
                      "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/results/download",
                  )
                  .withPlatformAdminHeader(),
          )
          .andExpect(status().isServiceUnavailable)
          .andExpect(jsonPath("$.detail").value("Too many archive downloads in progress."))
    } finally {
      releaseLatch.countDown()
    }
  }

  @Test
  fun download_runner_results_archive_returns_non_empty_archive_with_expected_content() {
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val outputsBucketName = csmPlatformProperties.s3.outputsBucketName
    val firstKey = "$runnerId/result-1.txt"
    val secondKey = "$runnerId/subfolder/result-2.json"

    s3Client.putObject(
        PutObjectRequest.builder().bucket(outputsBucketName).key(firstKey).build(),
        RequestBody.fromString("first-result"),
    )
    s3Client.putObject(
        PutObjectRequest.builder().bucket(outputsBucketName).key(secondKey).build(),
        RequestBody.fromString("{\"status\":\"ok\"}"),
    )

    try {
      val response =
          mvc.perform(
                  get(
                          "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/results/download",
                      )
                      .withPlatformAdminHeader(),
              )
              .andExpect(status().isOk)
              .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_OCTET_STREAM))
              .andReturn()
              .response

      val archiveEntries = unzipEntries(response.contentAsByteArray)
      require(archiveEntries.isNotEmpty()) { "Expected a non-empty archive" }

      require(archiveEntries["result-1.txt"] == "first-result") {
        "Unexpected content for result-1.txt"
      }
      require(archiveEntries["subfolder/result-2.json"] == "{\"status\":\"ok\"}") {
        "Unexpected content for subfolder/result-2.json"
      }
    } finally {
      deleteObjectIfExists(outputsBucketName, firstKey)
      deleteObjectIfExists(outputsBucketName, secondKey)
    }
  }

  @Test
  fun download_runner_results_archive_returns_empty_archive_when_runner_has_no_results() {
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val response =
        mvc.perform(
                get(
                        "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/results/download",
                    )
                    .withPlatformAdminHeader(),
            )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_OCTET_STREAM))
            .andReturn()
            .response

    val archiveEntries = unzipEntries(response.contentAsByteArray)
    require(archiveEntries.isEmpty()) { "Expected an empty archive when runner has no result" }
  }

  @Test
  fun download_runner_results_archive_returns_service_unavailable_when_outputs_bucket_is_missing() {
    val runnerId =
        createRunnerAndReturnId(
            mvc,
            organizationId,
            workspaceId,
            constructRunnerObject(solutionId = solutionId, runTemplateId = RUNNER_RUN_TEMPLATE),
        )

    val outputsBucketName = csmPlatformProperties.s3.outputsBucketName
    deleteAllObjects(outputsBucketName)
    s3Client.deleteBucket(DeleteBucketRequest.builder().bucket(outputsBucketName).build())

    try {
      mvc.perform(
              get(
                      "/organizations/$organizationId/workspaces/$workspaceId/runners/$runnerId/results/download",
                  )
                  .withPlatformAdminHeader(),
          )
          .andExpect(status().isServiceUnavailable)
          .andExpect(jsonPath("$.detail").value("Unable to stream runner results archive."))
    } finally {
      s3Client.createBucket(CreateBucketRequest.builder().bucket(outputsBucketName).build())
    }
  }

  private fun unzipEntries(archiveContent: ByteArray): Map<String, String> {
    val entries = mutableMapOf<String, String>()
    ZipInputStream(ByteArrayInputStream(archiveContent)).use { zipInputStream ->
      var entry = zipInputStream.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          entries[entry.name] = zipInputStream.readBytes().toString(Charsets.UTF_8)
        }
        zipInputStream.closeEntry()
        entry = zipInputStream.nextEntry
      }
    }
    return entries
  }

  private fun deleteAllObjects(bucketName: String) {
    val request = ListObjectsV2Request.builder().bucket(bucketName).build()
    s3Client.listObjectsV2Paginator(request).stream().forEach { page ->
      page.contents().forEach { s3Object -> deleteObjectIfExists(bucketName, s3Object.key()) }
    }
  }

  private fun deleteObjectIfExists(bucketName: String, key: String) {
    runCatching {
      s3Client.deleteObject(
          DeleteObjectRequest.builder().bucket(bucketName).key(key).build(),
      )
    }
        .onFailure {
          logger.debug("Unable to delete object {}/{} during test cleanup", bucketName, key)
        }
  }
}
