package com.rdbudget.dto;

import jakarta.validation.constraints.NotBlank;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "用户名不能为空") String username,
            @NotBlank(message = "密码不能为空") String password) {
    }

    public record UserInfo(Long id, String username, String displayName, String roleCode) {
    }

    public record LoginResponse(String token, String tokenType, long expiresIn, UserInfo user) {
    }
}
