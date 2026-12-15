package com.rdbudget.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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
            LocalDate tr4Date,
            LocalDate t0Date,
            LocalDate tr5Date,
            LocalDate ewpDate,
            String currentNode,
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
            LocalDate tr4Date,
            LocalDate t0Date,
            LocalDate tr5Date,
            LocalDate ewpDate,
            String currentNode,
            @NotBlank(message = "项目状态不能为空") String status) {
    }

    public record PhaseMonthsDto(String phase, List<String> months) {
    }

    public static ProjectDto toDto(com.rdbudget.entity.Project project) {
        return new ProjectDto(project.getProjectId(), project.getProjectName(), project.getPlatform(),
                project.getProjectLevel(), project.getCustomer(), project.getCustomerGrade(),
                project.getCharterDate(), project.getTr4Date(), project.getT0Date(), project.getTr5Date(),
                project.getEwpDate(), project.getCurrentNode(),
                project.getStatus(), project.getCreatedAt(), project.getUpdatedAt());
    }

    public record ProjectCalendarDto(
            String projectId,
            LocalDate charterDate,
            LocalDate tr4Date,
            LocalDate t0Date,
            LocalDate tr5Date,
            LocalDate ewpDate,
            List<PhaseMonthsDto> phases) {
    }
}
