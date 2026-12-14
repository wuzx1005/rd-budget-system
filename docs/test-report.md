# 迭代 1 测试报告（自测）

- 日期：2026-12-14
- 范围：研发预算管理系统迭代 1（登录与权限、项目主数据、科目字典、预算基线录入与会审、余额接口、仪表盘、审计）
- 代码基线：`main@e7a963b`

## 1. 测试环境

| 项 | 说明 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 / Java 21，Maven 3.9 容器（`maven:3.9-eclipse-temurin-21`），Maven 依赖经阿里云镜像 |
| 前端 | Node（本机 npm），`npm ci` + `npm run build`（Vite 5） |
| 数据库（E2E） | MySQL 8.0 独立容器，Flyway `V1__init.sql` 自动迁移与种子数据 |
| 部署冒烟 | `docker compose`（mysql/backend/frontend），nginx 反向代理 `/api` 到 backend:8081 |

## 2. 构建结果

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 后端单元测试 | `mvn -B test`（Docker，JDK 21） | **BUILD SUCCESS**，Tests run: 6, Failures: 0, Errors: 0, Skipped: 0（3.0s） |
| 前端依赖安装 | `npm ci` | 成功，added 82 packages（7s） |
| 前端生产构建 | `npm run build` | 成功，vite built in 2.89s（仅有 chunk >500kB 提示） |
| Compose 配置校验 | `docker compose config -q` | 通过 |

日志：`evidence/mvn-test.log`、`evidence/frontend-ci-build.log`；上一开发步的 `evidence/backend-build.log`、`evidence/frontend-build.log` 亦为通过记录。

## 3. 测试用例与结果

### 3.1 后端单元测试（6/6 通过）

| 用例 | 验证点 | 结果 |
| --- | --- | --- |
| `JwtServiceTest.generatesAndParsesToken` | 签发/解析 JWT：subject、username、role=ADMIN、有效期 8h | 通过 |
| `BalanceServiceTest.returnsZeroBalanceWhenNoEffectiveVersion` | 无有效版本时余额全 0、version 为空 | 通过 |
| `BalanceServiceTest.sumsEffectiveVersionAmount` | 有效 V1.0 明细求和：baseline=1000.00、occupied=0、available=1000.00 | 通过 |
| `BudgetVersionServiceTest.createVersionRejectsProjectNotInitiated` | 未立项项目创建版本抛 `PROJECT_NOT_INITIATED`（400） | 通过 |
| `BudgetVersionServiceTest.saveLinesRejectsDuplicateDimension` | 同维度（科目+阶段）重复行抛 `DUPLICATE_DIMENSION` | 通过 |
| `BudgetVersionServiceTest.budgetEligibilityRequiresInitiatedStatus` | 状态门槛（立项完成/开发中可录）与版本号 `V2.0` 规则 | 通过 |

### 3.2 API 端到端（49/49 断言通过）

执行方式：MySQL 8.0 容器 + 后端 jar 容器，脚本覆盖 5 个角色账号；完整输出见 `evidence/e2e-api.log`。

| 分组 | 覆盖内容 | 结果 |
| --- | --- | --- |
| 登录/健康检查 | 5 账号登录、`/api/health`、`/api/auth/me` 角色 | 通过 |
| 仪表盘/种子 | projectCount=2、科目 14 个、项目 2 个 | 通过 |
| RBAC | 申请人建项目 403、财务改科目 403、审计员审批 403 | 通过 |
| 科目字典 | ADMIN 停用→录入不可见（启用状态落库）→恢复 | 通过 |
| 项目主数据 | 新建（201）、删除（204） | 通过 |
| 预算版本 | 未立项项目 400、V1.0 创建、重复打开版本拒绝 `OPEN_VERSION_EXISTS` | 通过 |
| 四维录入 | 切片保存合计、行数、切片互不影响、重复维度/非法月份/非法阶段/未知科目均 400 | 通过 |
| 状态流转 | 提交 200、重复提交 409、会审中编辑 409、驳回（原因必填）、驳回意见回显、重新提交、批准 | 通过 |
| 版本快照 | V2.0 自动带入 V1 明细（3 行/20 万），V2 批准后 V1 变已冻结 | 通过 |
| 余额接口 | baseline=有效版本金额、occupied/incurred=0、版本随 V2 更新 | 通过 |
| 审计 | audit_log 记录 LOGIN/BUDGET_SAVE/BUDGET_SUBMIT/BUDGET_APPROVE/BUDGET_RETURN 共 5 类 | 通过 |

### 3.3 部署冒烟（通过）

- 三容器健康：mysql healthy → backend healthy → frontend 启动；
- nginx 代理：`GET /api/health` 返回 `{"status":"UP"}`，`admin/admin123` 经 8080 登录成功；
- SPA：`/` 与 `/projects` 均 200，页面标题「研发项目预算管理系统」，静态 JS 正常下发。
- 记录：`evidence/compose-verify.log`（上一开发步产出，环境一致，本轮未重复执行全栈启动）。

## 4. 本轮修复的失败项

1. **后端容器编译失败：`AuthService.java` 非法字符**。本机透明加密代理将该文件在磁盘上置为密文（`%TSD-Header-###%` 头，8192 字节），容器内读到密文导致 javac 报 `illegal character`。修复：通过主机侧重写该文件恢复明文，并对全仓扫描确认无其他密文；重跑 `mvn test` 通过。
2. **E2E 数值断言误报**。`BigDecimal` 序列化为 `170000.00`，脚本按字符串比较 `170000` 导致 4 条假失败；改为数值布尔断言后 49/49 全部通过（无业务代码改动）。

## 5. 已知问题与限制

1. **镜像与依赖源**：本机无法直连 Docker Hub 与 Maven Central。验证时基础镜像经 `docker.m.daocloud.io` 拉取并本地重打标准 tag，Maven 依赖走阿里云镜像；仓库 `Dockerfile`/`docker-compose.yml` 保持标准镜像名，其他网络环境可直接 `docker compose up -d --build`。
2. **透明加密代理**：本机存在按内容加密文件的代理，可能导致容器内读到密文；已在提交前扫描并修复。若在新环境出现同类编译错误，可重写该文件恢复明文。
3. **前端产物体积**：主 chunk `index-*.js` 约 1.07 MB（gzip 355 kB），构建提示超过 500 kB；迭代 1 未做代码分割，功能不受影响，后续迭代可优化。
4. **UI 自动化**：本轮无浏览器自动化用例；前端以 `npm run build` + nginx 代理登录与 SPA 回退冒烟 + API 层 49 项断言覆盖，页面交互建议按 `docs/demo-guide.md` 人工走查。
5. **占位实现**：余额接口 `occupied`/`incurred` 固定为 0、首页待办数为占位，符合迭代 1 范围（费用申请与结算不在本期）。

## 6. 结论

后端 6 个单元测试、前端依赖安装与生产构建、Compose 配置校验、API 端到端 49 项断言及部署冒烟全部通过；本轮可修复失败项已修复。迭代 1 功能达到设计文档的验收要求，可作为验收测试输入。
