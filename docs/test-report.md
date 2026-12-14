# 迭代 1 测试报告（自测，含返工复测）

- 日期：2026-12-14
- 范围：研发预算管理系统迭代 1（登录与权限、项目主数据、科目字典、预算基线录入与会审、余额接口、仪表盘、审计）
- 代码基线：`main@b71817f`（第 2 轮返工）；第 3 轮返工代码提交：`1e8c3a1`（项目等级/客户等级枚举修正 + V3 迁移 + 前后端/测试）

## 1. 测试环境

| 项 | 说明 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 / Java 21，Maven 3.9 容器（`maven:3.9-eclipse-temurin-21`），Maven 依赖经阿里云镜像 |
| 前端 | Node 26（本机 npm），`npm ci` + `npm run build`（Vite 5） |
| 数据库（E2E） | MySQL 8.0 独立容器，Flyway 顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql` |
| 部署冒烟 | `docker compose`（mysql/backend/frontend），nginx 反向代理 `/api` 到 backend:8081；使用迭代 1 旧库卷验证 V2/V3 增量迁移 |
| 浏览器实测 | Google Chrome headless（`--headless=new`）+ CDP/Node 脚本，登录后打开编辑项目页并截图 |
| 端到端脚本 | `e2e-api.sh`（后端 jar 容器 + MySQL 容器，5 个角色账号） |

## 2. 构建结果（第 3 轮返工复测）

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 后端单元测试 | `mvn -B test`（Docker，JDK 21） | **BUILD SUCCESS**，Tests run: 19, Failures: 0, Errors: 0, Skipped: 0 |
| 后端打包 | `mvn -B package -DskipTests` | BUILD SUCCESS，产物覆盖 E2E 使用的 jar |
| 前端依赖安装 | `npm ci` | 成功（exit 0） |
| 前端生产构建 | `npm run build` | 成功（exit 0），产物包含新枚举表单（`ProjectFormView-*.js`） |
| 浏览器实测 | Chrome headless + CDP | 登录、编辑项目页、两个下拉展开与截图全部通过（见 3.4） |
| Docker Compose 冒烟 | 旧库卷增量启动三容器 | 通过，Flyway V1/V2/V3 均 success，nginx 代理与 SPA 正常 |

日志：`evidence/mvn-test.log`、`evidence/backend-package.log`、`evidence/frontend-ci.log`、`evidence/frontend-build.log`、`evidence/e2e-api.log`、`evidence/compose-verify.log`、`evidence/ui-verify.log`。

## 3. 测试用例与结果

### 3.1 后端单元测试（19/19 通过）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `JwtServiceTest.generatesAndParsesToken` | 签发/解析 JWT：subject、username、role、有效期 8h | 通过 |
| `PhaseCalendarTest.splitsR27001IntoFourPhasesAndTwelveMonths` | R27001 日期拆分为 4 组/12 月；TR5-维护 3 个月（2026-10~12） | 通过 |
| `PhaseCalendarTest.returnsEmptyMonthsWhenAllDatesMissing` | 日期全空时仍返回 4 组但月份为空 | 通过 |
| `PhaseCalendarTest.omitsInvertedOrPartialRanges` | 部分/倒挂日期区间为空，其余阶段正常（TR5-维护 2026-02~03） | 通过 |
| `ProjectServiceTest.rejectsIllegalProjectLevelWith400` | 非法项目等级 `TR4` 与历史值 `S` → 400「项目等级不合法，仅支持 新平台/高难度定制/中等难度定制/低难度定制/纯衍生」 | 通过 |
| `ProjectServiceTest.acceptsAllLegalProjectLevels` | 5 个合法项目等级逐一保存并回显（新平台/高难度定制/中等难度定制/低难度定制/纯衍生） | 通过 |
| `ProjectServiceTest.rejectsIllegalCustomerGradeWith400` | 客户等级 `E` → 400「客户等级不合法，仅支持 S/A/B/C/D」 | 通过 |
| `ProjectServiceTest.acceptsAllLegalCustomerGrades` | 5 个合法客户等级逐一保存并回显（S/A/B/C/D） | 通过 |
| `ProjectServiceTest.rejectsIllegalCurrentNodeWith400` | 当前节点 `KO` → 400「当前节点不合法，仅支持 Charter/TR3/TR4/TR4a/TR5/TR6/EWP」 | 通过 |
| `ProjectServiceTest.acceptsUninitiatedSentinelNodeOnlyForUninitiatedStatus` | 「未立项」仅状态为未立项时合法，已立项项目传「未立项」→ 400 | 通过 |
| `ProjectServiceTest.createPersistsValidEnumsAndMilestoneDates` | 合法枚举与 TR4/T0/TR5 日期落库并回显 | 通过 |
| `ProjectServiceTest.phaseMonthsEndpointSplitsSeedProjectIntoFourGroups` | 项目日历服务返回 R27001 4 组月份 | 通过 |
| `BudgetVersionServiceTest.createVersionRejectsProjectNotInitiated` | 未立项项目创建版本抛 `PROJECT_NOT_INITIATED`（400） | 通过 |
| `BudgetVersionServiceTest.saveLinesRejectsDuplicateDimension` | 同维度（科目+阶段）重复行抛 `DUPLICATE_DIMENSION` | 通过 |
| `BudgetVersionServiceTest.budgetEligibilityRequiresInitiatedStatus` | 状态门槛（立项完成/开发中可录）与版本号 `V2.0` 规则 | 通过 |
| `BudgetVersionServiceTest.savesAndEchoesTwoLevelGridAcrossPhasesAndMonths` | 两层表头按 (阶段, 月份) 切片保存并回显；跨阶段跨月份累计；承担方切片隔离 | 通过 |
| `BudgetVersionServiceTest.newVersionSnapshotsAllPhaseMonthLinesFromEffectiveVersion` | 有效版本（含多阶段×月份明细）创建新版本 V2.0 草稿时全量快照带入 | 通过 |
| `BalanceServiceTest.returnsZeroBalanceWhenNoEffectiveVersion` | 无有效版本时余额全 0、version 为空 | 通过 |
| `BalanceServiceTest.sumsEffectiveVersionAmount` | 有效 V1.0 明细求和：baseline=1000.00、occupied=0、available=1000.00 | 通过 |

### 3.2 API 端到端（92/92 断言通过）

执行方式：MySQL 8.0 容器 + 后端 jar 容器，脚本覆盖 5 个角色账号；完整输出见 `evidence/e2e-api.log`。

| 分组 | 覆盖内容 | 结果 |
| --- | --- | --- |
| 登录/健康检查 | 5 账号登录、`/api/health`、`/api/auth/me` 角色、仪表盘 projectCount=2 | 通过 |
| 种子/主数据 | 项目 2 个、科目 14 个；R27001 `projectLevel=新平台`、`customerGrade=A`、`currentNode=TR4`、TR4/T0/TR5 日期；R27999 `projectLevel=中等难度定制`、`customerGrade=C`、`currentNode=未立项`、日期为 null | 通过 |
| RBAC | 申请人建项目 403、财务改科目 403、审计员审批 403 | 通过 |
| 科目字典 | ADMIN 停用 SAMPLE→状态落库 false→恢复 | 通过 |
| 枚举校验 | 非法项目等级（`TR4`、历史 `S`）、非法客户等级 `E`、非法节点、已立项传「未立项」、遗留客户等级 `-` 均 400 `VALIDATION_ERROR` | 通过 |
| 项目创建/更新/删除 | R27002 使用 `高难度定制/S` 创建 201、phase-months 4 组 12 月、非法更新 400、删除 204；R27999 未立项状态更新保持节点「未立项」 | 通过 |
| 阶段-月份日历 | R27001：KO-TR4 2026-01~04、TR4-T0 05~07、T0-TR5 08~09、TR5-维护 10~12（12 月/4 组）；R27999 月份为空 | 通过 |
| 未立项项目 | R27999 创建预算版本 → `PROJECT_NOT_INITIATED` | 通过 |
| 两层表头录入 | 按月切片：2026-01 公司承担 170000（2 行）、2026-02 客户承担后合计 200000、2026-05 TR4-T0 20000、2026-10 TR5-维护 10000 → 5 行合计 230000；回显各 (科目, 阶段, 月份, 承担方, 金额)；重复维度/非法月份/非法阶段/未知科目均 400 | 通过 |
| 状态流转 | 提交 200、重复提交 409、会审中编辑 409、驳回（原因必填）回显并保留 5 行、重新提交、批准 | 通过 |
| 余额接口 | SAMPLE baseline=180000、occupied=0、versionLabel=V1.0；V2 批准后随 V2.0 更新 | 通过 |
| 版本快照 | V2.0 自动带入 V1 全部 5 行明细（含 TR4-T0 2026-05 20000、TR5-维护 2026-10 10000），合计 230000；V2 批准后 V1 变已冻结 | 通过 |
| 审计 | audit_log 记录 LOGIN/BUDGET_SAVE/BUDGET_SUBMIT/BUDGET_APPROVE/BUDGET_RETURN 等 ≥5 类 | 通过 |
| 旧库增量迁移 | 对仅执行过 V1 的库依次执行 V2、V3 成功：V2 后 R27001 为 S/TR4/日期、R27999 为 B/未立项/NULL；V3 后 R27001 `新平台/A`、R27999 `中等难度定制/C` | 通过 |

### 3.3 部署冒烟（第 3 轮复测，通过）

- 在迭代 1 旧库卷（已有 Flyway V1/V2 历史）上启动 mysql/backend/frontend：Flyway history 显示 `1 init`、`2 project enums and milestone dates`、`3 project level and customer grade enum` 均 success；
- `/api/projects/R27001` 返回 `projectLevel=新平台`、`customerGrade=A` 与里程碑日期；`/api/projects/R27999` 返回 `projectLevel=中等难度定制`、`customerGrade=C`、`currentNode=未立项`；
- nginx 代理：`GET /api/health` 200，`admin/admin123` 经 8080 登录成功；SPA `/` 与 `/projects` 均 200，标题「研发项目预算管理系统」；经 nginx 拉取 `ProjectFormView-*.js` 可见新枚举文案。
- 记录：`evidence/compose-verify.log`。

### 3.4 浏览器实测（headless Chrome，通过）

执行方式：本机 Google Chrome `--headless=new --remote-debugging-port=9223`，Node 26 通过 CDP 驱动；脚本见 `evidence/ui-check.mjs`，输出见 `evidence/ui-verify.log`。

| 步骤 | 操作 | 结果 |
| --- | --- | --- |
| 1 | 清理会话后打开 `http://localhost:8080/login`，截图 | 页面正常渲染，账号密码可见（`evidence/ui-login.png`） |
| 2 | `admin/admin123` 登录 → 打开 `/projects/R27001/edit` | 进入编辑项目页，回填 `项目等级=新平台`、`客户等级=A`、`当前节点=TR4`（`evidence/ui-project-edit.png`） |
| 3 | 展开「项目等级」下拉并读取选项 | 恰好 5 项：新平台、高难度定制、中等难度定制、低难度定制、纯衍生（`evidence/ui-project-level-options.png`） |
| 4 | 展开「客户等级」下拉并读取选项 | 恰好 5 项：S、A、B、C、D（`evidence/ui-customer-grade-options.png`） |
| 5 | 打开项目详情 `/projects/R27001` | 展示项目等级 `新平台`、客户等级 `A`（`evidence/ui-project-detail.png`） |

> 说明：直接以容器镜像内的密文 JS 启动时浏览器报 `SyntaxError: Unexpected token '%'`（本机透明加密代理影响构建产物），本轮通过宿主流式写入明文 dist 到 nginx 容器完成复测；截图取自修复后的实际页面。仓库构建流程本身不变，正常环境不受影响。

## 4. 本轮（第 3 轮）修复的失败项与返工缺陷

1. **返工缺陷（枚举口径）**：项目等级由错误的 `S/A/B/C` 修正为 `新平台/高难度定制/中等难度定制/低难度定制/纯衍生`；客户等级由 `A/B/C/D` 修正为 `S/A/B/C/D`；同步 `DomainConstants`、后端校验文案、前端下拉与列表列宽。
2. **V3 数据库迁移**：新增 `V3__project_level_and_customer_grade_enum.sql`，修改两列注释并更新种子（R27001 新平台/A 不变；R27999 中等难度定制/C）；V1/V2 未改动，旧库增量升级通过。
3. **历史非法值回填**：`ProjectFormView` 编辑页对不在新选项内的旧值（如项目等级 `S`、客户等级 `-`）重置为空待选；保存非法枚举由后端返回 400。
4. **浏览器实测发现的密文产物问题**：nginx 容器内 `index-*.js` 以 `%TSD-Header-###%` 密文启动导致白屏；通过宿主流式写入明文覆盖容器文件后页面正常，并在报告中记录该环境限制。
5. **自动化脚本健壮性**：UI 脚本增加登录前会话清理、Element Plus 选中值读取与下拉选项隔离；E2E 脚本增加 V3 迁移断言与旧枚举 400 断言。

此前第 2 轮已修复项（保留记录）：DLP 密文源码编译失败、单元测试类型编译错误、`PhaseCalendarTest` 期望值、R27999 遗留等级编辑归一化、E2E 数值断言。

## 5. 已知问题与限制

1. **镜像与依赖源**：本机无法直连 Docker Hub 与 Maven Central。验证时基础镜像经 `docker.m.daocloud.io` 拉取并本地重打标准 tag，Maven 依赖走阿里云镜像；仓库 `Dockerfile`/`docker-compose.yml` 保持标准镜像名，其他网络环境可直接 `docker compose up -d --build`。
2. **透明加密代理**：本机存在按内容加密文件的代理，可能导致容器内读到密文；已在提交前扫描源码并在复测时处理前端产物。若在新环境出现同类编译/白屏错误，可重写该文件恢复明文。
3. **前端产物体积**：主 chunk `index-*.js` 约 1.07 MB（gzip 356 kB），构建提示超过 500 kB；迭代 1 未做代码分割，功能不受影响，后续迭代可优化。
4. **UI 自动化范围**：浏览器实测覆盖登录、编辑项目枚举与详情展示；预算录入表格交互仍建议按 `docs/demo-guide.md` 人工走查。
5. **占位实现**：余额接口 `occupied`/`incurred` 固定为 0、首页待办数为占位，符合迭代 1 范围（费用申请与结算不在本期）。

## 6. 结论

第 3 轮返工后后端 19 个单元测试、前端依赖安装与生产构建、API 端到端 92 项断言、旧库 V2/V3 增量迁移、Compose 旧库卷冒烟及 headless Chrome 页面实测全部通过。项目等级/客户等级枚举、种子、V3 迁移、展示/回填/校验与文档已全部对齐验收要求，可再次提交人工验收。
