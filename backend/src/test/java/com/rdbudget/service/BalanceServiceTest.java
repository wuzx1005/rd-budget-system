package com.rdbudget.service;

import com.rdbudget.dto.BalanceDtos.BalanceDto;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BalanceServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private BudgetVersionRepository versionRepository;
    @Mock
    private BudgetBaselineRepository baselineRepository;

    @InjectMocks
    private BalanceService service;

    @Test
    void returnsZeroBalanceWhenNoEffectiveVersion() {
        when(projectRepository.existsById("R27001")).thenReturn(true);
        when(subjectRepository.existsById("HR")).thenReturn(true);

        BalanceDto dto = service.getBalance("R27001", "HR");

        assertNull(dto.version());
        assertEquals(0, dto.baseline().compareTo(BigDecimal.ZERO));
        assertEquals(0, dto.available().compareTo(BigDecimal.ZERO));
    }

    @Test
    void sumsEffectiveVersionAmount() {
        BudgetVersion version = new BudgetVersion();
        version.setId(1L);
        version.setProjectId("R27001");
        version.setVersion(1);
        version.setStatus("已批准");

        when(projectRepository.existsById("R27001")).thenReturn(true);
        when(subjectRepository.existsById("HR")).thenReturn(true);
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(anyString(), any()))
                .thenReturn(Optional.of(version));
        when(baselineRepository.sumSubjectAmount("R27001", 1, "HR"))
                .thenReturn(new BigDecimal("1000.00"));

        BalanceDto dto = service.getBalance("R27001", "HR");

        assertEquals(1, dto.version());
        assertEquals("V1.0", dto.versionLabel());
        assertEquals(0, dto.baseline().compareTo(new BigDecimal("1000.00")));
        assertEquals(0, dto.occupied().compareTo(BigDecimal.ZERO));
        assertEquals(0, dto.available().compareTo(new BigDecimal("1000.00")));
    }
}
