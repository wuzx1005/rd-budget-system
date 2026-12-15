# 迭代 3 验收报告（费用申请 + 实时余额 + 余额不足软提示与两条补救路径，FR-02 / FR-03）

- 迭代：第 3/4 轮　费用申请 + 实时余额 + 余额不足软提示与两条补救路径（FR-02 / FR-03）
- 分支：`main`　仓库：`wuzx1005/rd-budget-system`
- 验收日期：2026-12-15
- 代码基线：`0fef8c6`（迭代 3 设计提交）

## 1. 提交记录

| 提交 | 说明 |
| --- | --- |
| `0fef8c6` | `feat: add design docs`（`docs/design.md` 追加迭代 3 第 14 章，设计步交付） |
| `4f2a5c5` | **功能实现** `feat: 费用申请与实时余额软提示及补救路径`（43 个文件，+3887 / −62；包含 V5 迁移、费用申请状态机与占用/核销、实时余额口径与下钻、余额组件/不足 Dialog/两条补救路径预填、硬拦截开关、`balance_lock` 行锁与并发一致性、审计、单元测试、前端页面/路由/菜单） |
| `08e1830` | `test: add test report`（`docs/test-report.md` 迭代 3 自测报告） |
| 本次文档提交 | `docs: add iteration 3 acceptance report`（本报告与 `docs/demo-guide.md` 迭代 3 演示指引） |

> 说明：本迭代里程碑 M1（申请流程与占用/核销）、M2（余额组件与软提示两路径）、M3（并发行锁与余额下钻）内容均已完成并在同一功能提交 `4f2a5c5` 中提交推送（未拆分为三次业务提交）；后续自测与验收文档分别独立提交。

## 2. 改动文件清单（相对 `0fef8c6`）

### 2.1 后端 `backend/`（Spring Boot 3.3.5 / Java 21 / Maven）

- 数据库迁移：`src/main/resources/db/migration/V5__expense_request.sql`（新建 `expense_request` 与 `balance_lock` 表、索引/外键，`INSERT IGNORE` 兜底 `balance.hard_block_enabled=false`；V1–V4 未改动）
- 实体：`entity/ExpenseRequest.java`、`entity/BalanceLock.java`
- 仓储：`repository/ExpenseRequestRepository.java`（按项目+科目+状态汇总/明细/下钻查询）、`repository/BalanceLockRepository.java`（`INSERT IGNORE` 独立事务建行 + `SELECT ... FOR UPDATE` 行锁）、`repository/BudgetBaselineRepository.java`（新增有效基线公司承担汇总）、`repository/BudgetAdjustmentRepository.java`（新增已批准调整 delta 汇总）
- DTO：`dto/BalanceDtos.java`（余额三要素/超支/项目余额/下钻明细）、`dto/ConfigDtos.java`（硬拦截开关读写）、`dto/ExpenseDtos.java`（申请请求/审批意见/列表/详情含余额、缺口与硬拦截状态）
- 服务：
  - `service/ExpenseRequestService.java`（新建/更新草稿、提交、批准、驳回、作废、支付核销、查询与详情、权限与归属校验、审计、`balance_lock` 行锁与 `READ_COMMITTED` 锁内重算）
  - `service/BalanceService.java`（调整后预算 = 有效版本公司承担基线 + Σ已批准调整 delta；占用 = 提交待审 + 审批通过占用；已发生 = 已支付核销；可用 = 调整后预算 − 占用 − 已发生；超支与下钻）
  - `service/AppConfigService.java`（硬拦截开关读取/切换与 `CONFIG_UPDATE` 审计）
  - `service/ReconciliationService.java`（对账视图/CSV 接入占用与已发生）、`service/DashboardService.java`（首页统计统一余额口径）
  - `service/BudgetAdjustmentService.java`（APPLICANT 仅本人操作与详情归属校验）
- 接口：`controller/ExpenseRequestController.java`（列表/创建/详情/更新/提交/批准/驳回/作废/支付核销）、`controller/BalanceController.java`（新增下钻接口）、`controller/ConfigController.java`（GET/PUT `/api/configs/balance-hard-block`）、`controller/BudgetAdjustmentController.java`（调整创建/提交/列表/详情/基线权限扩展至 APPLICANT、FIN_LEAD）
- 通用与安全：`common/DomainConstants.java`（费用状态/占用状态/不足标签/审计常量）、`security/CurrentUser.java`（`isApplicantOnly()` 等）
- 单元测试：
  - 新增 `src/test/java/com/rdbudget/service/ExpenseRequestServiceTest.java`（10 项）
  - 新增 `src/test/java/com/rdbudget/service/AppConfigServiceTest.java`（3 项）
  - 扩展 `src/test/java/com/rdbudget/service/BalanceServiceTest.java`（4 项）
  - 扩展 `src/test/java/com/rdbudget/service/ReconciliationServiceTest.java`（6 项，含费用扣减新增 1 项）

### 2.2 前端 `frontend/`（Vue 3 + Vite 5 + Element Plus）

- API：`src/api/balances.js`、`src/api/configs.js`、`src/api/expenses.js`
- 组件：`src/components/BalancePanel.vue`（三要素卡片、负数红色与「已超支 ¥X」）、`src/components/InsufficientBalanceDialog.vue`（余额不足 Dialog，四要素 + 两条补救路径 + 软提示继续提交/硬拦截取消）、`src/components/BalanceDrilldownDrawer.vue`（占用明细/核销明细 Drawer）
- 页面：
  - `src/views/ExpenseRequestView.vue`（费用申请列表、筛选、编辑/提交/作废、状态与不足标签）
  - `src/views/ExpenseFormView.vue`（新建/编辑提交页：项目/科目选择、顶部余额组件、ADMIN 硬拦截开关、部门预填、不足 Dialog、补救跳转）
  - `src/views/ExpenseDetailView.vue`（申请详情、余额组件、黄色 Alert 缺口与补救链接、作废）
  - `src/views/ExpenseApprovalView.vue`（审批列表、筛选、余额不足标签）
  - `src/views/ExpenseApprovalDetailView.vue`（审批详情、顶部余额组件、缺口 Alert 与两入口、批准/驳回/支付核销、AUDITOR 只读）
  - `src/views/BudgetAdjustmentView.vue`（支持 `projectId` / `tab` / `toSubjectCode` / `subjectCode` 预填，不预填金额与原因）
- 路由/菜单/布局/工具：`src/router/index.js`（新增费用相关路由，调整申请路由角色扩展至 APPLICANT、FIN_LEAD）、`src/constants/roles.js`（新增「费用申请」「费用审批」菜单）、`src/layouts/MainLayout.vue`（菜单高亮）、`src/utils/format.js`（状态与不足标签）、`src/utils/remediation.js`（两条补救路径 query 契约）

### 2.3 文档 `docs/`

- `docs/test-report.md`（迭代 3 自测报告，已提交 `08e1830`）
- `docs/acceptance.md`（本报告）、`docs/demo-guide.md`（追加迭代 3 演示指引）

## 3. 启动与验证步骤

### 3.1 一键启动

```bash
docker compose up -d --build
docker compose ps
open http://localhost:8080
```

- 服务入口：前端 http://localhost:8080（Nginx 代理 `/api`）、后端 http://localhost:8081（健康检查 `GET /api/health`）、MySQL `localhost:33061`（库 `rd_budget`）；
- Flyway 启动时顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql`、`V4__budget_adjustment.sql`、`V5__expense_request.sql`（旧库只补执行 V5）；
- 确认迁移与表结构：

```bash
docker compose logs backend | grep -i flyway
# 预期包含 "Migrating schema `rd_budget` to version 5 - expense request"

mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget \
  -e "SHOW TABLES LIKE 'expense_request'; SHOW TABLES LIKE 'balance_lock'; SHOW INDEX FROM expense_request; SELECT config_key, config_value FROM app_config WHERE config_key='balance.hard_block_enabled';"
```

- 种子账号：`admin / admin123`（ADMIN）；`finance`、`finlead`、`applicant`、`pm`、`pmo`、`auditor` 密码均为 `123456`；
- 迭代 3 不新增账号/科目/预算种子数据：`expense_request`、`balance_lock` 初始为空，演示数据经页面或接口产生。

### 3.2 功能验证路径（详见 `docs/demo-guide.md` 迭代 3 章节）

1. 准备基线：`finance` 为 R27001 的 SAMPLE（样机）录入公司承担基线 ¥100,000 并提交会审，`finlead` 批准；
2. **AC-02-1/02-4**：`applicant` 提交 ¥30,000（部门自动预填归口部门）→ `finlead` 批准（占用 30,000）；再提交 ¥20,000 → 批准并「支付核销」（已发生 20,000）；此时提交页 R27001 + SAMPLE 显示 预算额 ¥100,000 / 已占用+已发生 ¥50,000 / 可用余额 ¥50,000；
3. **AC-02-2**：在提交页切换项目/科目，余额即时刷新且不串显；
4. **AC-03-1/03-2/03-3**：新建 R27001 + SAMPLE 申请 ¥60,000 点提交 → 弹出「科目余额不足」Dialog，显示科目/可用余额 ¥50,000/申请额 ¥60,000/缺口 ¥10,000（红色），两按钮「科目调剂」「预算变更」可见可点：
   - 科目调剂 → `/budgets/adjustments?tab=科目调剂&projectId=R27001&toSubjectCode=SAMPLE`，转入科目预填 SAMPLE；
   - 预算变更 → `/budgets/adjustments?tab=预算变更&projectId=R27001&subjectCode=SAMPLE`，科目预填 SAMPLE；
   - 点「暂不处理，继续提交」→ 提交成功，列表/详情/审批页显示橙色标签「余额不足-待补救」；
5. **AC-03-4**：`finlead` 打开该申请的审批页，顶部 BalancePanel 与提交页口径一致（可用余额转负并标「已超支 ¥10,000」），黄色 Alert 显示科目/可用余额（不含本申请）¥50,000/申请额 ¥60,000/缺口 ¥10,000 及两条补救链接；`auditor` 只读无操作按钮；
6. **AC-02-5**：为并发验证，`finlead` 驳回上述 ¥60,000 申请（驳回原因必填），占用释放、可用回退 ¥50,000；两个会话对同项目同科目各提交 ¥40,000（余额仅够一笔）→ 两笔均成功入账，占用合计 ¥80,000、可用余额 −¥30,000，后提交一笔被标记「余额不足-待补救」，无丢失更新；
7. **AC-03-5**：`admin` 在提交页顶部（或 `PUT /api/configs/balance-hard-block`）开启硬拦截 → 不足申请提交时 Dialog 隐藏「暂不处理，继续提交」仅保留两条补救路径与「取消」，直接调用提交接口返回 409 `BALANCE_INSUFFICIENT` 且申请保持草稿；切回关闭后恢复软提示；
8. **审计与下钻**：页面余额卡片点击打开下钻 Drawer 查看占用明细（提交待审 + 审批通过占用）与核销明细（已支付核销）；`audit_log` 记录 `EXPENSE_CREATE`、`EXPENSE_UPDATE`、`EXPENSE_SUBMIT`、`EXPENSE_APPROVE`、`EXPENSE_REJECT`、`EXPENSE_VOID`、`EXPENSE_PAY`、`CONFIG_UPDATE`。

### 3.3 接口冒烟示例

```bash
# 登录（其他演示账号密码 123456；admin 为 admin123）
APP_TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"applicant","password":"123456"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
LEAD_TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"finlead","password":"123456"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
ADMIN_TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

# 实时余额三要素与下钻
curl -s "http://localhost:8081/api/balances?projectId=R27001&subjectCode=SAMPLE" -H "Authorization: Bearer $APP_TOKEN"
curl -s "http://localhost:8081/api/balances/drilldown?projectId=R27001&subjectCode=SAMPLE" -H "Authorization: Bearer $APP_TOKEN"

# 创建草稿 → 提交 → 审批通过 → 支付核销
curl -s -X POST http://localhost:8081/api/expense-requests -H "Authorization: Bearer $APP_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"projectId":"R27001","subjectCode":"SAMPLE","amount":30000,"dept":"研发部","remark":"样机费用"}'
curl -s -X POST http://localhost:8081/api/expense-requests/1/submit -H "Authorization: Bearer $APP_TOKEN"
curl -s -X POST http://localhost:8081/api/expense-requests/1/approve -H "Authorization: Bearer $LEAD_TOKEN"
curl -s -X POST http://localhost:8081/api/expense-requests/1/pay -H "Authorization: Bearer $LEAD_TOKEN"

# 驳回/作废（释放占用）；驳回原因必填
curl -s -X POST http://localhost:8081/api/expense-requests/2/reject -H "Authorization: Bearer $LEAD_TOKEN" \
  -H 'Content-Type: application/json' -d '{"remark":"预算不足，暂缓"}'

# 硬拦截开关（读取所有登录角色，更新仅 ADMIN）
curl -s http://localhost:8081/api/configs/balance-hard-block -H "Authorization: Bearer $APP_TOKEN"
curl -s -X PUT http://localhost:8081/api/configs/balance-hard-block -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' -d '{"enabled":true}'
```

硬拦截开启时，对不足申请调用 `POST /api/expense-requests/{id}/submit` 返回 HTTP 409，`code=BALANCE_INSUFFICIENT`，消息含缺口金额；软模式提交返回 `status=提交待审`、`insufficientFlag=true`、`insufficientLabel=余额不足-待补救`。

### 3.4 自测结果摘要

详见 `docs/test-report.md`：

- 后端容器 `mvn -B test`：**46/46 通过**（迭代 3 新增/更新 23 项 + 迭代 1/2 回归 23 项）；
- 前端 Docker `node:20-alpine`：`npm ci` 与 `npm run build` 成功，产出费用申请/审批/余额组件等全部 chunk；
- 容器真库 API 校验：**83/83 通过**（全新 MySQL 8.0 + Flyway V1–V5 + 后端 jar + Nginx 前端镜像）；
- 无头 Chrome UI 冒烟：**29/29 通过**（提交页/审批页余额、软硬提示、补救预填跳转、下钻、开关、角色权限与只读）；
- `docker compose config -q` 通过。

## 4. 功能对照需求清单

| 需求/AC | 实现位置 | 验证 | 状态 |
| --- | --- | --- | --- |
| BR-02-1 提交页选项目+科目即时刷新余额，审批页顶部展示 | `ExpenseFormView.vue` 项目/科目 `@change` 调 `GET /api/balances`（请求序号丢弃过期响应）；`ExpenseApprovalDetailView.vue` 顶部 `BalancePanel` | UI 冒烟提交页/审批页三要素断言；API #17 校验 | 已实现 |
| BR-02-2 按项目+科目汇总，可下钻构成明细 | `BalanceService.getBalance/drilldown`；`GET /api/balances`、`GET /api/balances/drilldown`；`BalanceDrilldownDrawer.vue` | `BalanceServiceTest.drilldownListsOccupiedAndIncurredItems`；API 下钻断言；UI 下钻截图 | 已实现 |
| BR-02-3 余额为负红色并标「已超支 ¥X」 | `BalancePanel.vue`（`.negative` 与 `el-tag type="danger"`）；`BalanceDto.overSpent/overSpentFlag` | `flagsOverSpentWhenAvailableNegative`；UI 截图 `ui-expense-detail-insufficient.png` | 已实现 |
| BR-02-4 提交占用；驳回/作废释放；支付核销后占用转已发生 | `ExpenseRequestService.submit/approve/reject/voidRequest/pay`；`BalanceService` 占用与已发生聚合状态 | `ExpenseRequestServiceTest` 全状态机用例；API 链路断言 | 已实现 |
| BR-02-5 实时计算无缓存，并发加行锁 | `BalanceService` 实时 SQL 聚合；`ExpenseRequestService` 状态流转 `@Transactional(isolation=READ_COMMITTED)` + `BalanceLockRepository.ensureLockRow`（`INSERT IGNORE` REQUIRES_NEW）+ `lockForUpdate`（`SELECT ... FOR UPDATE`）并在锁内刷新申请/重算余额 | 单测 `submitSoftMarksInsufficientAndAuditsGap` 验证加锁调用；容器双会话并发验证（硬拦截 1×200 + 1×409；软模式 2×200 且第二笔不足、占用 8000、可用 −3000、无丢失更新） | 已实现 |
| BR-03-1 默认软提示不阻断；提交页与审批页均提示 | `InsufficientBalanceDialog.vue`（软模式保留「暂不处理，继续提交」）；`ExpenseApprovalDetailView.vue` 黄色 Alert；硬拦截默认 `false` | UI 冒烟软提示提交成功；API 软模式不足提交 200 + 不足标记 | 已实现 |
| BR-03-2 提示含科目、可用余额、申请额、缺口 | Dialog 展示 科目名（编码）/可用余额/本次申请额/缺口红色；审批 Alert 按 `availableExcludingSelf` 展示四要素 | UI 冒烟 Dialog/Alert 文案与数值断言（AC-03-1 缺口 ¥10,000） | 已实现 |
| BR-03-3 两按钮分别跳转调剂/变更表单并预填项目/科目 | `utils/remediation.js`；`InsufficientBalanceDialog` / `ExpenseApprovalDetailView` 链接；`BudgetAdjustmentView.applyQueryPrefill`；调整相关路由/接口权限扩展至 APPLICANT、FIN_LEAD | 单测/路由检查；UI 冒烟两按钮跳转并断言项目与科目预填 | 已实现 |
| BR-03-4 不足申请标「余额不足-待补救」 | `DomainConstants.EXPENSE_INSUFFICIENT_LABEL`；`format.js`；申请列表/详情/审批列表/审批详情橙色标签 | API 断言 `insufficientFlag`/`insufficientLabel`；UI 冒烟详情标签 | 已实现 |
| BR-03-5 硬拦截开关默认关闭，开启后不足拒绝提交 | `app_config` V1 种入 + V5 `INSERT IGNORE`；`AppConfigService.balanceHardBlock/setHardBlockEnabled`；`ConfigController` GET/PUT；`ExpenseFormView` ADMIN 开关 | `AppConfigServiceTest` 3 项；API 开关切换与 409 断言；UI 冒烟开关切换与 Dialog 按钮变化 | 已实现 |
| AC-02-1 样机 100,000 / 占用 30,000 / 已发生 20,000 → 可用 50,000 | `BalanceService` 口径；提交页顶部 `BalancePanel` | `combinesCompanyBaselineApprovedDeltaAndExpenseSums`；API 演示链路断言；UI 冒烟显示 100,000/50,000/50,000 | 已实现 |
| AC-02-2 切换项目/科目即时刷新不串显 | `ExpenseFormView` 监听清空旧余额、加载态与请求序号；失败可重试 | UI 冒烟切换科目断言余额更新；API 分科目独立聚合 | 已实现 |
| AC-02-3 审批页三要素与提交页一致 | 审批详情复用 `BalanceService` 口径与 `BalancePanel` | API 余额与详情 `balance` 一致断言；UI 冒烟两页对比 | 已实现 |
| AC-02-4 提交后占用增加；驳回后释放、余额回退 | `ExpenseRequestService.submit/approve/reject/voidRequest` 状态流转与占用聚合 | `approveMovesPendingToOccupied`、`rejectRequiresRemarkThenReleasesOccupancy`、`voidAllowsOccupiedAndRejectsPaid`；API 断言 | 已实现 |
| AC-02-5 两笔并发余额仅够一笔：均正确入账、无丢失更新，第二笔余额转负并提示 | `balance_lock` 行锁串行化 + `READ_COMMITTED` 锁内重读余额与申请；软模式落库并置 `insufficient_flag=true` | 全新容器双会话并发校验（软模式两笔 200、占用正确、可用转负且第二笔标记不足；硬拦截 1×200+1×409） | 已实现 |
| AC-03-1 可用 50,000、申请 60,000 → 缺口 10,000 | `gap = max(0, amount − available)`（提交前预检）与详情按 `availableExcludingSelf` 计算 | `detailComputesAvailableExcludingSelfAndGap`；UI 冒烟 Dialog/Alert 缺口 ¥10,000 | 已实现 |
| AC-03-2 两按钮可见可点，跳转对应表单并预填项目/科目 | `remediation.js` query 契约；`BudgetAdjustmentView` 预填逻辑与权限 | UI 冒烟点击两按钮后断言 tab/项目/科目预填 | 已实现 |
| AC-03-3 不足仍提交成功，标记「余额不足-待补救」 | 软模式提交保持 `提交待审` 并写 `insufficient_flag=1`；前后端标签展示 | `submitSoftMarksInsufficientAndAuditsGap`；API/UI 冒烟提交成功且标签正确 | 已实现 |
| AC-03-4 审批页同样显示提示与两入口 | `ExpenseApprovalDetailView` 顶部余额 + 缺口 Alert（`insufficientFlag` 或实时 `gap>0` 展示）+ 两链接 | UI 冒烟 FIN_LEAD 审批页 Alert 与跳转断言、AUDITOR 只读 | 已实现 |
| AC-03-5 切换硬拦截开关行为随之变化（默认关闭） | `ConfigController`/`AppConfigService` + 提交页 ADMIN 开关；开启时 Dialog 隐藏继续提交、后端 409；关闭恢复 | `AppConfigServiceTest`；API 409 与开关读写断言；UI 开关切换断言 | 已实现 |
| 余额口径与迭代 2 调整后预算一致 | 调整后预算 = 有效版本（已批准/已冻结）公司承担基线 + Σ已批准调整 delta；客户承担仅展示；对账视图/CSV、首页、下钻统一口径 | `combinesCompanyBaselineApprovedDeltaAndExpenseSums`、`reconciliationCombinesCompanyBaselineWithApprovedDeltas`、`reconciliationDeductsOccupiedAndIncurredExpenseAmounts`；API 调整审批后余额联动断言 | 已实现 |
| 状态机与终态 | 草稿→提交待审→审批通过占用→已支付核销；提交待审→已驳回；草稿/提交待审/审批通过占用→已作废；终态拒绝再次流转 | `ExpenseRequestServiceTest` 状态机/非法迁移用例；API 状态校验断言 | 已实现 |
| 权限矩阵与申请人隔离 | ADMIN/APPLICANT 创建/编辑/提交/作废（APPLICANT 仅本人）；ADMIN/FIN_LEAD 批准/驳回/支付核销；ADMIN/APPLICANT/FIN_LEAD/AUDITOR 查看；FINANCE/PM/PMO 无权限；AUDITOR 只读 | API 角色权限矩阵断言与 APPLICANT 越权 403；UI 菜单按角色显隐与 AUDITOR 只读 | 已实现 |
| 关键动作审计 | `ExpenseRequestService` 写 `EXPENSE_CREATE/UPDATE/SUBMIT/APPROVE/REJECT/VOID/PAY`；`AppConfigService` 写 `CONFIG_UPDATE` | 单测审计断言；API 校验 `audit_log` 记录计数 | 已实现 |
| 金额合法性 | 后端校验 `amount > 0`、最多两位小数；前端表单同步校验；非法返回 400 `EXPENSE_AMOUNT_INVALID` | `rejectsInvalidAmount`；API 断言 400 | 已实现 |

## 5. 假设

1. 全局余额口径按工单与设计 14.3.4：调整后预算 = 有效版本（最大 version 且已批准/已冻结）公司承担基线 + Σ已批准调整 delta；占用 = `提交待审` + `审批通过占用`；已发生 = `已支付核销`；可用 = 调整后预算 − 占用 − 已发生；客户承担仅展示，不进入余额管控。
2. 费用申请状态流转：`草稿 → 提交待审 → 审批通过占用 → 已支付核销`；`提交待审 → 已驳回`；`草稿 / 提交待审 / 审批通过占用 → 已作废`；已驳回、已作废、已支付核销为终态，驳回后需重新发起新申请。
3. 不设冗余余额字段或缓存，占用/已发生由 `expense_request` 实时聚合；`/api/balances`、项目余额、下钻、审批详情、对账视图/CSV、首页可用余额合计统一同一口径。
4. 工单表结构未列的 `approver`、`paid_by`、`approval_remark` 作为设计补充字段；`approval_remark` 存流程意见（驳回必填 1–500 字，其余可选），`remark` 保持申请备注语义。
5. `dept` 必填，前端默认预填所选科目的 `owner_dept` 并可修改；`applicant` 由服务端取当前登录用户写入，不接受请求体传入。
6. 余额不足在锁内按「提交前可用余额」判定：`gap = max(0, amount − available)`；软模式写入 `insufficient_flag = gap > 0 ? 1 : 0` 并进入 `提交待审`（占用立即增加，可用可为负并按「已超支 ¥X」展示）；硬拦截开启且缺口 > 0 返回 409 `BALANCE_INSUFFICIENT`，申请保持草稿且不写提交审计。
7. `insufficient_flag` 为提交时点快照，后续不自动清除；审批页 Alert 在 `insufficientFlag=true` 或实时 `gap > 0` 时展示；详情/审批缺口按 `availableExcludingSelf = available + (本申请处于提交待审或审批通过占用 ? amount : 0)` 计算，避免把本申请自身占用重复计为缺口。
8. 硬拦截开关 `balance.hard_block_enabled` 存储 `'true'/'false'`，读取忽略大小写与空白，缺失/非法默认 `false`；GET 对所有登录角色开放，PUT 仅 ADMIN；也允许演示直接改库切换；变更写 `audit_log`（`CONFIG_UPDATE`）。
9. 并发控制仅针对同项目 + 同科目：提交、批准、驳回、作废、支付核销事务均走 `balance_lock` 行锁（独立事务 `INSERT IGNORE` 建行后，业务事务 `SELECT ... FOR UPDATE`，锁内重读申请状态并重算余额；状态非预期返回 409）；跨科目不互斥；调整审批不持有 `balance_lock`，调整后预算在后续锁内按最新已提交数据实时计算。
10. 权限矩阵按设计 14.7.2：费用申请/提交/作废为 ADMIN、APPLICANT（仅本人）；批准/驳回/支付核销为 ADMIN、FIN_LEAD；审批页与详情查看含 AUDITOR 只读；FINANCE、PM、PMO 无费用申请权限。
11. 为支持 BR-03-3 补救跳转，调整申请路由及调整创建/提交/列表/详情/基线接口权限扩展至 APPLICANT、FIN_LEAD（菜单显隐与调整审批权限不变）；预填 query：科目调剂 `tab=科目调剂&projectId&toSubjectCode`、预算变更 `tab=预算变更&projectId&subjectCode`；科目调剂将当前不足科目预填为「转入科目」；不预填金额与原因。
12. 硬拦截开启时，余额不足 Dialog 隐藏「暂不处理，继续提交」，仅保留「科目调剂」「预算变更」与「取消」；审批页 Alert 的两个路径链接不受开关影响，始终展示。
13. 金额合法性：`amount > 0`、最多两位小数、整数位不超过 12 位；全链路 `BigDecimal` 两位小数 `HALF_UP`；非法金额 400 `EXPENSE_AMOUNT_INVALID`。
14. 无有效预算版本的项目余额按 0 返回（不报 409）；费用提交按不足处理（软模式标记/硬拦截拒绝）；费用申请不做项目状态限制的前端硬拦（提交页项目下拉沿用状态 ≥ 立项完成）。
15. 支付核销仅为状态流转（记录 `paid_at`/`paid_by`/审计），不对接真实支付或财务外部系统；不新增费用申请/预算种子数据；草稿不占余额；`balance_lock` 行按需创建。
16. 对账视图与首页统计仅统一余额口径，不新增报表页面或导出格式（沿用迭代 2 CSV 列结构，占用/已发生接入实时费用数据）；报表、结算、外部系统对接、移动端不在本迭代范围。

## 6. 遗留问题与限制

1. **Node 引擎告警**：Docker `node:20-alpine` 下 `npm ci` 对 `@vueuse/core@15.0.0`、`@vueuse/metadata@15.0.0`、`@vueuse/shared@15.0.0` 提示 `EBADENGINE`（要求 Node >= 22）；当前构建与运行成功，建议后续将前端基础镜像升级至 `node:22-alpine` 并复测。
2. **前端依赖审计提示**：`npm audit` 报告 2 个既有依赖漏洞（1 moderate / 1 high，critical 0），本迭代未执行 `npm audit fix --force`，需后续统一升级处理。
3. **前端主包体积**：主 chunk 约 1.08 MB（gzip 356.71 kB），超过 Vite 500 kB 警告阈值，本迭代未做代码分割优化。
4. **数据库迁移告警**：`V1__init.sql` 已预置 `balance.hard_block_enabled=false`，`V5__expense_request.sql` 使用 `INSERT IGNORE` 幂等兜底，Flyway 日志会出现重复键 WARN（预期行为，不影响迁移成功）；V1–V4 未改动。
5. **并发范围**：`balance_lock` 行锁按「项目 + 科目」串行化，跨科目不互斥；调整审批改变调整后预算不持有 `balance_lock`，按设计在后续余额查询/锁内实时计算生效。
6. **测试实现说明**：设计 14.10 列出的 MockMvc `ExpenseRequestControllerTest` 未单独建测试类，对应控制器权限、参数校验、状态码与硬拦截场景由容器真库 API 断言（83/83）覆盖；单元测试 46 项全部通过。
7. **端到端证据来源**：83 项 API 断言与 29 项无头 Chrome UI 冒烟为开发步（10003）在全新 MySQL + 后端 jar + Nginx 环境采集并随 `docs/test-report.md` 交付；自测步（10004）重新执行了后端 `mvn test`、前端 `npm ci`/`npm run build` 与 compose 配置校验，未重复运行端到端脚本。
8. **构建环境依赖**：工作空间透明加密导致容器 bind-mount/`docker cp` 读到密文源码，本环境统一以 `git archive HEAD` 经 stdin 管道送入容器解包后构建；正常环境直接本机或 Compose 构建不受影响。
9. **调整申请菜单可见性**：补救跳转需 APPLICANT 可打开调整申请表单，路由与接口权限已扩展，但菜单仍只对 ADMIN/FINANCE 显示（沿用迭代 2 菜单），APPLICANT 通过补救按钮进入。
10. **提交粒度**：里程碑 M1–M3 合并为单个功能提交 `4f2a5c5`，未按工单第六节拆成三个独立提交；不影响功能与回滚定位。

## 7. 结论

迭代 3 范围内功能（费用申请草稿/提交/审批/驳回/作废/支付核销状态机、实时余额三要素与下钻、余额不足软提示与科目调剂/预算变更两条补救路径预填、`insufficient_flag` 待补救标记、硬拦截开关、`balance_lock` 行锁并发一致性、审计日志，以及调整后预算/对账/首页口径统一）已按 `docs/design.md` 实现并提交推送 `main`。后端 46 项单元测试、前端构建、容器真库 API 83 项断言与无头浏览器 UI 29 项冒烟均通过。现提交人工验收批准。
