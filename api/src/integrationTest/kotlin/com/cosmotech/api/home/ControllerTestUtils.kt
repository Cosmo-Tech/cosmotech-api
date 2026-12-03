// Copyright (c) Cosmo Tech.
// Licensed under the MIT license.
package com.cosmotech.api.home

import com.cosmotech.api.home.dataset.DatasetConstants.DATASET_DESCRIPTION
import com.cosmotech.api.home.dataset.DatasetConstants.DATASET_NAME
import com.cosmotech.api.home.dataset.DatasetConstants.DATASET_PART_DESCRIPTION
import com.cosmotech.api.home.dataset.DatasetConstants.DATASET_PART_NAME
import com.cosmotech.api.home.dataset.DatasetConstants.TEST_FILE_NAME
import com.cosmotech.api.home.organization.OrganizationConstants.ORGANIZATION_NAME
import com.cosmotech.api.home.runner.RunnerConstants.RUNNER_NAME
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_KEY
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_NAME
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_REPOSITORY
import com.cosmotech.api.home.solution.SolutionConstants.SOLUTION_VERSION
import com.cosmotech.api.home.workspace.WorkspaceConstants.WORKSPACE_KEY
import com.cosmotech.api.home.workspace.WorkspaceConstants.WORKSPACE_NAME
import com.cosmotech.dataset.domain.DatasetCreateRequest
import com.cosmotech.dataset.domain.DatasetPartCreateRequest
import com.cosmotech.dataset.domain.DatasetPartTypeEnum
import com.cosmotech.dataset.domain.DatasetSecurity
import com.cosmotech.organization.domain.OrganizationCreateRequest
import com.cosmotech.organization.domain.OrganizationSecurity
import com.cosmotech.runner.domain.*
import com.cosmotech.solution.domain.*
import com.cosmotech.workspace.domain.WorkspaceCreateRequest
import com.cosmotech.workspace.domain.WorkspaceSecurity
import com.cosmotech.workspace.domain.WorkspaceSolution
import com.cosmotech.workspace.domain.WorkspaceUpdateRequest

class ControllerTestUtils {

  object OrganizationUtils {

    @JvmStatic
    fun constructOrganizationCreateRequest(
        name: String = ORGANIZATION_NAME,
        security: OrganizationSecurity? = null,
    ): OrganizationCreateRequest {
      return OrganizationCreateRequest(name = name, security = security)
    }
  }

  object SolutionUtils {

    @JvmStatic
    fun constructSolutionCreateRequest(
        key: String = SOLUTION_KEY,
        name: String = SOLUTION_NAME,
        repository: String = SOLUTION_REPOSITORY,
        version: String = SOLUTION_VERSION,
        description: String = "",
        alwaysPull: Boolean? = null,
        tags: MutableList<String> = mutableListOf(),
        parameters: MutableList<RunTemplateParameterCreateRequest> = mutableListOf(),
        parameterGroups: MutableList<RunTemplateParameterGroupCreateRequest> = mutableListOf(),
        runTemplates: MutableList<RunTemplateCreateRequest> = mutableListOf(),
        url: String = "",
        security: SolutionSecurity? = null,
    ): SolutionCreateRequest {
      return SolutionCreateRequest(
          key = key,
          name = name,
          repository = repository,
          version = version,
          description = description,
          alwaysPull = alwaysPull,
          tags = tags,
          parameters = parameters,
          parameterGroups = parameterGroups,
          runTemplates = runTemplates,
          url = url,
          security = security,
      )
    }

    @JvmStatic
    fun constructSolutionUpdateRequest(
        key: String = SOLUTION_KEY,
        name: String = SOLUTION_NAME,
        repository: String = SOLUTION_REPOSITORY,
        version: String = SOLUTION_VERSION,
        description: String = "",
        alwaysPull: Boolean? = null,
        tags: MutableList<String> = mutableListOf(),
        url: String = "",
    ): SolutionUpdateRequest {
      return SolutionUpdateRequest(
          key = key,
          name = name,
          repository = repository,
          version = version,
          description = description,
          alwaysPull = alwaysPull,
          tags = tags,
          url = url,
      )
    }
  }

  object RunnerUtils {

    @JvmStatic
    fun constructRunnerObject(
        name: String = RUNNER_NAME,
        solutionId: String,
        runTemplateId: String,
        parentId: String? = null,
        solutionName: String? = null,
        runTemplateName: String? = null,
        security: RunnerSecurity? = null,
        runSizing: RunnerResourceSizing? = null,
        additionalData: MutableMap<String, Any>? = null,
        description: String = "",
        tags: MutableList<String> = mutableListOf(),
        datasetList: MutableList<String>? = mutableListOf(),
        parametersValues: MutableList<RunnerRunTemplateParameterValue>? = mutableListOf(),
    ): RunnerCreateRequest {

      return RunnerCreateRequest(
          name = name,
          solutionId = solutionId,
          runTemplateId = runTemplateId,
          additionalData = additionalData,
          description = description,
          tags = tags,
          datasetList = datasetList,
          parentId = parentId,
          solutionName = solutionName,
          runTemplateName = runTemplateName,
          security = security,
          runSizing = runSizing,
          parametersValues = parametersValues,
      )
    }

    @JvmStatic
    fun constructUpdateRunnerObject(
        name: String = RUNNER_NAME,
        runTemplateId: String,
        solutionName: String? = null,
        runTemplateName: String? = null,
        runSizing: RunnerResourceSizing? = null,
        additionalData: MutableMap<String, Any>? = null,
        description: String = "",
        tags: MutableList<String> = mutableListOf(),
        datasetList: MutableList<String>? = mutableListOf(),
        parametersValues: MutableList<RunnerRunTemplateParameterValue>? = mutableListOf(),
        validationStatus: RunnerValidationStatus,
    ): RunnerUpdateRequest {

      return RunnerUpdateRequest(
          name = name,
          description = description,
          tags = tags,
          runTemplateId = runTemplateId,
          datasetList = datasetList,
          runSizing = runSizing,
          parametersValues = parametersValues,
          additionalData = additionalData,
          solutionName = solutionName,
          runTemplateName = runTemplateName,
          validationStatus = validationStatus,
      )
    }
  }

  object WorkspaceUtils {

    @JvmStatic
    fun constructWorkspaceCreateRequest(
        key: String = WORKSPACE_KEY,
        name: String = WORKSPACE_NAME,
        solutionId: String,
        datasetId: String? = null,
        defaultParameterValues: MutableMap<String, String>? = null,
        description: String = "",
        version: String = "",
        security: WorkspaceSecurity? = null,
        additionalData: MutableMap<String, Any> = mutableMapOf(),
        tags: MutableList<String> = mutableListOf(),
    ): WorkspaceCreateRequest {
      return WorkspaceCreateRequest(
          key = key,
          name = name,
          solution =
              WorkspaceSolution(
                  solutionId = solutionId,
                  datasetId = datasetId,
                  defaultParameterValues = defaultParameterValues,
              ),
          description = description,
          version = version,
          security = security,
          tags = tags,
          additionalData = additionalData,
      )
    }

    @JvmStatic
    fun constructWorkspaceUpdateRequest(
        key: String,
        name: String,
        solutionId: String,
        datasetId: String? = null,
        defaultParameterValues: MutableMap<String, String>? = null,
        description: String = "",
        additionalData: MutableMap<String, Any> = mutableMapOf(),
        tags: MutableList<String> = mutableListOf(),
    ): WorkspaceUpdateRequest {

      return WorkspaceUpdateRequest(
          key = key,
          name = name,
          solution =
              WorkspaceSolution(
                  solutionId = solutionId,
                  datasetId = datasetId,
                  defaultParameterValues = defaultParameterValues,
              ),
          description = description,
          tags = tags,
          additionalData = additionalData,
      )
    }
  }

  object DatasetUtils {

    fun constructDatasetCreateRequest(
        name: String = DATASET_NAME,
        datasetPartName: String = DATASET_PART_NAME,
        security: DatasetSecurity? = null,
        type: DatasetPartTypeEnum = DatasetPartTypeEnum.File,
        sourceName: String = TEST_FILE_NAME,
    ): DatasetCreateRequest {
      return DatasetCreateRequest(
          name = name,
          description = DATASET_DESCRIPTION,
          tags = mutableListOf("tag1", "tag2"),
          additionalData = mutableMapOf("customClient" to "customDatasetData"),
          parts =
              mutableListOf(
                  DatasetPartCreateRequest(
                      name = datasetPartName,
                      description = DATASET_PART_DESCRIPTION,
                      tags = mutableListOf("tag_part1", "tag_part2"),
                      additionalData = mutableMapOf("customClient" to "customDatasetPartData"),
                      type = type,
                      sourceName = sourceName,
                  ),
              ),
          security = security,
      )
    }

    fun constructDatasetPartCreateRequest(
        name: String = DATASET_PART_NAME,
        type: DatasetPartTypeEnum = DatasetPartTypeEnum.File,
    ): DatasetPartCreateRequest {
      return DatasetPartCreateRequest(
          name = name,
          description = DATASET_PART_DESCRIPTION,
          tags = mutableListOf("tag_part1", "tag_part3"),
          additionalData = mutableMapOf("customClient" to "customDatasetPartData"),
          type = type,
          sourceName = TEST_FILE_NAME,
      )
    }
  }
}
