package com.rdbudget.service;

import com.rdbudget.repository.AppConfigRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class AppConfigService {

    public static final BigDecimal DEFAULT_TRANSFER_CAP_RATIO = new BigDecimal("0.20");

    private final AppConfigRepository appConfigRepository;

    public AppConfigService(AppConfigRepository appConfigRepository) {
        this.appConfigRepository = appConfigRepository;
    }

    public BigDecimal transferCapRatio() {
        return appConfigRepository.findById("adjust.subject_transfer_cap_ratio")
                .map(config -> parseRatio(config.getConfigValue()))
                .filter(ratio -> ratio != null
                        && ratio.signum() > 0
                        && ratio.compareTo(BigDecimal.ONE) <= 0)
                .orElse(DEFAULT_TRANSFER_CAP_RATIO);
    }

    private BigDecimal parseRatio(String value) {
        try {
            return new BigDecimal(value.trim());
        } catch (Exception ex) {
            return null;
        }
    }
}
