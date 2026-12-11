// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.runner.mcp

import com.cosmotech.common.config.CsmPlatformProperties
import com.cosmotech.runner.RunnerApiServiceInterface
import io.awspring.cloud.s3.S3Exception
import java.net.URI
import java.time.Duration
import org.slf4j.LoggerFactory
import org.springframework.ai.mcp.annotation.McpTool
import org.springframework.ai.mcp.annotation.McpToolParam
import org.springframework.stereotype.Component
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.awscore.exception.AwsServiceException
import software.amazon.awssdk.core.exception.SdkClientException
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest

private const val LIST_OUTPUT_FILES_TOOL = "list_output_file_names"
private const val GET_OUTPUT_FILE_DOWNLOAD_LINKS = "get_output_file_download_links"

private const val S3_LISTING_OUTPUT_FILES_ERROR_MESSAGE =
    "Something wrong happened when listing output files"

@Suppress("TooGenericExceptionCaught")
@Component
class RunnerMcpTools(
    private val runnerApiService: RunnerApiServiceInterface,
    private val s3Client: S3Client,
    private val csmPlatformProperties: CsmPlatformProperties,
) {
  private val logger = LoggerFactory.getLogger(RunnerMcpTools::class.java)
  private val s3Presigner: S3Presigner = createS3Presigner()

  @McpTool(
      name = GET_OUTPUT_FILE_DOWNLOAD_LINKS,
      description =
          "List runner result files with metadata and pre-signed download links. " +
              "The connected user should have read access to the organization, workspace and runner." +
              "The list is empty if the user do not have sufficient permissions. " +
              "Presigned download links are valid for some few minutes.",
      annotations = McpTool.McpAnnotations(destructiveHint = false),
  )
  fun getOutputFileDownloadLinks(
      @McpToolParam(description = "the Organization identifier") organizationId: String,
      @McpToolParam(description = "the Workspace identifier") workspaceId: String,
      @McpToolParam(description = "the Runner identifier") runnerId: String,
  ): List<RunnerResultDownloadInfo> {
    val runnerResults = runnerApiService.listRunnerResults(organizationId, workspaceId, runnerId)

    return runnerResults
        .filter { it.name.isNotBlank() }
        .map {
          RunnerResultDownloadInfo(
              name = it.name,
              size = it.propertySize,
              uploadedTime = it.updatedDate,
              downloadUrl = createPresignedDownloadUrl(runnerId, it.name),
          )
        }
  }

  @McpTool(
      name = LIST_OUTPUT_FILES_TOOL,
      description =
          "List all files containing run results (output file data). " +
              "The files are basic CSV files. " +
              "The connected user should have access to the runner to see the list. " +
              "The list is empty if the user do not have sufficient permissions. " +
              "Returns the list of all output file names.",
      annotations = McpTool.McpAnnotations(destructiveHint = false),
  )
  fun listOutputFileNames(
      @McpToolParam(description = "the Organization identifier") organizationId: String,
      @McpToolParam(description = "the Workspace identifier") workspaceId: String,
      @McpToolParam(description = "the Runner identifier") runnerId: String,
  ): List<String> {
    val result = emptyList<String>()
    try {
      runnerApiService.getRunner(organizationId, workspaceId, runnerId)
      val listObjectsRequest =
          ListObjectsV2Request.builder()
              .bucket(csmPlatformProperties.s3.bucketName)
              .prefix("$runnerId/")
              .build()

      try {
        return s3Client
            .listObjectsV2Paginator(listObjectsRequest)
            .stream()
            .flatMap { s3Object ->
              s3Object.contents().stream().map {
                it.key().removePrefix("$runnerId/")
              }
            }
            .toList()
      } catch (e: AwsServiceException) {
        logger.error(S3_LISTING_OUTPUT_FILES_ERROR_MESSAGE, e)
      } catch (e: SdkClientException) {
        logger.error(S3_LISTING_OUTPUT_FILES_ERROR_MESSAGE, e)
      } catch (e: S3Exception) {
        logger.error(S3_LISTING_OUTPUT_FILES_ERROR_MESSAGE, e)
      }
    } catch (e: Exception) {
      logger.error(S3_LISTING_OUTPUT_FILES_ERROR_MESSAGE, e)
    }

    return result
  }

  private fun createS3Presigner(): S3Presigner {
    val region = csmPlatformProperties.s3.region

    return S3Presigner.builder()
        .region(Region.of(region))
        .endpointOverride(URI.create(csmPlatformProperties.s3.endpointUrl))
        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(
                    csmPlatformProperties.s3.accessKeyId,
                    csmPlatformProperties.s3.secretAccessKey,
                ),
            ),
        )
        .build()
  }

  private fun createPresignedDownloadUrl(runnerId: String, resultFileName: String): String {
    val key = "$runnerId/$resultFileName"
    val getObjectRequest =
        GetObjectRequest.builder()
            .bucket(csmPlatformProperties.s3.outputsBucketName)
            .key(key)
            .build()

    val presignRequest =
        GetObjectPresignRequest.builder()
            .signatureDuration(Duration.ofMinutes(csmPlatformProperties.s3.presignedUrlTtlMinutes))
            .getObjectRequest(getObjectRequest)
            .build()

    val signedUrl = s3Presigner.presignGetObject(presignRequest).url().toString()
    logger.debug(
        "Generated S3 presigned URL for runner result: bucket='{}', key='{}'",
        csmPlatformProperties.s3.outputsBucketName,
        key,
    )
    return toPublicDownloadUrl(signedUrl)
  }

  private fun toPublicDownloadUrl(signedUrl: String): String {
    val publicEndpointBaseUrl =
        csmPlatformProperties.api.baseUrl + csmPlatformProperties.s3.presignedUrlSuffix
    val publicEndpoint = URI.create(publicEndpointBaseUrl)
    val signedEndpoint = URI.create(signedUrl)

    val bucketPrefix = "/${csmPlatformProperties.s3.outputsBucketName}"
    val signedPathWithoutBucket = signedEndpoint.rawPath.removePrefix(bucketPrefix)
    val publicBasePath = publicEndpoint.rawPath.removeSuffix("/")
    val rewrittenPath = "$publicBasePath$signedPathWithoutBucket"
    val querySuffix = signedEndpoint.rawQuery?.let { "?$it" } ?: ""
    logger.debug(
        "Rewriting runner result presigned URL: signedHost='{}', signedPath='{}', publicHost='{}', rewrittenPath='{}'",
        signedEndpoint.rawAuthority,
        signedEndpoint.rawPath,
        publicEndpoint.rawAuthority,
        rewrittenPath,
    )

    // Keep the original raw query string untouched to avoid re-encoding signed parameters (%2F ->
    // %252F).
    return "${publicEndpoint.scheme}://${publicEndpoint.rawAuthority}$rewrittenPath$querySuffix"
  }
}

/**
 * Data class representing the information of a runner result file, including:
 * - its name
 * - its size
 * - its upload date
 * - a pre-signed download URL
 */
data class RunnerResultDownloadInfo(
    /** The name of the runner result file. */
    val name: String,
    /** The size of the runner result file in bytes. */
    val size: Long,
    /** The upload date of the runner result file. */
    val uploadedTime: String,
    /** A pre-signed URL to download the runner result file. */
    val downloadUrl: String,
)
