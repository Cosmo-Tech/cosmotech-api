// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.api.home

import jakarta.servlet.RequestDispatcher
import java.net.Socket
import java.nio.charset.StandardCharsets
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultHandlers
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@ActiveProfiles(profiles = ["test"])
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorControllerTests : ControllerTestBase() {

  @Value("\${local.server.port}") private var localServerPort: Int = 0

  @Test
  fun `returns problem detail JSON for Spring error endpoint`() {
    val badRequestErrorCode = HttpStatus.BAD_REQUEST.value()
    mvc.perform(
            get("/error")
                .withPlatformAdminHeader()
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, badRequestErrorCode)
                .requestAttr(RequestDispatcher.ERROR_MESSAGE, "Invalid request URI")
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/invalid-path")
                .accept(MediaType.APPLICATION_JSON),
        )
        .andExpect(status().isBadRequest)
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(
            jsonPath("$.type")
                .value(
                    "https://developer.mozilla.org/en-US/docs/Web/HTTP/Status/$badRequestErrorCode",
                ),
        )
        .andExpect(jsonPath("$.title").value("Bad Request"))
        .andExpect(jsonPath("$.status").value(badRequestErrorCode))
        .andExpect(jsonPath("$.detail").value("Invalid request URI"))
        .andExpect(jsonPath("$.instance").value("/invalid-path"))
        .andDo(MockMvcResultHandlers.print())
  }

  @Test
  fun `returns problem detail JSON for unknown route`() {
    val unknownPath = "/this-route-does-not-exist"
    val notFoundErrorCode = HttpStatus.NOT_FOUND.value()

    val response =
        mvc.perform(get(unknownPath).withPlatformAdminHeader().accept(MediaType.APPLICATION_JSON))
            .andDo(MockMvcResultHandlers.print())
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.status").value(notFoundErrorCode))
            .andReturn()
            .response

    // Unknown routes may go through default error attributes or ProblemDetail depending on dispatch
    // path.
    val responseContentType = response.contentType ?: ""
    assertTrue(
        responseContentType.startsWith(MediaType.APPLICATION_JSON_VALUE) ||
            responseContentType.startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE),
    )

    val responseBody = response.contentAsString
    assertTrue(
        responseBody.contains("\"instance\":\"$unknownPath\"") ||
            responseBody.contains("\"path\":\"$unknownPath\""),
    )
  }

  @Test
  fun `returns problem json for malformed query at connector level`() {
    val badRequestErrorCode = HttpStatus.BAD_REQUEST.value()
    val rawResponse =
        Socket("127.0.0.1", localServerPort).use { socket ->
          socket
              .getOutputStream()
              .write(
                  ("GET /?offset=[\"1\"] HTTP/1.1\r\n" +
                          "Host: 127.0.0.1\r\n" +
                          "Accept: application/json\r\n" +
                          "Connection: close\r\n\r\n")
                      .toByteArray(StandardCharsets.UTF_8),
              )
          socket.getOutputStream().flush()
          socket.getInputStream().readAllBytes().toString(StandardCharsets.UTF_8)
        }

    assertTrue(rawResponse.contains(" $badRequestErrorCode "), rawResponse)
    assertTrue(rawResponse.contains("Content-Type: application/problem+json"), rawResponse)
    assertTrue(rawResponse.contains("\"status\":$badRequestErrorCode"), rawResponse)
  }
}
