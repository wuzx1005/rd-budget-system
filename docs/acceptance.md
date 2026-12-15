# 迭代 4 验收报告（四维报表、Excel 导出、EWP 结算与整体交付，FR-05 + 全量回归）

- 迭代：第 4/4 轮　四维报表、Excel 导出、EWP 结算与整体交付（FR-05 + 全量回归）
- 分支：`main`　仓库：`wuzx1005/rd-budget-system`
- 验收日期：2026-12-15
- 代码基线：`19a3c45`（迭代 4 设计提交），功能与自测基线 `4ba4011`

## 1. 提交记录

| 提交 | 说明 |
| --- | --- |
| `19a3c45` | `feat: add design docs`（`docs/design.md` 追加迭代 4 第 15 章，设计步交付） |
| `9eb2262` | **M1** `feat: budget execution report with excel export`（四维报表 API、执行率/阈值/高亮、Apache POI Excel 导出、报表页与前端 API、单测/MockMvc） |
| `8259808` | **M2** `feat: ewp settlement with budget lock`（Flyway V6、结算实体/仓储/服务/接口、项目状态扩展、结算锁 409、项目行锁、审计、结算页与明细 Drawer、项目表单状态扩展、测试） |
| `099799f` | **M3** `test: final regression report demo guide and api docs`（`README.md`、`docs/demo-guide.md` 迭代 4 章节、`docs/openapi.yaml`、性能造数脚本） |
| `4ba4011` | `test: add test report`（`docs/test-report.md` 迭代 4 自测报告） |
| 本次文档提交 | `docs: add iteration 4 acceptance report`（本报告） |

以上提交均已推送 `origin/main`。截至 `4ba4011` 相对设计基线 `19a3c45` 共改动 44 个文件，+6094 / −108 行。

## 2. 改动文件清单（相对 `19a3c45`）

### 2.1 后端 `backend/`（Spring Boot 3.3.5 / Java 21 / Maven）

- 数据库迁移：`src/main/resources/db/migration/V6__settlement.sql`（扩展项目状态注释、新建 `settlement` 表、`INSERT IGNORE` 兜底 `report.execution_rate_threshold=1.00`；V1~V5 未改动）
- 实体：`entity/Settlement.java`
- 仓储：`repository/SettlementRepository.java`（新增）；`repository/ProjectRepository.java`（新增悲观写锁查询 `findByProjectIdForUpdate` 与 EWP/结算状态查询）；`repository/BudgetBaselineRepository.java`、`repository/BudgetAdjustmentRepository.java`、`repository/ExpenseRequestRepository.java`（报表/结算维度汇总查询）
- DTO：`dto/ReportDtos.java`、`dto/SettlementDtos.java`（新增）；`dto/ProjectDtos.java`（返回新状态）
- 服务：
  - `service/ReportService.java`（四维筛选校验、项目×科目聚合、执行率 4 位 HALF_UP 与高亮判定、超支科目数、POI Excel 生成）
  - `service/SettlementService.java`（`ensureNotLocked` 结算锁、标记待结算、生成结算单与 14 科目明细快照、分页/详情、重开与审计、项目行锁）
  - `service/AppConfigService.java`（`report.execution_rate_threshold` 读取与默认/非法值回退）
  - `service/BudgetVersionService.java`、`service/BudgetAdjustmentService.java`、`service/ProjectService.java`（接入结算锁校验与状态约束）
- 接口：`controller/ReportController.java`（`GET /api/reports/budget-execution`、`GET /api/reports/budget-execution/export`）；`controller/SettlementController.java`（`GET /api/settlements/ewp-projects`、`POST /api/projects/{id}/mark-pending-settlement`、`POST /api/projects/{id}/settlements`、`GET /api/settlements`、`GET /api/settlements/{id}`、`POST /api/settlements/{id}/reopen`）
- 通用：`common/DomainConstants.java`（状态枚举/顺序/可编辑/可标记/结算锁/审计常量）
- 单元与切片测试（9 个文件）：
  - 新增：`ReportServiceTest`（10）、`SettlementServiceTest`（26）、`ReportControllerTest`（7）、`SettlementControllerTest`（15）、`SettlementLockControllerTest`（3）
  - 扩展：`AppConfigServiceTest`（+3）、`BudgetVersionServiceTest`（+2）、`BudgetAdjustmentServiceTest`（+2）、`ProjectServiceTest`（+2）

### 2.2 前端 `frontend/`（Vue 3 + Vite 5 + Element Plus）

- API：`src/api/reports.js`（报表查询、导出 Blob、文件名解析）、`src/api/settlements.js`；`src/api/http.js`（导出错误 Blob 解析与通用错误处理）
- 页面与组件：`src/views/BudgetExecutionReportView.vue`（四维筛选、汇总指标卡、明细表、`#E6A23C` 高亮、执行率空值「—」、导出 Excel）；`src/views/SettlementView.vue`（EWP 项目列表、标记待结算、生成结算单、结算单分页列表、重开）；`src/components/SettlementDetailDrawer.vue`（结算汇总与 14 科目明细）
- 路由/菜单/工具：`src/router/index.js`（`reports/execution`、`settlements` 路由与角色限制）、`src/constants/roles.js`（「执行报表」「EWP 结算」菜单）、`src/layouts/MainLayout.vue`（菜单高亮）、`src/utils/format.js`（状态标签与执行率格式化）、`src/views/ProjectFormView.vue`（状态选项含「进行中」，`待结算/已结算` 只读提示）

### 2.3 文档、配置与脚本

- `README.md`（迭代 1~4 概览、启动、迁移检查、演示与性能脚本、目录结构）
- `docs/demo-guide.md`（追加迭代 4 一键复现脚本与页面核对清单）
- `docs/openapi.yaml`（新增，OpenAPI 3.0.3，43 路径 / 51 操作 / 25 Schema，覆盖迭代 1~4 接口）
- `docs/test-report.md`（迭代 4 自测报告）
- `docs/acceptance.md`（本报告）
- `scripts/perf/seed-10000-expenses.sql`（单项目 10,000 条已支付核销费用造数脚本，`remark='perf-seed'`，附清理语句）

## 3. 启动与验证步骤

### 3.1 一键启动与迁移确认

```bash
docker compose up -d --build
docker compose ps
open http://localhost:8080
```

- 服务入口：前端 http://localhost:8080（Nginx 代理 `/api`）、后端 http://localhost:8081（健康检查 `GET /api/health`）、MySQL `localhost:33061`（库 `rd_budget`）。
- Flyway 启动时顺序执行 `V1__init.sql` ~ `V6__settlement.sql`（旧库只补执行 V6）：

```bash
docker compose logs backend | grep -i flyway
# 预期包含 "Migrating schema `rd_budget` to version 6 - settlement"

mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget \
  -e "SHOW TABLES LIKE 'settlement'; SHOW COLUMNS FROM project LIKE 'status'; SELECT config_key, config_value FROM app_config WHERE config_key='report.execution_rate_threshold';"
```

- 种子账号：`admin / admin123`（ADMIN）；`finance`、`finlead`、`applicant`、`pm`、`pmo`、`auditor` 密码均为 `123456`。
- 迭代 4 不预置预算/费用/结算种子数据（BR-01-5），演示数据按 `docs/demo-guide.md` 迭代 4 章节或页面创建；V1 已预置阈值配置，V6 使用 `INSERT IGNORE` 幂等兜底，可能产生重复键 WARN（预期，不影响迁移）。

### 3.2 功能验证路径（完整脚本见 `docs/demo-guide.md` 迭代 4 章节）

1. **报表与导出（AC-05-1、AC-05-2、AC-05-3）**：`finance` 为 R27001 录入公司承担基线 SAMPLE ¥100,000、TOOL_PROTO ¥10,000 并提交会审，`finlead` 批准；准备费用申请 SAMPLE ¥30,000 提交待审（占用）、SAMPLE ¥20,000 审批并支付核销、TOOL_PROTO ¥12,000 审批并支付核销；调用 `GET /api/reports/budget-execution?projectId=R27001&subjectCode=SAMPLE`，预期预算额 100000、调整累计 0、调整后预算 100000、占用 30000、已发生 20000、可用余额 50000、执行率 0.2000、超支标记否；查询 TOOL_PROTO 预期执行率 1.2000、`highlight=true`、`overBudgetSubjectCount=1`；调用 `GET /api/reports/budget-execution/export?projectId=R27001&subjectCode=TOOL_PROTO` 下载 `budget-execution-report-yyyyMMdd-HHmmss.xlsx`，核对 12 列表头、`#,##0.00` / `0.00%` 格式、`#E6A23C` 高亮填充及合计/超支科目数/阈值行。
2. **EWP 结算与锁定（AC-05-4、AC-05-5）**：ADMIN/PMO 将 R27001 当前节点更新为 `EWP`；`pmo` 调用 `POST /api/projects/R27001/mark-pending-settlement` 标记待结算；验证预算版本新建/保存/提交/审批/退回、预算调整创建/提交/审批/驳回及项目更新均返回 409 `SETTLEMENT_LOCKED`「项目已锁定结算，需先重开结算」；`pmo` 调用 `POST /api/projects/R27001/settlements` 生成结算单（201），预期 `budget_total=110000`、`adjustment_total=0`、`actual_total=32000`、`balance=78000`、`details` 覆盖 14 个科目；列表/详情正常，对 `/api/settlements/{id}` 执行 PUT/PATCH/DELETE 返回 405 `METHOD_NOT_ALLOWED`；调用 `POST /api/settlements/{id}/reopen`（可带 remark）后项目恢复 `status=进行中`，结算行保留且 `effective=false`，`audit_log` 存在 `SETTLEMENT_PENDING`、`SETTLEMENT_CREATE`、`SETTLEMENT_REOPEN` 记录。
3. **FR-01~FR-04 回归（AC-REG-1）**：重开后按 demo-guide 第 4 节抽查实时余额与不足软提示（SAMPLE 可用 ¥50,000，申请 ¥60,000 提交标记余额不足后作废）、预算版本录入与重复维度 400 `DUPLICATE_DIMENSION`、预算调整创建/提交/审批与审计检索、对账/CSV 等。
4. **性能演示（AC-NFR-6）**：按 demo-guide 第 5 节执行 `docker compose exec -T mysql mysql -uroot -proot123 rd_budget < scripts/perf/seed-10000-expenses.sql`（预期 `perf_seed_count=10000`），用 `curl -w '%{time_total}'` 计时 `GET /api/balances` 与 `GET /api/reports/budget-execution`，目标均 ≤ 3 秒；演示后用 `DELETE FROM expense_request WHERE remark='perf-seed';` 清理。

### 3.3 接口与页面入口

- 报表页：菜单「执行报表」→ `/reports/execution`（全部登录角色）；筛选项、汇总指标卡、明细表、高亮行、导出 Excel。
- 结算页：菜单「EWP 结算」→ `/settlements`（仅 ADMIN/PMO；其他角色 403 `FORBIDDEN` 且无菜单入口）。
- 接口冒烟示例：

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"pmo","password":"123456"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

curl -s "http://localhost:8081/api/reports/budget-execution?projectId=R27001&subjectCode=SAMPLE" \
  -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8081/api/settlements/ewp-projects" -H "Authorization: Bearer $TOKEN"
curl -s -X POST "http://localhost:8081/api/projects/R27001/mark-pending-settlement" \
  -H "Authorization: Bearer $TOKEN"
```

### 3.4 自测与构建验证摘要

详见 `docs/test-report.md` 与已交付证据：

- 后端 Docker `maven:3.9-eclipse-temurin-21` 执行 `mvn -B test`：**116/116 通过**（15 个测试类，`Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`）。
- 前端 Docker `node:20-alpine`：`npm ci --no-audit --no-fund` 与 `npm run build` 成功，产出 `BudgetExecutionReportView`、`SettlementView` 等 chunk（仅主包体积警告）。
- `docker compose config -q` 通过。
- 开发阶段静态校验：`docs/openapi.yaml` 经 YAML 解析成功（43 路径 / 51 操作 / 25 Schema，操作数与控制器映射 51 一致）；`scripts/perf/seed-10000-expenses.sql` 在临时库连续执行两次均写入 10000 条并可按 `remark='perf-seed'` 清理，临时库已删除。
- 本 dispatch 未启动完整 mysql/backend/frontend 栈执行真实库与浏览器端到端复测，也未实测 10,000 条数据下接口耗时；相关验收环境验证步骤已写入 `docs/demo-guide.md`，需人工验收时执行确认。

## 4. 功能对照需求清单

| 需求/AC | 实现位置 | 验证 | 状态 |
| --- | --- | --- | --- |
| BR-05-1 四维筛选可组合（项目/科目/阶段/月份） | `ReportService`/`ReportController` 四参数 AND 过滤；行粒度项目×科目；阶段/月份仅过滤基线切片；非法 400、项目/科目不存在 404 | `ReportServiceTest` 10 项、`ReportControllerTest` 7 项全绿 | 已实现（单测/MockMvc） |
| BR-05-2 执行率与阈值高亮 | `ReportService` 计算 `executionRate`（4 位 HALF_UP，adjustedBudget≤0 为 null）与 `highlight`；阈值读取 `app_config` 默认 1.00；前端 `BudgetExecutionReportView.vue` 使用 `#E6A23C` 高亮并显示「—」 | `computesMetricsSummaryHighlightAndSortsByProjectAndSubject`、`usesStrictGreaterThanThreshold`、`highlightsWhenAdjustedBudgetIsZeroOrNegativeAndIncurredIsPositive`、`AppConfigServiceTest` 阈值用例 | 已实现（单测验证；页面实库演示待人工验收） |
| BR-05-3 Excel 字段与格式一致 | `ReportService` 使用 POI 生成 `.xlsx`：工作表「预算执行报表」、标题、12 列表头、金额 `#,##0.00`、执行率 `0.00%` 或 `—`、超支标记、`#E6A23C` 填充、合计/超支科目数/阈值行、时间戳文件名 | `exportExcelUsesTimestampedFilenameAndEmptyWorkbook`、`buildExcelWritesHeadersFormatsHighlightAndSummaryRows`；`ReportControllerTest` 导出响应头断言 | 已实现（单测验证；下载文件待人工验收核对） |
| BR-05-4 EWP + 待结算生成结算单 | `V6__settlement.sql`、`SettlementService`/`SettlementController`：仅 EWP 可标记待结算、仅待结算可生成；`balance = budget_total + adjustment_total − actual_total`；`detail_json` 覆盖全部 14 科目；项目转已结算 | `SettlementServiceTest` 26 项、`SettlementControllerTest` 15 项全绿 | 已实现（单测/MockMvc；实库演示待人工验收） |
| BR-05-5 结算后锁定与重开 | `SettlementService.ensureNotLocked` 接入预算版本（创建/保存/提交/审批/退回）、预算调整（创建/提交/审批/驳回）与项目更新；统一 409 `SETTLEMENT_LOCKED`「项目已锁定结算，需先重开结算」；重开恢复 `进行中`、写 `SETTLEMENT_REOPEN` 审计、不修改结算行 | `SettlementServiceTest` 锁/重开用例、`SettlementLockControllerTest` 3 项、`BudgetVersionServiceTest`、`BudgetAdjustmentServiceTest`、`ProjectServiceTest` 扩展用例全绿 | 已实现（单测/MockMvc） |
| 报表行包含规则、排序与空结果 | 存在基线切片或非零调整/占用/已发生才返回；按 `projectId ASC, subjectCode ASC` 排序；无数据返回空数组与零汇总 | `includesNonZeroRowsAndSkipsZeroOnlyRows`、`returnsEmptyItemsAndZeroSummaryWhenNoRows`、`appliesCombinableFiltersToBaselineOnlyAndTrimsInputs` | 已实现（单测验证） |
| 结算单只追加 | 不提供 PUT/PATCH/DELETE 结算接口与页面编辑/删除入口；未映射方法统一 405 `METHOD_NOT_ALLOWED` | `SettlementControllerTest.settlementRecordsAreReadOnlyAndRejectUpdateDeleteMethods` | 已实现（MockMvc 验证） |
| 结算列表/详情/生效标记/重开校验 | 分页默认 page=1、size=10 并夹取 1~100；`effective` 仅项目已结算且为最新结算单；重开说明 0~500 字；非生效/非已结算/非最新 409 | `SettlementServiceTest` 列表/详情/重开用例全绿 | 已实现（单测验证） |
| 角色权限 | 报表查询/导出全部登录角色；结算接口与页面仅 ADMIN/PMO，其他 403 `FORBIDDEN` | `ReportControllerTest` 鉴权用例、`SettlementControllerTest` 权限矩阵用例；前端路由/菜单角色限制 | 已实现（MockMvc + 路由检查） |
| 审计留痕 | `SETTLEMENT_PENDING`、`SETTLEMENT_CREATE`、`SETTLEMENT_REOPEN` 写入 `audit_log`，重开含 remark | `SettlementServiceTest` 审计断言；demo-guide 审计 SQL 查询 | 已实现（单测验证） |
| 并发与幂等 | 标记待结算/生成/重开在事务内对项目行 `SELECT ... FOR UPDATE` 悲观写锁并锁内重读状态，重复生成 409 | `ProjectRepository.findByProjectIdForUpdate`；`SettlementService` 事务与锁调用；单测验证状态校验路径 | 已实现（并发实库场景待验收环境复核） |
| AC-05-1 R27001 + SAMPLE 筛选与数值 | 报表口径与迭代 3 余额一致：预算 100000、占用 30000、已发生 20000、可用 50000、执行率 0.2000 | 单测口径与筛选；demo-guide 第 2.3 节一键脚本 | 已实现（单测验证；实库数值待演示确认） |
| AC-05-2 Excel 导出格式正确 | POI 样式与文件名约定；12 列与页面一致 | `buildExcelWritesHeadersFormatsHighlightAndSummaryRows`；demo-guide 第 2.5 节导出校验 | 已实现（单测验证；文件打开核对待人工验收） |
| AC-05-3 TOOL_PROTO 执行率 120% 高亮 | 执行率 1.2000、`highlight=true`、`overBudgetSubjectCount=1`；页面与 Excel `#E6A23C` | `usesStrictGreaterThanThreshold`、`computesMetricsSummaryHighlightAndSortsByProjectAndSubject`；demo-guide 第 2.4 节 | 已实现（单测验证；页面/Excel 目视待人工验收） |
| AC-05-4 EWP 置节点、待结算、生成结算单与 14 科目明细 | 标记待结算 → 生成结算单（预算 110000、实际 32000、结余 78000）；`detail_json` 全 14 科目 | `createSettlementSnapshotsTotalsDetailsUpdatesStatusAndAudits` 等单测；demo-guide 第 3 节 | 已实现（单测验证；实库演示待人工验收） |
| AC-05-5 结算后锁定 409 与重开留痕恢复可调整 | 锁定写接口返回 409 约定文案；重开恢复 `进行中` 并写审计；重开后调整可再次创建 | `SettlementLockControllerTest`、`SettlementServiceTest`、`BudgetAdjustmentServiceTest`；demo-guide 第 3.3/3.6/4 节 | 已实现（单测/MockMvc 验证；重开后调整实库链路待人工验收） |
| AC-REG-1 FR-01~FR-04 回归 | 迭代 1~3 既有 46 项测试保留并通过；迭代 4 仅在预算/调整/项目写入口增加锁校验 | 全量 `mvn test` 116/116 通过；demo-guide 第 4 节回归抽查脚本 | 部分验证（单测全绿；实库页面回归待验收环境执行） |
| AC-NFR-6 1 万条费用申请查询 ≤ 3 秒 | 报表/余额使用集合聚合 SQL 与既有索引；提供 `scripts/perf/seed-10000-expenses.sql`（含清理 SQL） | 脚本在临时库连续执行两次均写入 10000 条并清理成功；实测 `curl` 耗时待验收环境按 demo-guide 第 5 节记录 | 脚本已交付并验证可执行；性能实测待人工验收环境执行 |
| 整体交付文档 | `README.md`、`docs/demo-guide.md`、`docs/openapi.yaml`、`docs/test-report.md`、`docs/acceptance.md` | OpenAPI YAML 解析成功（43 路径/51 操作/25 Schema，操作数与控制器 51 一致）；README/demo-guide 已评审 | 已实现 |

## 5. 假设

1. 项目状态扩展为 `未立项/立项中/立项完成/开发中/进行中/已结项/待结算/已结算`；`进行中` 可在项目编辑中手动选择，`待结算/已结算` 仅由结算接口写入（手动 PUT 返回 400）；`待结算/已结算` 时项目更新返回 409 `SETTLEMENT_LOCKED`。
2. 标记待结算要求 `current_node=EWP` 且 `status ∈ {立项完成, 开发中, 进行中}`；当前节点通过既有项目编辑（ADMIN、PMO）设为 `EWP`，不新增专门接口，不修改 R27001 种子节点。
3. 报表行粒度为项目×科目；`phase/month` 筛选仅作用于有效版本基线切片，调整累计、占用、已发生为科目级全量；不传阶段/月份时与迭代 3 余额口径一致。
4. 执行率 = 已发生 ÷ 调整后预算，4 位小数 HALF_UP；调整后预算 ≤ 0 时执行率为 null，且已发生 > 0 时高亮；高亮判定严格大于阈值；阈值实时读取，缺失/非法/≤0 回退 `1.00`；超支科目数按 `highlight=true` 的行数统计。
5. Excel 12 列与页面一致，金额 `#,##0.00`、执行率 `0.00%`、高亮整行填充 `#E6A23C`、下方附合计/超支科目数/阈值行；文件名 `budget-execution-report-yyyyMMdd-HHmmss.xlsx`。
6. 结算口径：`budget_total` 为有效版本公司承担基线全量合计，`adjustment_total` 为已批准调整合计，`actual_total` 为已支付核销合计，`balance = budget_total + adjustment_total − actual_total`（不扣占用，可为负）；`detail_json` 覆盖全部 14 科目，占用仅补充展示；客户承担不纳入；无有效版本时预算类金额按 0。
7. 结算锁定仅覆盖预算版本写接口、预算调整写接口（含调整组操作）与项目编辑；费用申请接口不锁定（便于处理在途费用），读接口、余额、对账、报表、审计、结算读均不受影响。
8. 结算单 append-only；重开不修改 `settlement` 行，只将项目状态恢复为 `进行中` 并写 `SETTLEMENT_REOPEN` 审计；重开 remark 可选（0~500 字）；`effective=true` 仅限项目 `已结算` 且为最新结算单；仅当前生效结算单可重开；重开后可生成新结算单，历史保留。
9. 标记待结算、生成结算单、重开均在事务内对项目行加悲观写锁；重复生成/并发后到事务返回 409 `INVALID_STATUS_TRANSITION`。
10. 权限：报表查询/导出对全部登录角色开放；结算页面与接口仅 ADMIN、PMO（前端路由/菜单与后端 `@PreAuthorize` 双重保证）。
11. 性能造数脚本可重复执行（先按 `remark='perf-seed'` 清理再插入 10,000 条已支付核销记录，附清理 SQL）；实际耗时需在验收容器环境按 demo-guide 记录，不在本 dispatch 伪造实测值。
12. 不新增预算/费用/结算种子金额（BR-01-5）；不修改 V1~V5 迁移；不做真实支付/会计核算、外部系统对接、移动端。

## 6. 遗留问题与限制

1. **端到端实库与浏览器验收待执行**：本 dispatch 的验证为容器内后端 116 项单测/MockMvc、前端生产构建、`docker compose config -q`、OpenAPI 静态校验与性能种子脚本临时库验证；未启动完整 mysql/backend/frontend 栈做真实库 Flyway V6、接口联调与无头浏览器页面冒烟。请人工验收时按 `docs/demo-guide.md` 迭代 4 章节执行并确认页面显示、Excel 文件与 409/405 行为。
2. **AC-NFR-6 性能实测未记录**：10,000 条费用造数脚本可执行性与清理已在临时库验证，但真实容器环境 `GET /api/balances`、`GET /api/reports/budget-execution` 的 `curl` 实测耗时尚未采集；需按 demo-guide 第 5 节执行并记录至验收记录/测试报告。
3. **Node 引擎告警**：`node:20-alpine` 下 `npm ci` 对 `@vueuse/*@15.0.0` 提示 `EBADENGINE`（要求 Node >= 22），当前构建成功；建议后续升级前端基础镜像至 `node:22-alpine` 并复测。
4. **前端主包体积**：主 chunk 约 1.08 MB（gzip 356.94 kB），超过 Vite 500 kB 警告阈值，本迭代未做代码分割优化。
5. **前端依赖审计**：本迭代未升级既有前端依赖，也未执行 `npm audit fix`，沿用迭代 3 依赖风险，需后续统一升级窗口处理。
6. **Flyway V6 幂等告警**：V1 已预置 `report.execution_rate_threshold`，V6 使用 `INSERT IGNORE` 兜底，旧库/新库执行可能出现重复键 WARN（预期行为，不影响迁移成功）；V1~V5 未改动。
7. **结算与费用边界**：结算余额不扣占用、费用申请接口不受结算锁定，均为设计 15.13 明确取舍；若后续业务要求结算后禁止新增费用或结算扣减占用，需另行变更。
8. **演示数据清理**：性能演示会向 R27001 写入 10,000 条 `remark='perf-seed'` 记录，演示后须执行 `DELETE FROM expense_request WHERE remark='perf-seed';`，避免污染后续验收/使用数据；演示脚本会修改 R27001 节点/状态与费用数据，建议在演示库执行。

## 7. 结论

迭代 4 范围（四维预算执行报表与 Excel 导出、执行率阈值高亮、EWP 待结算/结算单/锁定/重开与审计、前端报表页与结算页、V6 迁移、全量回归与交付文档）已按 `docs/design.md` 第 15 章实现并推送 `main`。后端 15 个测试类 116 项测试全部通过，前端 `npm ci` 与 `npm run build` 成功，Compose 配置与 OpenAPI 校验通过，性能造数脚本可执行并支持清理。已列明待人工验收环境执行的端到端演示与性能计时项。现提交人工验收批准。
