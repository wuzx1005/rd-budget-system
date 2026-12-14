# 迭代 2 测试报告（自测）

- 日期：2026-12-14
- 范围：研发预算管理系统迭代 2（预算调整留痕：基线修正/科目调剂/预算变更、审批工作流、只读审计检索、对账视图与 CSV 导出）
- 代码基线：`main@c0bfdc6`（迭代 2 提交：`69c720f`、`fb396a0`、`beebcea`、`e0cc2a0`、`ebbfb82`、`c0bfdc6`）

## 1. 测试环境

| 项 | 说明 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 / Java 21，Maven 3.9 容器（`maven:3.9-eclipse-temurin-21`，`--network host`，命名卷 `rd-budget-m2` 持久化依赖缓存）；基于 `git archive HEAD` 经 stdin 流式送入容器解包后执行 `mvn -B test` |
| 前端 | Node 26（本机 npm），`npm ci` + `npm run build`（Vite 5） |
| 数据库迁移 | Flyway 顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql`、新增 `V4__budget_adjustment.sql` |
| 部署 | 仓库提供 `docker-compose.yml` 一键启动 mysql/backend/frontend，种子账号 `admin/admin123`（本轮未重复执行端到端冒烟） |

## 2. 构建结果

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 后端单元测试 | `mvn -B test`（Docker，JDK 21） | **BUILD SUCCESS**，Tests run: 30, Failures: 0, Errors: 0, Skipped: 0（耗时 4.114 s） |
| 前端依赖安装 | `npm ci` | 成功（exit 0），安装 82 个包；`npm audit` 提示 2 个依赖漏洞（1 moderate / 1 high，见已知问题） |
| 前端生产构建 | `npm run build` | 成功（exit 0，2.79 s），产物包含 `BudgetAdjustmentView`、`BudgetAdjustmentApprovalView`、`AuditSearchView`、`ReconciliationView` 等新页面 |

## 3. 测试用例与结果

### 3.1 后端单元测试（30/30 通过）

#### 迭代 2 新增用例（11 项）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `BudgetAdjustmentServiceTest.createsTransferPairWithConservedDeltas` | 科目调剂生成一出一入两条记录，配对组非空，Σdelta=0，转出/转入后金额正确，写 `ADJUST_CREATE` 审计日志 | 通过 |
| `BudgetAdjustmentServiceTest.rejectsTransferAboveCap` | 转出金额超过调整后预算×20% 上限时返回 `TRANSFER_CAP_EXCEEDED` 与上限金额提示 | 通过 |
| `BudgetAdjustmentServiceTest.budgetChangeRequiresEvidence` | 预算变更缺少依据单据时返回 `ADJUST_EVIDENCE_REQUIRED` | 通过 |
| `BudgetAdjustmentServiceTest.submitFreezesLatestAdjustedBudget` | 提交时按最新已批准调整后预算冻结前后金额，状态变为待审批，写 `ADJUST_SUBMIT` 审计日志 | 通过 |
| `BudgetAdjustmentServiceTest.approveRejectsNonPendingRecord` | 非待审批记录批准返回 `INVALID_STATUS_TRANSITION` | 通过 |
| `BudgetAdjustmentServiceTest.rejectRequiresRemark` | 驳回原因为空白返回 `VALIDATION_ERROR` | 通过 |
| `ReconciliationServiceTest.reconciliationCombinesCompanyBaselineWithApprovedDeltas` | 对账视图=公司承担基线+Σ已批准调整，占用/已发生为 0，余额=调整后预算，差异说明含笔数与累计金额，合计正确 | 通过 |
| `ReconciliationServiceTest.varianceNoteMentionsPendingAdjustments` | 差异说明追加待审批笔数提示且不计入余额 | 通过 |
| `ReconciliationServiceTest.adjustmentBaselineComputesTransferCap` | 调整基线返回有效版本号、调整后预算与单笔调剂上限（40000×20%=8000） | 通过 |
| `ReconciliationServiceTest.exportCsvStartsWithBomAndContainsTotals` | CSV 导出以 UTF-8 BOM+表头开头、包含合计行、文件名符合 `reconciliation-{projectId}-{date}.csv` | 通过 |
| `ReconciliationServiceTest.requiresEffectiveVersion` | 无有效版本时返回 `NO_EFFECTIVE_BASELINE` | 通过 |

#### 迭代 1 回归用例（19 项，全部通过）

| 用例类 | 用例数 | 覆盖内容 | 结果 |
| --- | --- | --- | --- |
| `JwtServiceTest` | 1 | JWT 签发与解析 | 通过 |
| `PhaseCalendarTest` | 3 | R27001 阶段-月份拆分与边界 | 通过 |
| `ProjectServiceTest` | 8 | 项目等级/客户等级/当前节点枚举校验与落库 | 通过 |
| `BudgetVersionServiceTest` | 5 | 预算版本创建门槛、重复维度、两层表头录入、新版本快照 | 通过 |
| `BalanceServiceTest` | 2 | 余额计算与无有效版本场景 | 通过 |

### 3.2 前端构建与页面产物

- `npm ci` 按 `package-lock.json` 还原依赖成功；`npm run build` 成功，产出迭代 2 四个新路由对应异步 chunk：
  - `BudgetAdjustmentView-*.js`（调整申请）
  - `BudgetAdjustmentApprovalView-*.js`（调整审批）
  - `AuditSearchView-*.js`（审计检索）
  - `ReconciliationView-*.js`（对账视图）
- 构建仅提示主 chunk `index-*.js` 约 1.08 MB（gzip 356 kB）超过 500 kB 警告，与迭代 1 一致，非失败项。

### 3.3 本轮修复的失败项

| 问题 | 修复 | 结果 |
| --- | --- | --- |
| `BudgetAdjustmentService.auditDetail` 中 `List<Object> adjustIds` 类型不兼容编译失败 | 改为 `List<Long>`（提交 `e0cc2a0`） | 编译通过 |
| `ReconciliationServiceTest` 中 `List.of(row(...))`/`List.of()` 泛型推断为 `List<Object>` 导致 testCompile 失败 | 显式类型 `List.<Object[]>of(...)`（提交 `ebbfb82`） | 测试编译通过 |
| `BudgetAdjustmentServiceTest` 期望审计操作人为 `anyString()`，单元测试无 SecurityContext 实际为 `null` | 断言改为 `isNull()`（提交 `c0bfdc6`） | 测试通过 |

> 构建环境备注：本机工作空间启用了透明加密，容器 bind-mount/`docker cp` 会读到密文源码，因此改为 `git archive HEAD` 经 stdin 管道送入容器解包构建，确保容器内为明文源码。

## 4. 已知问题与限制

1. **未执行端到端与浏览器冒烟**：本轮自测范围按步骤要求为容器化 `mvn test` 与 `npm ci` + `npm run build`；迭代 2 新页面的实际交互与 E2E 接口链路尚未在浏览器/Compose 环境验证，建议按 `docs/demo-guide.md` 人工走查。
2. **前端依赖审计提示**：`npm ci` 输出 2 个既有依赖漏洞（1 moderate / 1 high），未在本迭代执行 `npm audit fix --force`（可能引入破坏性升级），需后续依赖升级窗口处理。
3. **前端主包体积**：主 chunk 约 1.08 MB，超过 Vite 500 kB 警告阈值，未在本迭代做代码分割优化。
4. **对账占位列**：迭代 2 无立项占用与报销/结算数据源，对账视图“占用/已发生”按设计固定为 0，余额=调整后预算。
5. **环境依赖**：后端测试依赖容器内 Maven 依赖缓存（`rd-budget-m2`）与网络；在无透明加密与可直连 Maven Central 的环境可直接 `mvn test`。

## 5. 结论

迭代 2 后端 30 个单元测试（新增 11 项调整/对账用例 + 19 项迭代 1 回归）全部通过，前端 `npm ci` 与 `npm run build` 均成功，构建产物包含迭代 2 全部新页面。已知问题不阻塞本迭代验收，可进入人工验收。
