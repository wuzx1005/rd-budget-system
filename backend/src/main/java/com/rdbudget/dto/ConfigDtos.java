package com.rdbudget.dto;

import jakarta.validation.constraints.NotNull;

public final class ConfigDtos {

    private ConfigDtos() {
    }

    public record BalanceHardBlockDto(String key, boolean enabled) {
    }

    public record UpdateBalanceHardBlockRequest(@NotNull(message = "enabled 不能为空") Boolean enabled) {
    }
}
