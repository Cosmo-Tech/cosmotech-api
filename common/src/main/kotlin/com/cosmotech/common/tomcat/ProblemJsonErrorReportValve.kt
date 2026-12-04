// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.common.tomcat

import com.cosmotech.common.utils.jsonObjectMapper
import java.io.IOException
import java.net.URI
import java.nio.charset.StandardCharsets
import org.apache.catalina.connector.Request
import org.apache.catalina.connector.Response
import org.apache.catalina.valves.JsonErrorReportValve
import org.springframework.http.HttpStatus

class ProblemJsonErrorReportValve : JsonErrorReportValve() {

  private val httpStatusCodeTypePrefix = "https://developer.mozilla.org/en-US/docs/Web/HTTP/Status/"

  override fun report(request: Request, response: Response, throwable: Throwable?) {
    if (!response.setErrorReported()) {
      return
    }

    val statusCode = response.status
    if (statusCode < HttpStatus.BAD_REQUEST.value() || response.contentWritten > 0) {
      return
    }

    val problemDetails =
        linkedMapOf(
            "type" to URI.create(httpStatusCodeTypePrefix + statusCode).toString(),
            "title" to (response.message ?: "Bad Request"),
            "status" to statusCode,
            "detail" to
                (throwable?.message ?: response.message ?: "The request could not be processed."),
            "instance" to (request.decodedRequestURI ?: request.requestURI ?: ""),
        )

    response.characterEncoding = StandardCharsets.UTF_8.name()
    response.contentType = "application/problem+json"

    try {
      val reporter = response.reporter ?: return
      reporter.write(jsonObjectMapper().writeValueAsString(problemDetails))
      response.finishResponse()
    } catch (_: IOException) {
      // Ignore and let Tomcat close the connection without a body.
    }
  }
}
