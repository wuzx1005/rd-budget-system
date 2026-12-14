package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.dto.AuthDtos.LoginRequest;
import com.rdbudget.dto.AuthDtos.LoginResponse;
import com.rdbudget.dto.AuthDtos.UserInfo;
import com.rdbudget.entity.SysUser;
import com.rdbudget.repository.SysUserRepository;
import com.rdbudget.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AuthService {

    private final SysUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(SysUserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        SysUser user = userRepository.findByUsername(request.username()).orElse(null);
        if (user == null) {
            auditLoginFailure(request.username(), "USER_NOT_FOUND");
            throw BusinessException.unauthorized("BAD_CREDENTIALS", "用户名或密码错误");
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            auditLoginFailure(request.username(), "USER_DISABLED");
            throw BusinessException.forbidden("USER_DISABLED", "账号已停用");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            auditLoginFailure(request.username(), "BAD_CREDENTIALS");
            throw BusinessException.unauthorized("BAD_CREDENTIALS", "用户名或密码错误");
        }
        String token = jwtService.generate(user.getId(), user.getUsername(), user.getRoleCode());
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("result", "SUCCESS");
        auditService.log("LOGIN", "SYS_USER", String.valueOf(user.getId()), user.getUsername(), detail);
        return new LoginResponse(token, "Bearer", jwtService.getExpireSeconds(), toUserInfo(user));
    }

    public UserInfo me(String username) {
        SysUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> BusinessException.notFound("USER_NOT_FOUND", "用户不存在"));
        return toUserInfo(user);
    }

    private void auditLoginFailure(String username, String reason) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("result", "FAILED");
        detail.put("reason", reason);
        auditService.log("LOGIN", "SYS_USER", null, username, detail);
    }

    private UserInfo toUserInfo(SysUser user) {
        return new UserInfo(user.getId(), user.getUsername(), user.getDisplayName(), user.getRoleCode());
    }
}
