package com.rdbudget.service;

import com.rdbudget.dto.ConfigDtos.BalanceHardBlockDto;
import com.rdbudget.entity.AppConfig;
import com.rdbudget.repository.AppConfigRepository;
import com.rdbudget.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AppConfigService {

    public static final BigDecimal DEFAULT_TRANSFER_CAP_RATIO = new BigDecimal("0.20");
    public static final String HARD_BLOCK_KEY = "balance.hard_block_enabled";
    public static final String HARD_BLOCK_DESCRIPTION = "余额不足硬拦截开关（迭代3生效）";
    public static final String EXECUTION_RATE_THRESHOLD_KEY = "report.execution_rate_threshold";
    public static final BigDecimal DEFAULT_EXECUTION_RATE_THRESHOLD = new BigDecimal("1.00");

    private final AppConfigRepository appConfigRepository;
    private final AuditService auditService;

    public AppConfigService(AppConfigRepository appConfigRepository, AuditService auditService) {
        this.appConfigRepository = appConfigRepository;
        this.auditService = auditService;
    }

    public BigDecimal transferCapRatio() {
        return appConfigRepository.findById("adjust.subject_transfer_cap_ratio")
                .map(config -> parseRatio(config.getConfigValue()))
                .filter(ratio -> ratio != null
                        && ratio.signum() > 0
                        && ratio.compareTo(BigDecimal.ONE) <= 0)
                .orElse(DEFAULT_TRANSFER_CAP_RATIO);
    }

    public BigDecimal executionRateThreshold() {
        return appConfigRepository.findById(EXECUTION_RATE_THRESHOLD_KEY)
                .map(config -> parseDecimal(config.getConfigValue()))
                .filter(value -> value != null && value.signum() > 0)
                .orElse(DEFAULT_EXECUTION_RATE_THRESHOLD);
    }

    public boolean hardBlockEnabled() {
        return appConfigRepository.findById(HARD_BLOCK_KEY)
                .map(config -> parseBoolean(config.getConfigValue()))
                .orElse(false);
    }

    public BalanceHardBlockDto balanceHardBlock() {
        return new BalanceHardBlockDto(HARD_BLOCK_KEY, hardBlockEnabled());
    }

    @Transactional
    public BalanceHardBlockDto setHardBlockEnabled(boolean enabled) {
        AppConfig config = appConfigRepository.findById(HARD_BLOCK_KEY)
                .orElseGet(() -> {
                    AppConfig created = new AppConfig();
                    created.setConfigKey(HARD_BLOCK_KEY);
                    created.setDescription(HARD_BLOCK_DESCRIPTION);
                    return created;
                });
        String oldValue = config.getConfigValue() == null ? "false" : config.getConfigValue();
        String newValue = enabled ? "true" : "false";
        config.setConfigValue(newValue);
        appConfigRepository.save(config);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("key", HARD_BLOCK_KEY);
        detail.put("oldValue", oldValue);
        detail.put("newValue", newValue);
        auditService.log("CONFIG_UPDATE", "APP_CONFIG", HARD_BLOCK_KEY, CurrentUser.username(), detail);
        return new BalanceHardBlockDto(HARD_BLOCK_KEY, enabled);
    }

    private boolean parseBoolean(String value) {
        return value != null && "true".equalsIgnoreCase(value.trim());
    }

    private BigDecimal parseRatio(String value) {
        try {
            return new BigDecimal(value.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    private BigDecimal parseDecimal(String value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (Exception ex) {
            return null;
        }
    }
}
