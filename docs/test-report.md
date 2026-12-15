# 迭代 3 测试报告（自测）

- 日期：2026-12-15
- 范围：研发预算管理系统迭代 3（费用申请、实时余额三要素与下钻、余额不足软提示与两条补救路径、硬拦截开关、并发余额行锁）
- 代码基线：`main@4f2a5c5`（迭代 3 提交：`4f2a5c5 feat: 费用申请与实时余额软提示及补救路径`；前置设计提交：`0fef8c6`）

## 1. 测试环境

| 项 | 说明 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 / Java 21，Maven 3.9 容器（`maven:3.9-eclipse-temurin-21`，命名卷 `rd-budget-m2` 持久化依赖缓存）；因工作空间透明加密，使用 `git archive HEAD backend` 经 stdin 送入容器解包后执行 `mvn -B test` |
| 前端 | Docker `node:20-alpine`（Node v20.20.2、npm 10.8.2）；`git archive HEAD frontend` 经 stdin 送入容器解包后执行 `npm ci --no-audit --no-fund` 与 `npm run build`（Vite 5） |
| 数据库迁移 | Flyway 顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql`、`V4__budget_adjustment.sql`、新增 `V5__expense_request.sql` |
| 部署配置 | 仓库 `docker-compose.yml` 一键启动 mysql/backend/frontend；`docker compose config -q` 校验通过；种子账号 `admin/admin123`（其他演示账号密码 `123456` 见设计文档） |
| 端到端环境（继承迭代 3 开发交付证据） | 全新 MySQL 8.0 容器 + 后端 jar（JDK 21）+ Nginx 前端镜像；真实接口链路与无头 Chrome（Playwright 驱动本机 Chrome）页面冒烟，证据 `it3-api-results.json`、`ui-check-results.json` |

## 2. 构建结果

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 后端单元测试 | `mvn -B test`（Docker，JDK 21） | **BUILD SUCCESS**，Tests run: 46, Failures: 0, Errors: 0, Skipped: 0（Total time 4.950 s） |
| 前端依赖安装 | `npm ci --no-audit --no-fund`（Docker `node:20-alpine`） | 成功（exit 0），安装 82 个包（7 s）；`@vueuse/*@15.0.0` 提示 `EBADENGINE`（要求 Node >= 22）为警告，不影响安装与构建 |
| 前端生产构建 | `npm run build`（Vite 5，Docker `node:20-alpine`） | 成功（exit 0，built in 2.60 s）；产出 `ExpenseRequestView`、`ExpenseFormView`、`ExpenseDetailView`、`ExpenseApprovalView`、`ExpenseApprovalDetailView`、`remediation` 等迭代 3 chunk |
| Compose 配置 | `docker compose config -q` | 通过（exit 0） |

本轮自测未发现需要修复的编译失败或测试失败项；构建日志见 `evidence/step-10004-backend-tests.log` 与 `evidence/step-10004-frontend-build.log`。

## 3. 测试用例与结果

### 3.1 后端单元测试（46/46 通过）

#### 迭代 3 新增 / 更新用例（23 项）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `ExpenseRequestServiceTest.createsDraftWithInsufficientFlagFalseAndAudit` | 新建申请为草稿、`insufficientFlag=false`、归属当前申请人并写 `EXPENSE_CREATE` 审计 | 通过 |
| `ExpenseRequestServiceTest.rejectsInvalidAmount` | 金额 0 / 超过两位小数被拒绝为 `EXPENSE_AMOUNT_INVALID` | 通过 |
| `ExpenseRequestServiceTest.submitSoftMarksInsufficientAndAuditsGap` | 软模式提交占用、余额不足标记 `insufficientFlag=true`，审计含缺口，调用 `ensureLockRow` + `lockForUpdate` | 通过 |
| `ExpenseRequestServiceTest.submitHardBlockRejectsAndKeepsDraft` | 硬拦截开启且缺口 > 0 返回 409 `BALANCE_INSUFFICIENT`（含 ¥ 金额），保持草稿且不写审计 | 通过 |
| `ExpenseRequestServiceTest.approveMovesPendingToOccupied` | 提交待审 → 审批通过占用，记录审批人/时间/意见并写 `EXPENSE_APPROVE` | 通过 |
| `ExpenseRequestServiceTest.rejectRequiresRemarkThenReleasesOccupancy` | 驳回必填原因、状态转已驳回并释放占用，写 `EXPENSE_REJECT` | 通过 |
| `ExpenseRequestServiceTest.payTransitionsOccupiedToPaid` | 审批通过占用 → 已支付核销，记录核销人/时间并写 `EXPENSE_PAY` | 通过 |
| `ExpenseRequestServiceTest.voidAllowsOccupiedAndRejectsPaid` | 审批通过占用可作废释放占用；已支付核销不可作废（409） | 通过 |
| `ExpenseRequestServiceTest.applicantCannotOperateOthersRequest` | APPLICANT 操作他人申请返回 403 `FORBIDDEN` | 通过 |
| `ExpenseRequestServiceTest.detailComputesAvailableExcludingSelfAndGap` | 详情按 `availableExcludingSelf = available + 自身占用金额` 计算缺口并带硬拦截开关状态 | 通过 |
| `AppConfigServiceTest.hardBlockDisabledByDefaultWhenConfigMissing` | 配置缺失时硬拦截默认关闭 | 通过 |
| `AppConfigServiceTest.hardBlockParsesTrueCaseInsensitively` | 配置值 `" True "` 忽略大小写/空白解析为开启 | 通过 |
| `AppConfigServiceTest.setHardBlockEnabledUpsertsConfigAndAudits` | ADMIN 更新开关 upsert 配置并写 `CONFIG_UPDATE`/`APP_CONFIG` 审计 | 通过 |
| `BalanceServiceTest.returnsZeroBalanceWhenNoEffectiveVersion` | 无已批准/已冻结版本时返回零余额且不标记超支 | 通过 |
| `BalanceServiceTest.combinesCompanyBaselineApprovedDeltaAndExpenseSums` | 调整后预算=公司承担基线+Σ已批准调整；占用/已发生/已用/可用及客户承担仅展示口径 | 通过 |
| `BalanceServiceTest.flagsOverSpentWhenAvailableNegative` | 可用余额为负时 `overSpent=绝对值`、`overSpentFlag=true` | 通过 |
| `BalanceServiceTest.drilldownListsOccupiedAndIncurredItems` | 下钻返回占用明细（待审+占用）与核销明细（已支付）及合计 | 通过 |
| `ReconciliationServiceTest.reconciliationDeductsOccupiedAndIncurredExpenseAmounts` | 对账视图扣减占用/已发生费用，余额=调整后预算−占用−已发生 | 通过 |
| `ReconciliationServiceTest.reconciliationCombinesCompanyBaselineWithApprovedDeltas` | 对账视图=公司承担基线+Σ已批准调整，差异说明含笔数与累计金额 | 通过 |
| `ReconciliationServiceTest.varianceNoteMentionsPendingAdjustments` | 差异说明追加待审批笔数提示且不计入余额 | 通过 |
| `ReconciliationServiceTest.adjustmentBaselineComputesTransferCap` | 调整基线返回有效版本号、调整后预算与单笔调剂上限（40000×20%=8000） | 通过 |
| `ReconciliationServiceTest.exportCsvStartsWithBomAndContainsTotals` | CSV 以 UTF-8 BOM+表头开头、包含合计行且文件名符合约定 | 通过 |
| `ReconciliationServiceTest.requiresEffectiveVersion` | 无有效版本时返回 `NO_EFFECTIVE_BASELINE` | 通过 |

#### 迭代 1 / 2 回归用例（23 项，全部通过）

| 用例类 | 用例数 | 覆盖内容 | 结果 |
| --- | --- | --- | --- |
| `JwtServiceTest` | 1 | JWT 签发与解析 | 通过 |
| `PhaseCalendarTest` | 3 | R27001 阶段-月份拆分与边界 | 通过 |
| `ProjectServiceTest` | 8 | 项目等级/客户等级/当前节点枚举校验与落库 | 通过 |
| `BudgetVersionServiceTest` | 5 | 预算版本创建门槛、重复维度、两层表头录入、新版本快照 | 通过 |
| `BudgetAdjustmentServiceTest` | 6 | 基线修正/科目调剂/预算变更、上限校验、审核状态流转与审计 | 通过 |

### 3.2 前端构建与页面产物

- `npm ci` 按 `package-lock.json` 还原 82 个依赖成功。
- `npm run build` 成功，产出迭代 3 全部页面与组件异步 chunk：
  - `ExpenseRequestView-*.js`（费用申请列表）
  - `ExpenseFormView-*.js`（新建/编辑费用申请，含余额组件、硬拦截开关、余额不足 Dialog、下钻 Drawer）
  - `ExpenseDetailView-*.js`（申请详情，含余额组件与黄色 Alert 补救链接）
  - `ExpenseApprovalView-*.js`（费用审批列表）
  - `ExpenseApprovalDetailView-*.js`（审批详情，含余额组件、缺口 Alert、批准/驳回/支付核销）
  - `remediation-*.js`（科目调剂/预算变更跳转预填封装）
- 构建仅提示主 chunk `index-*.js` 约 1.08 MB（gzip 356.71 kB）超过 500 kB 警告，与迭代 1/2 一致，非失败项。

### 3.3 端到端接口与浏览器 UI 冒烟（继承迭代 3 开发交付证据）

- **容器真库 API 校验**：在全新 MySQL 8.0 + 后端 jar + Nginx 前端镜像环境执行 83 项断言，**83/83 通过**，覆盖 Flyway V1–V5 迁移、余额公式（调整后预算/占用/已发生/可用/超支）、草稿→提交→批准→支付、驳回/作废释放占用、硬拦截 409 `BALANCE_INSUFFICIENT` 与软提示 `insufficient_flag`、权限矩阵与 APPLICANT 仅本人、金额/状态校验、下钻明细、调整审批后余额联动、并发提交（硬拦截 1×200 + 1×409；软模式 2×200，第二笔标记不足、占用 8000、可用 -3000、无丢失更新）、审计日志与 `balance_lock` 行落库。
- **无头 Chrome UI 冒烟**：**29/29 通过**，覆盖菜单按角色显隐、提交页余额三要素与部门预填、余额不足 Dialog 内容/按钮顺序（软提示含「暂不处理，继续提交」，硬拦截隐藏并显示「取消」）、科目调剂与预算变更预填跳转、暂不处理继续提交后详情黄色 Alert 与「已超支」标签、余额下钻 Drawer、管理员硬拦截开关切换、FIN_LEAD 审批详情 Alert 与驳回必填校验/驳回成功、AUDITOR 只读且无操作按钮、无未捕获页面错误。
- 证据：`evidence/it3-api-results.json`、`evidence/ui-check-results.json`、`evidence/ui-*.png`（步骤 10003 已交付）。

### 3.4 本轮修复的失败项

| 问题 | 修复 | 结果 |
| --- | --- | --- |
| 迭代 3 开发阶段容器真库并发校验发现：硬拦截开启时两笔并发提交曾均返回 200（InnoDB 默认 REPEATABLE READ 快照导致锁内后到事务读取旧占用） | 状态流转事务（提交/批准/驳回/作废/支付核销）改为 `Isolation.READ_COMMITTED`，在 `balance_lock` 行锁内重读申请与最新余额后再判定（已包含在 `4f2a5c5`） | 复测硬拦截并发 1×200 + 1×409；软模式 2×200 且第二笔 `insufficient_flag=true`、占用正确、无丢失更新 |

本轮（步骤 10004）重新执行的后端 `mvn test`、前端 `npm ci`、`npm run build` 与 Compose 配置校验均一次通过，无新增失败项。

> 构建环境备注：本机工作空间启用了透明加密，容器 bind-mount/`docker cp` 会读到密文源码，因此统一改为 `git archive HEAD` 经 stdin 管道送入容器解包构建，确保容器内为明文源码。

## 4. 已知问题与限制

1. **Node 引擎告警**：Docker `node:20-alpine` 下 `npm ci` 对 `@vueuse/core@15.0.0`、`@vueuse/metadata@15.0.0`、`@vueuse/shared@15.0.0` 提示 `EBADENGINE`（要求 Node >= 22）；本项目构建与运行均成功，建议后续依赖升级窗口将前端基础镜像升级至 `node:22-alpine` 并复测。
2. **前端依赖审计提示**：`npm audit` 报告 2 个既有依赖漏洞（1 moderate / 1 high，critical 0），未在本迭代执行 `npm audit fix --force`（可能引入破坏性升级），需后续统一升级处理。
3. **前端主包体积**：主 chunk 约 1.08 MB（gzip 356.71 kB），超过 Vite 500 kB 警告阈值，未在本迭代做代码分割优化。
4. **构建环境依赖**：后端测试依赖容器内 Maven 依赖缓存（`rd-budget-m2`）与网络；在无透明加密环境可直接本机 `mvn test`。
5. **数据库迁移告警**：`V1__init.sql` 已预置 `balance.hard_block_enabled=false`，`V5__expense_request.sql` 使用 `INSERT IGNORE` 幂等写入，Flyway 日志会出现重复键 WARN（预期行为，不影响迁移成功）；迭代 3 未改动 V1–V4。
6. **并发范围**：余额行锁按「项目 + 科目」串行化，跨科目不互斥；调整审批改变调整后预算不持有 `balance_lock`，按设计在后续余额查询/锁内实时计算生效。

## 5. 结论

迭代 3 后端 46 个单元测试（较迭代 2 净增 16 项，覆盖费用申请状态机、余额计算与超支、下钻、硬拦截配置、对账扣减）全部通过；前端在 Docker Node 环境中 `npm ci` 与 `npm run build` 成功；容器真库 API 83/83 与无头浏览器 UI 29/29 冒烟通过。已知问题均不阻塞本迭代验收，可进入人工验收。
