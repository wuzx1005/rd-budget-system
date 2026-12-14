package com.rdbudget.dto;

import jakarta.validation.constraints.NotNull;

public final class SubjectDtos {

    private SubjectDtos() {
    }

    public record SubjectDto(
            String subjectCode,
            String subjectName,
            String category,
            String ownerDept,
            Boolean budgetControllable,
            Boolean enabled) {
    }

    public record EnabledRequest(@NotNull(message = "启用状态不能为空") Boolean enabled) {
    }
}
