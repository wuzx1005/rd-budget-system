# 迭代 1 测试报告（自测，含返工复测）

- 日期：2026-12-14
- 范围：研发预算管理系统迭代 1（登录与权限、项目主数据、科目字典、预算基线录入与会审、余额接口、仪表盘、审计）
- 代码基线：`main@5cf7cc5`（返工前）；返工提交：`fd5d443`（代码/测试/迁移）、`3e92827`（设计/演示/README 文档）

## 1. 测试环境

| 项 | 说明 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 / Java 21，Maven 3.9 容器（`maven:3.9-eclipse-temurin-21`），Maven 依赖经阿里云镜像 |
| 前端 | Node（本机 npm），`npm ci` + `npm run build`（Vite 5） |
| 数据库（E2E） | MySQL 8.0 独立容器，Flyway 顺序执行 `V1__init.sql` + `V2__project_enums_and_milestone_dates.sql` |
| 部署冒烟 | `docker compose`（mysql/backend/frontend），nginx 反向代理 `/api` 到 backend:8081；使用迭代 1 旧库卷验证 V2 增量迁移 |
| 端到端脚本 | `e2e-api.sh`（后端 jar 容器 + MySQL 容器，5 个角色账号） |

## 2. 构建结果（返工复测）

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 后端单元测试 | `mvn -B test`（Docker，JDK 21） | **BUILD SUCCESS**，Tests run: 17, Failures: 0, Errors: 0, Skipped: 0 |
| 后端打包 | `mvn -B package -DskipTests` | BUILD SUCCESS，产物覆盖 E2E 使用的 jar |
| 前端依赖安装 | `npm ci` | 成功（exit 0） |
| 前端生产构建 | `npm run build` | 成功（exit 0），产物包含两层表头录入页（`BudgetEntryView-*.js`）与项目表单枚举/日期 |
| Compose 配置校验 | `docker compose config -q` | 通过 |
| Docker Compose 冒烟 | 旧库卷增量启动三容器 | 通过，Flyway V1/V2 均 success，nginx 代理与 SPA 正常 |

日志：`evidence/mvn-test.log`、`evidence/frontend-ci.log`、`evidence/frontend-build.log`、`evidence/e2e-api.log`、`evidence/compose-verify.log`。

## 3. 测试用例与结果

### 3.1 后端单元测试（17/17 通过）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `JwtServiceTest.generatesAndParsesToken` | 签发/解析 JWT：subject、username、role、有效期 8h | 通过 |
| `PhaseCalendarTest.splitsR27001IntoFourPhasesAndTwelveMonths` | R27001 日期拆分为 4 组/12 月；TR5-维护 3 个月（2026-10~12） | 通过 |
| `PhaseCalendarTest.returnsEmptyMonthsWhenAllDatesMissing` | 日期全空时仍返回 4 组但月份为空 | 通过 |
| `PhaseCalendarTest.omitsInvertedOrPartialRanges` | 部分/倒挂日期区间为空，其余阶段正常（TR5-维护 2026-02~03） | 通过 |
| `ProjectServiceTest.rejectsIllegalProjectLevel` | 项目等级 `TR4` → 400 `VALIDATION_ERROR`「项目等级不合法，仅支持 S/A/B/C」 | 通过 |
| `ProjectServiceTest.rejectsIllegalCustomerGrade` | 客户等级 `E` → 400「客户等级不合法，仅支持 A/B/C/D」 | 通过 |
| `ProjectServiceTest.rejectsIllegalCurrentNode` | 当前节点 `KO` → 400「当前节点不合法，仅支持 Charter/TR3/TR4/TR4a/TR5/TR6/EWP」 | 通过 |
| `ProjectServiceTest.allowsUninitiatedNodeOnlyForUninitiatedStatus` | 「未立项」仅状态为未立项时合法，已立项项目传「未立项」→ 400 | 通过 |
| `ProjectServiceTest.persistsMilestoneDatesAndValidEnums` | 合法枚举与 TR4/T0/TR5 日期落库并回显 | 通过 |
| `ProjectServiceTest.phaseMonthsReturnsSplitForProject` | 项目日历服务返回 R27001 4 组月份 | 通过 |
| `BudgetVersionServiceTest.createVersionRejectsProjectNotInitiated` | 未立项项目创建版本抛 `PROJECT_NOT_INITIATED`（400） | 通过 |
| `BudgetVersionServiceTest.saveLinesRejectsDuplicateDimension` | 同维度（科目+阶段）重复行抛 `DUPLICATE_DIMENSION` | 通过 |
| `BudgetVersionServiceTest.budgetEligibilityRequiresInitiatedStatus` | 状态门槛（立项完成/开发中可录）与版本号 `V2.0` 规则 | 通过 |
| `BudgetVersionServiceTest.savesAndEchoesTwoLevelGridAcrossPhasesAndMonths` | 两层表头按 (阶段, 月份) 切片保存并回显；跨阶段跨月份累计；承担方切片隔离 | 通过 |
| `BudgetVersionServiceTest.newVersionSnapshotsAllPhaseMonthLinesFromEffectiveVersion` | 有效版本（含多阶段×月份明细）创建新版本 V2.0 草稿时全量快照带入 | 通过 |
| `BalanceServiceTest.returnsZeroBalanceWhenNoEffectiveVersion` | 无有效版本时余额全 0、version 为空 | 通过 |
| `BalanceServiceTest.sumsEffectiveVersionAmount` | 有效 V1.0 明细求和：baseline=1000.00、occupied=0、available=1000.00 | 通过 |

### 3.2 API 端到端（84/84 断言通过）

执行方式：MySQL 8.0 容器 + 后端 jar 容器，脚本覆盖 5 个角色账号；完整输出见 `evidence/e2e-api.log`。

| 分组 | 覆盖内容 | 结果 |
| --- | --- | --- |
| 登录/健康检查 | 5 账号登录、`/api/health`、`/api/auth/me` 角色、仪表盘 projectCount=2 | 通过 |
| 种子/主数据 | 项目 2 个、科目 14 个；R27001 `projectLevel=S`、`currentNode=TR4`、TR4/T0/TR5 日期；R27999 `projectLevel=B`、`currentNode=未立项`、日期为 null | 通过 |
| RBAC | 申请人建项目 403、财务改科目 403、审计员审批 403 | 通过 |
| 科目字典 | ADMIN 停用 SAMPLE→状态落库 false→恢复 | 通过 |
| 枚举校验 | 非法项目等级/非法节点/已立项传「未立项」/遗留客户等级 `-` 均 400 `VALIDATION_ERROR` | 通过 |
| 项目创建/更新/删除 | R27002 带枚举与里程碑日期创建 201、phase-months 4 组 12 月、非法更新 400、删除 204；R27999 未立项状态更新保持节点「未立项」 | 通过 |
| 阶段-月份日历 | R27001：KO-TR4 2026-01~04、TR4-T0 05~07、T0-TR5 08~09、TR5-维护 10~12（12 月/4 组）；R27999 月份为空 | 通过 |
| 未立项项目 | R27999 创建预算版本 → `PROJECT_NOT_INITIATED` | 通过 |
| 两层表头录入 | 按月切片：2026-01 公司承担 170000（2 行）、2026-02 客户承担后合计 200000、2026-05 TR4-T0 20000、2026-10 TR5-维护 10000 → 5 行合计 230000；回显各 (科目, 阶段, 月份, 承担方, 金额)；重复维度/非法月份/非法阶段/未知科目均 400 | 通过 |
| 状态流转 | 提交 200、重复提交 409、会审中编辑 409、驳回（原因必填）回显并保留 5 行、重新提交、批准 | 通过 |
| 余额接口 | SAMPLE baseline=180000、occupied=0、versionLabel=V1.0；V2 批准后随 V2.0 更新 | 通过 |
| 版本快照 | V2.0 自动带入 V1 全部 5 行明细（含 TR4-T0 2026-05 20000、TR5-维护 2026-10 10000），合计 230000；V2 批准后 V1 变已冻结 | 通过 |
| 审计 | audit_log 记录 LOGIN/BUDGET_SAVE/BUDGET_SUBMIT/BUDGET_APPROVE/BUDGET_RETURN 等 ≥5 类 | 通过 |
| 旧库增量迁移 | 对仅执行过 V1 的 `rd_budget_upgrade` 库执行 V2 成功：R27001 迁移为 S/TR4/2026-04-30/2026-07-31/2026-09-30；R27999 为 B/未立项/NULL | 通过 |

### 3.3 部署冒烟（返工复测，通过）

- 在迭代 1 旧库卷（已有 Flyway V1 历史）上启动 mysql/backend/frontend：Flyway history 显示 `1 init` 与 `2 project enums and milestone dates` 均 success，旧库种子被 V2 修正；
- nginx 代理：`GET /api/health` 200，`admin/admin123` 经 8080 登录成功；
- `/api/projects/R27001` 返回 `projectLevel=S` 与 tr4/t0/tr5 日期；`/api/projects/R27001/phase-months` 经代理返回 4 组 12 月；
- SPA：`/` 与 `/projects` 均 200，页面标题「研发项目预算管理系统」。
- 记录：`evidence/compose-verify.log`。

## 4. 本轮修复的失败项与返工缺陷

1. **返工缺陷 1（项目枚举/里程碑日期）**：`V1__init.sql` 未改动，新增 `V2__project_enums_and_milestone_dates.sql` 调整注释、补充 `tr4_date/t0_date/tr5_date` 并迁移种子（R27001 S/TR4 及日期；R27999 B/未立项/空日期）；后端校验非法枚举返回 400；前端下拉与日期字段同步。复测：单元测试 6 项 + E2E 枚举/迁移断言全部通过。
2. **返工缺陷 2（两层表头）**：新增 `PhaseCalendar` 与 `GET /api/projects/{projectId}/phase-months`；预算录入页改为阶段→自然月两层表头、移除月份选择器、左侧科目/参考数量冻结、底部合计、逐月切片保存；后端维度与提交/批准/快照/余额语义不变。复测：单元测试 5 项 + E2E 录入/快照/旧库升级断言全部通过。
3. **后端容器编译失败：`AuthService.java` 非法字符**（迭代 1 自测）：本机透明加密代理将文件置为密文（`%TSD-Header-###%`），容器内读到密文导致 javac 报错。修复：主机侧重写恢复明文并全仓扫描；本轮返工再次扫描全部变更文件无密文。
4. **单元测试编译错误**：新增用例中误将 `lines()` 元素声明为 `BudgetBaseline`，修正为 `LineDto` 后通过。
5. **`PhaseCalendarTest` 期望值错误**：倒挂/部分日期用例期望 T0-TR5 为空但实际产生月份，调整用例日期与期望后通过；实现逻辑未变。
6. **R27999 遗留客户等级 `-` 编辑问题**：表单回填非法历史值时下拉无匹配，前端编辑页对非法等级/节点做归一化（清空待选），后端对 `-` 返回 400；E2E 断言通过。
7. **E2E 数值断言误报**：`BigDecimal` 序列化为 `170000.00`，改为数值布尔断言。

## 5. 已知问题与限制

1. **镜像与依赖源**：本机无法直连 Docker Hub 与 Maven Central。验证时基础镜像经 `docker.m.daocloud.io` 拉取并本地重打标准 tag，Maven 依赖走阿里云镜像；仓库 `Dockerfile`/`docker-compose.yml` 保持标准镜像名，其他网络环境可直接 `docker compose up -d --build`。
2. **透明加密代理**：本机存在按内容加密文件的代理，可能导致容器内读到密文；已在提交前扫描并修复。若在新环境出现同类编译错误，可重写该文件恢复明文。
3. **前端产物体积**：主 chunk `index-*.js` 约 1.07 MB（gzip 355 kB），构建提示超过 500 kB；迭代 1 未做代码分割，功能不受影响，后续迭代可优化。
4. **UI 自动化**：本轮无浏览器自动化用例；前端以 `npm run build` + nginx 代理登录与 SPA 回退冒烟 + API 层 84 项断言覆盖，两层表头交互建议按 `docs/demo-guide.md` 人工走查。
5. **占位实现**：余额接口 `occupied`/`incurred` 固定为 0、首页待办数为占位，符合迭代 1 范围（费用申请与结算不在本期）。

## 6. 结论

返工后后端 17 个单元测试、前端依赖安装与生产构建、Compose 配置校验、API 端到端 84 项断言、旧库 V2 增量迁移与部署冒烟全部通过。两项验收缺陷已按设计文档修复并完成自动化与端到端复测，迭代 1 达到验收要求，可再次提交人工验收。
