package com.rdbudget.common;

import java.util.List;

public final class DomainConstants {

    public static final String PROJECT_STATUS_INITIATED = "立项完成";
    public static final List<String> PROJECT_STATUS_ORDER =
            List.of("未立项", "立项中", "立项完成", "开发中", "已结项");

    public static final String BUDGET_DRAFT = "草稿";
    public static final String BUDGET_IN_REVIEW = "会审中";
    public static final String BUDGET_APPROVED = "已批准";
    public static final String BUDGET_FROZEN = "已冻结";

    public static final List<String> PHASES = List.of("KO-TR4", "TR4-T0", "T0-TR5", "TR5-维护");
    public static final List<String> BEAR_PARTIES = List.of("公司承担", "客户承担");

    private DomainConstants() {
    }

    public static boolean isBudgetEligible(String projectStatus) {
        int current = PROJECT_STATUS_ORDER.indexOf(projectStatus);
        int required = PROJECT_STATUS_ORDER.indexOf(PROJECT_STATUS_INITIATED);
        return current >= required;
    }

    public static boolean isEffectiveStatus(String status) {
        return BUDGET_APPROVED.equals(status) || BUDGET_FROZEN.equals(status);
    }

    public static String versionLabel(int version) {
        return "V" + version + ".0";
    }
}
