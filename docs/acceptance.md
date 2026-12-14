# 迭代 1 验收报告

- 迭代：第 1/4 轮　工程骨架 + 登录/RBAC + 项目主数据 + 科目字典 + 预算基线（FR-01）
- 分支：`main`　仓库：`wuzx1005/rd-budget-system`
- 验收日期：2026-12-14

## 1. 提交记录

| 提交 | 说明 |
| --- | --- |
| `eb9c4ed` / `e5be3bb` | `feat: add design docs`（`docs/design.md`，含 UI/UE 基线与线框图） |
| `e7a963b` | `feat: budget baseline entry review and versioning`（迭代 1 全部实现，88 个文件） |
| `660b727` | `test: add test report`（`docs/test-report.md`） |

基线提交：`afd7d7f`（空仓库初始提交）。

## 2. 改动文件清单

### 2.1 根目录与文档

- `.gitignore`、`README.md`（账号、端口、启动与验证）、`docker-compose.yml`
- `docs/design.md`（系统总设计）、`docs/demo-guide.md`（演示指引）、`docs/test-report.md`（测试报告）

### 2.2 后端 `backend/`（Spring Boot 3.3.5 / Java 21）

- 构建与配置：`Dockerfile`、`.dockerignore`、`pom.xml`、`src/main/resources/application.yml`、`src/main/resources/db/migration/V1__init.sql`
- 启动/配置：`RdBudgetApplication`、`config/SecurityConfig`
- 通用：`common/{ApiError,BusinessException,DomainConstants,GlobalExceptionHandler,PageResult}`
- 安全：`security/{JwtService,JwtAuthFilter,CurrentUser,RestAuthHandlers}`
- 实体（7 表）：`entity/{SysUser,Project,Subject,BudgetVersion,BudgetBaseline,AppConfig,AuditLog}`
- 仓储（7）：`repository/*Repository`
- 服务（7）：`service/{AuthService,ProjectService,SubjectService,BudgetVersionService,BalanceService,DashboardService,AuditService}`
- 接口（8）：`controller/{Auth,Project,Subject,Budget,Balance,Dashboard,Health}Controller`
- DTO：`dto/{AuthDtos,ProjectDtos,SubjectDtos,BudgetDtos,BalanceDtos,DashboardSummary}`
- 单元测试（3 类 6 用例）：`src/test/java/com/rdbudget/{security/JwtServiceTest,service/BalanceServiceTest,service/BudgetVersionServiceTest}`

### 2.3 前端 `frontend/`（Vue 3 + Vite 5 + Element Plus）

- 构建与部署：`Dockerfile`、`.dockerignore`、`nginx.conf`、`package.json`、`package-lock.json`、`vite.config.js`、`index.html`
- 应用：`src/{main.js,App.vue}`、`router/index.js`、`stores/user.js`、`constants/roles.js`、`layouts/MainLayout.vue`、`styles/main.css`、`utils/format.js`
- API：`src/api/{http,auth,projects,subjects,budgets,dashboard}.js`
- 页面：`views/{Login,Dashboard,ProjectList,ProjectForm,ProjectDetail,SubjectList,BudgetEntry,BudgetReview,Forbidden}View.vue`

## 3. 启动与验证步骤

### 3.1 一键启动

```bash
docker compose up -d --build
```

- 服务：mysql（宿主 33061）、backend（8081）、frontend（8080:80，nginx 代理 `/api/`）；
- 等待 `docker compose ps` 中 mysql/backend 为 healthy，浏览器打开 http://localhost:8080；
- 账号：`admin / admin123`（其余 6 个账号密码 `123456`，见 README）。

### 3.2 功能验收路径（详见 `docs/demo-guide.md`）

1. `admin` 登录 → 首页 4 张卡片（项目数 2、已批准预算合计、可用余额、待办占位）→ 左侧菜单按角色显示；
2. `pmo` 新建项目 R27002 → 检索/详情/编辑 → `admin` 删除；
3. `admin` 科目字典 14 项，停用「快递费」→ 录入页不再出现 → 恢复；
4. `finance` 预算录入：选 R27001 → 新建版本 V1.0 → 按月份/承担方录入四维表格（金额初始为空）→ 保存；
5. 提交会审 → `finlead` 会审：驳回（意见回显）→ 修改重新提交 → 批准；
6. 项目详情显示已批准版本与科目余额；新建 V2.0 自动带入明细，批准后 V1.0 冻结；
7. `auditor` 可查看会审明细，无批准/驳回按钮；
8. 余额接口：

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
curl -s "http://localhost:8081/api/balances?projectId=R27001&subjectCode=SAMPLE" \
  -H "Authorization: Bearer $TOKEN"
```

期望返回有效版本号与 `baseline`，`occupied/incurred` 为 0。

## 4. 功能对照需求清单

### 4.1 业务规则

| 编号 | 需求 | 实现与验证 | 结论 |
| --- | --- | --- | --- |
| BR-01-1 | 仅「立项完成」及之后状态可录预算，否则提示「项目未立项」 | 后端 `PROJECT_NOT_INITIATED`，E2E 对 R27999 断言通过 | 满足 |
| BR-01-2 | 科目×阶段×月份×承担方录入（4 阶段、公司/客户承担） | 录入网格与切片保存；非法阶段/承担方 400 | 满足 |
| BR-01-3 | 草稿/会审中不计入余额，批准后计入 | 有效版本=max(已批准/已冻结)；E2E 批准前 0、批准后 150000 | 满足 |
| BR-01-4 | 修正走新版本全量快照，不覆盖已批准版本 | V2.0 自动快照 V1 明细；V1 变已冻结 | 满足 |
| BR-01-5 | 不预置金额；样机/手板显示参考数量提示 | 金额输入框初始为空；SAMPLE/TOOL_PROTO 参考数量提示 | 满足 |

### 4.2 验收标准（AC）

| 编号 | 验收标准 | 验证方式 | 结论 |
| --- | --- | --- | --- |
| AC-01-1 | R27999 录入预算被拒并提示「项目未立项」 | E2E：创建版本返回 400 `PROJECT_NOT_INITIATED` | 通过 |
| AC-01-2 | R27001 按科目×阶段录入保存成功、明细齐全、无重复 | 录入页 14 科目 × 4 阶段网格；E2E 保存切片合计正确 | 通过 |
| AC-01-3 | 重复维度拦截提示 | E2E：同科目同阶段重复行返回 `DUPLICATE_DIMENSION` | 通过 |
| AC-01-4 | 草稿不计余额，finlead 批准后计入 | E2E：批准后 baseline=150000、occupied=0 | 通过 |
| AC-01-5 | 录入页金额初始为空 | 前端金额输入无默认值（代码走查 + 页面构建） | 通过 |
| AC-AUTH-1 | 未登录访问跳转 `/login`；JWT 失效 401 | 路由守卫 + axios 401 清理会话跳转 | 通过 |
| AC-AUTH-2 | applicant 写预算 403；finance 审批 403 | E2E：申请人建项目 403、财务审批/改科目 403 | 通过 |
| AC-AUTH-3 | 菜单按角色矩阵显隐 | `constants/roles.js` + 路由 meta 角色校验；403 页 | 通过 |

### 4.3 范围清单

| 需求 | 交付 |
| --- | --- |
| 工程骨架 / Flyway V1 / 7 表 / 种子 | 完成（7 账号、14 科目、2 项目、3 配置） |
| 登录与 RBAC（7 角色） | 完成（JWT HS256 8h） |
| 项目主数据 CRUD | 完成（有预算数据拒删，仅 ADMIN 可删） |
| 科目字典启停 | 完成（仅 ADMIN，停用后录入页隐藏） |
| 预算基线全流程 | 完成（草稿→会审中→已批准/已冻结、快照、审计） |
| 余额接口（occupied/incurred=0） | 完成 |
| 仪表盘 4 卡片 | 完成（待办为占位 0） |
| audit_log | 完成（5 类动作） |
| 不做项：预算调整、费用申请、报表、结算、外部对接 | 未实现（符合范围） |

## 5. 测试结果摘要

- 后端 `mvn test`（Docker/JDK21）：BUILD SUCCESS，6/6 通过；
- 前端 `npm ci` + `npm run build`：成功；
- API 端到端（独立 MySQL 8.0 + jar 容器）：49/49 断言通过；
- `docker compose config -q` 通过；三容器健康 + nginx 代理登录/SPA 回退冒烟通过。

详见 `docs/test-report.md`。

## 6. 遗留问题与假设

### 6.1 已知问题

1. 本机无法直连 Docker Hub 与 Maven Central：验证使用 `docker.m.daocloud.io` 基础镜像与阿里云 Maven 镜像；仓库保持标准镜像名，正常网络环境可直接构建。
2. 本机透明加密代理曾将源码/前端产物置为密文；已修复当前工作区，若后续出现容器编译异常可按测试报告处理。
3. 前端主 chunk 约 1.07 MB（gzip 355 kB），未做代码分割；不影响功能。
4. 无浏览器自动化 UI 用例，页面交互按 `docs/demo-guide.md` 人工走查。

### 6.2 假设（实现决策）

1. 新增 `budget_version` 版本头表（第 7 张表），支撑空草稿与版本级状态/审批信息；明细唯一键仍为 `(project_id, version, subject_code, phase, month, bear_party)`。
2. 增加全局会审列表接口 `GET /api/budget-versions`（status/page/size），供会审页使用。
3. 会审列表与版本详情接口对所有已登录用户开放读取；前端菜单仅对 ADMIN/FIN_LEAD/AUDITOR 展示会审页。写操作与审批严格按角色限制。
4. 「3 个月」按基础数据月份维度（`YYYY-MM`）实现，阶段固定 KO-TR4 / TR4-T0 / T0-TR5 / TR5-维护 四段。
5. 迭代 1 的 `occupied`/`incurred` 恒为 0，待费用申请与结算迭代接入。
6. 按步骤要求以单次 `feat:` 提交交付本迭代（工单 M1–M3 合并），提交信息采用 M3 语义。

## 7. 验收检查清单

- [ ] `docker compose up -d --build` 一键启动成功，三服务健康
- [ ] http://localhost:8080 使用 `admin/admin123` 登录成功
- [ ] 6 条 AC + 3 条 AUTH 按 `docs/demo-guide.md` 走查通过
- [ ] 会审批准后余额生效、V2 快照与 V1 冻结符合预期
- [ ] 接受 `docs/design.md`、`docs/test-report.md` 与本报告
