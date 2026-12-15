// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.api.home.solution

import com.cosmotech.api.home.Constants.ORGANIZATION_USER_EMAIL
import com.cosmotech.api.home.Constants.PLATFORM_ADMIN_EMAIL
import com.cosmotech.api.home.Constants.PRIVATE_GROUP_NAME
import com.cosmotech.api.home.Constants.PUBLIC_GROUP_NAME
import com.cosmotech.api.home.Constants.UNKNOWN_IDENTITY
import com.cosmotech.api.home.ControllerTestBase
import com.cosmotech.api.home.ControllerTestUtils.OrganizationUtils.constructOrganizationCreateRequest
import com.cosmotech.api.home.ControllerTestUtils.SolutionUtils.constructSolutionCreateRequest
import com.cosmotech.api.home.ControllerTestUtils.SolutionUtils.constructSolutionUpdateRequest
import com.cosmotech.api.home.organization.OrganizationConstants.NEW_USER_ID
import com.cosmotech.api.home.organization.OrganizationConstants.NEW_USER_ROLE
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_KEY
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_NAME
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_REPOSITORY
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_SDK_VERSION
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_VERSION
import com.cosmotech.common.containerregistry.ContainerRegistryService
import com.cosmotech.common.rbac.ROLE_ADMIN
import com.cosmotech.common.rbac.ROLE_EDITOR
import com.cosmotech.common.rbac.ROLE_NONE
import com.cosmotech.common.rbac.ROLE_USER
import com.cosmotech.common.rbac.ROLE_VIEWER
import com.cosmotech.solution.api.SolutionApiService
import com.cosmotech.solution.domain.*
import io.mockk.every
import io.mockk.mockk
import org.hamcrest.Matchers.hasItem
import org.hamcrest.core.StringContains.containsString
import org.json.JSONObject
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultHandlers
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@ActiveProfiles(profiles = ["test"])
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SolutionControllerTests : ControllerTestBase() {

  @Autowired lateinit var solutionApiService: SolutionApiService
  private lateinit var organizationId: String

  private var containerRegistryService: ContainerRegistryService = mockk(relaxed = true)

  @BeforeEach
  fun beforeEach() {
    ReflectionTestUtils.setField(
        solutionApiService,
        "containerRegistryService",
        containerRegistryService,
    )
    every { containerRegistryService.getImageLabel(any(), any(), any()) } returns
        SOLUTION_SDK_VERSION

    organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())
  }

  @Test
  fun get_solution_with_wrong_ids_format() {
    mvc.perform(
            get("/organizations/wrong-orgId/solutions/wrong-solutionId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail", containsString("wrong-orgId:must match \"^o-\\w{10,20}\"")))
        .andExpect(
            jsonPath("$.detail", containsString("wrong-solutionId:must match \"^sol-\\w{10,20}\"")),
        )

    mvc.perform(
            get("/organizations/wrong-orgId/solutions/sol-123456abcdef")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail", containsString("wrong-orgId:must match \"^o-\\w{10,20}\"")))

    mvc.perform(
            get("/organizations/o-123456abcdef/solutions/wrong-solutionId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(
            jsonPath("$.detail", containsString("wrong-solutionId:must match \"^sol-\\w{10,20}\"")),
        )
  }

  @Test
  fun list_solutions() {
    val firstSolutionName = "firstSolutionName"
    val firstSolutionKey = "firstSolutionKey"
    val firstSolutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(
                name = firstSolutionName,
                key = firstSolutionKey,
            ),
        )
    val secondSolutionName = "secondSolutionName"
    val secondSolutionKey = "secondSolutionKey"
    val secondSolutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(
                name = secondSolutionName,
                key = secondSolutionKey,
            ),
        )

    mvc.perform(
            get("/organizations/$organizationId/solutions")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0].id").value(firstSolutionId))
        .andExpect(jsonPath("$[0].key").value(firstSolutionKey))
        .andExpect(jsonPath("$[0].name").value(firstSolutionName))
        .andExpect(jsonPath("$[0].createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].organizationId").value(organizationId))
        .andExpect(jsonPath("$[0].sdkVersion").value(SOLUTION_SDK_VERSION))
        .andExpect(jsonPath("$[0].security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$[0].security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$[0].security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].id").value(secondSolutionId))
        .andExpect(jsonPath("$[1].key").value(secondSolutionKey))
        .andExpect(jsonPath("$[1].name").value(secondSolutionName))
        .andExpect(jsonPath("$[1].createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].organizationId").value(organizationId))
        .andExpect(jsonPath("$[1].sdkVersion").value(SOLUTION_SDK_VERSION))
        .andExpect(jsonPath("$[1].security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$[1].security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$[1].security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/GET"))
  }

  @Test
  fun create_solution() {

    val description = "this_is_a_description"
    val tags = mutableListOf("tag1", "tag2")
    val parameterId = "parameter1"
    val parameterDesc = "my_parameter_desc"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterVarType = "this_is_a_vartype"
    val parameterDefaultValue = "this_is_a_default_value"
    val parameterGroupDescription = "this_is_a_description"
    val parameterMinValue = "this_is_a_minimal_value"
    val parameterMaxValue = "this_is_a_maximal_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameters =
        mutableListOf(
            RunTemplateParameterCreateRequest(
                parameterId,
                parameterVarType,
                parameterDesc,
                parameterLabels,
                parameterDefaultValue,
                parameterMinValue,
                parameterMaxValue,
                additionalData,
            ),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroups =
        mutableListOf(
            RunTemplateParameterGroupCreateRequest(
                parameterGroupId,
                parameterGroupDescription,
                parameterLabels,
                additionalData,
                mutableListOf(parameterId),
            ),
        )
    val runTemplateId = "runtemplate1"
    val runTemplateName = "this_is_a_name"
    val runTemplateComputeSize = "this_is_a_compute_size"
    val runTemplateRunSizing =
        RunTemplateResourceSizing(
            ResourceSizeInfo("1", "2G"),
            ResourceSizeInfo("1", "2G"),
        )
    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                runTemplateId,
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

    val url = "this_is_the_solution_url"
    val security =
        SolutionSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    SolutionAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    SolutionAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE),
                ),
        )
    val solutionCreateRequest =
        constructSolutionCreateRequest(
            SOLUTION_KEY,
            SOLUTION_NAME,
            SOLUTION_REPOSITORY,
            SOLUTION_VERSION,
            description,
            false,
            tags,
            parameters,
            parameterGroups,
            runTemplates,
            url,
            security,
        )

    mvc.perform(
            post("/organizations/$organizationId/solutions")
                .withPlatformAdminHeader()
                .content(JSONObject(solutionCreateRequest).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.name").value(SOLUTION_NAME))
        .andExpect(jsonPath("$.key").value(SOLUTION_KEY))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.version").value(SOLUTION_VERSION))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.alwaysPull").value(false))
        .andExpect(jsonPath("$.parameters[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$.parameters[0].id").value(parameterId))
        .andExpect(jsonPath("$.parameters[0].description").value(parameterDesc))
        .andExpect(jsonPath("$.parameters[0].varType").value(parameterVarType))
        .andExpect(jsonPath("$.parameters[0].defaultValue").value(parameterDefaultValue))
        .andExpect(jsonPath("$.parameters[0].minValue").value(parameterMinValue))
        .andExpect(jsonPath("$.parameters[0].maxValue").value(parameterMaxValue))
        .andExpect(jsonPath("$.parameterGroups[0].id").value(parameterGroupId))
        .andExpect(jsonPath("$.parameterGroups[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$.parameterGroups[0].parameters").value(mutableListOf(parameterId)))
        .andExpect(jsonPath("$.runTemplates[0].id").value(runTemplateId))
        .andExpect(jsonPath("$.runTemplates[0].name").value(runTemplateName))
        .andExpect(jsonPath("$.runTemplates[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$.runTemplates[0].description").value(description))
        .andExpect(jsonPath("$.runTemplates[0].tags").value(tags))
        .andExpect(jsonPath("$.runTemplates[0].computeSize").value(runTemplateComputeSize))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.limits.memory").value("2G"))
        .andExpect(
            jsonPath("$.runTemplates[0].parameterGroups").value(mutableListOf(parameterGroupId)),
        )
        .andExpect(jsonPath("$.runTemplates[0].executionTimeout").value(10))
        .andExpect(jsonPath("$.url").value(url))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.organizationId").value(organizationId))
        .andExpect(jsonPath("$.sdkVersion").value(SOLUTION_SDK_VERSION))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.accessControlList[1].role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.security.accessControlList[1].id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/POST"))
  }

  @Test
  fun create_solution_with_blank_access_control_id_is_rejected() {
    val solutionCreateRequest =
        constructSolutionCreateRequest(
            security =
                SolutionSecurity(
                    default = ROLE_NONE,
                    accessControlList =
                        mutableListOf(SolutionAccessControl(id = "", role = ROLE_USER)),
                ),
        )

    mvc.perform(
            post("/organizations/$organizationId/solutions")
                .withPlatformAdminHeader()
                .content(JSONObject(solutionCreateRequest).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().isBadRequest)
  }

  @Test
  fun get_solution() {

    val description = "this_is_a_description"
    val tags = mutableListOf("tag1", "tag2")
    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterVarType = "this_is_a_vartype"
    val parameterDesc = "my_parameter_desc"
    val parameterDefaultValue = "this_is_a_default_value"
    val parameterMinValue = "this_is_a_minimal_value"
    val parameterMaxValue = "this_is_a_maximal_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameters =
        mutableListOf(
            RunTemplateParameterCreateRequest(
                parameterId,
                parameterVarType,
                parameterDesc,
                parameterLabels,
                parameterDefaultValue,
                parameterMinValue,
                parameterMaxValue,
                additionalData,
            ),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroupDescription = "this_is_a_description"
    val parameterGroups =
        mutableListOf(
            RunTemplateParameterGroupCreateRequest(
                parameterGroupId,
                parameterGroupDescription,
                parameterLabels,
                additionalData,
                mutableListOf(parameterId),
            ),
        )
    val runTemplateId = "runtemplate1"
    val runTemplateName = "this_is_a_name"
    val runTemplateComputeSize = "this_is_a_compute_size"
    val runTemplateRunSizing =
        RunTemplateResourceSizing(
            ResourceSizeInfo("1", "2G"),
            ResourceSizeInfo("1", "2G"),
        )
    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                runTemplateId,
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

    val url = "this_is_the_solution_url"
    val security =
        SolutionSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    SolutionAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    SolutionAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE),
                ),
        )
    val solutionCreateRequest =
        constructSolutionCreateRequest(
            SOLUTION_KEY,
            SOLUTION_NAME,
            SOLUTION_REPOSITORY,
            SOLUTION_VERSION,
            description,
            false,
            tags,
            parameters,
            parameterGroups,
            runTemplates,
            url,
            security,
        )

    val solutionId = createSolutionAndReturnId(mvc, organizationId, solutionCreateRequest)

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(solutionId))
        .andExpect(jsonPath("$.name").value(SOLUTION_NAME))
        .andExpect(jsonPath("$.key").value(SOLUTION_KEY))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.version").value(SOLUTION_VERSION))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.alwaysPull").value(false))
        .andExpect(jsonPath("$.parameters[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$.parameters[0].id").value(parameterId))
        .andExpect(jsonPath("$.parameters[0].description").value(parameterDesc))
        .andExpect(jsonPath("$.parameters[0].varType").value(parameterVarType))
        .andExpect(jsonPath("$.parameters[0].defaultValue").value(parameterDefaultValue))
        .andExpect(jsonPath("$.parameters[0].minValue").value(parameterMinValue))
        .andExpect(jsonPath("$.parameters[0].maxValue").value(parameterMaxValue))
        .andExpect(
            jsonPath("$.parameters[0].additionalData[\"you_can_put\"]")
                .value("whatever_you_want_here"),
        )
        .andExpect(
            jsonPath("$.parameters[0].additionalData[\"even\"][\"object\"]").value("if_you_want"),
        )
        .andExpect(jsonPath("$.parameterGroups[0].id").value(parameterGroupId))
        .andExpect(jsonPath("$.parameterGroups[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$.parameterGroups[0].parameters").value(mutableListOf(parameterId)))
        .andExpect(
            jsonPath("$.parameterGroups[0].additionalData[\"you_can_put\"]")
                .value("whatever_you_want_here"),
        )
        .andExpect(
            jsonPath("$.parameterGroups[0].additionalData[\"even\"][\"object\"]")
                .value("if_you_want"),
        )
        .andExpect(jsonPath("$.runTemplates[0].id").value(runTemplateId))
        .andExpect(jsonPath("$.runTemplates[0].name").value(runTemplateName))
        .andExpect(jsonPath("$.runTemplates[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$.runTemplates[0].description").value(description))
        .andExpect(jsonPath("$.runTemplates[0].tags").value(tags))
        .andExpect(jsonPath("$.runTemplates[0].computeSize").value(runTemplateComputeSize))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runTemplates[0].runSizing.limits.memory").value("2G"))
        .andExpect(
            jsonPath("$.runTemplates[0].parameterGroups").value(mutableListOf(parameterGroupId)),
        )
        .andExpect(jsonPath("$.runTemplates[0].executionTimeout").value(10))
        .andExpect(jsonPath("$.url").value(url))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.organizationId").value(organizationId))
        .andExpect(jsonPath("$.sdkVersion").value(SOLUTION_SDK_VERSION))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.accessControlList[1].role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.security.accessControlList[1].id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/GET"))
  }

  @Test
  fun delete_solution() {
    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            delete("/organizations/$organizationId/solutions/$solutionId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/DELETE"))
  }

  @Test
  fun update_solution() {

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    val description = "this_is_a_description"
    val tags = mutableListOf("tag1", "tag2")
    val url = "this_is_the_solution_url"

    val solutionUpdateRequest =
        constructSolutionUpdateRequest(
            key = SOLUTION_KEY,
            name = SOLUTION_NAME,
            repository = SOLUTION_REPOSITORY,
            version = SOLUTION_VERSION,
            description = description,
            alwaysPull = true,
            tags = tags,
            url = url,
        )

    mvc.perform(
            patch("/organizations/$organizationId/solutions/$solutionId")
                .withPlatformAdminHeader()
                .content(JSONObject(solutionUpdateRequest).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(solutionId))
        .andExpect(jsonPath("$.name").value(SOLUTION_NAME))
        .andExpect(jsonPath("$.key").value(SOLUTION_KEY))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.version").value(SOLUTION_VERSION))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.alwaysPull").value(true))
        .andExpect(jsonPath("$.url").value(url))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.organizationId").value(organizationId))
        .andExpect(jsonPath("$.sdkVersion").value(SOLUTION_SDK_VERSION))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/PATCH"))
  }

  @Test
  fun create_solution_parameter() {

    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterVarType = "this_is_a_vartype"
    val parameterId = "my_parameter_id"
    val parameterDesc = "my_parameter_desc"
    val parameterDefaultValue = "this_is_a_default_value"
    val parameterMinValue = "this_is_a_minimal_value"
    val parameterMaxValue = "this_is_a_maximal_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterCreateRequest =
        RunTemplateParameterCreateRequest(
            parameterId,
            parameterVarType,
            parameterDesc,
            parameterLabels,
            parameterDefaultValue,
            parameterMinValue,
            parameterMaxValue,
            additionalData,
        )

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/solutions/$solutionId/parameters")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(parameterCreateRequest).toString())
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.labels").value(parameterLabels))
        .andExpect(jsonPath("$.varType").value(parameterVarType))
        .andExpect(jsonPath("$.description").value(parameterDesc))
        .andExpect(jsonPath("$.id").value(parameterId))
        .andExpect(jsonPath("$.defaultValue").value(parameterDefaultValue))
        .andExpect(jsonPath("$.minValue").value(parameterMinValue))
        .andExpect(jsonPath("$.maxValue").value(parameterMaxValue))
        .andExpect(jsonPath("$.additionalData[\"you_can_put\"]").value("whatever_you_want_here"))
        .andExpect(jsonPath("$.additionalData[\"even\"][\"object\"]").value("if_you_want"))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/parameters/POST"))
  }

  @Test
  fun get_solution_parameter() {

    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterVarType = "this_is_a_vartype"
    val parameterId = "my_parameter_id"
    val parameterDesc = "my_parameter_desc"
    val parameterDefaultValue = "this_is_a_default_value"
    val parameterMinValue = "this_is_a_minimal_value"
    val parameterMaxValue = "this_is_a_maximal_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterCreateRequest =
        RunTemplateParameterCreateRequest(
            parameterId,
            parameterVarType,
            parameterDesc,
            parameterLabels,
            parameterDefaultValue,
            parameterMinValue,
            parameterMaxValue,
            additionalData,
        )

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/solutions/$solutionId/parameters")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(parameterCreateRequest).toString())
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/parameters/$parameterId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.labels").value(parameterLabels))
        .andExpect(jsonPath("$.varType").value(parameterVarType))
        .andExpect(jsonPath("$.description").value(parameterDesc))
        .andExpect(jsonPath("$.id").value(parameterId))
        .andExpect(jsonPath("$.defaultValue").value(parameterDefaultValue))
        .andExpect(jsonPath("$.minValue").value(parameterMinValue))
        .andExpect(jsonPath("$.maxValue").value(parameterMaxValue))
        .andExpect(jsonPath("$.additionalData[\"you_can_put\"]").value("whatever_you_want_here"))
        .andExpect(jsonPath("$.additionalData[\"even\"][\"object\"]").value("if_you_want"))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameters/{parameter_id}/GET",
            ),
        )
  }

  @Test
  fun update_solution_parameter() {

    val parameterId = "my_parameter_id"
    val newParameterVarType = "this_is_a_new_vartype"
    val newParameterDesc = "my_new_parameter_desc"
    val newParameterLabels = mutableMapOf("fr" to "this_is_a_new_label")
    val newParameterDefaultValue = "this_is_a_new_default_value"
    val newParameterMinValue = "this_is_a_new_minimal_value"
    val newParameterMaxValue = "this_is_a_new_maximal_value"
    val newParameterAdditionalData =
        mutableMapOf(
            "new_you_can_put" to "new_whatever_you_want_here",
            "new_even" to JSONObject(mapOf("new_object" to "new_if_you_want")),
        )

    val newParameterUpdateRequest =
        RunTemplateParameterUpdateRequest(
            newParameterDesc,
            newParameterLabels,
            newParameterVarType,
            newParameterDefaultValue,
            newParameterMinValue,
            newParameterMaxValue,
            newParameterAdditionalData,
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(
                parameters =
                    mutableListOf(
                        RunTemplateParameterCreateRequest(
                            parameterId,
                            "this_is_a_vartype",
                            "my_parameter_desc",
                            mutableMapOf("fr" to "this_is_a_label"),
                            "this_is_a_default_value",
                            "this_is_a_minimal_value",
                            "this_is_a_maximal_value",
                            mutableMapOf(
                                "you_can_put" to "whatever_you_want_here",
                                "even" to JSONObject(mapOf("object" to "if_you_want")),
                            ),
                        ),
                    ),
            ),
        )

    mvc.perform(
            patch("/organizations/$organizationId/solutions/$solutionId/parameters/$parameterId")
                .withPlatformAdminHeader()
                .content(JSONObject(newParameterUpdateRequest).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.labels").value(newParameterLabels))
        .andExpect(jsonPath("$.varType").value(newParameterVarType))
        .andExpect(jsonPath("$.description").value(newParameterDesc))
        .andExpect(jsonPath("$.id").value(parameterId))
        .andExpect(jsonPath("$.defaultValue").value(newParameterDefaultValue))
        .andExpect(jsonPath("$.minValue").value(newParameterMinValue))
        .andExpect(jsonPath("$.maxValue").value(newParameterMaxValue))
        .andExpect(
            jsonPath("$.additionalData[\"new_you_can_put\"]").value("new_whatever_you_want_here"),
        )
        .andExpect(
            jsonPath("$.additionalData[\"new_even\"][\"new_object\"]").value("new_if_you_want"),
        )
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameters/{parameter_id}/PATCH",
            ),
        )
  }

  @Test
  fun update_solution_parameter_with_null_values() {

    val parameterId = "my_parameter_id"

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(
                parameters =
                    mutableListOf(
                        RunTemplateParameterCreateRequest(
                            parameterId,
                            "this_is_a_vartype",
                            "my_parameter_desc",
                            mutableMapOf("fr" to "this_is_a_label"),
                            "this_is_a_default_value",
                            "this_is_a_minimal_value",
                            "this_is_a_maximal_value",
                            mutableMapOf(
                                "you_can_put" to "whatever_you_want_here",
                                "even" to JSONObject(mapOf("object" to "if_you_want")),
                            ),
                        ),
                    ),
            ),
        )

    mvc.perform(
            patch("/organizations/$organizationId/solutions/$solutionId/parameters/$parameterId")
                .withPlatformAdminHeader()
                .content(
                    """
                        {
                            "description": null,
                            "varType":"",
                            "labels": null,
                            "minValue": null,
                            "maxValue": null,
                            "additionalData": null
                        }
                    """,
                )
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is4xxClientError)
        .andExpect(jsonPath("$.detail").value("varType: cannot be empty"))
  }

  @Test
  fun list_solution_parameters() {

    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterVarType = "this_is_a_vartype"
    val parameterDesc = "my_parameter_desc"
    val parameterDefaultValue = "this_is_a_default_value"
    val parameterMinValue = "this_is_a_minimal_value"
    val parameterMaxValue = "this_is_a_maximal_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameters =
        mutableListOf(
            RunTemplateParameterCreateRequest(
                parameterId,
                parameterVarType,
                parameterDesc,
                parameterLabels,
                parameterDefaultValue,
                parameterMinValue,
                parameterMaxValue,
                additionalData,
            ),
        )
    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(parameters = parameters),
        )
    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/parameters")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andExpect(jsonPath("$[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$[0].varType").value(parameterVarType))
        .andExpect(jsonPath("$[0].id").value(parameterId))
        .andExpect(jsonPath("$[0].description").value(parameterDesc))
        .andExpect(jsonPath("$[0].defaultValue").value(parameterDefaultValue))
        .andExpect(jsonPath("$[0].minValue").value(parameterMinValue))
        .andExpect(jsonPath("$[0].maxValue").value(parameterMaxValue))
        .andExpect(jsonPath("$[0].additionalData[\"you_can_put\"]").value("whatever_you_want_here"))
        .andExpect(jsonPath("$[0].additionalData[\"even\"][\"object\"]").value("if_you_want"))
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/parameters/GET"))
  }

  @Test
  fun delete_solution_parameter() {

    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterVarType = "this_is_a_vartype"
    val parameterDesc = "my_parameter_desc"
    val parameterDefaultValue = "this_is_a_default_value"
    val parameterMinValue = "this_is_a_minimal_value"
    val parameterMaxValue = "this_is_a_maximal_value"
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameters =
        mutableListOf(
            RunTemplateParameterCreateRequest(
                parameterId,
                parameterVarType,
                parameterDesc,
                parameterLabels,
                parameterDefaultValue,
                parameterMinValue,
                parameterMaxValue,
                additionalData,
            ),
        )
    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(parameters = parameters),
        )
    mvc.perform(
            delete("/organizations/$organizationId/solutions/$solutionId/parameters/$parameterId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameters/{parameter_id}/DELETE",
            ),
        )
  }

  @Test
  fun create_solution_parameter_group() {

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroupDescription = "this_is_a_description"
    val parameterGroup =
        RunTemplateParameterGroupCreateRequest(
            parameterGroupId,
            parameterGroupDescription,
            parameterLabels,
            additionalData,
            mutableListOf(parameterId),
        )

    mvc.perform(
            post("/organizations/$organizationId/solutions/$solutionId/parameterGroups")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(parameterGroup).toString())
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(parameterGroupId))
        .andExpect(jsonPath("$.description").value(parameterGroupDescription))
        .andExpect(jsonPath("$.labels").value(parameterLabels))
        .andExpect(jsonPath("$.additionalData[\"you_can_put\"]").value("whatever_you_want_here"))
        .andExpect(jsonPath("$.additionalData[\"even\"][\"object\"]").value("if_you_want"))
        .andExpect(jsonPath("$.parameters").value(mutableListOf(parameterId)))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameterGroups/POST",
            ),
        )
  }

  @Test
  fun get_solution_parameter_group() {
    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroupDescription = "this_is_a_description"
    val parameterGroup =
        RunTemplateParameterGroupCreateRequest(
            parameterGroupId,
            parameterGroupDescription,
            parameterLabels,
            additionalData,
            mutableListOf(parameterId),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(parameterGroups = mutableListOf(parameterGroup)),
        )

    mvc.perform(
            get(
                    "/organizations/$organizationId/solutions/$solutionId/parameterGroups/$parameterGroupId",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(parameterGroupId))
        .andExpect(jsonPath("$.description").value(parameterGroupDescription))
        .andExpect(jsonPath("$.labels").value(parameterLabels))
        .andExpect(jsonPath("$.additionalData[\"you_can_put\"]").value("whatever_you_want_here"))
        .andExpect(jsonPath("$.additionalData[\"even\"][\"object\"]").value("if_you_want"))
        .andExpect(jsonPath("$.parameters").value(mutableListOf(parameterId)))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameterGroups/{parameter_group_id}/GET",
            ),
        )
  }

  @Test
  fun update_solution_parameter_group() {
    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroupDescription = "this_is_a_description"
    val parameterGroup =
        RunTemplateParameterGroupCreateRequest(
            parameterGroupId,
            parameterGroupDescription,
            parameterLabels,
            additionalData,
            mutableListOf(parameterId),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(parameterGroups = mutableListOf(parameterGroup)),
        )

    val newParameterLabels = mutableMapOf("fr" to "this_is_a_new_label")
    val newadditionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_new_here",
            "even" to JSONObject(mapOf("new_object" to "if_you_want")),
        )
    val newParameterGroupDescription = "this_is_a_new_description"
    val newParameterId = "parameter2"
    val newParameterGroup =
        RunTemplateParameterGroupUpdateRequest(
            newParameterGroupDescription,
            newParameterLabels,
            newadditionalData,
            mutableListOf(newParameterId),
        )

    mvc.perform(
            patch(
                    "/organizations/$organizationId/solutions/$solutionId/parameterGroups/$parameterGroupId",
                )
                .withPlatformAdminHeader()
                .content(JSONObject(newParameterGroup).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(parameterGroupId))
        .andExpect(jsonPath("$.description").value(newParameterGroupDescription))
        .andExpect(jsonPath("$.labels").value(newParameterLabels))
        .andExpect(
            jsonPath("$.additionalData[\"you_can_put\"]").value("whatever_you_want_new_here"),
        )
        .andExpect(jsonPath("$.additionalData[\"even\"][\"new_object\"]").value("if_you_want"))
        .andExpect(jsonPath("$.parameters").value(mutableListOf(newParameterId)))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameterGroups/{parameter_group_id}/PATCH",
            ),
        )
  }

  @Test
  fun list_solution_parameter_groups() {

    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroupDescription = "this_is_a_description"
    val parameterGroup =
        RunTemplateParameterGroupCreateRequest(
            parameterGroupId,
            parameterGroupDescription,
            parameterLabels,
            additionalData,
            mutableListOf(parameterId),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(parameterGroups = mutableListOf(parameterGroup)),
        )

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/parameterGroups")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andExpect(jsonPath("$[0].id").value(parameterGroupId))
        .andExpect(jsonPath("$[0].description").value(parameterGroupDescription))
        .andExpect(jsonPath("$[0].labels").value(parameterLabels))
        .andExpect(jsonPath("$[0].additionalData[\"you_can_put\"]").value("whatever_you_want_here"))
        .andExpect(jsonPath("$[0].additionalData[\"even\"][\"object\"]").value("if_you_want"))
        .andExpect(jsonPath("$[0].parameters").value(mutableListOf(parameterId)))
        .andDo(
            document("organizations/{organization_id}/solutions/{solution_id}/parameterGroups/GET"),
        )
  }

  @Test
  fun delete_solution_parameter_group() {
    val parameterId = "parameter1"
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val additionalData =
        mutableMapOf(
            "you_can_put" to "whatever_you_want_here",
            "even" to JSONObject(mapOf("object" to "if_you_want")),
        )
    val parameterGroupId = "parameterGroup1"
    val parameterGroupDescription = "this_is_a_description"
    val parameterGroup =
        RunTemplateParameterGroupCreateRequest(
            parameterGroupId,
            parameterGroupDescription,
            parameterLabels,
            additionalData,
            mutableListOf(parameterId),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(parameterGroups = mutableListOf(parameterGroup)),
        )

    mvc.perform(
            delete(
                    "/organizations/$organizationId/solutions/$solutionId/parameterGroups/$parameterGroupId",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/parameterGroups/{parameter_id}/DELETE",
            ),
        )
  }

  @Test
  fun list_solution_runTemplate() {
    val runTemplateId = "runtemplate1"

    val runTemplateName = "this_is_a_name"
    val runTemplateLabels = mutableMapOf("fr" to "this_is_a_label")
    val runTemplateDescription = "this_is_a_description"
    val runTemplateTags = mutableListOf("tag1", "tag2")
    val runTemplateComputeSize = "this_is_a_compute_size"
    val runTemplateParameterGroups = mutableListOf("parameterGroup1")
    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                runTemplateId,
                runTemplateName,
                runTemplateLabels,
                runTemplateDescription,
                runTemplateTags,
                runTemplateComputeSize,
                RunTemplateResourceSizing(
                    ResourceSizeInfo("1", "2G"),
                    ResourceSizeInfo("1", "2G"),
                ),
                runTemplateParameterGroups,
                10,
            ),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(runTemplates = runTemplates),
        )

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/runTemplates")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0].id").value(runTemplateId))
        .andExpect(jsonPath("$[0].name").value(runTemplateName))
        .andExpect(jsonPath("$[0].labels").value(runTemplateLabels))
        .andExpect(jsonPath("$[0].description").value(runTemplateDescription))
        .andExpect(jsonPath("$[0].tags").value(runTemplateTags))
        .andExpect(jsonPath("$[0].computeSize").value(runTemplateComputeSize))
        .andExpect(jsonPath("$[0].runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$[0].runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$[0].runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$[0].runSizing.limits.memory").value("2G"))
        .andExpect(jsonPath("$[0].parameterGroups").value(runTemplateParameterGroups))
        .andExpect(jsonPath("$[0].executionTimeout").value(10))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/runTemplates/GET"))
  }

  @Test
  fun create_solution_runTemplate() {

    val description = "this_is_a_description"
    val tags = mutableListOf("tag1", "tag2")
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterGroupId = "parameterGroup1"
    val runTemplateId = "runtemplate1"
    val runTemplateName = "this_is_a_name"
    val runTemplateComputeSize = "this_is_a_compute_size"
    val runTemplateRunSizing =
        RunTemplateResourceSizing(
            ResourceSizeInfo("1", "2G"),
            ResourceSizeInfo("1", "2G"),
        )
    val runTemplate =
        RunTemplateCreateRequest(
            runTemplateId,
            runTemplateName,
            parameterLabels,
            description,
            tags,
            runTemplateComputeSize,
            runTemplateRunSizing,
            mutableListOf(parameterGroupId),
            10,
        )

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/solutions/$solutionId/runTemplates")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(runTemplate).toString())
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(runTemplateId))
        .andExpect(jsonPath("$.name").value(runTemplateName))
        .andExpect(jsonPath("$.labels").value(parameterLabels))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.computeSize").value(runTemplateComputeSize))
        .andExpect(jsonPath("$.runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.limits.memory").value("2G"))
        .andExpect(jsonPath("$.parameterGroups").value(mutableListOf(parameterGroupId)))
        .andExpect(jsonPath("$.executionTimeout").value(10))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document("organizations/{organization_id}/solutions/{solution_id}/runTemplates/POST"),
        )
  }

  @Test
  fun get_solution_runTemplate() {
    val runTemplateId = "runtemplate1"

    val runTemplateName = "this_is_a_name"
    val runTemplateLabels = mutableMapOf("fr" to "this_is_a_label")
    val runTemplateDescription = "this_is_a_description"
    val runTemplateTags = mutableListOf("tag1", "tag2")
    val runTemplateComputeSize = "this_is_a_compute_size"
    val runTemplateParameterGroups = mutableListOf("parameterGroup1")
    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                runTemplateId,
                runTemplateName,
                runTemplateLabels,
                runTemplateDescription,
                runTemplateTags,
                runTemplateComputeSize,
                RunTemplateResourceSizing(
                    ResourceSizeInfo("1", "2G"),
                    ResourceSizeInfo("1", "2G"),
                ),
                runTemplateParameterGroups,
                10,
            ),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(runTemplates = runTemplates),
        )

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/runTemplates/$runTemplateId")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(runTemplateId))
        .andExpect(jsonPath("$.name").value(runTemplateName))
        .andExpect(jsonPath("$.labels").value(runTemplateLabels))
        .andExpect(jsonPath("$.description").value(runTemplateDescription))
        .andExpect(jsonPath("$.tags").value(runTemplateTags))
        .andExpect(jsonPath("$.computeSize").value(runTemplateComputeSize))
        .andExpect(jsonPath("$.runSizing.requests.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.requests.memory").value("2G"))
        .andExpect(jsonPath("$.runSizing.limits.cpu").value("1"))
        .andExpect(jsonPath("$.runSizing.limits.memory").value("2G"))
        .andExpect(jsonPath("$.parameterGroups").value(runTemplateParameterGroups))
        .andExpect(jsonPath("$.executionTimeout").value(10))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/runTemplates/{run_template_id}/GET",
            ),
        )
  }

  @Test
  fun update_solution_runTemplate() {
    val runTemplateId = "runtemplate1"

    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                runTemplateId,
                "this_is_a_name",
                mutableMapOf("fr" to "this_is_a_label"),
                "this_is_a_description",
                mutableListOf("tag1", "tag2"),
                "this_is_a_compute_size",
                RunTemplateResourceSizing(
                    ResourceSizeInfo("1", "2G"),
                    ResourceSizeInfo("1", "2G"),
                ),
                mutableListOf("parameterGroup1"),
                10,
            ),
        )

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(runTemplates = runTemplates),
        )

    val description = "this_is_a_description2"
    val tags = mutableListOf("tag1", "tag2", "tag3")
    val parameterLabels = mutableMapOf("de" to "this_is_a_label")
    val parameterGroupId = "parameterGroup2"
    val runTemplateName = "this_is_a_name2"
    val runTemplateComputeSize = "this_is_a_compute_size2"
    val runTemplateRunSizing =
        RunTemplateResourceSizing(
            ResourceSizeInfo("2", "3G"),
            ResourceSizeInfo("2", "3G"),
        )
    val newRunTemplate =
        RunTemplateUpdateRequest(
            runTemplateName,
            parameterLabels,
            description,
            tags,
            runTemplateComputeSize,
            runTemplateRunSizing,
            mutableListOf(parameterGroupId),
            100,
        )

    mvc.perform(
            patch(
                    "/organizations/$organizationId/solutions/$solutionId/runTemplates/$runTemplateId",
                )
                .withPlatformAdminHeader()
                .content(JSONObject(newRunTemplate).toString())
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.id").value(runTemplateId))
        .andExpect(jsonPath("$.name").value(runTemplateName))
        .andExpect(jsonPath("$.labels").value(parameterLabels))
        .andExpect(jsonPath("$.description").value(description))
        .andExpect(jsonPath("$.tags").value(tags))
        .andExpect(jsonPath("$.computeSize").value(runTemplateComputeSize))
        .andExpect(jsonPath("$.runSizing.requests.cpu").value("2"))
        .andExpect(jsonPath("$.runSizing.requests.memory").value("3G"))
        .andExpect(jsonPath("$.runSizing.limits.cpu").value("2"))
        .andExpect(jsonPath("$.runSizing.limits.memory").value("3G"))
        .andExpect(jsonPath("$.parameterGroups").value(mutableListOf(parameterGroupId)))
        .andExpect(jsonPath("$.executionTimeout").value(100))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/runTemplates/{run_template_id}/PATCH",
            ),
        )
  }

  @Test
  fun delete_solution_runTemplate() {

    val description = "this_is_a_description"
    val tags = mutableListOf("tag1", "tag2")
    val parameterLabels = mutableMapOf("fr" to "this_is_a_label")
    val parameterGroupId = "parameterGroup1"
    val runTemplateId = "runtemplate1"
    val runTemplateName = "this_is_a_name"
    val runTemplateComputeSize = "this_is_a_compute_size"
    val runTemplateRunSizing =
        RunTemplateResourceSizing(
            ResourceSizeInfo("1", "2G"),
            ResourceSizeInfo("1", "2G"),
        )
    val runTemplates =
        mutableListOf(
            RunTemplateCreateRequest(
                runTemplateId,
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

    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(runTemplates = runTemplates),
        )

    mvc.perform(
            delete(
                    "/organizations/$organizationId/solutions/$solutionId/runTemplates/$runTemplateId",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/runTemplates/{run_template_id}/DELETE",
            ),
        )
  }

  @Test
  fun get_solution_security() {

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/security")
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/security/GET"))
  }

  @Test
  fun add_solution_security_access() {

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/solutions/$solutionId/security/access")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                        {
                        "id": "$NEW_USER_ID",
                        "role": "$NEW_USER_ROLE"
                        }
                    """
                        .trimMargin(),
                )
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/security/access/POST",
            ),
        )
  }

  @Test
  fun add_solution_security_access_with_blank_id_is_rejected() {
    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/solutions/$solutionId/security/access")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSONObject(SolutionAccessControl(id = "", role = ROLE_USER)).toString())
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().isBadRequest)
  }

  @Test
  fun get_solution_security_access() {

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            get(
                    "/organizations/$organizationId/solutions/$solutionId/security/access/$PLATFORM_ADMIN_EMAIL",
                )
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/security/access/{identity_id}/GET",
            ),
        )
  }

  @Test
  fun update_solution_security_access() {

    val solutionSecurity =
        SolutionSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    SolutionAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    SolutionAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE),
                ),
        )
    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(security = solutionSecurity),
        )

    mvc.perform(
            patch(
                    "/organizations/$organizationId/solutions/$solutionId/security/access/$NEW_USER_ID",
                )
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"role":"$ROLE_VIEWER"}""")
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(ROLE_VIEWER))
        .andExpect(jsonPath("$.id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/security/access/{identity_id}/PATCH",
            ),
        )
  }

  @Test
  fun delete_solution_security_access() {

    val solutionSecurity =
        SolutionSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    SolutionAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    SolutionAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE),
                ),
        )
    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(security = solutionSecurity),
        )

    mvc.perform(
            delete(
                    "/organizations/$organizationId/solutions/$solutionId/security/access/$NEW_USER_ID",
                )
                .withPlatformAdminHeader()
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document(
                "organizations/{organization_id}/solutions/{solution_id}/security/access/{identity_id}/DELETE",
            ),
        )
  }

  @Test
  fun update_solution_security_default() {

    val solutionId =
        createSolutionAndReturnId(mvc, organizationId, constructSolutionCreateRequest())

    mvc.perform(
            patch("/organizations/$organizationId/solutions/$solutionId/security/default")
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
                "organizations/{organization_id}/solutions/{solution_id}/security/default/POST",
            ),
        )
  }

  @Test
  fun list_solution_users() {

    val solutionSecurity =
        SolutionSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    SolutionAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    SolutionAccessControl(id = NEW_USER_ID, role = NEW_USER_ROLE),
                ),
        )
    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(security = solutionSecurity),
        )

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/security/users")
                .withPlatformAdminHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0]").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1]").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(
            document("organizations/{organization_id}/solutions/{solution_id}/security/users/GET"),
        )
  }

  @Test
  fun get_solution_members() {
    val solutionSecurity =
        SolutionSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    SolutionAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    SolutionAccessControl(id = ORGANIZATION_USER_EMAIL, role = ROLE_EDITOR),
                    SolutionAccessControl(id = PUBLIC_GROUP_NAME, role = ROLE_VIEWER),
                    SolutionAccessControl(id = UNKNOWN_IDENTITY, role = ROLE_EDITOR),
                    SolutionAccessControl(id = PRIVATE_GROUP_NAME, role = ROLE_VIEWER),
                ),
        )
    val solutionId =
        createSolutionAndReturnId(
            mvc,
            organizationId,
            constructSolutionCreateRequest(security = solutionSecurity),
        )

    mvc.perform(
            get("/organizations/$organizationId/solutions/$solutionId/members")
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
        .andDo(document("organizations/{organization_id}/solutions/{solution_id}/members/GET"))
  }
}
