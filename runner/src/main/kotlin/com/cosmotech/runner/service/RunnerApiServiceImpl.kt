// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.runner.service

import com.cosmotech.common.config.CsmPlatformProperties
import com.cosmotech.common.events.GetRunnerAttachedToDataset
import com.cosmotech.common.events.RunDeleted
import com.cosmotech.common.events.RunType
import com.cosmotech.common.exceptions.CsmResourceNotFoundException
import com.cosmotech.common.exceptions.CsmServiceUnavailableException
import com.cosmotech.common.rbac.PERMISSION_CREATE_CHILDREN
import com.cosmotech.common.rbac.PERMISSION_DELETE
import com.cosmotech.common.rbac.PERMISSION_LAUNCH
import com.cosmotech.common.rbac.PERMISSION_READ_SECURITY
import com.cosmotech.common.rbac.PERMISSION_WRITE
import com.cosmotech.common.rbac.PERMISSION_WRITE_SECURITY
import com.cosmotech.common.rbac.getRunnerRolesDefinition
import com.cosmotech.common.security.keycloak.KeycloakClient
import com.cosmotech.common.security.keycloak.KeycloakMemberGroup
import com.cosmotech.common.security.keycloak.KeycloakMemberUser
import com.cosmotech.common.security.keycloak.KeycloakMembers
import com.cosmotech.common.utils.constructPageRequest
import com.cosmotech.dataset.DatasetApiServiceInterface
import com.cosmotech.runner.RunnerApiServiceInterface
import com.cosmotech.runner.domain.CreatedRun
import com.cosmotech.runner.domain.LastRunInfo
import com.cosmotech.runner.domain.Runner
import com.cosmotech.runner.domain.RunnerAccessControl
import com.cosmotech.runner.domain.RunnerCreateRequest
import com.cosmotech.runner.domain.RunnerMemberGroup
import com.cosmotech.runner.domain.RunnerMemberUser
import com.cosmotech.runner.domain.RunnerMembers
import com.cosmotech.runner.domain.RunnerResultMetadata
import com.cosmotech.runner.domain.RunnerRole
import com.cosmotech.runner.domain.RunnerSecurity
import com.cosmotech.runner.domain.RunnerStatus
import com.cosmotech.runner.domain.RunnerUpdateRequest
import io.awspring.cloud.s3.S3Exception
import io.awspring.cloud.s3.S3Template
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.event.EventListener
import org.springframework.core.io.InputStreamResource
import org.springframework.core.io.Resource
import org.springframework.core.task.TaskRejectedException
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import software.amazon.awssdk.awscore.exception.AwsServiceException
import software.amazon.awssdk.core.exception.SdkClientException
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request
import software.amazon.awssdk.services.s3.model.NoSuchKeyException

private const val S3_LISTING_OUTPUT_FILES_ERROR_MESSAGE =
    "Something wrong happened when listing output files"
private const val S3_STREAMING_OUTPUT_ARCHIVE_ERROR_MESSAGE =
    "Something wrong happened when streaming runner results archive"
private const val RUNNER_ARCHIVE_TASK_REJECTED_ERROR_MESSAGE =
    "Runner archive download queue is full"
private const val ZIP_STREAM_BUFFER_SIZE = 64 * 1024

@Service
@Suppress("TooManyFunctions", "UnusedPrivateMember", "UNCHECKED_CAST", "TooGenericExceptionCaught")
internal class RunnerApiServiceImpl(
    private val csmPlatformProperties: CsmPlatformProperties,
    private val runnerServiceManager: RunnerServiceManager,
    private val datasetApiServiceInterface: DatasetApiServiceInterface,
    private val keycloak: KeycloakClient,
    private val s3Template: S3Template,
    private val s3Client: S3Client,
    @Qualifier("csm-runner-results-archive-executor")
    private val runnerResultsArchiveExecutor: Executor,
) : RunnerApiServiceInterface {

  private val logger = LoggerFactory.getLogger(RunnerApiServiceImpl::class.java)

  override fun getRunnerService(): RunnerService = runnerServiceManager.getRunnerService()

  override fun createRunner(
      organizationId: String,
      workspaceId: String,
      runnerCreateRequest: RunnerCreateRequest,
  ): Runner {
    val accessControlList = runnerCreateRequest.security?.accessControlList
    require(accessControlList == null || accessControlList.all { it.id.isNotBlank() }) {
      "All access control list entries must have a non-blank id"
    }
    val runnerService =
        getRunnerService()
            .inOrganization(organizationId)
            .inWorkspace(workspaceId)
            .userHasPermissionOnWorkspace(PERMISSION_CREATE_CHILDREN)

    val runnerInstance = runnerService.getNewInstance().setValueFrom(runnerCreateRequest)

    val parentId = runnerInstance.runner.parentId
    if (parentId.isNullOrBlank()) {
      runnerInstance.initParameters().apply {
        runner.datasets.bases = runnerCreateRequest.datasetList ?: mutableListOf()
      }
    } else {
      runnerInstance
          .initParametersFromParent(parentId)
          .initBaseDatasetListFromParent(parentId, runnerCreateRequest.datasetList)
    }

    val runnerSaved = runnerService.saveInstance(runnerInstance)
    val listDatasetParts =
        datasetApiServiceInterface.listDatasetParts(
            organizationId,
            workspaceId,
            runnerSaved.datasets.parameter,
            null,
            null,
        )

    return runnerSaved.apply { datasets.parameters = listDatasetParts as MutableList<Any> }
  }

  override fun getRunner(organizationId: String, workspaceId: String, runnerId: String): Runner {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance = runnerService.getInstance(runnerId)
    val runner = runnerInstance.getRunnerDataObject()
    val listDatasetParts =
        datasetApiServiceInterface.listDatasetParts(
            organizationId,
            workspaceId,
            runner.datasets.parameter,
            null,
            null,
        )
    return runner.apply { datasets.parameters = listDatasetParts as MutableList<Any> }
  }

  override fun updateRunner(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      runnerUpdateRequest: RunnerUpdateRequest,
  ): Runner {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance = runnerService.getInstance(runnerId).userHasPermission(PERMISSION_WRITE)

    val runnerSaved =
        runnerService.saveInstance(runnerInstance.setValueFrom(runnerUpdateRequest).stamp())

    val listDatasetParts =
        datasetApiServiceInterface.listDatasetParts(
            organizationId,
            workspaceId,
            runnerSaved.datasets.parameter,
            null,
            null,
        )

    return runnerSaved.apply { datasets.parameters = listDatasetParts as MutableList<Any> }
  }

  override fun deleteRunner(organizationId: String, workspaceId: String, runnerId: String) {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance = runnerService.getInstance(runnerId).userHasPermission(PERMISSION_DELETE)

    check(runnerInstance.getRunnerDataObject().status != RunnerStatus.Archived) {
      "This runner has already been mark as archived and so is going to be delete"
    }

    runnerService.archiveInstance(runnerInstance)

    // Set runner status to Archived for future deletion (allow async process)
    runnerInstance.runner.status = RunnerStatus.Archived
    runnerService.saveInstance(runnerInstance.stamp())
  }

  override fun listRunners(
      organizationId: String,
      workspaceId: String,
      page: Int?,
      size: Int?,
  ): List<Runner> {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)

    val defaultPageSize = csmPlatformProperties.databases.resources.runner.defaultPageSize
    val pageRequest =
        constructPageRequest(page, size, defaultPageSize) ?: PageRequest.of(0, defaultPageSize)
    return runnerService.listInstances(pageRequest)
  }

  override fun startRun(organizationId: String, workspaceId: String, runnerId: String): CreatedRun {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance = runnerService.getInstance(runnerId).userHasPermission(PERMISSION_LAUNCH)

    check(runnerInstance.getRunnerDataObject().status != RunnerStatus.Archived) {
      "This runner is archived and can not be launched"
    }
    return runnerService.startRunWith(runnerInstance, RunType.Run)
  }

  override fun stopRun(organizationId: String, workspaceId: String, runnerId: String) {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)

    val runnerInstance = runnerService.getInstance(runnerId).userHasPermission(PERMISSION_WRITE)

    val lastRunInfo = runnerInstance.getRunnerDataObject().lastRunInfo

    if (
        lastRunInfo.lastRunStatus in
            listOf(
                LastRunInfo.LastRunStatus.Running,
                LastRunInfo.LastRunStatus.NotStarted,
                LastRunInfo.LastRunStatus.Unknown,
            )
    ) {
      runnerService.stopLastRunOf(runnerInstance)
      return
    }

    logger.debug("Run ${lastRunInfo.lastRunId} can not be stopped as its already finished")
  }

  override fun createRunnerAccessControl(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      runnerAccessControl: RunnerAccessControl,
  ): RunnerAccessControl {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_WRITE_SECURITY)

    val users = listRunnerSecurityUsers(organizationId, workspaceId, runnerId)

    require(!users.contains(runnerAccessControl.id)) { "User is already in this Runner security" }
    require(runnerAccessControl.id.isNotBlank()) { "id must not be blank" }

    runnerInstance.setAccessControl(runnerAccessControl)
    runnerService.saveInstance(runnerInstance.stamp())

    return runnerInstance.getAccessControlFor(runnerAccessControl.id)
  }

  override fun getRunnerAccessControl(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      identityId: String,
  ): RunnerAccessControl {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_READ_SECURITY)

    return runnerInstance.getAccessControlFor(identityId)
  }

  override fun updateRunnerAccessControl(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      identityId: String,
      runnerRole: RunnerRole,
  ): RunnerAccessControl {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_WRITE_SECURITY)
    runnerInstance.checkUserExists(identityId)

    val runnerAccessControl = RunnerAccessControl(identityId, runnerRole.role)
    runnerInstance.setAccessControl(runnerAccessControl)

    runnerService.saveInstance(runnerInstance.stamp())

    return runnerInstance.getAccessControlFor(identityId)
  }

  override fun deleteRunnerAccessControl(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      identityId: String,
  ) {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_WRITE_SECURITY)

    runnerInstance.deleteAccessControlFor(identityId)

    runnerService.saveInstance(runnerInstance.stamp())
  }

  override fun downloadRunnerResultFile(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      filename: String,
  ): Resource {
    require(".." !in filename) { "Invalid filename: '$filename'. '..' is not allowed" }
    require("/" !in filename) { "Invalid filename: '$filename'. '/' is not allowed" }
    getRunner(organizationId, workspaceId, runnerId)
    val inputStream: InputStream
    try {
      inputStream =
          s3Template
              .download(
                  csmPlatformProperties.s3.bucketName,
                  "${runnerId}/$filename",
              )
              .inputStream
    } catch (exception: NoSuchKeyException) {
      throw CsmResourceNotFoundException("$filename does not exist.", exception)
    }
    return InputStreamResource(inputStream)
  }

  override fun downloadRunnerResultsArchive(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
  ): Resource {
    getRunner(organizationId, workspaceId, runnerId)
    val zipPrefix = "$runnerId/"

    // Validate storage access before committing the HTTP response stream.
    preflightArchiveDownload(organizationId, workspaceId, runnerId, zipPrefix)

    val inputStream = PipedInputStream(ZIP_STREAM_BUFFER_SIZE)
    val outputStream = PipedOutputStream(inputStream)
    submitArchiveStreamingTask(
        organizationId,
        workspaceId,
        runnerId,
        zipPrefix,
        inputStream,
        outputStream,
    )

    return InputStreamResource(inputStream)
  }

  private fun submitArchiveStreamingTask(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      zipPrefix: String,
      inputStream: PipedInputStream,
      outputStream: PipedOutputStream,
  ) {
    try {
      runnerResultsArchiveExecutor.execute {
        streamRunnerResultsArchive(organizationId, workspaceId, runnerId, zipPrefix, outputStream)
      }
    } catch (e: TaskRejectedException) {
      logger.error(
          "{} (organizationId={}, workspaceId={}, runnerId={})",
          RUNNER_ARCHIVE_TASK_REJECTED_ERROR_MESSAGE,
          organizationId,
          workspaceId,
          runnerId,
          e,
      )
      outputStream.close()
      inputStream.close()
      throw CsmServiceUnavailableException("Too many archive downloads in progress.", e)
    }
  }

  private fun streamRunnerResultsArchive(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      zipPrefix: String,
      outputStream: PipedOutputStream,
  ) {
    var currentKey = "<none>"
    try {
      ZipOutputStream(outputStream).use { zipOutputStream ->
        val listObjectsRequest =
            ListObjectsV2Request.builder()
                .bucket(csmPlatformProperties.s3.outputsBucketName)
                .prefix(zipPrefix)
                .build()

        s3Client.listObjectsV2Paginator(listObjectsRequest).stream().forEach { page ->
          page.contents().forEach { s3Object ->
            val entryName = toArchiveEntryName(zipPrefix, s3Object.key()) ?: return@forEach
            currentKey = s3Object.key()
            writeObjectToZip(zipOutputStream, entryName, s3Object.key())
          }
        }
      }
    } catch (e: AwsServiceException) {
      logArchiveStreamingFailure(organizationId, workspaceId, runnerId, currentKey, e)
    } catch (e: SdkClientException) {
      logArchiveStreamingFailure(organizationId, workspaceId, runnerId, currentKey, e)
    } catch (e: Exception) {
      logArchiveStreamingFailure(organizationId, workspaceId, runnerId, currentKey, e)
    } finally {
      outputStream.close()
    }
  }

  private fun writeObjectToZip(
      zipOutputStream: ZipOutputStream,
      entryName: String,
      key: String,
  ) {
    val getObjectRequest =
        GetObjectRequest.builder()
            .bucket(csmPlatformProperties.s3.outputsBucketName)
            .key(key)
            .build()

    s3Client.getObject(getObjectRequest).use { objectStream ->
      zipOutputStream.putNextEntry(ZipEntry(entryName))
      objectStream.copyTo(zipOutputStream, ZIP_STREAM_BUFFER_SIZE)
      zipOutputStream.closeEntry()
    }
  }

  private fun logArchiveStreamingFailure(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      currentKey: String,
      exception: Exception,
  ) {
    logger.error(
        "{} (organizationId={}, workspaceId={}, runnerId={}, key={})",
        S3_STREAMING_OUTPUT_ARCHIVE_ERROR_MESSAGE,
        organizationId,
        workspaceId,
        runnerId,
        currentKey,
        exception,
    )
  }

  private fun toArchiveEntryName(prefix: String, key: String): String? {
    val entryName = key.removePrefix(prefix)
    if (entryName.isBlank() || entryName.endsWith("/")) return null

    // Prevent unsafe ZIP entry names if malformed S3 keys are present.
    if (entryName.startsWith("/") || ".." in entryName) {
      logger.warn("Skipping unsafe archive entry name: {}", entryName)
      return null
    }

    return entryName
  }

  private fun preflightArchiveDownload(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      zipPrefix: String,
  ) {
    try {
      val listObjectsRequest =
          ListObjectsV2Request.builder()
              .bucket(csmPlatformProperties.s3.outputsBucketName)
              .prefix(zipPrefix)
              .maxKeys(1)
              .build()

      val firstObjectKey =
          s3Client
              .listObjectsV2(listObjectsRequest)
              .contents()
              .firstOrNull { !it.key().endsWith("/") }
              ?.key() ?: return

      s3Client.headObject(
          HeadObjectRequest.builder()
              .bucket(csmPlatformProperties.s3.outputsBucketName)
              .key(firstObjectKey)
              .build(),
      )
    } catch (e: NoSuchKeyException) {
      throw CsmResourceNotFoundException("Runner results archive does not exist.", e)
    } catch (e: AwsServiceException) {
      logger.error(
          "{} during preflight (organizationId={}, workspaceId={}, runnerId={})",
          S3_STREAMING_OUTPUT_ARCHIVE_ERROR_MESSAGE,
          organizationId,
          workspaceId,
          runnerId,
          e,
      )
      throw CsmServiceUnavailableException("Unable to stream runner results archive.", e)
    } catch (e: SdkClientException) {
      logger.error(
          "{} during preflight (organizationId={}, workspaceId={}, runnerId={})",
          S3_STREAMING_OUTPUT_ARCHIVE_ERROR_MESSAGE,
          organizationId,
          workspaceId,
          runnerId,
          e,
      )
      throw CsmServiceUnavailableException("Unable to stream runner results archive.", e)
    }
  }

  override fun getRunnerSecurity(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
  ): RunnerSecurity {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_READ_SECURITY)

    return runnerInstance.getRunnerDataObject().security
  }

  override fun listRunnerPermissions(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      role: String,
  ): List<String> {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    runnerService.getInstance(runnerId).userHasPermission(PERMISSION_READ_SECURITY)

    return com.cosmotech.common.rbac.getPermissions(role, getRunnerRolesDefinition())
  }

  override fun listRunnerResults(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
  ): List<RunnerResultMetadata> {
    getRunner(organizationId, workspaceId, runnerId)
    val result = emptyList<RunnerResultMetadata>()
    try {
      val listObjectsRequest =
          ListObjectsV2Request.builder()
              .bucket(csmPlatformProperties.s3.outputsBucketName)
              .prefix("$runnerId/")
              .build()

      try {
        return s3Client
            .listObjectsV2Paginator(listObjectsRequest)
            .stream()
            .flatMap { s3Object ->
              s3Object.contents().stream().map {
                RunnerResultMetadata(
                    name = it.key().removePrefix("$runnerId/"),
                    propertySize = it.size(),
                    updatedDate = it.lastModified().toString(),
                )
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

  override fun listRunnerSecurityUsers(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
  ): List<String> {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_READ_SECURITY)

    return runnerInstance.getUsers()
  }

  override fun updateRunnerDefaultSecurity(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
      runnerRole: RunnerRole,
  ): RunnerSecurity {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_WRITE_SECURITY)

    runnerInstance.setDefaultSecurity(runnerRole.role)
    runnerService.saveInstance(runnerInstance.stamp())

    return runnerInstance.getRunnerDataObject().security
  }

  override fun getRunnerMembers(
      organizationId: String,
      workspaceId: String,
      runnerId: String,
  ): RunnerMembers {
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)
    val runnerInstance =
        runnerService.getInstance(runnerId).userHasPermission(PERMISSION_READ_SECURITY)
    val rbacSecurity = runnerInstance.getRunnerDataObject().security.toGenericSecurity(runnerId)
    return keycloak.listRBACMembers(rbacSecurity.accessControlList).toRunnerMembers()
  }

  @EventListener(RunDeleted::class)
  fun onRunDeleted(runDeleted: RunDeleted) {
    val runnerService =
        getRunnerService()
            .inOrganization(runDeleted.organizationId)
            .inWorkspace(runDeleted.workspaceId)
    val runnerInstance = runnerService.getInstance(runDeleted.runnerId)
    if (runnerInstance.getRunnerDataObject().lastRunInfo.lastRunId == runDeleted.runId) {
      runnerInstance.getRunnerDataObject().lastRunInfo =
          LastRunInfo(
              lastRunId = runDeleted.lastRun,
              lastRunStatus = LastRunInfo.LastRunStatus.NotStarted,
          )
    }
    runnerService.saveInstance(runnerInstance)
    if (runDeleted.lastRun != null) {
      runnerService.getInstance(runDeleted.runnerId)
    }
  }

  @EventListener(GetRunnerAttachedToDataset::class)
  fun onGetAttachedRunnerToDataset(getRunnerAttachedToDataset: GetRunnerAttachedToDataset) {
    val organizationId = getRunnerAttachedToDataset.organizationId
    val workspaceId = getRunnerAttachedToDataset.workspaceId
    val datasetId = getRunnerAttachedToDataset.datasetId
    val runnerService = getRunnerService().inOrganization(organizationId).inWorkspace(workspaceId)

    val runnerId =
        runnerService.findRunnerByDatasetParameter(organizationId, workspaceId, datasetId)?.id

    getRunnerAttachedToDataset.response = runnerId
  }
}

fun KeycloakMembers.toRunnerMembers() =
    RunnerMembers(
        users = this.users.map { it.toRunnerMemberUser() }.toMutableList(),
        groups = this.groups.map { it.toRunnerMemberGroup() }.toMutableList(),
    )

fun KeycloakMemberUser.toRunnerMemberUser() = RunnerMemberUser(id = this.id, role = this.role)

fun KeycloakMemberGroup.toRunnerMemberGroup() =
    RunnerMemberGroup(id = this.id, role = this.role, users = this.users.toMutableList())
