package com.rdbudget.dto;

import java.math.BigDecimal;
import java.util.List;

public final class BalanceDtos {

    private BalanceDtos() {
    }

    public record BalanceDto(
            String projectId,
            String subjectCode,
            Integer version,
            String versionLabel,
            BigDecimal baseline,
            BigDecimal occupied,
            BigDecimal incurred,
            BigDecimal available) {
    }

    public record ProjectBalancesDto(
            String projectId,
            Integer version,
            String versionLabel,
            List<Item> items) {

        public record Item(
                String subjectCode,
                String subjectName,
                BigDecimal baseline,
                BigDecimal occupied,
                BigDecimal incurred,
                BigDecimal available) {
        }
    }
}
