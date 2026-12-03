// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.api.home

import com.cosmotech.api.home.ControllerTestUtils.WorkspaceUtils.constructWorkspaceCreateRequest
import com.cosmotech.api.home.dataset.DatasetConstants.TEST_FILE_NAME
import com.cosmotech.common.tests.CsmTestBase
import com.cosmotech.dataset.domain.Dataset
import com.cosmotech.dataset.domain.DatasetCreateRequest
import com.cosmotech.dataset.domain.DatasetPart
import com.cosmotech.dataset.domain.DatasetPartCreateRequest
import com.cosmotech.organization.domain.Organization
import com.cosmotech.organization.domain.OrganizationCreateRequest
import com.cosmotech.run.domain.Run
import com.cosmotech.runner.domain.Runner
import com.cosmotech.runner.domain.RunnerCreateRequest
import com.cosmotech.solution.domain.Solution
import com.cosmotech.solution.domain.SolutionCreateRequest
import com.cosmotech.workspace.domain.Workspace
import com.cosmotech.workspace.domain.WorkspaceCreateRequest
import com.redis.om.spring.indexing.RediSearchIndexer
import org.apache.commons.io.IOUtils
import org.json.JSONObject
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.extension.ExtendWith
import org.keycloak.OAuth2Constants
import org.keycloak.admin.client.KeycloakBuilder
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.restdocs.RestDocumentationContextProvider
import org.springframework.restdocs.RestDocumentationExtension
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration
import org.springframework.restdocs.operation.preprocess.Preprocessors.modifyHeaders
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext

@EnableWebSecurity
@ExtendWith(RestDocumentationExtension::class)
@AutoConfigureRestDocs
@AutoConfigureMockMvc
abstract class ControllerTestBase : CsmTestBase() {

  @Autowired private lateinit var context: WebApplicationContext

  @Autowired lateinit var rediSearchIndexer: RediSearchIndexer

  @Value("\${csm.platform.identityProvider.serverBaseUrl}") lateinit var idpServerUrl: String

  lateinit var mvc: MockMvc

  private val logger = LoggerFactory.getLogger(ControllerTestBase::class.java)

  @BeforeEach
  fun beforeEach(restDocumentationContextProvider: RestDocumentationContextProvider) {
    rediSearchIndexer.createIndexFor(Organization::class.java)
    rediSearchIndexer.createIndexFor(Workspace::class.java)
    rediSearchIndexer.createIndexFor(Dataset::class.java)
    rediSearchIndexer.createIndexFor(DatasetPart::class.java)
    rediSearchIndexer.createIndexFor(Solution::class.java)
    rediSearchIndexer.createIndexFor(Runner::class.java)
    rediSearchIndexer.createIndexFor(Run::class.java)

    this.mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .alwaysDo<DefaultMockMvcBuilder> { result ->
              if (logger.isTraceEnabled) {
                val response = result.response
                logger.trace(
                    """
                 <<< Response : 
                 [${response.status}]
                 ${response.headerNames.associateWith { response.getHeaderValues(it) }.entries.joinToString("\n")}}
                    
                  ${response.contentAsString}
                """
                        .trimIndent(),
                )
              }
            }
            .apply<DefaultMockMvcBuilder>(springSecurity())
            .apply<DefaultMockMvcBuilder>(
                documentationConfiguration(restDocumentationContextProvider)
                    .operationPreprocessors()
                    .withRequestDefaults(
                        modifyHeaders().remove(HttpHeaders.CONTENT_LENGTH),
                        modifyHeaders().remove(HttpHeaders.AUTHORIZATION),
                        prettyPrint(),
                    )
                    .withResponseDefaults(
                        modifyHeaders()
                            .remove("X-Content-Type-Options")
                            .remove("X-XSS-Protection")
                            .remove("X-Frame-Options")
                            .remove(HttpHeaders.CONTENT_LENGTH)
                            .remove(HttpHeaders.CACHE_CONTROL),
                        prettyPrint(),
                    ),
            )
            .build()
  }

  fun createOrganizationAndReturnId(
      mvc: MockMvc,
      organizationCreateRequest: OrganizationCreateRequest,
  ): String =
      JSONObject(
              mvc.perform(
                      post("/organizations")
                          .withPlatformAdminHeader()
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(JSONObject(organizationCreateRequest).toString())
                          .accept(MediaType.APPLICATION_JSON)
                          .with(csrf()),
                  )
                  .andReturn()
                  .response
                  .contentAsString,
          )
          .getString("id")

  fun createWorkspaceAndReturnId(
      mvc: MockMvc,
      organizationId: String,
      workspaceKey: String,
      workspaceName: String,
      solutionId: String,
  ): String =
      JSONObject(
              mvc.perform(
                      post("/organizations/$organizationId/workspaces")
                          .withPlatformAdminHeader()
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(
                              JSONObject(
                                      constructWorkspaceCreateRequest(
                                          key = workspaceKey,
                                          name = workspaceName,
                                          solutionId = solutionId,
                                      ),
                                  )
                                  .toString(),
                          )
                          .accept(MediaType.APPLICATION_JSON)
                          .with(csrf()),
                  )
                  .andReturn()
                  .response
                  .contentAsString,
          )
          .getString("id")

  fun createWorkspaceAndReturnId(
      mvc: MockMvc,
      organizationId: String,
      workspaceCreateRequest: WorkspaceCreateRequest,
  ): String =
      JSONObject(
              mvc.perform(
                      post("/organizations/$organizationId/workspaces")
                          .withPlatformAdminHeader()
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(JSONObject(workspaceCreateRequest).toString())
                          .accept(MediaType.APPLICATION_JSON)
                          .with(csrf()),
                  )
                  .andReturn()
                  .response
                  .contentAsString,
          )
          .getString("id")

  fun createSolutionAndReturnId(
      mvc: MockMvc,
      organizationId: String,
      solutionCreateRequest: SolutionCreateRequest,
  ): String =
      JSONObject(
              mvc.perform(
                      post("/organizations/$organizationId/solutions")
                          .withPlatformAdminHeader()
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(JSONObject(solutionCreateRequest).toString())
                          .accept(MediaType.APPLICATION_JSON)
                          .with(csrf()),
                  )
                  .andReturn()
                  .response
                  .contentAsString,
          )
          .getString("id")

  fun createRunnerAndReturnId(
      mvc: MockMvc,
      organizationId: String,
      workspaceId: String,
      runnerCreateRequest: RunnerCreateRequest,
  ): String =
      JSONObject(
              mvc.perform(
                      post("/organizations/$organizationId/workspaces/$workspaceId/runners")
                          .withPlatformAdminHeader()
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(JSONObject(runnerCreateRequest).toString())
                          .accept(MediaType.APPLICATION_JSON)
                          .with(csrf()),
                  )
                  .andReturn()
                  .response
                  .contentAsString,
          )
          .getString("id")

  fun createDatasetAndReturnId(
      mvc: MockMvc,
      organizationId: String,
      workspaceId: String,
      datasetCreateRequest: DatasetCreateRequest,
  ): String {

    val fileToUpload =
        this::class.java.getResourceAsStream("/dataset/$TEST_FILE_NAME")
            ?: throw IllegalStateException(
                "$TEST_FILE_NAME file used for endpoints test documentation cannot be null",
            )

    val datasetCreateRequestFile =
        MockMultipartFile(
            "datasetCreateRequest",
            null,
            MediaType.APPLICATION_JSON_VALUE,
            JSONObject(datasetCreateRequest).toString().byteInputStream(),
        )
    val files =
        MockMultipartFile(
            "files",
            TEST_FILE_NAME,
            MediaType.MULTIPART_FORM_DATA_VALUE,
            IOUtils.toByteArray(fileToUpload),
        )
    return JSONObject(
            mvc.perform(
                    multipart("/organizations/$organizationId/workspaces/$workspaceId/datasets")
                        .file(datasetCreateRequestFile)
                        .file(files)
                        .withPlatformAdminHeader()
                        .accept(MediaType.APPLICATION_JSON)
                        .with(csrf()),
                )
                .andReturn()
                .response
                .contentAsString,
        )
        .getString("id")
  }

  fun getDatasetPartsId(
      mvc: MockMvc,
      organizationId: String,
      workspaceId: String,
      datasetId: String,
  ): Array<String> {
    val parts =
        JSONObject(
                mvc.perform(
                        get(
                                "/organizations/$organizationId/workspaces/$workspaceId/datasets/$datasetId",
                            )
                            .withPlatformAdminHeader()
                            .accept(MediaType.APPLICATION_JSON)
                            .with(csrf()),
                    )
                    .andReturn()
                    .response
                    .contentAsString,
            )
            .getJSONArray("parts")

    return Array(parts.length()) { i -> parts.getJSONObject(i).getString("id") }
  }

  fun createDatasetPartAndReturnId(
      mvc: MockMvc,
      organizationId: String,
      workspaceId: String,
      datasetId: String,
      datasetPartCreateRequest: DatasetPartCreateRequest,
  ): String {

    val fileToUpload =
        this::class.java.getResourceAsStream("/dataset/$TEST_FILE_NAME")
            ?: throw IllegalStateException(
                "$TEST_FILE_NAME file used for endpoints test documentation cannot be null",
            )

    val datasetPartCreateRequestFile =
        MockMultipartFile(
            "datasetPartCreateRequest",
            null,
            MediaType.APPLICATION_JSON_VALUE,
            JSONObject(datasetPartCreateRequest).toString().byteInputStream(),
        )
    val file =
        MockMultipartFile(
            "file",
            TEST_FILE_NAME,
            MediaType.MULTIPART_FORM_DATA_VALUE,
            IOUtils.toByteArray(fileToUpload),
        )
    return JSONObject(
            mvc.perform(
                    multipart(
                            "/organizations/$organizationId/workspaces/$workspaceId/datasets/$datasetId/parts",
                        )
                        .file(datasetPartCreateRequestFile)
                        .file(file)
                        .withPlatformAdminHeader()
                        .accept(MediaType.APPLICATION_JSON)
                        .with(csrf()),
                )
                .andReturn()
                .response
                .contentAsString,
        )
        .getString("id")
  }

  fun MockHttpServletRequestBuilder.withPlatformAdminHeader(): MockHttpServletRequestBuilder =
      this.header(
          org.apache.http.HttpHeaders.AUTHORIZATION,
          "Bearer ${getKeycloakAdminUserBearerToken()}",
      )

  fun MockHttpServletRequestBuilder.withOrganizationUserHeader(): MockHttpServletRequestBuilder =
      this.header(
          org.apache.http.HttpHeaders.AUTHORIZATION,
          "Bearer ${getKeycloakUserBearerToken()}",
      )

  fun MockMultipartHttpServletRequestBuilder.withPlatformAdminHeader():
      MockMultipartHttpServletRequestBuilder =
      this.header(
          org.apache.http.HttpHeaders.AUTHORIZATION,
          "Bearer ${getKeycloakAdminUserBearerToken()}",
      )

  internal fun getKeycloakAdminUserBearerToken(): String {
    return KeycloakBuilder.builder()
        .serverUrl(idpServerUrl)
        .realm("test-cosmotech")
        .grantType(OAuth2Constants.PASSWORD)
        .clientId("integration-test-client")
        .clientSecret("admin")
        .username("user.admin@test.com")
        .password("1234")
        .scope("openid profile email")
        .build()
        .tokenManager()
        .grantToken()
        .token
  }

  internal fun getKeycloakUserBearerToken(): String {
    return KeycloakBuilder.builder()
        .serverUrl(idpServerUrl)
        .realm("test-cosmotech")
        .grantType(OAuth2Constants.PASSWORD)
        .clientId("integration-test-client")
        .clientSecret("admin")
        .username("user.org@test.com")
        .password("1234")
        .scope("openid profile email")
        .build()
        .tokenManager()
        .grantToken()
        .token
  }
}
