// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.common.security

import com.cosmotech.common.config.CsmPlatformProperties
import com.cosmotech.common.security.filters.ApiKeyAuthenticationFilter
import org.springaicommunity.mcp.security.server.config.McpServerOAuth2Configurer
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.web.access.intercept.AuthorizationFilter
import org.springframework.security.web.context.DelegatingSecurityContextRepository
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.RequestHeaderRequestMatcher
import org.springframework.web.cors.CorsConfiguration

// Business roles
const val ROLE_PLATFORM_ADMIN = "Platform.Admin"
const val ROLE_ORGANIZATION_USER = "Organization.User"

// Path Datasets
val PATHS_DATASETS =
    listOf(
        "/organizations/*/workspaces/*/datasets",
        "/organizations/*/workspaces/*/datasets/search",
        "/organizations/*/workspaces/*/datasets/*",
        "/organizations/*/workspaces/*/datasets/*/members",
        "/organizations/*/workspaces/*/datasets/*/security",
        "/organizations/*/workspaces/*/datasets/*/security/access",
        "/organizations/*/workspaces/*/datasets/*/security/access/*",
        "/organizations/*/workspaces/*/datasets/*/security/default",
        "/organizations/*/workspaces/*/datasets/*/security/users",
        "/organizations/*/workspaces/*/datasets/*/parts",
        "/organizations/*/workspaces/*/datasets/*/parts/search",
        "/organizations/*/workspaces/*/datasets/*/parts/*",
        "/organizations/*/workspaces/*/datasets/*/parts/*/download",
        "/organizations/*/workspaces/*/datasets/*/parts/*/query",
    )

// Path Organizations
val PATHS_ORGANIZATIONS =
    listOf(
        "/organizations",
        "/organizations/permissions",
        "/organizations/*",
        "/organizations/*/members",
        "/organizations/*/permissions/*",
        "/organizations/*/security",
        "/organizations/*/security/access",
        "/organizations/*/security/access/*",
        "/organizations/*/security/default",
        "/organizations/*/security/users",
    )

// Path Runs
val PATHS_RUNS =
    listOf(
        "/organizations/*/workspaces/*/runners/*/runs",
        "/organizations/*/workspaces/*/runners/*/runs/*",
        "/organizations/*/workspaces/*/runners/*/runs/*/data/query",
        "/organizations/*/workspaces/*/runners/*/runs/*/data/send",
        "/organizations/*/workspaces/*/runners/*/runs/*/logs",
        "/organizations/*/workspaces/*/runners/*/runs/*/status",
    )

// Path Runners
val PATHS_RUNNERS =
    listOf(
        "/organizations/*/workspaces/*/runners",
        "/organizations/*/workspaces/*/runners/*/members",
        "/organizations/*/workspaces/*/runners/*/permissions/*",
        "/organizations/*/workspaces/*/runners/*/security",
        "/organizations/*/workspaces/*/runners/*/security/access",
        "/organizations/*/workspaces/*/runners/*/security/access/*",
        "/organizations/*/workspaces/*/runners/*/security/default",
        "/organizations/*/workspaces/*/runners/*/security/users",
        "/organizations/*/workspaces/*/runners/*/start",
        "/organizations/*/workspaces/*/runners/*/stop",
    )

// Path Solutions
val PATHS_SOLUTIONS =
    listOf(
        "/organizations/*/solutions",
        "/organizations/*/solutions/*",
        "/organizations/*/solutions/*/members",
        "/organizations/*/solutions/*/parameterGroups",
        "/organizations/*/solutions/*/parameterGroups/*",
        "/organizations/*/solutions/*/parameters",
        "/organizations/*/solutions/*/parameters/*",
        "/organizations/*/solutions/*/runTemplates",
        "/organizations/*/solutions/*/runTemplates/*",
        "/organizations/*/solutions/*/security",
        "/organizations/*/solutions/*/security/access",
        "/organizations/*/solutions/*/security/access/*",
        "/organizations/*/solutions/*/security/default",
        "/organizations/*/solutions/*/security/users",
    )

// Path Workspaces files
val PATHS_WORKSPACES_FILES =
    listOf(
        "/organizations/*/workspaces/*/files",
        "/organizations/*/workspaces/*/files/delete",
        "/organizations/*/workspaces/*/files/download",
    )

// Path Workspaces
val PATHS_WORKSPACES =
    listOf(
        "/organizations/*/workspaces",
        "/organizations/*/workspaces/*",
        "/organizations/*/workspaces/*/members",
        "/organizations/*/workspaces/*/permissions/*",
        "/organizations/*/workspaces/*/security",
        "/organizations/*/workspaces/*/security/access",
        "/organizations/*/workspaces/*/security/access/*",
        "/organizations/*/workspaces/*/security/default",
        "/organizations/*/workspaces/*/security/users",
    )

// Path IAM info
val PATHS_IAMINFO_GROUPS = listOf("/iaminfo/groups")
val PATHS_IAMINFO_MEMBERS = listOf("/iaminfo/members")

// Path about
val PATHS_ABOUT = listOf("/about")

// Endpoints MCP
val endpointSecurityMcp =
    listOf(
        "/mcp",
        "/mcp-ui/**",
        "/api/mcp-admin/**",
    )

// Endpoints roles
val securedEndpoints =
    PATHS_DATASETS.asSequence()
        .plus(PATHS_ORGANIZATIONS)
        .plus(PATHS_SOLUTIONS)
        .plus(PATHS_WORKSPACES)
        .plus(PATHS_WORKSPACES_FILES)
        .plus(PATHS_RUNNERS)
        .plus(PATHS_RUNS)
        .plus(PATHS_IAMINFO_GROUPS)
        .plus(PATHS_IAMINFO_MEMBERS)
        .plus(PATHS_ABOUT)

// Endpoints roles
val publicEndpoints =
    listOf(
        "/actuator/prometheus",
        "/actuator/health/**",
        "/actuator/info",
        "/",
        "/swagger-ui.html",
        "/swagger-ui/**",
        "/mcp-ui/**",
        "/api/mcp-admin/**",
        "/openapi.*",
        "/openapi/*",
        "/openapi",
        "/error",
        "/.well-known/oauth-protected-resource",
        "/about",
    )

val restrictedCallableMethodForUsers =
    mapOf(
        "/organizations" to listOf(HttpMethod.GET, HttpMethod.PATCH, HttpMethod.DELETE),
        "/iaminfo/members" to emptyList(),
    )

@Suppress("LongMethod")
abstract class AbstractSecurityConfiguration {

  fun getOAuth2ResourceServer(
      http: HttpSecurity,
      organizationAdminGroup: String,
      organizationUserGroup: String,
      csmPlatformProperties: CsmPlatformProperties,
  ): HttpSecurity {
    val corsHttpMethodsAllowed =
        HttpMethod.values().filterNot { it == HttpMethod.TRACE }.map(HttpMethod::name)

    return http
        .cors { cors ->
          cors.configurationSource {
            val corsConfig = CorsConfiguration().applyPermitDefaultValues()
            corsConfig.apply { allowedMethods = corsHttpMethodsAllowed }
            corsConfig
          }
        }
        .csrf { csrfConfigurer ->
          csmPlatformProperties.authorization.allowedApiKeyConsumers.forEach { apiKeyConsumer ->
            csrfConfigurer.ignoringRequestMatchers(
                RequestHeaderRequestMatcher(apiKeyConsumer.apiKeyHeaderName),
            )
          }
          // MCP clients authenticate with a stateless Bearer JWT and never send a CSRF token
          endpointSecurityMcp.forEach { path ->
            csrfConfigurer.ignoringRequestMatchers(
                PathPatternRequestMatcher.withDefaults().matcher(path),
            )
          }
        }
        .securityContext {
          it.securityContextRepository(
              DelegatingSecurityContextRepository(
                  RequestAttributeSecurityContextRepository(),
                  HttpSessionSecurityContextRepository(),
              ),
          )
        }
        .addFilterBefore(
            ApiKeyAuthenticationFilter(csmPlatformProperties),
            AuthorizationFilter::class.java,
        )
        .authorizeHttpRequests { requests ->
          requests
              .requestMatchers(
                  PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.OPTIONS, "/**"),
              )
              .permitAll()
          // Public paths
          publicEndpoints.forEach { path ->
            requests
                .requestMatchers(
                    PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, path),
                )
                .permitAll()
          }

          val platformRoles =
              setOf(
                  ROLE_ORGANIZATION_USER,
                  ROLE_PLATFORM_ADMIN,
                  organizationAdminGroup,
                  organizationUserGroup,
              )
          val adminRoles =
              setOf(
                  ROLE_PLATFORM_ADMIN,
                  organizationAdminGroup,
              )
          securedEndpoints.forEach { path ->
            if (restrictedCallableMethodForUsers.containsKey(path)) {
              val allowedMethods = restrictedCallableMethodForUsers.getOrDefault(path, emptyList())
              allowedMethods.forEach { method ->
                requests
                    .requestMatchers(PathPatternRequestMatcher.withDefaults().matcher(method, path))
                    .hasAnyAuthority(*platformRoles.toTypedArray())
              }
              // All other methods on this path are admin-only
              HttpMethod.values()
                  .filterNot { it in allowedMethods }
                  .forEach { method ->
                    requests
                        .requestMatchers(
                            PathPatternRequestMatcher.withDefaults().matcher(method, path),
                        )
                        .hasAnyAuthority(*adminRoles.toTypedArray())
                  }
            } else {
              HttpMethod.values().forEach { method ->
                requests
                    .requestMatchers(PathPatternRequestMatcher.withDefaults().matcher(method, path))
                    .hasAnyAuthority(*platformRoles.toTypedArray())
              }
            }
          }

          requests.anyRequest().authenticated()
        }
        .with(McpServerOAuth2Configurer.mcpServerOAuth2()) { mcpAuthorization ->
          val issuerUri =
              "${csmPlatformProperties.identityProvider.serverBaseUrl}/realms/${csmPlatformProperties.identityProvider.identity.tenantId}"
          // Public MCP URL as seen by clients through the gateway (not the internal service URL).
          val publicResourceUrl =
              "${csmPlatformProperties.api.baseUrl}${csmPlatformProperties.api.basePath}/mcp"
          mcpAuthorization.authorizationServer(issuerUri)
          mcpAuthorization.protectedResourceMetadataCustomizer { metadata ->
            metadata.resource(publicResourceUrl)
            metadata.authorizationServer(issuerUri)
            metadata.scope("mcp")
          }
        }
  }
}
