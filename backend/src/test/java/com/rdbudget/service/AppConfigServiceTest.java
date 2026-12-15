package com.rdbudget.service;

import com.rdbudget.dto.ConfigDtos.BalanceHardBlockDto;
import com.rdbudget.entity.AppConfig;
import com.rdbudget.repository.AppConfigRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppConfigServiceTest {

    @Mock
    private AppConfigRepository appConfigRepository;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private AppConfigService service;

    @Test
    void hardBlockDisabledByDefaultWhenConfigMissing() {
        when(appConfigRepository.findById(AppConfigService.HARD_BLOCK_KEY)).thenReturn(Optional.empty());

        assertFalse(service.hardBlockEnabled());
    }

    @Test
    void hardBlockParsesTrueCaseInsensitively() {
        AppConfig config = new AppConfig();
        config.setConfigKey(AppConfigService.HARD_BLOCK_KEY);
        config.setConfigValue(" True ");
        when(appConfigRepository.findById(AppConfigService.HARD_BLOCK_KEY)).thenReturn(Optional.of(config));

        assertTrue(service.hardBlockEnabled());
        assertEquals(new BalanceHardBlockDto(AppConfigService.HARD_BLOCK_KEY, true),
                service.balanceHardBlock());
    }

    @Test
    void setHardBlockEnabledUpsertsConfigAndAudits() {
        AppConfig config = new AppConfig();
        config.setConfigKey(AppConfigService.HARD_BLOCK_KEY);
        config.setConfigValue("false");
        when(appConfigRepository.findById(AppConfigService.HARD_BLOCK_KEY)).thenReturn(Optional.of(config));
        when(appConfigRepository.save(any(AppConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        BalanceHardBlockDto result = service.setHardBlockEnabled(true);

        assertTrue(result.enabled());
        ArgumentCaptor<AppConfig> captor = ArgumentCaptor.forClass(AppConfig.class);
        verify(appConfigRepository).save(captor.capture());
        assertEquals("true", captor.getValue().getConfigValue());
        verify(auditService).log(eq("CONFIG_UPDATE"), eq("APP_CONFIG"),
                eq(AppConfigService.HARD_BLOCK_KEY), any(), any());
    }
    @Test
    void executionRateThresholdDefaultsToOneWhenConfigMissing() {
        when(appConfigRepository.findById(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY))
                .thenReturn(Optional.empty());

        assertEquals(0, service.executionRateThreshold()
                .compareTo(AppConfigService.DEFAULT_EXECUTION_RATE_THRESHOLD));
    }

    @Test
    void executionRateThresholdParsesConfiguredValueTrimmed() {
        AppConfig config = new AppConfig();
        config.setConfigKey(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY);
        config.setConfigValue(" 1.25 ");
        when(appConfigRepository.findById(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY))
                .thenReturn(Optional.of(config));

        assertEquals(0, service.executionRateThreshold().compareTo(new BigDecimal("1.25")));
    }

    @Test
    void executionRateThresholdFallsBackWhenValueInvalidOrNonPositive() {
        AppConfig invalid = new AppConfig();
        invalid.setConfigKey(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY);
        invalid.setConfigValue("not-a-number");
        when(appConfigRepository.findById(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY))
                .thenReturn(Optional.of(invalid));
        assertEquals(0, service.executionRateThreshold().compareTo(new BigDecimal("1.00")));

        AppConfig zero = new AppConfig();
        zero.setConfigKey(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY);
        zero.setConfigValue("0");
        when(appConfigRepository.findById(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY))
                .thenReturn(Optional.of(zero));
        assertEquals(0, service.executionRateThreshold().compareTo(new BigDecimal("1.00")));

        AppConfig negative = new AppConfig();
        negative.setConfigKey(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY);
        negative.setConfigValue("-0.5");
        when(appConfigRepository.findById(AppConfigService.EXECUTION_RATE_THRESHOLD_KEY))
                .thenReturn(Optional.of(negative));
        assertEquals(0, service.executionRateThreshold().compareTo(new BigDecimal("1.00")));
    }

}
