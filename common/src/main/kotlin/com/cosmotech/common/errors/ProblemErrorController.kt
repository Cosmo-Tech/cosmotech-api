// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.common.errors

import jakarta.servlet.RequestDispatcher
import jakarta.servlet.http.HttpServletRequest
import java.net.URI
import org.springframework.boot.webmvc.error.ErrorController
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class ProblemErrorController : ErrorController {

  private val httpStatusCodeTypePrefix = "https://developer.mozilla.org/en-US/docs/Web/HTTP/Status/"

  @RequestMapping("/error")
  fun error(request: HttpServletRequest): ResponseEntity<ProblemDetail> {
    val statusCode =
        (request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) as? Int)
            ?: HttpStatus.INTERNAL_SERVER_ERROR.value()
    val status = HttpStatus.resolve(statusCode) ?: HttpStatus.INTERNAL_SERVER_ERROR
    val detail =
        request.getAttribute(RequestDispatcher.ERROR_MESSAGE)?.toString()?.takeIf {
          it.isNotBlank()
        } ?: status.reasonPhrase
    val instancePath =
        request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI)?.toString()?.takeIf {
          it.isNotBlank()
        } ?: request.requestURI

    val problemDetail = ProblemDetail.forStatus(status)
    problemDetail.type = URI.create(httpStatusCodeTypePrefix + status.value())
    problemDetail.title = status.reasonPhrase
    problemDetail.detail = detail
    problemDetail.instance = URI.create(instancePath)

    return ResponseEntity.status(status).body(problemDetail)
  }
}
