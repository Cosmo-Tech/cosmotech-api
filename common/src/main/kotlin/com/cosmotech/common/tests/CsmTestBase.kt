// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.common.tests

import com.redis.testcontainers.RedisContainer
import dasniko.testcontainers.keycloak.KeycloakContainer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.postgresql.PostgreSQLContainer.POSTGRESQL_PORT
import org.testcontainers.utility.MountableFile

@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
open class CsmTestBase {

  companion object {
    private const val DEFAULT_REDIS_PORT = 6379
    private const val DEFAULT_S3_BUCKET_NAME = "test-bucket"
    private const val DEFAULT_S3_OUTPUTS_BUCKET_NAME = "outputs"

    var postgres: PostgreSQLContainer =
        PostgreSQLContainer("postgres:latest")
            .withCopyFileToContainer(
                MountableFile.forClasspathResource("init-db.sql"),
                "/docker-entrypoint-initdb.d/",
            )

    var redisServer = RedisContainer(RedisContainer.DEFAULT_IMAGE_NAME)

    val seaweedServer =
        GenericContainer("chrislusf/seaweedfs:latest")
            .withEnv(
                mapOf(
                    "AWS_ACCESS_KEY_ID" to "test",
                    "AWS_SECRET_ACCESS_KEY" to "test",
                    "S3_BUCKET" to DEFAULT_S3_BUCKET_NAME,
                    "S3_REGION" to "us-east-1",
                ),
            )

    const val KEYCLOAK_TENANT_ID = "test-cosmotech"
    val keycloakServer: KeycloakContainer =
        KeycloakContainer("quay.io/keycloak/keycloak:latest")
            .withRealmImportFile("$KEYCLOAK_TENANT_ID.json")
            .waitingFor(Wait.forLogMessage(".*Listening on.*", 1))

    init {
      redisServer.start()
      postgres.start()
      seaweedServer.start()
      ensureSeaweedBucketsCreated()
      keycloakServer.start()
    }

    private fun ensureSeaweedBucketsCreated() {
      listOf(DEFAULT_S3_BUCKET_NAME, DEFAULT_S3_OUTPUTS_BUCKET_NAME).forEach { bucketName ->
          val result =
              runCatching {
                  seaweedServer.execInContainer(
                      "sh",
                      "-c",
                      "echo \"s3.bucket.create -name $bucketName\" | weed shell",
                  )
              }
                  .getOrElse { error ->
                      throw IllegalStateException(
                          "Unable to execute SeaweedFS bucket creation command for '$bucketName'.",
                          error,
                      )
                  }

          require(result.exitCode == 0) {
              "Unable to create SeaweedFS bucket '$bucketName' (exitCode=${result.exitCode}). " +
                      "stdout='${result.stdout}' stderr='${result.stderr}'"
          }
      }
    }

    @JvmStatic
    @DynamicPropertySource
    fun connectionProperties(registry: DynamicPropertyRegistry) {
      initPostgresConfiguration(registry)
      initRedisConfiguration(registry)
      initS3Configuration(registry)
      initKeycloakConfiguration(registry)
    }

    private fun initRedisConfiguration(registry: DynamicPropertyRegistry) {
      val containerIp =
          redisServer.containerInfo.networkSettings.networks.entries.elementAt(0).value.ipAddress
              ?: "cannot_find_redis_container_ip"

      registry.add("spring.data.redis.host") { containerIp }
      registry.add("spring.data.redis.port") { DEFAULT_REDIS_PORT }
    }

    private fun initS3Configuration(registry: DynamicPropertyRegistry) {
      val containerIp =
          seaweedServer.containerInfo.networkSettings.networks.entries.elementAt(0).value.ipAddress
              ?: "cannot_find_seaweed_container_ip"
      val seaweedEnvMap = seaweedServer.envMap.toMap()
      registry.add("spring.cloud.aws.s3.endpoint") { "http://$containerIp:8333" }
      val accessKey = seaweedEnvMap["AWS_ACCESS_KEY_ID"]
      if (accessKey != null) {
        registry.add("spring.cloud.aws.credentials.access-key") {
          accessKey
        }
      }
      val accessSecret = seaweedEnvMap["AWS_SECRET_ACCESS_KEY"]
      if (accessSecret != null) {
        registry.add("spring.cloud.aws.credentials.secret-key") {
          accessSecret
        }
      }
      val s3Region = seaweedEnvMap["S3_REGION"]
      if (s3Region != null) {
        registry.add("spring.cloud.aws.s3.region") { s3Region }
      }
    }

    private fun initPostgresConfiguration(registry: DynamicPropertyRegistry) {
      registry.add("csm.platform.databases.data.host") { postgres.host }
      registry.add("csm.platform.databases.data.port") { postgres.getMappedPort(POSTGRESQL_PORT) }
    }

    private fun initKeycloakConfiguration(registry: DynamicPropertyRegistry) {
      registry.add("csm.platform.identityProvider.serverBaseUrl") {
        "http://localhost:${keycloakServer.httpPort}"
      }
      registry.add("csm.platform.identityProvider.authorizationUrl") {
        keycloakServer.getAuthorizationEndpoint(KEYCLOAK_TENANT_ID)
      }
      registry.add("csm.platform.identityProvider.tokenUrl") {
        keycloakServer.getTokenEndpoint(KEYCLOAK_TENANT_ID)
      }
      registry.add("csm.platform.identityProvider.identity.tenantId") { KEYCLOAK_TENANT_ID }
    }
  }

  @BeforeEach
  fun flushAll() {
    redisServer.execInContainer("redis-cli", "flushall")
  }

  @AfterAll
  fun afterAll() {
    postgres.stop()
    seaweedServer.stop()
    redisServer.stop()
    keycloakServer.stop()
  }
}
