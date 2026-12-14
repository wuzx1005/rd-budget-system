# 迭代 1 验收报告（含返工）

- 迭代：第 1/4 轮　工程骨架 + 登录/RBAC + 项目主数据 + 科目字典 + 预算基线（FR-01）
- 分支：`main`　仓库：`wuzx1005/rd-budget-system`
- 验收日期：2026-12-14

## 1. 提交记录

| 提交 | 说明 |
| --- | --- |
| `eb9c4ed` / `e5be3bb` | `feat: add design docs`（`docs/design.md`，含 UI/UE 基线与线框图） |
| `e7a963b` | `feat: budget baseline entry review and versioning`（迭代 1 全部实现，88 个文件） |
| `660b727` | `test: add test report`（`docs/test-report.md`） |
| `5cf7cc5` | `docs: add acceptance report`（首次验收报告） |
| `fd5d443` | **返工** `fix: align project enums/milestone dates and two-level phase-month budget grid`（枚举/里程碑日期/阶段-月份日历/两层表头录入/前后端/迁移 V2/单元测试） |
| `3e92827` | **返工** `docs: update design, demo guide and README for rework` |
| `32089e0` | **返工** `docs: update test report and acceptance for rework`（本报告与测试报告） |
| `1e8c3a1` | **返工第 3 轮** `fix: correct project level and customer grade enums`（项目等级/客户等级枚举修正、V3 迁移、前后端与单元测试） |
| `26364f2` | **返工第 3 轮** `docs: update design, demo guide and test report for project grade enums`（设计/演示/测试文档 + 浏览器实测证据） |
| `17ff032` | **返工第 3 轮** `docs: update acceptance report for project grade enums`（本报告） |

基线提交：`afd7d7f`（空仓库初始提交）。第 2 轮返工代码提交为 `fd5d443`，文档提交为 `3e92827`、`32089e0`；第 3 轮返工代码提交为 `1e8c3a1`，文档提交 `26364f2`、`17ff032` 及记录本哈希的后续文档提交。

## 2. 改动文件清单

### 2.1 根目录与文档

- `.gitignore`、`README.md`（账号、端口、启动与验证）、`docker-compose.yml`
- `docs/design.md`（系统总设计，含第 2/3 轮返工：4.2 项目字段/枚举、4.3 枚举与阶段-月份归属规则、5.2/5.3 阶段日历接口与校验示例、6.3 页面规格、8.3 种子数据、12.8.7 两层表头线框与假设 11–16）
- `docs/demo-guide.md`（演示指引，含返工）、`docs/test-report.md`（测试报告，含返工复测结果）、`docs/acceptance.md`（本报告）

### 2.2 后端 `backend/`（Spring Boot 3.3.5 / Java 21）

- 构建与配置：`Dockerfile`、`.dockerignore`、`pom.xml`、`src/main/resources/application.yml`
- 迁移：`src/main/resources/db/migration/V1__init.sql`（未改动）、`V2__project_enums_and_milestone_dates.sql`（第 2 轮：调整节点注释，新增 `tr4_date/t0_date/tr5_date`，迁移种子）、`V3__project_level_and_customer_grade_enum.sql`（第 3 轮：修正项目等级/客户等级列注释，R27001 新平台/A、R27999 中等难度定制/C）
- 启动/配置：`RdBudgetApplication`、`config/SecurityConfig`
- 通用：`common/{ApiError,BusinessException,DomainConstants,GlobalExceptionHandler,PageResult,PhaseCalendar}`（`DomainConstants` 增加枚举常量，`PhaseCalendar` 返工新增）
- 安全：`security/{JwtService,JwtAuthFilter,CurrentUser,RestAuthHandlers}`
- 实体（7 表）：`entity/{SysUser,Project,Subject,BudgetVersion,BudgetBaseline,AppConfig,AuditLog}`（`Project` 增加 3 个里程碑日期）
- 仓储（7）：`repository/*Repository`
- 服务（7）：`service/{AuthService,ProjectService,SubjectService,BudgetVersionService,BalanceService,DashboardService,AuditService}`（`ProjectService` 增加枚举校验与 `getPhaseMonths`）
- 接口（8）：`controller/{Auth,Project,Subject,Budget,Balance,Dashboard,Health}Controller`（`ProjectController` 增加 `GET /api/projects/{projectId}/phase-months`）
- DTO：`dto/{AuthDtos,ProjectDtos,SubjectDtos,BudgetDtos,BalanceDtos,DashboardSummary}`（`ProjectDtos` 增加日期字段与 `PhaseMonthsDto/ProjectCalendarDto`）
- 单元测试（5 类 19 用例）：`src/test/java/com/rdbudget/{security/JwtServiceTest,service/BalanceServiceTest,service/BudgetVersionServiceTest,service/ProjectServiceTest,service/PhaseCalendarTest}`

### 2.3 前端 `frontend/`（Vue 3 + Vite 5 + Element Plus）

- 构建与部署：`Dockerfile`、`.dockerignore`、`nginx.conf`、`package.json`、`package-lock.json`、`vite.config.js`、`index.html`
- 应用：`src/{main.js,App.vue}`、`router/index.js`、`stores/user.js`、`constants/roles.js`、`layouts/MainLayout.vue`、`styles/main.css`、`utils/format.js`
- API：`src/api/{http,auth,projects,subjects,budgets,dashboard}.js`（`projects.js` 增加 `getPhaseMonths`）
- 页面：`views/{Login,Dashboard,ProjectList,ProjectForm,ProjectDetail,SubjectList,BudgetEntry,BudgetReview,Forbidden}View.vue`
  - `ProjectFormView.vue`：项目等级 新平台/高难度定制/中等难度定制/低难度定制/纯衍生、客户等级 S/A/B/C/D、当前节点 Charter/TR3/TR4/TR4a/TR5/TR6/EWP（未立项状态仅「未立项」）、TR4/T0/TR5 日期选择器、遗留非法值归一化；
  - `ProjectListView.vue`：等级列展示新枚举（列宽 130）；`ProjectDetailView.vue`：展示项目等级/客户等级与 TR4/T0/TR5 日期；
  - `BudgetEntryView.vue`：两层表头（4 阶段 → 自然月）、无月份选择器、左侧科目/参考数量与右侧行合计冻结、底部合计行、逐月切片保存、未立项/缺少日期提示。

## 3. 启动与验证步骤

### 3.1 一键启动

```bash
docker compose up -d --build
```

- 服务：mysql（宿主 33061）、backend（8081）、frontend（8080:80，nginx 代理 `/api/`）；
- 等待 `docker compose ps` 中 mysql/backend 为 healthy，浏览器打开 http://localhost:8080；
- Flyway 顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql` 与 `V3__project_level_and_customer_grade_enum.sql`（旧库按未执行版本增量迁移）；
- 账号：`admin / admin123`（其余 6 个账号密码 `123456`，见 README）。

### 3.2 功能验收路径（详见 `docs/demo-guide.md`）

1. `admin` 登录 → 首页 4 张卡片 → 左侧菜单按角色显示；
2. `pmo` 新建项目 R27002：项目等级恰好 5 项（新平台/高难度定制/中等难度定制/低难度定制/纯衍生）、客户等级恰好 5 项（S/A/B/C/D）、当前节点 Charter/TR3/TR4/TR4a/TR5/TR6/EWP、里程碑日期（立项/TR4/T0/TR5/EWP）→ 检索/详情/编辑 → `admin` 删除；R27999 状态改为立项完成时节点清空需重选；
3. 种子核对：R27001 项目等级 新平台、客户等级 A、节点 TR4、TR4 2026-04-30 / T0 2026-07-31 / TR5 2026-09-30 / EWP 2026-12-31；R27999 项目等级 中等难度定制、客户等级 C、节点未立项、日期为空；编辑页回填显示新枚举，旧值/非法值重置为空；
4. `admin` 科目字典 14 项，停用「快递费」→ 录入页不再出现 → 恢复；
5. `finance` 预算录入：选 R27001 → 新建版本 V1.0 → 两层表头（KO-TR4 2026-01~04 / TR4-T0 05~07 / T0-TR5 08~09 / TR5-维护 10~12），无月份选择器，金额初始为空，按承担方填写 → 保存 → 回显；
6. R27999 在录入页禁用；清空 R27001 阶段日期后进入录入页显示缺少阶段日期提示且不展示表格；
7. 提交会审 → `finlead` 会审：驳回（意见回显）→ 修改重新提交 → 批准；
8. 项目详情显示已批准版本与科目余额；新建 V2.0 自动带入全部阶段×月份明细，批准后 V1.0 冻结；
9. `auditor` 可查看会审明细，无批准/驳回按钮；
10. 阶段日历与余额接口：

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
curl -s "http://localhost:8081/api/projects/R27001/phase-months" \
  -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8081/api/balances?projectId=R27001&subjectCode=SAMPLE" \
  -H "Authorization: Bearer $TOKEN"
```

第一段期望返回 4 个阶段分组与 12 个自然月；第二段期望返回有效版本号与 `baseline`，`occupied/incurred` 为 0。

## 4. 功能对照需求清单

### 4.1 业务规则

| 编号 | 需求 | 实现与验证 | 结论 |
| --- | --- | --- | --- |
| BR-01-1 | 仅「立项完成」及之后状态可录预算，否则提示「项目未立项」 | 后端 `PROJECT_NOT_INITIATED`，E2E 对 R27999 断言通过；前端禁用未立项项目并提示 | 满足 |
| BR-01-2 | 科目×阶段×月份×承担方录入（4 阶段、公司/客户承担） | 两层表头按 (阶段, 月份) 写格；E2E 切片保存/回显/切片隔离与非法阶段/月份/重复维度 400 通过 | 满足 |
| BR-01-3 | 草稿/会审中不计入余额，批准后计入 | 有效版本=max(已批准/已冻结)；E2E 批准后 SAMPLE baseline=180000、occupied=0 | 满足 |
| BR-01-4 | 修正走新版本全量快照，不覆盖已批准版本 | V2.0 自动快照 V1 全部阶段×月份明细（5 行/230000）；V1 变已冻结 | 满足 |
| BR-01-5 | 不预置金额；样机/手板显示参考数量提示 | 金额输入框初始为空；SAMPLE/TOOL_PROTO 参考数量提示 | 满足 |
| BR-01-6（返工第 3 轮） | 项目枚举约束：项目等级 新平台/高难度定制/中等难度定制/低难度定制/纯衍生，客户等级 S/A/B/C/D，当前节点 Charter/TR3/TR4/TR4a/TR5/TR6/EWP（未立项项目为「未立项」） | 后端校验非法值 400；前端下拉与种子一致；E2E 非法等级（含历史 `S`、`TR4`）/客户等级 `E`/节点/哨兵冲突/遗留 `-` 均 400；V3 增量迁移旧库通过 | 满足 |
| BR-01-7（返工） | 阶段-月份归属：KO-TR4 立项月~TR4 月；TR4-T0 TR4 次月~T0；T0-TR5 T0 次月~TR5；TR5-维护 TR5 次月~EWP | `PhaseCalendar` + `phase-months` 接口；R27001 拆分 4 组 12 月（01~04/05~07/08~09/10~12）；单元与 E2E 通过 | 满足 |

### 4.2 验收标准（AC）

| 编号 | 验收标准 | 验证方式 | 结论 |
| --- | --- | --- | --- |
| AC-01-1 | R27999 录入预算被拒并提示「项目未立项」 | E2E：创建版本返回 400 `PROJECT_NOT_INITIATED`；前端禁用与提示 | 通过 |
| AC-01-2 | R27001 按科目×阶段×月份录入保存成功、明细齐全、无重复 | 两层表头 14 科目 × 12 自然月；E2E 跨阶段跨月份切片保存/回显合计正确 | 通过 |
| AC-01-3 | 重复维度拦截提示 | E2E：同科目同阶段同月份重复行返回 400 `DUPLICATE_DIMENSION` | 通过 |
| AC-01-4 | 草稿不计余额，finlead 批准后计入 | E2E：批准后 SAMPLE baseline=180000、occupied=0；V2 批准后随 V2.0 更新 | 通过 |
| AC-01-5 | 录入页金额初始为空、工具栏无月份选择器、表头两层、合计行与冻结列 | 前端 `BudgetEntryView.vue` 实现 + `npm run build` 产物校验；E2E 数据链路 | 通过 |
| AC-01-6（返工第 3 轮） | 项目等级/客户等级新枚举全链路一致（列表/详情/编辑回填），非法值 400，旧库可增量迁移 | 单元测试（5 合法等级 + 5 合法客户等级逐一断言、非法值 400）+ E2E 种子/非法值断言 + `rd_budget_upgrade` 库 V1→V2→V3 升级断言 + Compose 旧卷冒烟 + 浏览器实测 | 通过 |
| AC-01-7（返工） | 预算录入两层表头（阶段→自然月）、无月份选择器、按承担方保存回显、V2.0 自动带入阶段×月份明细 | 单元测试（两层网格保存回显、快照）+ E2E（两层切片/回显/V2 快照）+ Compose 代理 `phase-months` 冒烟 | 通过 |
| AC-01-8（新增） | 编辑项目页两个下拉恰好为业务口径 5+5 项，页面正常渲染并可回填 | headless Chrome 实测：登录→编辑 R27001，读取下拉选项与回填值，截图 `evidence/ui-*.png`，日志 `evidence/ui-verify.log` | 通过 |
| AC-AUTH-1 | 未登录访问跳转 `/login`；JWT 失效 401 | 路由守卫 + axios 401 清理会话跳转 | 通过 |
| AC-AUTH-2 | applicant 写预算 403；finance 审批 403 | E2E：申请人建项目 403、财务审批/改科目 403、审计员审批 403 | 通过 |
| AC-AUTH-3 | 菜单按角色矩阵显隐 | `constants/roles.js` + 路由 meta 角色校验；403 页 | 通过 |

### 4.3 范围清单

| 需求 | 交付 |
| --- | --- |
| 工程骨架 / Flyway V1+V2+V3 / 7 表 / 种子 | 完成（7 账号、14 科目、2 项目、3 配置；V2 修正节点/日期，V3 修正项目等级/客户等级种子） |
| 登录与 RBAC（7 角色） | 完成（JWT HS256 8h） |
| 项目主数据 CRUD（含枚举与里程碑日期） | 完成（有预算数据拒删，仅 ADMIN 可删；非法枚举 400） |
| 科目字典启停 | 完成（仅 ADMIN，停用后录入页隐藏） |
| 预算基线全流程（两层表头录入） | 完成（草稿→会审中→已批准/已冻结、快照、审计） |
| 阶段-月份日历接口 | 完成（`GET /api/projects/{projectId}/phase-months`） |
| 余额接口（occupied/incurred=0） | 完成 |
| 仪表盘 4 卡片 | 完成（待办为占位 0） |
| audit_log | 完成（5 类动作） |
| 不做项：预算调整、费用申请、报表、结算、外部对接 | 未实现（符合范围） |

## 5. 返工复测结果

- 后端 `mvn test`（Docker/JDK21）：**BUILD SUCCESS，19/19 通过**（新增 5 合法项目等级、5 合法客户等级枚举断言），日志 `evidence/mvn-test.log`；
- 后端打包 `mvn package -DskipTests`：成功，日志 `evidence/backend-package.log`；
- 前端 `npm ci` + `npm run build`：成功（产物含新枚举表单与两层表头录入页），日志 `evidence/frontend-ci.log`、`evidence/frontend-build.log`；
- API 端到端（独立 MySQL 8.0 + jar 容器，`e2e-api.sh`）：**92/92 断言通过**，含 R27001 新平台/A 与 R27999 中等难度定制/C 种子、非法枚举（含历史 `S`/客户等级 `E`）400、R27001 日历 4 组 12 月、两层切片保存回显、V2.0 快照、余额、审计与旧库 V2+V3 增量迁移，日志 `evidence/e2e-api.log`、脚本 `evidence/e2e-api.sh`；
- `docker compose config -q` 通过；三容器（旧库卷）冒烟通过：Flyway history 1、2、3 均 success，nginx `/api/health` 200、登录成功、R27001 返回 `projectLevel=新平台/customerGrade=A`、R27999 返回 `中等难度定制/C`、SPA `/` 与 `/projects` 200，日志 `evidence/compose-verify.log`；
- 浏览器实测（headless Chrome）：登录 → 编辑 R27001 → 下拉选项 projectLevels=5 项新口径、customerGrades=S/A/B/C/D，回填 新平台/A/TR4，详情展示正确；截图 `evidence/ui-login.png`、`ui-project-edit.png`、`ui-project-level-options.png`、`ui-customer-grade-options.png`、`ui-project-detail.png`，日志 `evidence/ui-verify.log`。

详见 `docs/test-report.md`。

## 6. 遗留问题与假设

### 6.1 已知问题

1. 本机无法直连 Docker Hub 与 Maven Central：验证使用 `docker.m.daocloud.io` 基础镜像与阿里云 Maven 镜像；仓库保持标准镜像名，正常网络环境可直接构建。
2. 本机透明加密代理曾将源码/前端产物置为密文；本轮浏览器实测前发现容器内 JS 为密文导致白屏，已通过宿主流式写入明文恢复并记录；提交前已扫描源码无密文。
3. 前端主 chunk 约 1.07 MB（gzip 356 kB），未做代码分割；不影响功能。
4. 浏览器自动化覆盖登录、编辑项目枚举与详情展示；预算录入表格仍建议按 `docs/demo-guide.md` 人工走查。

### 6.2 假设（实现决策）

1. 新增 `budget_version` 版本头表（第 7 张表），支撑空草稿与版本级状态/审批信息；明细唯一键仍为 `(project_id, version, subject_code, phase, month, bear_party)`。
2. 增加全局会审列表接口 `GET /api/budget-versions`（status/page/size），供会审页使用。
3. 会审列表与版本详情接口对所有已登录用户开放读取；前端菜单仅对 ADMIN/FIN_LEAD/AUDITOR 展示会审页。写操作与审批严格按角色限制。
4. 「3 个月」按基础数据月份维度（`YYYY-MM`）实现，阶段固定 KO-TR4 / TR4-T0 / T0-TR5 / TR5-维护 四段。
5. 迭代 1 的 `occupied`/`incurred` 恒为 0，待费用申请与结算迭代接入。
6. 按步骤要求以单次 `feat:` 提交交付本迭代（工单 M1–M3 合并），提交信息采用 M3 语义。
7. **（返工）** 阶段-月份归属按自然月闭区间：KO-TR4 = 立项月~TR4 月；其余阶段起始为上一节点次月、结束为下一节点当月；日期缺失或区间倒挂时对应阶段月份为空（不报错），页面提示缺少阶段日期。
8. **（返工）** 既有 `V1__init.sql` 已执行不修改，枚举注释、种子修正与里程碑日期字段通过 `V2__project_enums_and_milestone_dates.sql` 增量迁移；旧库 `flyway_schema_history` 记录 V2 后自动升级。
9. **（返工）** `project_level`、`customer_grade`、`current_node`、里程碑日期均允许为空（兼容存量数据）；非空时严格校验枚举；「未立项」哨兵节点仅当项目状态为「未立项」时合法，已立项项目该字段必须为 Charter/TR3/TR4/TR4a/TR5/TR6/EWP。
10. **（返工第 3 轮）** 项目等级按业务口径修正为 新平台/高难度定制/中等难度定制/低难度定制/纯衍生；客户等级补 S 级为 S/A/B/C/D；V2 已占用，新增 `V3__project_level_and_customer_grade_enum.sql`，不改 V1/V2。
11. **（返工第 3 轮）** R27999 客户等级原为遗留非法值 `-`，V3 统一修正为合法值 `C`（工单仅明确 R27001 保持 A，其余演示数据取合法值 C）。
12. **（返工第 3 轮）** 编辑页遇到旧值/非法值时重置为空待选，不允许静默保留；保存非法枚举由后端返回 400 `VALIDATION_ERROR`。

## 7. 验收检查清单

- [ ] `docker compose up -d --build` 一键启动成功，三服务健康，Flyway V1/V2/V3 均成功
- [ ] http://localhost:8080 使用 `admin/admin123` 登录成功
- [ ] 项目表单/详情：项目等级 5 项新口径、客户等级 S/A/B/C/D、节点 Charter/TR3/TR4/TR4a/TR5/TR6/EWP、TR4/T0/TR5 日期，种子 R27001 新平台/A、R27999 中等难度定制/C
- [ ] 预算录入两层表头（KO-TR4 01~04、TR4-T0 05~07、T0-TR5 08~09、TR5-维护 10~12），无月份选择器，左侧冻结与底部合计行正常
- [ ] 6 条 AC + 3 条 AUTH + 2 条返工 AC + 浏览器枚举 AC 按 `docs/demo-guide.md` 走查通过
- [ ] 会审批准后余额生效、V2 快照（含阶段×月份明细）与 V1 冻结符合预期
- [ ] 接受 `docs/design.md`、`docs/test-report.md` 与本报告
