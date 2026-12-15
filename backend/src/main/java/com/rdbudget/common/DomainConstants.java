package com.rdbudget.common;

import java.util.List;

public final class DomainConstants {

    public static final String PROJECT_STATUS_INITIATED = "立项完成";
    public static final String PROJECT_STATUS_IN_PROGRESS = "进行中";
    public static final String PROJECT_STATUS_PENDING_SETTLEMENT = "待结算";
    public static final String PROJECT_STATUS_SETTLED = "已结算";
    public static final List<String> PROJECT_STATUS_ORDER =
            List.of("未立项", "立项中", "立项完成", "开发中", "进行中", "已结项", "待结算", "已结算");
    public static final List<String> PROJECT_EDITABLE_STATUSES =
            List.of("未立项", "立项中", "立项完成", "开发中", "进行中", "已结项");
    public static final List<String> SETTLEMENT_MARKABLE_STATUSES =
            List.of("立项完成", "开发中", "进行中");
    public static final List<String> SETTLEMENT_LOCKED_STATUSES =
            List.of("待结算", "已结算");

    public static final String AUDIT_SETTLEMENT_PENDING = "SETTLEMENT_PENDING";
    public static final String AUDIT_SETTLEMENT_CREATE = "SETTLEMENT_CREATE";
    public static final String AUDIT_SETTLEMENT_REOPEN = "SETTLEMENT_REOPEN";

    public static final List<String> PROJECT_LEVELS =
            List.of("新平台", "高难度定制", "中等难度定制", "低难度定制", "纯衍生");
    public static final List<String> CUSTOMER_GRADES = List.of("S", "A", "B", "C", "D");
    public static final List<String> CURRENT_NODES =
            List.of("Charter", "TR3", "TR4", "TR4a", "TR5", "TR6", "EWP");
    public static final String CURRENT_NODE_UNINITIATED = "未立项";

    public static final String BUDGET_DRAFT = "草稿";
    public static final String BUDGET_IN_REVIEW = "会审中";
    public static final String BUDGET_APPROVED = "已批准";
    public static final String BUDGET_FROZEN = "已冻结";

    public static final List<String> PHASES = List.of("KO-TR4", "TR4-T0", "T0-TR5", "TR5-维护");
    public static final List<String> BEAR_PARTIES = List.of("公司承担", "客户承担");
    public static final String BEAR_PARTY_COMPANY = "公司承担";
    public static final String BEAR_PARTY_CUSTOMER = "客户承担";

    public static final String ADJUST_BASELINE = "基线修正";
    public static final String ADJUST_TRANSFER_OUT = "科目调剂转出";
    public static final String ADJUST_TRANSFER_IN = "科目调剂转入";
    public static final String ADJUST_CHANGE = "预算变更";
    public static final List<String> ADJUST_TYPES =
            List.of(ADJUST_BASELINE, ADJUST_TRANSFER_OUT, ADJUST_TRANSFER_IN, ADJUST_CHANGE);

    public static final String ADJUST_REQUEST_TRANSFER = "科目调剂";

    public static final String ADJUST_DRAFT = "草稿";
    public static final String ADJUST_PENDING = "待审批";
    public static final String ADJUST_APPROVED = "已批准";
    public static final String ADJUST_REJECTED = "已驳回";
    public static final List<String> ADJUST_STATUSES =
            List.of(ADJUST_DRAFT, ADJUST_PENDING, ADJUST_APPROVED, ADJUST_REJECTED);

    public static final String EXPENSE_DRAFT = "草稿";
    public static final String EXPENSE_PENDING = "提交待审";
    public static final String EXPENSE_OCCUPIED = "审批通过占用";
    public static final String EXPENSE_PAID = "已支付核销";
    public static final String EXPENSE_REJECTED = "已驳回";
    public static final String EXPENSE_VOIDED = "已作废";
    public static final List<String> EXPENSE_STATUSES = List.of(EXPENSE_DRAFT, EXPENSE_PENDING,
            EXPENSE_OCCUPIED, EXPENSE_PAID, EXPENSE_REJECTED, EXPENSE_VOIDED);
    public static final List<String> EXPENSE_OCCUPIED_STATUSES =
            List.of(EXPENSE_PENDING, EXPENSE_OCCUPIED);
    public static final String EXPENSE_INSUFFICIENT_LABEL = "余额不足-待补救";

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

    public static boolean isSettlementLocked(String status) {
        return SETTLEMENT_LOCKED_STATUSES.contains(status);
    }

    public static String versionLabel(int version) {
        return "V" + version + ".0";
    }
}
