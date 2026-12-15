package com.rdbudget.controller;

import com.rdbudget.dto.ConfigDtos.BalanceHardBlockDto;
import com.rdbudget.dto.ConfigDtos.UpdateBalanceHardBlockRequest;
import com.rdbudget.service.AppConfigService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/configs")
public class ConfigController {

    private final AppConfigService appConfigService;

    public ConfigController(AppConfigService appConfigService) {
        this.appConfigService = appConfigService;
    }

    @GetMapping("/balance-hard-block")
    @PreAuthorize("isAuthenticated()")
    public BalanceHardBlockDto balanceHardBlock() {
        return appConfigService.balanceHardBlock();
    }

    @PutMapping("/balance-hard-block")
    @PreAuthorize("hasRole('ADMIN')")
    public BalanceHardBlockDto updateBalanceHardBlock(
            @Valid @RequestBody UpdateBalanceHardBlockRequest request) {
        return appConfigService.setHardBlockEnabled(request.enabled());
    }
}
