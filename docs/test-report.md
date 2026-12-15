# 迭代 4 测试报告（自测）

- 日期：2026-12-15
- 范围：研发预算管理系统迭代 4（四维预算执行报表、Excel 导出、EWP 结算与重开、结算锁定、全量回归）
- 代码基线：`main@099799f`（迭代 4 提交：`9eb2262 feat: budget execution report with excel export`、`8259808 feat: ewp settlement with budget lock`、`099799f test: final regression report demo guide and api docs`；设计基线：`19a3c45 feat: add design docs`）

## 1. 测试环境

| 项 | 说明 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 / Java 21，Docker `maven:3.9-eclipse-temurin-21` 执行 `mvn -B test`；工作空间启用透明加密，使用 shell `cat` 镜像源码至 `/tmp/rd-build` 后挂载构建，确保容器内为明文源码 |
| 前端 | Docker `node:20-alpine`（Node v20.20.2、npm 10.8.2），执行 `npm ci --no-audit --no-fund` 与 `npm run build`（Vue 3.5 + Vite 5 + Element Plus 2.8） |
| 数据库迁移 | Flyway 顺序执行 `V1__init.sql` ~ `V6__settlement.sql`；迭代 4 仅新增 `V6__settlement.sql`（结算表、项目状态注释、执行率阈值配置），未改动 `V1`~`V5` |
| 部署配置 | `docker compose config -q` 校验通过（exit 0）；`docker-compose.yml` 一键启动 mysql/backend/frontend，种子账号 `admin/admin123` |
| 质量资料 | `docs/openapi.yaml`（OpenAPI 3.0.3）、`docs/demo-guide.md` 迭代 4 演示与回归脚本、`scripts/perf/seed-10000-expenses.sql` 性能演示种子 |

## 2. 构建结果

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 后端单元/切片测试 | `mvn -B test`（Docker，JDK 21、Maven 3.9） | **BUILD SUCCESS**，`Tests run: 116, Failures: 0, Errors: 0, Skipped: 0`（Total time 7.389 s，Finished at 2026-12-15T03:44:30Z） |
| 前端依赖安装 | `npm ci --no-audit --no-fund`（Docker `node:20-alpine`） | 成功（exit 0），`added 82 packages in 7s`；仅 `@vueuse/*@15.0.0` 的 `EBADENGINE` 警告（要求 Node >= 22），不阻塞安装 |
| 前端生产构建 | `npm run build`（Vite 5，Docker `node:20-alpine`） | 成功（exit 0，`✓ built in 3.46s`）；产出 `BudgetExecutionReportView`、`SettlementView` 等迭代 4 chunk，仅主 chunk 体积警告 |
| Compose 配置 | `docker compose config -q` | 通过（exit 0） |

本轮自测未发现需要修复的编译失败或测试失败项；构建日志已留存 `/tmp/it4-backend-test.log`、`/tmp/it4-frontend-build.log`（本步骤输出证据另见 `evidence/test-step.md`）。

## 3. 测试用例与结果

### 3.1 后端测试总览（116/116 通过）

| 用例类 | 用例数 | 覆盖内容 | 结果 |
| --- | --- | --- | --- |
| `ReportServiceTest` | 10 | 迭代 4：报表指标/排序/高亮/筛选、Excel 导出内容与格式 | 通过 |
| `ReportControllerTest` | 7 | 迭代 4：报表与导出接口鉴权、筛选透传、400/404、xlsx 响应头 | 通过 |
| `SettlementServiceTest` | 26 | 迭代 4：标记待结算、生成/查询/重开结算单、生效标记、锁定校验与审计 | 通过 |
| `SettlementControllerTest` | 15 | 迭代 4：结算接口角色权限、分页、错误码与只追加 405 | 通过 |
| `SettlementLockControllerTest` | 3 | 迭代 4：项目/预算版本/预算调整写接口在结算锁下返回 409 `SETTLEMENT_LOCKED` | 通过 |
| `AppConfigServiceTest` | 6 | 硬拦截开关 + 迭代 4 执行率阈值默认/解析/非法值回退 | 通过 |
| `BudgetVersionServiceTest` | 7 | 版本门槛/重复维度/两级表头/快照 + 迭代 4 结算锁 409 | 通过 |
| `BudgetAdjustmentServiceTest` | 8 | 调整/调剂/预算变更/流转 + 迭代 4 结算锁 409 | 通过 |
| `ProjectServiceTest` | 10 | 项目枚举/日期 + 迭代 4「进行中」及结算状态只读与锁定 409 | 通过 |
| `ExpenseRequestServiceTest` | 10 | 迭代 3 回归：申请状态机、余额不足软/硬拦截、审批/支付/作废 | 通过 |
| `BalanceServiceTest` | 4 | 迭代 3 回归：余额三要素计算、超支标记与下钻 | 通过 |
| `ReconciliationServiceTest` | 6 | 迭代 3 回归：对账扣减、调剂上限、CSV 导出 | 通过 |
| `PhaseCalendarTest` | 3 | 迭代 1 回归：阶段-月份拆分与边界 | 通过 |
| `JwtServiceTest` | 1 | 迭代 1 回归：JWT 签发与解析 | 通过 |

合计 15 个测试类、116 项用例，`Failures: 0, Errors: 0, Skipped: 0`。

### 3.2 迭代 4 新增用例明细（70 项）

#### 报表与 Excel 导出（17 项）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `ReportServiceTest.computesMetricsSummaryHighlightAndSortsByProjectAndSubject` | 预算额/调整累计/调整后预算/占用/已发生/可用余额/执行率计算、超支高亮、按项目+科目排序 | 通过 |
| `ReportServiceTest.usesStrictGreaterThanThreshold` | 执行率严格大于阈值才高亮，等于阈值不高亮 | 通过 |
| `ReportServiceTest.highlightsWhenAdjustedBudgetIsZeroOrNegativeAndIncurredIsPositive` | 调整后预算 ≤ 0 且已发生 > 0 时高亮且执行率为空 | 通过 |
| `ReportServiceTest.includesNonZeroRowsAndSkipsZeroOnlyRows` | 仅全零且无基线切片/调整/占用/已发生的行被跳过 | 通过 |
| `ReportServiceTest.returnsEmptyItemsAndZeroSummaryWhenNoRows` | 无数据时返回空明细与零汇总 | 通过 |
| `ReportServiceTest.appliesCombinableFiltersToBaselineOnlyAndTrimsInputs` | 项目/科目/阶段/月份可组合筛选且仅作用于基线切片，并去除输入空白 | 通过 |
| `ReportServiceTest.rejectsInvalidPhaseAndMonthWith400` | 非法阶段/月份返回 400 及约定文案 | 通过 |
| `ReportServiceTest.rejectsMissingProjectAndSubjectWith404` | 项目/科目不存在返回 404 及约定错误码 | 通过 |
| `ReportServiceTest.exportExcelUsesTimestampedFilenameAndEmptyWorkbook` | 导出文件名 `budget-execution-report-yyyyMMdd-HHmmss.xlsx` 与空工作簿结构 | 通过 |
| `ReportServiceTest.buildExcelWritesHeadersFormatsHighlightAndSummaryRows` | 工作表名/标题/12 列、金额与百分比格式、`#E6A23C` 高亮填充、合计与阈值行 | 通过 |
| `ReportControllerTest.reportRequiresAuthentication` | 未登录访问报表返回 401 `UNAUTHORIZED` | 通过 |
| `ReportControllerTest.anyLoggedInRoleCanQueryReport` | 已登录角色可查询报表 | 通过 |
| `ReportControllerTest.reportForwardsAllFilters` | 项目/科目/阶段/月份筛选参数透传至服务 | 通过 |
| `ReportControllerTest.reportReturns400ForInvalidFilters` | 非法筛选返回 400 `VALIDATION_ERROR` | 通过 |
| `ReportControllerTest.reportReturns404ForMissingProjectOrSubject` | 项目/科目不存在返回 404 | 通过 |
| `ReportControllerTest.exportReturnsXlsxAttachmentWithFilters` | 导出接口透传筛选、返回 xlsx 流与 `Content-Disposition` 附件名 | 通过 |
| `ReportControllerTest.exportReturns400JsonOnInvalidFilter` | 导出参数非法时返回 400 JSON | 通过 |

#### EWP 结算（44 项）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `SettlementServiceTest.ensureNotLockedRejectsPendingAndSettledStatuses` / `ensureNotLockedAllowsUnlockedOrMissingProjects` | 待结算/已结算返回 409 `SETTLEMENT_LOCKED`；其他状态及不存在项目放行 | 通过 |
| `SettlementServiceTest.markPendingSettlementMarksProjectAndAudits` / `AcceptsAllMarkableStatuses` | 立项完成/开发中/进行中可标记待结算，写 `SETTLEMENT_PENDING` 审计 | 通过 |
| `SettlementServiceTest.markPendingSettlementRejectsNonEwpProject` / `RejectsNonMarkableStatus` / `RejectsMissingProject` | 非 EWP 节点 409 `EWP_REQUIRED`、不可标记状态 409、项目不存在 404 | 通过 |
| `SettlementServiceTest.createSettlementSnapshotsTotalsDetailsUpdatesStatusAndAudits` | 汇总有效预算/已批准调整/已支付核销、14 科目明细、项目转已结算、写 `SETTLEMENT_CREATE` 审计 | 通过 |
| `SettlementServiceTest.createSettlementUsesZeroBudgetWhenNoEffectiveVersionExists` | 无有效版本时预算类金额按 0 处理 | 通过 |
| `SettlementServiceTest.createSettlementRejectsNonPendingProject` / `RejectsNonEwpProject` / `RejectsMissingProject` | 非待结算 409、非 EWP 409、项目不存在 404 | 通过 |
| `SettlementServiceTest.reopenSettlementRestoresInProgressAndAuditsWithoutChangingSettlement` | 重开恢复项目「进行中」，写 `SETTLEMENT_REOPEN` 审计，结算单记录保持不变 | 通过 |
| `SettlementServiceTest.reopenSettlementWithBlankOrMissingRemarkStoresNull` | 空/缺失重开说明存 null | 通过 |
| `SettlementServiceTest.reopenSettlementRejectsRemarkLongerThan500Chars` | 重开说明超过 500 字返回 400 约定文案 | 通过 |
| `SettlementServiceTest.reopenSettlementRejectsMissingSettlement` / `RejectsNonSettledProject` / `RejectsNonLatestSettlement` / `RejectsMissingProject` | 结算单不存在 404、项目非已结算 409、非最新结算单 409、项目不存在 404 | 通过 |
| `SettlementServiceTest.getSettlementReturnsEffectiveDetailAndParsesJson` / `MarksEffectiveFalseWhenProjectNotSettledOrNotLatest` / `RejectsMissingSettlement` | 详情解析 JSON 明细、有效标记推导、结算单不存在 404 | 通过 |
| `SettlementServiceTest.listSettlementsClampsPagingAndComputesEffectiveFlags` / `FiltersByTrimmedProjectId` / `ReturnsEmptyPage` | 分页边界夹取（页码≥1、每页 1~100）、按项目筛选去空白、空页 | 通过 |
| `SettlementServiceTest.listEwpProjectsIncludesLatestSettlementSummary` | EWP 待结算/已结算项目列表附带最新结算单摘要 | 通过 |
| `SettlementControllerTest.settlementEndpointsRequireAuthentication` / `nonAdminOrPmoRolesReceive403` / `adminAndPmoRolesAreAllowed` | 结算接口需登录；仅 ADMIN/PMO 允许，其他角色 403 `FORBIDDEN` | 通过 |
| `SettlementControllerTest.ewpProjectsReturnsLatestSettlementSummary` | 待结算项目列表返回最新结算摘要（当前节点/结算单号/余额） | 通过 |
| `SettlementControllerTest.markPendingSettlementReturnsUpdatedProject` / `Returns409OnEwpRequired` | 标记待结算返回更新后的项目；非 EWP 返回 409 `EWP_REQUIRED` | 通过 |
| `SettlementControllerTest.createSettlementReturns201Detail` / `Returns409WhenNotPending` | 生成结算单返回 201 详情；非待结算返回 409 `INVALID_STATUS_TRANSITION` | 通过 |
| `SettlementControllerTest.listSettlementsReturnsPageAndForwardsFilters` / `UsesDefaultPaging` | 结算单分页列表透传筛选与默认分页 | 通过 |
| `SettlementControllerTest.settlementDetailReturns200And404` | 结算单详情 200；不存在 404 `SETTLEMENT_NOT_FOUND` | 通过 |
| `SettlementControllerTest.reopenSettlementPassesRemarkAndReturnsReopenedDetail` / `AllowsMissingBody` / `Returns409WhenNotActive` | 重开说明透传、允许无请求体、非生效结算单 409 `SETTLEMENT_NOT_ACTIVE` | 通过 |
| `SettlementControllerTest.settlementRecordsAreReadOnlyAndRejectUpdateDeleteMethods` | 对结算单 PUT/PATCH/DELETE 返回 405 `METHOD_NOT_ALLOWED` | 通过 |
| `SettlementLockControllerTest.projectUpdateIsLocked` | 项目更新在结算锁下返回 409 `SETTLEMENT_LOCKED` 约定文案 | 通过 |
| `SettlementLockControllerTest.budgetVersionWritesAreLocked` | 预算版本新建/保存/提交/审批/退回在结算锁下均返回 409 `SETTLEMENT_LOCKED` | 通过 |
| `SettlementLockControllerTest.budgetAdjustmentWritesAreLocked` | 预算调整创建/提交/审批/驳回在结算锁下均返回 409 `SETTLEMENT_LOCKED` | 通过 |

#### 既有测试类扩展（9 项新增）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `AppConfigServiceTest.executionRateThresholdDefaultsToOneWhenConfigMissing` | 阈值配置缺失默认 `1.00` | 通过 |
| `AppConfigServiceTest.executionRateThresholdParsesConfiguredValueTrimmed` | 阈值配置去空白并解析为数值 | 通过 |
| `AppConfigServiceTest.executionRateThresholdFallsBackWhenValueInvalidOrNonPositive` | 非法/非正阈值回退默认 `1.00` | 通过 |
| `BudgetVersionServiceTest.createVersionRejectsSettlementLockedProjectWith409` | 待结算项目禁止新建预算版本 | 通过 |
| `BudgetVersionServiceTest.allVersionWriteMethodsRejectSettlementLockedProjectWith409` | 保存/提交/审批/退回写操作均受结算锁保护 | 通过 |
| `BudgetAdjustmentServiceTest.createRejectsSettlementLockedProjectWith409` | 待结算项目禁止创建预算调整 | 通过 |
| `BudgetAdjustmentServiceTest.groupActionsRejectSettlementLockedProjectWith409` | 调整组提交/审批/驳回均受结算锁保护 | 通过 |
| `ProjectServiceTest.createAcceptsInProgressStatusAndRejectsSettlementStatuses` | 新建允许状态「进行中」，拒绝人工创建待结算/已结算 | 通过 |
| `ProjectServiceTest.updateRejectsSettlementLockedProjectWith409` | 项目更新在结算锁下返回 409 | 通过 |

注：迭代 1~3 既有 46 项测试全部保留并通过；其中 `AppConfigServiceTest`、`BudgetVersionServiceTest`、`BudgetAdjustmentServiceTest`、`ProjectServiceTest` 4 个既有测试类新增 9 个迭代 4 方法（既有测试类合计 55 项），加上 5 个新增测试类 61 项，共 116 项。

### 3.3 前端构建与页面产物

- `npm ci --no-audit --no-fund` 按 `package-lock.json` 还原 82 个依赖成功（7 s）。
- `npm run build` 成功（3.46 s），产出迭代 4 页面 chunk：
  - `BudgetExecutionReportView-DvMjQcru.js`（7.37 kB，预算执行报表：筛选、指标卡、汇总、明细、高亮、Excel 导出）
  - `SettlementView-Lk2qj6MS.js`（13.64 kB，EWP 结算：待结算项目、生成结算单、结算单列表与详情抽屉、重开）
  - `http-Dm7yqXjZ.js`（60.81 kB，含导出 Blob 与错误响应处理）
- 主 chunk `index-BasM4uPX.js` 约 1.08 MB（gzip 356.94 kB）超过 500 kB 警告，与迭代 1~3 一致，非失败项。

### 3.4 本轮修复的失败项

本轮（步骤 10004）重新执行的后端 `mvn -B test`、前端 `npm ci` 与 `npm run build`、Compose 配置校验均一次通过，无新增失败项。迭代 4 开发阶段曾修复 3 个测试断言偏差（报表行数/索引预期、结算重开重复 stub、分页夹取页码预期），已在提交 `8259808` 中修正并在本轮复测通过。

## 4. 已知问题与限制

1. **Node 引擎告警**：`node:20-alpine` 下 `npm ci` 对 `@vueuse/core@15.0.0`、`@vueuse/metadata@15.0.0`、`@vueuse/shared@15.0.0` 提示 `EBADENGINE`（要求 Node >= 22）；当前安装与构建均成功，建议后续将前端基础镜像升级至 `node:22-alpine` 并复测。
2. **前端主包体积**：主 chunk 约 1.08 MB（gzip 356.94 kB），超过 Vite 500 kB 警告阈值，未在本迭代做代码分割优化。
3. **前端依赖版本**：本迭代未升级既有前端依赖，也未执行 `npm audit fix`，相关风险沿用迭代 3 结论，需后续统一升级窗口处理。
4. **端到端实库验证范围**：本步骤自测为容器内后端单元/切片测试（Mock 仓储/服务）与前端生产构建，并校验 Compose 配置；未在自测步骤启动完整 mysql/backend/frontend 栈做真实库与浏览器端到端复测。验收/演示阶段应按 `docs/demo-guide.md` 迭代 4 章节执行一键启动、Flyway V6 迁移、报表与导出、EWP 结算与锁定、重开及回归链路验证。
5. **性能演示脚本**：`scripts/perf/seed-10000-expenses.sql` 已在开发阶段于临时库验证可重复执行与按 `remark='perf-seed'` 清理，但未在本步骤对真实 `rd_budget` 库执行；演示后需按 README 清理演示数据。
6. **结算口径限制**：结算余额 `balance = budget_total + adjustment_total − actual_total`（不扣占用，可为负）；占用仅作为 `detail_json` 补充信息，不参与结算余额计算；无有效版本时预算类金额按 0 处理。

## 5. 结论

迭代 4 后端 15 个测试类共 116 项测试（较迭代 3 的 46 项净增 70 项）全部通过，覆盖四维预算执行报表指标与筛选、Excel 导出内容与格式、EWP 结算全流程与重开、结算锁定 409 及既有迭代 1~3 全量回归；前端在 Docker Node 环境 `npm ci` 与 `npm run build` 成功；`docker compose config -q` 通过。已知问题均为非阻塞限制，可进入验收阶段并在验收环境按演示指南完成实库端到端确认。
