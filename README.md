# rd-budget-system

研发项目预算管理系统（IPD 全周期 · 科目余额管控）。

- 迭代 1：登录与角色菜单、项目主数据、科目字典、预算基线四维度录入与会审（版本快照/冻结）、科目余额查询、首页概览；
- 迭代 2：预算调整留痕与审计（科目调剂/预算变更/预算追加、成对守恒、审批生效、审计检索、对账视图与 CSV 导出）；
- 迭代 3：费用申请、实时余额、余额不足软提示与两条补救路径（预算调整 / 预算追加）、硬拦截开关；
- 迭代 4：四维预算执行报表（项目/科目/阶段/月份筛选、超支高亮 `#E6A23C`）、Apache POI Excel 导出、EWP 结算（标记待结算 / 生成结算单 / 只读详情 / 重开留痕）与结算预算锁定。

## 一键启动

```bash
docker compose up -d --build
```

| 服务 | 地址 | 说明 |
| --- | --- | --- |
| 前端 | http://localhost:8080 | nginx 托管 SPA，`/api` 反向代理到后端 |
| 后端 | http://localhost:8081 | Spring Boot 3，健康检查 `GET /api/health` |
| MySQL | localhost:33061 | 库 `rd_budget`，Flyway 启动时自动建表并写入种子数据（V1~V6） |

首次启动需等待镜像构建与 Flyway 迁移完成（前端容器在 backend 健康后启动）。

```bash
# 确认迁移执行至 V6（settlement）
docker compose logs backend | grep -i flyway
```

## 种子账号

| 账号 | 密码 | 角色 |
| --- | --- | --- |
| admin | admin123 | ADMIN 管理员 |
| finance | 123456 | FINANCE 财务专员 |
| finlead | 123456 | FIN_LEAD 财务负责人 |
| applicant | 123456 | APPLICANT 申请人 |
| pm | 123456 | PM 项目经理 |
| pmo | 123456 | PMO |
| auditor | 123456 | AUDITOR 审计员 |

种子项目：R27001（立项完成，可录入预算）、R27999（未立项，仅能查看）。种子科目 14 个，`SAMPLE`、`TOOL_PROTO` 带参考数量提示。`settlement` 不预置记录，由 EWP 结算演示流程产生。

## 迭代 4 功能入口

| 功能 | 页面 / 接口 | 角色 |
| --- | --- | --- |
| 四维预算执行报表 | 菜单「执行报表」`/reports/execution`，`GET /api/reports/budget-execution` | 所有登录角色 |
| Excel 导出 | 页面「导出 Excel」，`GET /api/reports/budget-execution/export`（文件名 `budget-execution-report-yyyyMMdd-HHmmss.xlsx`） | 所有登录角色 |
| EWP 结算 | 菜单「EWP 结算」`/settlements`，`GET /api/settlements/ewp-projects`、`POST /api/projects/{projectId}/mark-pending-settlement`、`POST /api/projects/{projectId}/settlements`、`GET /api/settlements`、`GET /api/settlements/{settlementId}`、`POST /api/settlements/{settlementId}/reopen` | ADMIN、PMO |
| 结算锁定 | 项目 `待结算 / 已结算` 时，项目编辑、预算版本写入、预算调整写入返回 409 `SETTLEMENT_LOCKED`「项目已锁定结算，需先重开结算」 | — |

- 执行率 = 已发生 ÷ 调整后预算（4 位小数 `HALF_UP`，调整后预算 ≤ 0 时显示 `—`）；阈值配置 `report.execution_rate_threshold` 默认 `1.00`，执行率 > 阈值高亮（`#E6A23C`），调整后预算 ≤ 0 且已发生 > 0 同样计入超支；
- 阶段 / 月份筛选仅作用于预算基线切片，调整累计、占用、已发生为科目级全量；不筛选时口径与余额一致；
- 结算单 append-only，不提供更新 / 删除接口；重开结算将项目恢复为 `进行中` 并写入 `SETTLEMENT_REOPEN` 审计（含 remark）。

完整可复现演示步骤见 [`docs/demo-guide.md`](docs/demo-guide.md)，接口契约见 [`docs/openapi.yaml`](docs/openapi.yaml)，设计与验收口径见 [`docs/design.md`](docs/design.md)、[`docs/test-report.md`](docs/test-report.md)、[`docs/acceptance.md`](docs/acceptance.md)。

## 本地开发

后端（需 JDK 21 + Maven 3.9，MySQL 按 `application.yml` 默认连接 localhost:33061）：

```bash
cd backend && mvn spring-boot:run
```

前端（Node 20+）：

```bash
cd frontend && npm install && npm run dev
```

Vite 开发服务器将 `/api` 代理到 `http://localhost:8081`。

## 验证与性能脚本

1. `admin / admin123` 登录，首页展示 4 张概览卡片；
2. 迭代 1~3：项目/科目/预算录入与会审、预算调整与审计检索/对账、费用申请与实时余额软提示（详见 `docs/demo-guide.md` 对应章节）；
3. 迭代 4：
   - 任意角色进入「执行报表」，按项目/科目/阶段/月份组合筛选，核对预算额、调整累计、调整后预算、占用、已发生、可用余额、执行率与超支科目数，点击「导出 Excel」下载并核对表头、格式与高亮；
   - `pmo / 123456` 进入「EWP 结算」，将 R27001 当前节点设为 `EWP` 后「标记待结算」→「生成结算单」→ 查看 14 科目明细 → 结算后验证预算/调整写接口返回 409 `SETTLEMENT_LOCKED` → 「重开结算」并核对审计 `SETTLEMENT_REOPEN`；
4. 性能造数（AC-NFR-6，可重复执行）：

```bash
mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget < scripts/perf/seed-10000-expenses.sql
# 清理造数（演示或结算前）：
mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget \
  -e "DELETE FROM expense_request WHERE remark='perf-seed';"
```

造数后使用 `curl -w '%{time_total}\n'` 测 `GET /api/balances` 与 `GET /api/reports/budget-execution`，要求均 ≤ 3 秒。

## 目录结构

```
backend/   Spring Boot 3 + JPA + Flyway（db/migration/V1~V6 含种子与增量迁移）、Apache POI 报表导出
frontend/  Vue3 + Vite + Element Plus + Pinia（含执行报表与 EWP 结算页面）
docs/      设计（design.md）、接口契约（openapi.yaml）、演示指引（demo-guide.md）、测试与验收报告
scripts/   性能造数脚本（perf/seed-10000-expenses.sql）
```

## 配置说明

- 后端通过 `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`、`JWT_SECRET` 环境变量覆盖默认配置；
- 余额不足硬阻断开关 `balance.hard_block_enabled` 默认 `false`；
- 报表执行率阈值 `report.execution_rate_threshold` 默认 `1.00`（V1 种入，V6 `INSERT IGNORE` 兜底；缺失/非法/≤0 回退 `1.00`）；
- 审计日志记录登录、保存、提交、批准、调整、支付核销、结算标记/生成/重开等关键动作。
