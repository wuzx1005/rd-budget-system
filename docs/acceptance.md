# 迭代 2 验收报告（预算调整留痕与审计，FR-04）

- 迭代：第 2/4 轮　预算调整留痕与审计（FR-04）
- 分支：`main`　仓库：`wuzx1005/rd-budget-system`
- 验收日期：2026-12-14

## 1. 提交记录

| 提交 | 说明 |
| --- | --- |
| `fea6087` | `feat: add design docs`（`docs/design.md` 追加迭代 2 章节，设计步交付） |
| `69c720f` | **M1** `feat: budget adjustment with conservation rules`（V4 迁移、调整实体/仓储/DTO、服务与守恒/上限/依据校验、调整 API、调整申请页与路由菜单） |
| `fb396a0` | **M2** `feat: budget adjustment approval workflow`（调整审批列表与详情、批准/驳回流程） |
| `beebcea` | **M3** `feat: audit trail search and reconciliation view`（对账控制器、审计检索页、对账视图与 CSV 导出、11 项新增单元测试） |
| `e0cc2a0` | `fix: use typed adjustment id list in audit detail`（编译修复） |
| `ebbfb82` | `fix: add explicit row types in reconciliation test stubs`（测试编译修复） |
| `c0bfdc6` | `fix: expect null audit operator in unit test context`（单元测试断言修复） |
| `900d710` | `test: add test report`（`docs/test-report.md` 迭代 2 自测报告） |
| 本次文档提交 | `docs: add iteration 2 acceptance report`（本报告与 `docs/demo-guide.md` 迭代 2 演示指引） |

## 2. 改动文件清单（相对 `fea6087`）

### 2.1 后端 `backend/`（Spring Boot 3.3.5 / Java 21 / Maven）

- 迁移：`src/main/resources/db/migration/V4__budget_adjustment.sql`（`budget_adjustment` 表、索引/外键、`app_config` 新增 `adjust.subject_transfer_cap_ratio=0.20`；V1–V3 未改动）
- 实体与仓储：`entity/BudgetAdjustment.java`；`repository/BudgetAdjustmentRepository.java`（配对组、Σ已批准 delta、按科目/状态计数、规格查询）；`repository/BudgetBaselineRepository.java`（按科目/承担方汇总方法）
- DTO：`dto/AdjustmentDtos.java`（创建/批准/驳回请求、分组详情、记录、调整基线）；`dto/ReconciliationDtos.java`（对账视图/合计/导出）
- 服务：`service/AppConfigService.java`（调剂上限比例配置，默认 0.20）；`service/ReconciliationService.java`（调整后预算、调整基线、对账视图、差异说明、CSV 导出）；`service/BudgetAdjustmentService.java`（三类调整创建与校验、提交冻结、批准/驳回、审计检索、详情、审计日志）
- 接口：`controller/BudgetAdjustmentController.java`（创建/提交/批准/驳回/检索/详情/调整基线）；`controller/ReconciliationController.java`（对账视图/CSV 导出）
- 通用：`common/DomainConstants.java`（调整状态/类型/动作常量）；`common/GlobalExceptionHandler.java`（405 `METHOD_NOT_ALLOWED`）
- 单元测试：`src/test/java/com/rdbudget/service/BudgetAdjustmentServiceTest.java`（6 项）；`src/test/java/com/rdbudget/service/ReconciliationServiceTest.java`（5 项）

### 2.2 前端 `frontend/`（Vue 3 + Vite 5 + Element Plus）

- API：`src/api/adjustments.js`、`src/api/reconciliation.js`
- 页面：`src/views/BudgetAdjustmentView.vue`（调整申请三类表单与实时守恒/上限预览、我的调整记录）；`src/views/BudgetAdjustmentApprovalView.vue`（调整审批列表/详情/批准/驳回）；`src/views/AuditSearchView.vue`（审计检索只读时间线）；`src/views/ReconciliationView.vue`（对账六列、合计、CSV 导出）
- 路由/菜单/布局/格式化：`src/router/index.js`（4 条新路由与角色 `meta.roles`）；`src/constants/roles.js`（4 个新菜单项）；`src/layouts/MainLayout.vue`（菜单高亮）；`src/utils/format.js`（调整状态标签映射）

### 2.3 文档 `docs/`

- `docs/design.md`（迭代 2 章节，设计步已交付，未改动）
- `docs/test-report.md`（迭代 2 自测报告，已提交 `900d710`）
- `docs/acceptance.md`（本报告）、`docs/demo-guide.md`（追加迭代 2 演示指引）

## 3. 启动与验证步骤

### 3.1 一键启动

```bash
docker compose up -d --build
docker compose ps
```

- 服务入口：前端 http://localhost:8080（nginx 代理 `/api`）、后端 http://localhost:8081（健康检查 `GET /api/health`）、MySQL localhost:33061（库 `rd_budget`）；
- Flyway 启动时顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql`、`V4__budget_adjustment.sql`；V4 幂等补充 `adjust.subject_transfer_cap_ratio=0.20`；
- 种子账号：`admin / admin123`（ADMIN），业务账号 `finance`（FINANCE）、`finlead`（FIN_LEAD）、`auditor`（AUDITOR）、`applicant`、`pm`、`pmo` 密码均为 `123456`。

### 3.2 功能验证路径（详见 `docs/demo-guide.md` 迭代 2 章节）

1. `finance` 准备 R27001 基线：CERT 公司承担 ¥50,000 并提交会审，`finlead` 批准；
2. **AC-04-1**：`finance` 调整申请 → 科目调剂 CERT→SAMPLE ¥10,000（原因必填）→ 预览显示守恒 Σdelta=0、上限 ¥10,000 → 保存草稿/提交；生成 2 条同 `pair_group` 记录（转出 −¥10,000 / 转入 +¥10,000），含 `operator` 与 `operated_at`；
3. **AC-04-6**：再提交 CERT→SAMPLE ¥11,000 → 拒绝并提示「转出金额超出调剂上限 ¥10,000.00」（code `TRANSFER_CAP_EXCEEDED`）；
4. **审批**：`finlead` 调整审批 → 查看分组详情与守恒提示 → 批准（或驳回，驳回原因必填）；批准后 delta 计入调整后预算；`auditor` 只读无审批按钮；
5. **AC-04-3**：预算变更缺少原因或依据单据 → 前端表单校验 + 后端拒绝（`ADJUST_EVIDENCE_REQUIRED`/`VALIDATION_ERROR`）；
6. **AC-04-2**：调整记录页面无编辑/删除入口；调用 `PUT/DELETE /api/budget-adjustments/{id}` 返回 405 `METHOD_NOT_ALLOWED`；
7. **AC-04-4**：`auditor`/`finlead` 审计检索按 R27001 筛选返回全部调整时间线（项目/科目/操作人/时间段/类型/状态），展开可核对前金额、变动、后金额、五要素与审批信息；
8. **AC-04-5**：对账视图选 R27001，六列齐全（预算基线公司承担、调整累计、占用 0、已发生 0、余额、差异说明）与合计行；调整累计可点击跳转审计检索；导出 CSV 含 UTF-8 BOM 表头与合计行；
9. **审计日志**：`audit_log` 记录 `ADJUST_CREATE`、`ADJUST_SUBMIT`、`ADJUST_APPROVE`、`ADJUST_REJECT`（entity_type=`BUDGET_ADJUSTMENT`）。

### 3.3 接口冒烟示例

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login   -H 'Content-Type: application/json'   -d '{"username":"finance","password":"123456"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
# 调整基线（含调整后预算与调剂上限）
curl -s http://localhost:8081/api/projects/R27001/adjustment-baseline -H "Authorization: Bearer $TOKEN"
# 创建科目调剂
curl -s -X POST http://localhost:8081/api/budget-adjustments   -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json'   -d '{"projectId":"R27001","adjustType":"科目调剂","fromSubjectCode":"CERT","toSubjectCode":"SAMPLE","amount":10000,"reason":"样机费用增加"}'
# 对账视图与导出
curl -s http://localhost:8081/api/projects/R27001/reconciliation -H "Authorization: Bearer $TOKEN"
curl -s -OJ http://localhost:8081/api/projects/R27001/reconciliation/export -H "Authorization: Bearer $TOKEN"
# 无删改通道
curl -s -o /dev/null -w "%{http_code}\n" -X DELETE http://localhost:8081/api/budget-adjustments/1   -H "Authorization: Bearer $TOKEN"
```

## 4. 功能对照需求清单

| 需求 | 实现位置 | 验证 | 状态 |
| --- | --- | --- | --- |
| BR-04-1 三类调整写记录，只增不改不删，operator/operated_at 系统写入 | `BudgetAdjustmentService.create/submit/approve/reject`；`BudgetAdjustmentController` 仅创建/流转/查询；`GlobalExceptionHandler` 405；前端无删改入口 | 单元测试 `createsTransferPairWithConservedDeltas`、`submitFreezesLatestAdjustedBudget`；接口无 PUT/DELETE | 已实现 |
| BR-04-2 调剂成对（同 pair_group，−X/+X），未成对拒绝提交 | `buildTransfer`/`saveGroup` 成对落库并写 `pair_group`；`submit/approve` 按配对组整体校验状态与守恒 | `createsTransferPairWithConservedDeltas`；审批页守恒提示 | 已实现 |
| BR-04-3 预算变更必须 reason + evidence_doc | 前后端双校验；后端 `ADJUST_EVIDENCE_REQUIRED` | `budgetChangeRequiresEvidence` | 已实现 |
| BR-04-4 审计检索支持项目/科目/操作人/时间段/类型，返回时间线与前后金额 | `BudgetAdjustmentService.search` Specification 过滤与排序；`AuditSearchView.vue` | 前端页面 + 后端检索实现；详见 `docs/test-report.md` | 已实现 |
| BR-04-5 对账视图六列齐全，与明细一致 | `ReconciliationService.reconciliation/exportCsv`；`ReconciliationView.vue` | `reconciliationCombinesCompanyBaselineWithApprovedDeltas`、`exportCsvStartsWithBomAndContainsTotals` | 已实现 |
| BR-04-6 转出金额 ≤ 转出科目调整后预算 × 20% | `AppConfigService.transferCapRatio()` + `ReconciliationService.adjustmentBaseline` 计算上限；创建/提交/批准三处复核 | `rejectsTransferAboveCap`、`adjustmentBaselineComputesTransferCap` | 已实现 |
| AC-04-1 CERT −¥10,000 → SAMPLE +¥10,000 生成 2 条配对记录且守恒 | 科目调剂成对创建与审批 | `createsTransferPairWithConservedDeltas`（Σdelta=0、配对组、前后金额、审计） | 已实现/单测通过 |
| AC-04-2 无修改/删除接口或 UI | 无对应端点与页面；异常处理返回 405 | `GlobalExceptionHandler.handleMethodNotSupported`；前端无删改入口 | 已实现 |
| AC-04-3 变更缺 reason/evidence_doc 不可提交 | 前端表单校验 + 后端 `VALIDATION_ERROR`/`ADJUST_EVIDENCE_REQUIRED` | `budgetChangeRequiresEvidence` | 已实现/单测通过 |
| AC-04-4 按 R27001 检索返回全部调整记录，时间线完整 | 审计检索按项目过滤、升序时间线、展开前后金额 | `search` 实现 + `AuditSearchView.vue` | 已实现 |
| AC-04-5 对账视图查看/导出六列齐全，调整累计与明细可核对 | 对账视图与 CSV 导出、调整累计跳转审计检索 | `reconciliationCombinesCompanyBaselineWithApprovedDeltas`、`exportCsvStartsWithBomAndContainsTotals` | 已实现/单测通过 |
| AC-04-6 CERT（基线 ¥50,000）转出 ¥11,000 拒绝并提示上限 | 上限=调整后预算×0.20；超限 `TRANSFER_CAP_EXCEEDED` | `rejectsTransferAboveCap`（提示「转出金额超出调剂上限 ¥10,000.00」） | 已实现/单测通过 |
| 调整后预算 = 有效基线（公司承担）+ Σ已批准 delta | `ReconciliationService.adjustedBudget/reconciliation`；客户承担仅展示 | `reconciliationCombinesCompanyBaselineWithApprovedDeltas`、`varianceNoteMentionsPendingAdjustments` | 已实现/单测通过 |
| 关键动作写 `audit_log` | `BudgetAdjustmentService` 写 `ADJUST_CREATE/SUBMIT/APPROVE/REJECT` | 单测验证 `ADJUST_CREATE`/`ADJUST_SUBMIT` 调用 | 已实现 |

自测结果摘要（详见 `docs/test-report.md`）：后端容器 `mvn -B test` 30/30 通过（新增 11 项 + 迭代 1 回归 19 项）；前端 `npm ci` 与 `npm run build` 成功，产出 4 个新页面 chunk。

## 5. 假设

1. 对账视图“占用/已发生”在迭代 2 无立项占用与报销/结算数据源，按工单要求固定显示 0，余额=调整后预算；客户承担基线仅展示、不参与公司承担调整后预算计算。
2. 单笔调剂上限 = 转出科目调整后预算 × `adjust.subject_transfer_cap_ratio`（默认 0.20），四舍五入到分；配置缺失/非法时回退 0.20。
3. 科目调剂要求转出/转入科目不同且均为启用科目；单笔基线修正/预算变更金额不得为 0，且调整后金额不得为负。
4. 审批权限：FINANCE/ADMIN 可创建与提交，FIN_LEAD/ADMIN 可批准与驳回，ADMIN/FINANCE/FIN_LEAD/AUDITOR 可查询，AUDITOR 只读。
5. 调整记录仅允许流程字段（状态、审批人、审批时间、审批意见）随审批流转更新，业务字段（科目/金额/原因等）不提供修改或删除。

## 6. 遗留问题与限制

1. **端到端/浏览器冒烟未在本轮执行**：自测按步骤要求完成容器化单元测试与前端构建；`docker compose` 全链路与迭代 2 新页面交互建议在人工验收时按 `docs/demo-guide.md` 迭代 2 章节走查（含 AC-04-1/6、变更校验、审计检索与 CSV 导出）。
2. **前端依赖审计**：`npm ci` 提示 2 个既有依赖漏洞（1 moderate / 1 high），未执行破坏性升级，建议后续迭代统一升级依赖。
3. **前端主包体积**：主 chunk 约 1.08 MB 超过 Vite 500 kB 警告阈值，未做代码分割优化。
4. **环境相关**：本机工作空间透明加密会令容器 bind-mount 读到密文源码，容器化构建统一通过 `git archive HEAD` 经 stdin 流式传源码；GitHub 推送偶发代理不稳定，已验证提交推送成功。正常环境不受影响。

## 7. 结论

迭代 2 全部范围内功能（三类调整、守恒与上限校验、审批流、只读审计检索、对账六列视图与 CSV 导出、审计日志）已实现并提交推送 `main`；后端 30 项单元测试与前端生产构建通过。现提交人工验收批准。
