package com.rdbudget.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

public final class ProjectDtos {

    private ProjectDtos() {
    }

    public record ProjectDto(
            String projectId,
            String projectName,
            String platform,
            String projectLevel,
            String customer,
            String customerGrade,
            LocalDate charterDate,
            String currentNode,
            LocalDate ewpDate,
            String status,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record ProjectRequest(
            @Size(max = 20, message = "项目编号长度不能超过 20") String projectId,
            @NotBlank(message = "项目名称不能为空") String projectName,
            String platform,
            String projectLevel,
            String customer,
            String customerGrade,
            LocalDate charterDate,
            String currentNode,
            LocalDate ewpDate,
            @NotBlank(message = "项目状态不能为空") String status) {
    }
}
