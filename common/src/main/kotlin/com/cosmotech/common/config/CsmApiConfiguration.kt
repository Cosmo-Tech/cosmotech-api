// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.common.config

import com.cosmotech.common.tomcat.ProblemJsonErrorReportValve
import com.cosmotech.common.utils.jsonObjectMapper
import com.cosmotech.common.utils.yamlObjectMapper
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.apache.catalina.core.StandardHost
import org.apache.commons.lang3.concurrent.BasicThreadFactory
import org.springframework.boot.EnvironmentPostProcessor
import org.springframework.boot.SpringApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer
import org.springframework.boot.http.converter.autoconfigure.ServerHttpMessageConvertersCustomizer
import org.springframework.boot.logging.DeferredLog
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory
import org.springframework.boot.web.server.WebServerFactoryCustomizer
import org.springframework.context.annotation.AdviceMode
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.EnableAspectJAutoProxy
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.core.env.ConfigurableEnvironment
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageConverters
import org.springframework.http.converter.ResourceHttpMessageConverter
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.http.converter.yaml.JacksonYamlHttpMessageConverter
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer


const val CSM_RUNNER_RESULTS_ARCHIVE_EXECUTOR_CORE_POOL_SIZE = 2
const val CSM_RUNNER_RESULTS_ARCHIVE_EXECUTOR_MAX_POOL_SIZE = 4
const val CSM_RUNNER_RESULTS_ARCHIVE_EXECUTOR_QUEUE_CAPACITY = 16

@Configuration
@ConfigurationPropertiesScan(basePackages = ["com.cosmotech"])
@EnableAsync(mode = AdviceMode.PROXY, proxyTargetClass = true)
@EnableAspectJAutoProxy
open class CsmApiConfiguration {

  @Bean(name = ["csm-in-process-event-executor"])
  open fun inProcessEventHandlerExecutor(): Executor =
      Executors.newCachedThreadPool(
          BasicThreadFactory.builder().namingPattern("csm-event-handler-%d").build(),
      )

  @Bean(name = ["csm-runner-results-archive-executor"])
  open fun runnerResultsArchiveExecutor(): Executor =
      ThreadPoolTaskExecutor().apply {
        corePoolSize = CSM_RUNNER_RESULTS_ARCHIVE_EXECUTOR_CORE_POOL_SIZE
        maxPoolSize = CSM_RUNNER_RESULTS_ARCHIVE_EXECUTOR_MAX_POOL_SIZE
        queueCapacity = CSM_RUNNER_RESULTS_ARCHIVE_EXECUTOR_QUEUE_CAPACITY
        setThreadNamePrefix("csm-runner-archive-")
        setWaitForTasksToCompleteOnShutdown(false)
        initialize()
      }

  fun yamlHttpMessageConverter(): JacksonYamlHttpMessageConverter {
    val jacksonYamlHttpMessageConverter = JacksonYamlHttpMessageConverter(yamlObjectMapper())
    jacksonYamlHttpMessageConverter.supportedMediaTypes =
        listOf(
            MediaType("application", "yaml", StandardCharsets.UTF_8),
            MediaType("text", "yaml", StandardCharsets.UTF_8),
            MediaType("application", "*+yaml", StandardCharsets.UTF_8),
            MediaType("application", "yml", StandardCharsets.UTF_8),
            MediaType("text", "yml", StandardCharsets.UTF_8),
            MediaType("application", "*+yml", StandardCharsets.UTF_8),
        )
    return jacksonYamlHttpMessageConverter
  }

  fun jsonHttpMessageConverter(): JacksonJsonHttpMessageConverter {
    val converter = JacksonJsonHttpMessageConverter(jsonObjectMapper())
    converter.supportedMediaTypes =
        converter.supportedMediaTypes + MediaType.APPLICATION_OCTET_STREAM
    return converter
  }

  fun resourceHttpMessageConverter(): ResourceHttpMessageConverter {
    val resourceHttpMessageConverter = ResourceHttpMessageConverter()
    val supportedMediaTypes = resourceHttpMessageConverter.supportedMediaTypes.toMutableList()
    supportedMediaTypes.add(MediaType.APPLICATION_OCTET_STREAM)
    resourceHttpMessageConverter.supportedMediaTypes = supportedMediaTypes
    return resourceHttpMessageConverter
  }

  @Bean
  fun customClientConvertersCustomizer(): ClientHttpMessageConvertersCustomizer =
      ClientHttpMessageConvertersCustomizer { clientBuilder: HttpMessageConverters.ClientBuilder ->
        clientBuilder
            .addCustomConverter(resourceHttpMessageConverter())
            .withYamlConverter(yamlHttpMessageConverter())
            .withJsonConverter(jsonHttpMessageConverter())
      }

  @Bean
  fun customServerConvertersCustomizer(): ServerHttpMessageConvertersCustomizer =
      ServerHttpMessageConvertersCustomizer { serverBuilder: HttpMessageConverters.ServerBuilder ->
        serverBuilder
            .addCustomConverter(resourceHttpMessageConverter())
            .withYamlConverter(yamlHttpMessageConverter())
            .withJsonConverter(jsonHttpMessageConverter())
      }

  @Bean
  open fun tomcatProblemJsonValveCustomizer():
      WebServerFactoryCustomizer<TomcatServletWebServerFactory> =
      WebServerFactoryCustomizer { factory ->
        factory.addContextCustomizers(
            { context ->
              (context.parent as? StandardHost)?.setErrorReportValveClass(
                  ProblemJsonErrorReportValve::class.java.name,
              )
            },
        )
      }
}

@Order(Ordered.HIGHEST_PRECEDENCE)
open class CsmPlatformEnvironmentPostProcessor : EnvironmentPostProcessor {
  private val log = DeferredLog()

  override fun postProcessEnvironment(
      environment: ConfigurableEnvironment,
      application: SpringApplication,
  ) {
    addSpringProfile(environment)
  }

  private fun addSpringProfile(environment: ConfigurableEnvironment, profile: String = "keycloak") {
    if (profile.isNotBlank()) {
      if (environment.activeProfiles.none { profile.equals(it, ignoreCase = true) }) {
        log.debug("Adding '$profile' as an active profile")
        environment.addActiveProfile(profile)
      } else {
        log.debug("'$profile' is already an active profile")
      }
    }
  }
}

@Configuration
internal open class WebConfig : WebMvcConfigurer {

  override fun addCorsMappings(registry: CorsRegistry) {
    registry.addMapping("/**")
  }
}
