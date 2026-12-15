// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.api.home.organization

import com.cosmotech.api.home.Constants.ORGANIZATION_USER_EMAIL
import com.cosmotech.api.home.Constants.PLATFORM_ADMIN_EMAIL
import com.cosmotech.api.home.Constants.PRIVATE_GROUP_NAME
import com.cosmotech.api.home.Constants.PUBLIC_GROUP_NAME
import com.cosmotech.api.home.Constants.UNKNOWN_IDENTITY
import com.cosmotech.api.home.ControllerTestBase
import com.cosmotech.api.home.ControllerTestUtils.OrganizationUtils.constructOrganizationCreateRequest
import com.cosmotech.api.home.organization.OrganizationConstants.NEW_ORGANIZATION_NAME
import com.cosmotech.api.home.organization.OrganizationConstants.NEW_USER_ID
import com.cosmotech.api.home.organization.OrganizationConstants.NEW_USER_ROLE
import com.cosmotech.api.home.organization.OrganizationConstants.ORGANIZATION_NAME
import com.cosmotech.api.home.organization.OrganizationConstants.RequestContent.EMPTY_NAME_ORGANIZATION_REQUEST_CREATION
import com.cosmotech.api.home.organization.OrganizationConstants.RequestContent.MINIMAL_ORGANIZATION_ACCESS_CONTROL_REQUEST
import com.cosmotech.api.home.organization.OrganizationConstants.RequestContent.MINIMAL_ORGANIZATION_REQUEST_CREATION
import com.cosmotech.api.home.organization.OrganizationConstants.RequestContent.MINIMAL_ORGANIZATION_REQUEST_UPDATE
import com.cosmotech.api.home.organization.OrganizationConstants.RequestContent.ORGANIZATION_REQUEST_CREATION_WITH_ACCESSES
import com.cosmotech.common.rbac.ROLE_ADMIN
import com.cosmotech.common.rbac.ROLE_EDITOR
import com.cosmotech.common.rbac.ROLE_NONE
import com.cosmotech.common.rbac.ROLE_VIEWER
import com.cosmotech.organization.domain.OrganizationAccessControl
import com.cosmotech.organization.domain.OrganizationSecurity
import org.hamcrest.Matchers.hasItem
import org.json.JSONObject
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultHandlers
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@ActiveProfiles(profiles = ["test"])
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizationControllerTests : ControllerTestBase() {

  private val logger = LoggerFactory.getLogger(OrganizationControllerTests::class.java)

  @Test
  fun create_organization_without_accesses() {
    mvc.perform(
            post("/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(MINIMAL_ORGANIZATION_REQUEST_CREATION)
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.name").value(ORGANIZATION_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun get_organization_with_wrong_orgId_format() {
    mvc.perform(
            get("/organizations/wrongid-format")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail").value("wrongid-format:must match \"^o-\\w{10,20}\""))
  }

  @Test
  fun create_organization() {
    mvc.perform(
            post("/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(ORGANIZATION_REQUEST_CREATION_WITH_ACCESSES)
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.name").value(ORGANIZATION_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.accessControlList[1].role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.security.accessControlList[1].id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/POST"))
  }

  @Test
  fun create_organization_with_empty_id_in_acl() {
    mvc.perform(
            post("/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """{"name":"$ORGANIZATION_NAME","security":{"default":"$ROLE_NONE","accessControlList":[{"id":"", "role":"$NEW_USER_ROLE"}] }}""",
                )
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is4xxClientError)
        .andExpect(jsonPath("$.detail").value("security.accessControlList[0].id: cannot be empty"))
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun update_organization() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            patch("/organizations/$organizationId")
                .contentType(MediaType.APPLICATION_JSON)
                .content(MINIMAL_ORGANIZATION_REQUEST_UPDATE)
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.name").value(NEW_ORGANIZATION_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/PATCH"))
  }

  @Test
  fun list_organizations() {

    val firstOrganizationId =
        createOrganizationAndReturnId(
            mvc,
            constructOrganizationCreateRequest("my_first_organization"),
        )
    val secondOrganizationId =
        createOrganizationAndReturnId(
            mvc,
            constructOrganizationCreateRequest("my_second_organization"),
        )

    mvc.perform(
            get("/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0].id").value(firstOrganizationId))
        .andExpect(jsonPath("$[0].name").value("my_first_organization"))
        .andExpect(jsonPath("$[0].createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[0].security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$[0].security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$[0].security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].id").value(secondOrganizationId))
        .andExpect(jsonPath("$[1].name").value("my_second_organization"))
        .andExpect(jsonPath("$[1].createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1].security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$[1].security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$[1].security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/GET"))
  }

  @Test
  fun get_organization() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            get("/organizations/$organizationId")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.name").value(ORGANIZATION_NAME))
        .andExpect(jsonPath("$.createInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.updateInfo.userId").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.security.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.security.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.security.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/GET"))
  }

  @Test
  fun delete_organization() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            delete("/organizations/$organizationId").withPlatformAdminHeader().with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/DELETE"))
  }

  @Test
  fun get_organization_security() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            get("/organizations/$organizationId/security")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.default").value(ROLE_NONE))
        .andExpect(jsonPath("$.accessControlList[0].role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/GET"))
  }

  @Test
  fun add_organization_security_access() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/security/access")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .content(MINIMAL_ORGANIZATION_ACCESS_CONTROL_REQUEST)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(NEW_USER_ROLE))
        .andExpect(jsonPath("$.id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/access/POST"))
  }

  @Test
  fun add_organization_security_access_with_empty_id() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            post("/organizations/$organizationId/security/access")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .content("""{"id":"","role":"$NEW_USER_ROLE"}""")
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is4xxClientError)
        .andExpect(jsonPath("$.detail").value("id: cannot be empty"))
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun get_organization_security_access() {

    val organizationId = createOrganizationAndReturnId(mvc, constructOrganizationCreateRequest())

    mvc.perform(
            get("/organizations/$organizationId/security/access/$PLATFORM_ADMIN_EMAIL")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader(),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(ROLE_ADMIN))
        .andExpect(jsonPath("$.id").value(PLATFORM_ADMIN_EMAIL))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/access/{identity_id}/GET"))
  }

  @Test
  fun update_organization_security_access() {

    val organizationId =
        JSONObject(
                mvc.perform(
                        post("/organizations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .withPlatformAdminHeader()
                            .content(ORGANIZATION_REQUEST_CREATION_WITH_ACCESSES)
                            .accept(MediaType.APPLICATION_JSON)
                            .with(csrf()),
                    )
                    .andReturn()
                    .response
                    .contentAsString,
            )
            .getString("id")

    mvc.perform(
            patch("/organizations/$organizationId/security/access/$NEW_USER_ID")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .content("""{"role":"$ROLE_VIEWER"}""")
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.role").value(ROLE_VIEWER))
        .andExpect(jsonPath("$.id").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/access/{identity_id}/PATCH"))
  }

  @Test
  fun delete_organization_security_access() {

    val organizationId =
        JSONObject(
                mvc.perform(
                        post("/organizations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .withPlatformAdminHeader()
                            .content(ORGANIZATION_REQUEST_CREATION_WITH_ACCESSES)
                            .accept(MediaType.APPLICATION_JSON)
                            .with(csrf()),
                    )
                    .andReturn()
                    .response
                    .contentAsString,
            )
            .getString("id")

    mvc.perform(
            delete("/organizations/$organizationId/security/access/$NEW_USER_ID")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/access/{identity_id}/DELETE"))
  }

  @Test
  fun update_organization_security_default() {

    val organizationId =
        JSONObject(
                mvc.perform(
                        post("/organizations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .withPlatformAdminHeader()
                            .content(MINIMAL_ORGANIZATION_REQUEST_CREATION)
                            .accept(MediaType.APPLICATION_JSON)
                            .with(csrf()),
                    )
                    .andReturn()
                    .response
                    .contentAsString,
            )
            .getString("id")

    mvc.perform(
            patch("/organizations/$organizationId/security/default")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .content("""{"role":"$ROLE_VIEWER"}""")
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$.default").value(ROLE_VIEWER))
        .andExpect(jsonPath("$.accessControlList[0].id").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$.accessControlList[0].role").value(ROLE_ADMIN))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/default/POST"))
  }

  @Test
  fun list_organization_users() {

    val organizationId =
        JSONObject(
                mvc.perform(
                        post("/organizations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .withPlatformAdminHeader()
                            .content(ORGANIZATION_REQUEST_CREATION_WITH_ACCESSES)
                            .accept(MediaType.APPLICATION_JSON)
                            .with(csrf()),
                    )
                    .andReturn()
                    .response
                    .contentAsString,
            )
            .getString("id")

    mvc.perform(
            get("/organizations/$organizationId/security/users")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andExpect(jsonPath("$[0]").value(PLATFORM_ADMIN_EMAIL))
        .andExpect(jsonPath("$[1]").value(NEW_USER_ID))
        .andDo(MockMvcResultHandlers.print())
        .andDo(document("organizations/{organization_id}/security/users/GET"))
  }

  @Test
  fun create_organization_with_empty_name() {
    mvc.perform(
            post("/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .withPlatformAdminHeader()
                .content(EMPTY_NAME_ORGANIZATION_REQUEST_CREATION)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf()),
        )
        .andExpect(status().is4xxClientError)
        .andExpect(status().isBadRequest)
        .andExpect(jsonPath("$.detail").value("name: cannot be empty"))
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun create_organization_as_organization_user() {
    mvc.perform(
            post("/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .withOrganizationUserHeader()
                .content(MINIMAL_ORGANIZATION_REQUEST_CREATION)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isForbidden)
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun update_organization_as_organization_user_with_no_access() {

    val organizationId =
        createOrganizationAndReturnId(
            mvc,
            constructOrganizationCreateRequest(),
        )
    mvc.perform(
            patch("/organizations/$organizationId")
                .contentType(MediaType.APPLICATION_JSON)
                .withOrganizationUserHeader()
                .content(MINIMAL_ORGANIZATION_REQUEST_CREATION)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isForbidden)
        .andExpect(
            jsonPath("$.detail")
                .value("RBAC $organizationId - User does not have permission write"),
        )
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun update_organization_as_organization_user_with_access() {

    val organizationId =
        createOrganizationAndReturnId(
            mvc,
            constructOrganizationCreateRequest(
                security =
                    OrganizationSecurity(
                        default = ROLE_NONE,
                        accessControlList =
                            mutableListOf(
                                OrganizationAccessControl(
                                    id = ORGANIZATION_USER_EMAIL,
                                    role = ROLE_EDITOR,
                                ),
                                OrganizationAccessControl(
                                    id = PLATFORM_ADMIN_EMAIL,
                                    role = ROLE_ADMIN,
                                ),
                            ),
                    ),
            ),
        )

    mvc.perform(
            patch("/organizations/$organizationId")
                .contentType(MediaType.APPLICATION_JSON)
                .withOrganizationUserHeader()
                .content(MINIMAL_ORGANIZATION_REQUEST_CREATION)
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().is2xxSuccessful)
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun get_organization_members() {
    val organizationSecurity =
        OrganizationSecurity(
            default = ROLE_NONE,
            accessControlList =
                mutableListOf(
                    OrganizationAccessControl(id = PLATFORM_ADMIN_EMAIL, role = ROLE_ADMIN),
                    OrganizationAccessControl(id = ORGANIZATION_USER_EMAIL, role = ROLE_EDITOR),
                    OrganizationAccessControl(id = PUBLIC_GROUP_NAME, role = ROLE_VIEWER),
                    OrganizationAccessControl(id = UNKNOWN_IDENTITY, role = ROLE_EDITOR),
                    OrganizationAccessControl(id = PRIVATE_GROUP_NAME, role = ROLE_VIEWER),
                ),
        )
    val organizationId =
        createOrganizationAndReturnId(
            mvc,
            constructOrganizationCreateRequest(security = organizationSecurity),
        )

    mvc.perform(
            get("/organizations/$organizationId/members")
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
        .andDo(document("organizations/{organization_id}/members/GET"))
  }
}
