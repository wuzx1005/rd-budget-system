# 研发项目预算管理系统 · 系统设计

> 文档性质：系统总设计（逐迭代累积）。本文件由各迭代设计步骤持续追加章节，当前包含「迭代 1 ~ 迭代 3」。

| 项目 | 内容 |
| --- | --- |
| 系统名称 | 研发项目预算管理系统（IPD 全周期 · 科目余额管控） |
| 仓库 | `rd-budget-system` |
| 主分支 | `main` |
| 当前迭代 | 迭代 3：费用申请 + 实时余额 + 余额不足软提示与两条补救路径（FR-02 / FR-03） |
| 金额规范 | 人民币元，`DECIMAL(14,2)`，页面两位小数 + 千分位 |
| 时间规范 | 后端 `Asia/Shanghai`；接口日期 `yyyy-MM-dd`，时间 ISO-8601 |

---

## 1. 概述与迭代路线

研发项目预算管理系统覆盖 IPD 全生命周期（KO → TR4 → T0 → TR5 → 维护），按「科目 × 阶段 × 月份 × 承担方」管理预算基线、预算调整、费用申请与余额管控。

迭代路线（4 轮）：

| 迭代 | 范围 |
| --- | --- |
| 迭代 1（已交付） | 工程骨架、Docker Compose、Flyway V1、登录/JWT/RBAC、项目主数据、科目字典、预算基线录入→会审→冻结（FR-01）、余额计算服务基础、配置与审计日志 |
| 迭代 2（已交付） | 预算调整留痕与审计（FR-04）：三类调整、成对守恒、审批生效、审计检索、对账视图 |
| 迭代 3（本轮） | 费用申请（草稿→提交待审→审批通过占用→已支付核销）、余额组件三要素与下钻、余额不足软提示与两条补救路径（科目调剂 / 预算变更）、并发余额行锁（FR-02 / FR-03） |
| 迭代 4 | 报表、结算、执行率监控 |

本轮**不做**：报表、结算、外部系统对接、移动端适配。

---

## 2. 系统架构

### 2.1 架构图

```
┌────────────────────────────┐        ┌─────────────────────────────┐
│ 浏览器（PC）                │        │ nginx（frontend 容器）        │
│ Vue3 + Element Plus SPA     │◄──────►│  静态资源 + /api 反向代理      │
└────────────────────────────┘  HTTP  └──────────────┬──────────────┘
                                                     │ /api/*
                                        ┌────────────▼──────────────┐
                                        │ Spring Boot 3 后端（8081）  │
                                        │ JWT 鉴权 → Controller       │
                                        │ → Service → Repository      │
                                        │ Spring Data JPA             │
                                        └────────────┬──────────────┘
                                                     │ JDBC
                                        ┌────────────▼──────────────┐
                                        │ MySQL 8（容器 3306，宿主 33061）│
                                        │ Flyway V1 管理表结构 + 种子  │
                                        └───────────────────────────┘
```

- 前后端分离：前端 SPA 由 nginx 托管，`/api/` 反向代理到后端，浏览器只访问 `http://localhost:8080`，无跨域问题。
- 后端无状态：JWT（HS256）承载身份与角色，不依赖 Session。
- 数据库结构与种子数据全部由 Flyway 版本化脚本管理，应用不自动改表。

### 2.2 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.3.x、Spring Web、Spring Security、Spring Data JPA、Jakarta Validation、Flyway、MySQL Connector/J、Apache POI（仅引入依赖，本轮不使用） |
| 认证 | JWT（jjwt 0.12.x，HS256），BCrypt 密码哈希（strength 10） |
| 数据库 | MySQL 8.0，字符集 `utf8mb4`，时区 `Asia/Shanghai` |
| 前端 | Vue 3.4+、Vite 5、Element Plus 2.x、Vue Router 4、Pinia、Axios |
| 构建 | Maven 3.9（多阶段 Docker 构建）、Node 20（前端镜像构建） |
| 运行 | Docker Compose：mysql / backend / frontend 三服务 |

### 2.3 后端模块划分

| 包 | 职责 |
| --- | --- |
| `config` | Security 配置、Jackson 配置、跨域（开发用） |
| `security` | JWT 生成/解析、认证过滤器、401/403 处理器、当前用户工具 |
| `controller` | REST 接口，参数校验，权限注解 |
| `service` | 业务规则：预算版本状态机、防重、快照冻结、余额计算、审计 |
| `repository` | Spring Data JPA Repository |
| `entity` | 7 张表的实体（含预算版本头 `budget_version`） |
| `dto` | 请求/响应 DTO |
| `common` | 统一异常 `BusinessException(code, httpStatus, message)`、全局异常处理、分页结构 |

### 2.4 认证与权限模型

**身份**：`sys_user.role_code` 单角色；JWT Claims：`sub=userId`、`username`、`role`、`exp`（8 小时）。前端请求头 `Authorization: Bearer <token>`。

**鉴权**：
- `/api/auth/login`、`/api/health` 放行，其余 `/api/**` 必须认证；
- 缺失/失效 token → `401 {"code":"UNAUTHORIZED","message":"未登录或登录已过期"}`；
- 已认证但角色不符 → `403 {"code":"FORBIDDEN","message":"无权限"}`；
- 后端用 `@PreAuthorize("hasAnyRole('ADMIN','PM','FINANCE')")` 等按角色控制写接口。

**角色与功能矩阵**（AC-AUTH-3 依据；前端菜单与后端接口权限一致）：

| 功能 / 菜单 | ADMIN | FINANCE | FIN_LEAD | APPLICANT | PM | PMO | AUDITOR |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 首页（项目数、已批准预算合计） | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| 项目管理 · 查看 | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| 项目管理 · 新建/编辑 | ✓ | — | — | — | — | ✓ | — |
| 项目管理 · 删除 | ✓ | — | — | — | — | — | — |
| 科目字典 · 查看 | ✓ | ✓ | ✓ | — | — | — | — |
| 科目字典 · 启停维护 | ✓ | — | — | — | — | — | — |
| 预算录入（建版本/保存/提交会审） | ✓ | ✓ | — | — | ✓ | — | — |
| 预算会审 · 查看 | ✓ | — | ✓ | — | — | — | ✓ |
| 预算会审 · 批准/驳回 | ✓ | — | ✓ | — | — | — | — |

> AC-AUTH-2 映射：APPLICANT 不在预算写入角色内 → 写接口 403；FINANCE 不在会审批准角色内 → 批准接口 403。

---

## 3. 目录结构

```
rd-budget-system/
├── docker-compose.yml
├── README.md                      # 账号、端口、启动方式
├── docs/
│   ├── design.md                  # 本文件（系统总设计）
│   ├── test-report.md             # 自测报告（迭代1 起累积）
│   ├── acceptance.md              # 验收说明（迭代1 起累积）
│   └── demo-guide.md              # 演示步骤（逐迭代追加）
├── backend/
│   ├── pom.xml
│   ├── Dockerfile                 # maven 构建 → JRE 21 运行
│   └── src/
│       ├── main/java/com/rdbudget/
│       │   ├── RdBudgetApplication.java
│       │   ├── common/            # BusinessException、GlobalExceptionHandler、PageResult
│       │   ├── config/            # SecurityConfig、JacksonConfig
│       │   ├── security/          # JwtService、JwtAuthFilter、RestAuthEntryPoint、
│       │   │                      # RestAccessDeniedHandler、CurrentUser
│       │   ├── entity/            # SysUser、Project、Subject、BudgetBaseline、AppConfig、AuditLog
│       │   ├── repository/        # 对应 6 个 Repository
│       │   ├── dto/               # 请求/响应 DTO
│       │   ├── service/           # AuthService、ProjectService、SubjectService、
│       │   │                      # BudgetVersionService、BalanceService、DashboardService、
│       │   │                      # AuditService、ConfigService
│       │   └── controller/        # AuthController、ProjectController、SubjectController、
│       │                          # BudgetController、BalanceController、DashboardController、
│       │                          # HealthController
│       ├── main/resources/
│       │   ├── application.yml
│       │   └── db/migration/V1__init.sql   # DDL + 种子数据（V2/V3 为返工增量迁移）
│       └── test/java/com/rdbudget/         # 单元测试 + MockMvc 测试
└── frontend/
    ├── package.json
    ├── vite.config.js             # dev 代理 /api → http://localhost:8081
    ├── index.html
    ├── Dockerfile                 # node 构建 → nginx 托管
    ├── nginx.conf                 # SPA fallback + /api 反代 backend:8081
    └── src/
        ├── main.js
        ├── App.vue
        ├── router/index.js        # 路由 + 登录守卫 + 角色守卫
        ├── stores/user.js         # token、当前用户、角色
        ├── api/http.js            # axios 实例、401 拦截
        ├── api/*.js               # 按域拆分接口
        ├── layouts/MainLayout.vue # 顶栏 + 侧边菜单（按角色显隐）
        ├── views/                 # Login、Dashboard、ProjectList/Form/Detail、
        │                          # SubjectList、BudgetEntry、BudgetReview、Forbidden
        ├── constants/roles.js     # 角色→菜单/路由映射
        └── utils/format.js        # 金额两位小数千分位
```

---

## 4. 数据模型

### 4.1 ER 关系

```
sys_user（独立，仅 role_code 标识角色）

project 1 ──── * budget_version 1 ──── * budget_baseline * ──── 1 subject
   (project_id)      (project_id, version)      (project_id, version, subject_code,
                                                 phase, month, bear_party)

budget_baseline.project_id + version 弱引用 budget_version(project_id, version)

app_config（独立键值配置）
audit_log（独立审计日志，entity_id 弱引用业务对象）
```

### 4.2 表结构（Flyway `V1__init.sql` + 返工增量 `V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql`）

> 迭代 1 返工说明：已执行过的 `V1__init.sql` 保持不变；项目节点/里程碑日期通过 `V2__project_enums_and_milestone_dates.sql` 增量迁移（修改列注释、`ADD COLUMN tr4_date/t0_date/tr5_date`、修正 R27001/R27999 种子）；第 3 轮返工通过 `V3__project_level_and_customer_grade_enum.sql` 修正项目等级/客户等级列注释与种子。旧库重新启动时自动按顺序执行 V1→V2→V3。

#### sys_user

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| id | BIGINT | PK, AUTO_INCREMENT | |
| username | VARCHAR(50) | NOT NULL, UNIQUE | 登录名 |
| password_hash | VARCHAR(100) | NOT NULL | BCrypt |
| display_name | VARCHAR(50) | NOT NULL | 显示名 |
| role_code | VARCHAR(20) | NOT NULL | ADMIN/FINANCE/FIN_LEAD/APPLICANT/PM/PMO/AUDITOR |
| enabled | TINYINT(1) | NOT NULL DEFAULT 1 | 停用后禁止登录 |
| created_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | |

#### project

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| project_id | VARCHAR(20) | PK | 项目编号，如 `R27001` |
| project_name | VARCHAR(100) | NOT NULL | 项目名称 |
| platform | VARCHAR(50) | NULL | 平台 |
| project_level | VARCHAR(20) | NULL | 项目等级：新平台 / 高难度定制 / 中等难度定制 / 低难度定制 / 纯衍生（非法值 400） |
| customer | VARCHAR(100) | NULL | 客户 |
| customer_grade | VARCHAR(10) | NULL | 客户等级：S / A / B / C / D（非法值 400） |
| charter_date | DATE | NULL | 立项日期（阶段-月份日历起点：KO-TR4 起始月） |
| tr4_date | DATE | NULL | TR4 节点日期（V2 新增，可空；KO-TR4 结束月 / TR4-T0 起始边界） |
| t0_date | DATE | NULL | T0 节点日期（V2 新增，可空；TR4-T0 结束月 / T0-TR5 起始边界） |
| tr5_date | DATE | NULL | TR5 节点日期（V2 新增，可空；T0-TR5 结束月 / TR5-维护 起始边界） |
| current_node | VARCHAR(20) | NULL | 当前节点：Charter / TR3 / TR4 / TR4a / TR5 / TR6 / EWP；未立项项目为「未立项」 |
| ewp_date | DATE | NULL | EWP 日期（TR5-维护 结束月） |
| status | VARCHAR(20) | NOT NULL | 项目状态（见 4.3） |
| created_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | |
| updated_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | |

索引：`idx_project_status(status)`。

#### subject

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| subject_code | VARCHAR(30) | PK | 科目编码，如 `HR` |
| subject_name | VARCHAR(50) | NOT NULL | 科目名称 |
| category | VARCHAR(30) | NOT NULL | 大类 |
| owner_dept | VARCHAR(50) | NULL | 归口部门 |
| budget_controllable | TINYINT(1) | NOT NULL DEFAULT 1 | 是否纳入预算管控（后续迭代余额硬管控用） |
| enabled | TINYINT(1) | NOT NULL DEFAULT 1 | 启用/停用 |

#### budget_version（预算版本头）

> 实现阶段补充：仅靠明细行无法表达「空草稿」与版本级状态，故新增版本头表。`budget_baseline` 行的 `status` 仍与版本头保持一致（便于余额查询按行过滤）。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| id | BIGINT | PK, AUTO_INCREMENT | 版本聚合标识，接口 `{id}` 即此值 |
| project_id | VARCHAR(20) | NOT NULL, FK→project | |
| version | INT | NOT NULL | 版本号，项目内唯一 |
| status | VARCHAR(20) | NOT NULL | 草稿/会审中/已批准/已冻结 |
| approved_by | VARCHAR(50) | NULL | 批准人 username |
| approved_at | DATETIME | NULL | 批准时间 |
| created_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | |

约束：`UNIQUE KEY uk_version_project (project_id, version)`；索引：`idx_version_status(status)`。

#### budget_baseline（预算基线明细行）

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| budget_id | BIGINT | PK, AUTO_INCREMENT | |
| project_id | VARCHAR(20) | NOT NULL, FK→project | |
| version | INT | NOT NULL | 版本号，从 1 递增，显示为 `V{version}.0` |
| subject_code | VARCHAR(30) | NOT NULL, FK→subject | |
| phase | VARCHAR(20) | NOT NULL | 阶段（见 4.3） |
| month | CHAR(7) | NOT NULL | `yyyy-MM` |
| bear_party | VARCHAR(20) | NOT NULL | 公司承担 / 客户承担 |
| amount | DECIMAL(14,2) | NOT NULL | 金额（元） |
| status | VARCHAR(20) | NOT NULL | 草稿/会审中/已批准/已冻结（同版本所有行一致） |
| approved_by | VARCHAR(50) | NULL | 批准人 username |
| approved_at | DATETIME | NULL | 批准时间 |
| source | VARCHAR(20) | NOT NULL DEFAULT 'MANUAL' | MANUAL 手工录入 / SNAPSHOT 从上一有效版本快照复制 |
| created_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | |

约束：`UNIQUE KEY uk_budget_dim (project_id, version, subject_code, phase, month, bear_party)`。
索引：`idx_budget_project_version(project_id, version)`、`idx_budget_status(status)`。

#### app_config

| 字段 | 类型 | 约束 |
| --- | --- | --- |
| config_key | VARCHAR(100) | PK |
| config_value | VARCHAR(255) | NOT NULL |
| description | VARCHAR(255) | NULL |

#### audit_log

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| id | BIGINT | PK, AUTO_INCREMENT | |
| action | VARCHAR(50) | NOT NULL | LOGIN / BUDGET_SAVE / BUDGET_SUBMIT / BUDGET_APPROVE / BUDGET_RETURN |
| entity_type | VARCHAR(50) | NULL | SYS_USER / PROJECT / BUDGET_VERSION |
| entity_id | VARCHAR(100) | NULL | 业务主键（如 `R27001#2`） |
| operator | VARCHAR(50) | NOT NULL | username |
| ip | VARCHAR(64) | NULL | 客户端 IP（兼容 X-Forwarded-For 首个地址） |
| detail_json | TEXT | NULL | 精简上下文 JSON，禁止写入密码/令牌 |
| created_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | |

索引：`idx_audit_action(action)`、`idx_audit_created(created_at)`。

### 4.3 枚举与状态机

**角色**：`ADMIN`(管理员)、`FINANCE`(财务专员)、`FIN_LEAD`(财务负责人)、`APPLICANT`(申请人)、`PM`(项目经理)、`PMO`(PMO)、`AUDITOR`(审计员)。

**项目状态**（含先后序，预算录入要求 rank ≥ `立项完成`）：
`未立项`(1) → `立项中`(2) → `立项完成`(3) → `开发中`(4) → `已结项`(5)。

**项目等级** `project_level`：`新平台`、`高难度定制`、`中等难度定制`、`低难度定制`、`纯衍生`（与研发门禁节点无关；非法值返回 400 `VALIDATION_ERROR`）。

**客户等级** `customer_grade`：`S`、`A`、`B`、`C`、`D`（非法值返回 400 `VALIDATION_ERROR`）。

**当前节点** `current_node`：`Charter`、`TR3`、`TR4`、`TR4a`、`TR5`、`TR6`、`EWP`；status=`未立项` 的项目节点保持哨兵值 `未立项`（哨兵值仅在 status=`未立项` 时允许，否则 400 `VALIDATION_ERROR`）。

**预算状态机**（版本内所有行同状态）：

```
           提交会审                批准
  草稿 ───────────────► 会审中 ───────────────► 已批准
    ▲                     │
    └──────── 驳回 ────────┘                 （新版本批准后，旧已批准版本 → 已冻结）
```

- `草稿`：可编辑金额；不计入余额。
- `会审中`：不可编辑；不计入余额。
- `已批准`：生效，计入余额；内容不可修改。
- `已冻结`：历史已批准版本，被更新版本取代后归档；仍参与「有效版本」计算的历史查询，但有效版本取最大版本。
- 有效版本 = 项目下 `version` 最大且 `status IN ('已批准','已冻结')` 的版本；首次批准即形成 `V1.0`。

**阶段**（4 个）：`KO-TR4`、`TR4-T0`、`T0-TR5`、`TR5-维护`。

**阶段-月份归属规则**（按项目节点日期的自然月切分，月份格式 `YYYY-MM`；边界月归属前一阶段，后一阶段从次月开始）：

| 阶段 | 月份区间（自然月） | 依赖的项目日期 |
| --- | --- | --- |
| KO-TR4 | charter 月 ~ tr4 月 | charter_date、tr4_date |
| TR4-T0 | tr4 月次月 ~ t0 月 | tr4_date、t0_date |
| T0-TR5 | t0 月次月 ~ tr5 月 | t0_date、tr5_date |
| TR5-维护 | tr5 月次月 ~ ewp 月 | tr5_date、ewp_date |

- 计算接口 `GET /api/projects/{projectId}/phase-months` 返回 4 个阶段分组及其自然月列；某阶段所需日期为空或区间倒置时该阶段月份为空。
- 演示项目 R27001：`charter_date=2026-01-15`、`tr4_date=2026-04-30`、`t0_date=2026-07-31`、`tr5_date=2026-09-30`、`ewp_date=2026-12-31` → KO-TR4 `2026-01~04`、TR4-T0 `2026-05~07`、T0-TR5 `2026-08~09`、TR5-维护 `2026-10~12`（维护期 3 个月），共 12 个自然月。
- R27999 未立项：节点日期均为空；未立项项目不可录入预算（400 `PROJECT_NOT_INITIATED`）。
- 项目已立项但缺少阶段日期时：页面提示「项目缺少阶段日期（立项/TR4/T0/TR5/EWP），暂无可录入的月份，请在项目编辑中补充日期」，不渲染录入表格、不展示月份列；后端保存/审批口径保持不变（仍按 (phase, month) 明细校验与存储）。

**承担方**：`公司承担`、`客户承担`。

### 4.4 版本规则（BR-01-x 落地）

| 规则 | 实现 |
| --- | --- |
| BR-01-1 仅立项完成及以后可录预算 | 创建版本/保存明细时校验 `project.status` 序号 ≥ 3，否则 400 `PROJECT_NOT_INITIATED`「项目未立项」 |
| BR-01-2 四维录入 | 唯一键 `(project_id, version, subject_code, phase, month, bear_party)`；阶段与承担方枚举校验 |
| BR-01-3 草稿/会审中不计余额 | 余额只汇总有效版本（已批准/已冻结） |
| BR-01-4 修正走新版本 | 创建新版本时全量复制当前有效版本明细（`source='SNAPSHOT'`，status=草稿），不修改已批准数据 |
| BR-01-5 不预置金额 | 明细初始不生成行；录入页金额输入框初始为空（null），版本由用户显式新建 |

同一项目**同时只允许一个** `草稿` 或 `会审中` 版本；存在时再次创建版本返回 409 `OPEN_VERSION_EXISTS`。

驳回意见不新增字段：写入 `audit_log`（`BUDGET_RETURN`，detail_json 含 remark），版本查询接口联查最近一次驳回备注返回给前端。

---

## 5. API 设计

### 5.1 通用约定

- Base URL：`/api`；请求/响应均为 JSON（UTF-8）。
- 认证：除登录、健康检查外均需 `Authorization: Bearer <token>`。
- 分页：请求 `page`（默认 1）、`size`（默认 10，最大 100）；响应 `{ "items": [], "total": 0, "page": 1, "size": 10 }`。
- 错误响应：`{"code":"<机器码>","message":"<中文提示>"}`，配合 HTTP 400/401/403/404/409/500。
- 金额：number，两位小数（JSON 中如 `1200.00`）。
- 权限列中的角色为允许名单，ADMIN 在写接口中默认包含（表中已单列）。

### 5.2 接口清单

| # | 方法 | 路径 | 说明 | 允许角色 |
| --- | --- | --- | --- | --- |
| 1 | POST | `/api/auth/login` | 登录 | 匿名 |
| 2 | GET | `/api/auth/me` | 当前用户 | 全部登录角色 |
| 3 | GET | `/api/projects` | 项目分页列表 | 全部登录角色 |
| 4 | GET | `/api/projects/{projectId}` | 项目详情 | 全部登录角色 |
| 5 | POST | `/api/projects` | 新建项目 | ADMIN, PMO |
| 6 | PUT | `/api/projects/{projectId}` | 编辑项目 | ADMIN, PMO |
| 7 | DELETE | `/api/projects/{projectId}` | 删除项目（无预算时） | ADMIN |
| 8 | GET | `/api/subjects` | 科目列表 | 全部登录角色 |
| 9 | PATCH | `/api/subjects/{subjectCode}/enabled` | 科目启停 | ADMIN |
| 10 | GET | `/api/projects/{projectId}/budget-versions` | 项目预算版本列表 | 全部登录角色 |
| 11 | POST | `/api/projects/{projectId}/budget-versions` | 新建预算版本（草稿快照） | ADMIN, FINANCE, PM |
| 12 | GET | `/api/budget-versions/{id}` | 版本详情（含明细） | 全部登录角色 |
| 13 | PUT | `/api/budget-versions/{id}/lines` | 保存某「月份×承担方」切片明细 | ADMIN, FINANCE, PM |
| 14 | POST | `/api/budget-versions/{id}/submit` | 提交会审 | ADMIN, FINANCE, PM |
| 15 | POST | `/api/budget-versions/{id}/approve` | 批准（生效并冻结旧版本） | ADMIN, FIN_LEAD |
| 16 | POST | `/api/budget-versions/{id}/return` | 驳回回草稿 | ADMIN, FIN_LEAD |
| 17 | GET | `/api/balances` | 单科目余额 | 全部登录角色 |
| 18 | GET | `/api/projects/{projectId}/balances` | 项目各科目余额列表 | 全部登录角色 |
| 19 | GET | `/api/dashboard/summary` | 首页卡片 | 全部登录角色 |
| 20 | GET | `/api/health` | 健康检查（容器探针） | 匿名 |
| 21 | GET | `/api/projects/{projectId}/phase-months` | 项目阶段-月份日历（两层表头月份列来源） | 全部登录角色 |

### 5.3 接口详述

#### 1. POST /api/auth/login

请求：

```json
{ "username": "admin", "password": "admin123" }
```

响应 200：

```json
{
  "token": "<JWT>",
  "tokenType": "Bearer",
  "expiresIn": 28800,
  "user": { "id": 1, "username": "admin", "displayName": "系统管理员", "roleCode": "ADMIN" }
}
```

错误：401 `BAD_CREDENTIALS`「用户名或密码错误」；403 `USER_DISABLED`「账号已停用」。每次登录尝试写 `audit_log`（action=LOGIN，记录成功/失败与用户名）。

#### 2. GET /api/auth/me

响应 200：

```json
{ "id": 1, "username": "admin", "displayName": "系统管理员", "roleCode": "ADMIN" }
```

#### 3. GET /api/projects

查询参数：`keyword`（匹配 project_id/project_name，可选）、`status`（可选）、`page`、`size`。

响应 200：

```json
{
  "items": [{
    "projectId": "R27001", "projectName": "R27001 智能终端研发项目",
    "platform": "Android", "projectLevel": "新平台", "customer": "华为",
    "customerGrade": "A", "charterDate": "2026-01-15",
    "tr4Date": "2026-04-30", "t0Date": "2026-07-31", "tr5Date": "2026-09-30",
    "currentNode": "TR4", "ewpDate": "2026-12-31", "status": "立项完成",
    "createdAt": "2026-01-15T10:00:00", "updatedAt": "2026-01-15T10:00:00"
  }],
  "total": 2, "page": 1, "size": 10
}
```

#### 4. GET /api/projects/{projectId}

响应 200：单个项目对象（字段同上，含 `tr4Date/t0Date/tr5Date`）。不存在 → 404 `PROJECT_NOT_FOUND`。

#### 4.1 GET /api/projects/{projectId}/phase-months

按项目节点日期返回 4 个阶段的自然月列（供预算录入两层表头使用）。响应 200：

```json
{
  "projectId": "R27001",
  "charterDate": "2026-01-15", "tr4Date": "2026-04-30", "t0Date": "2026-07-31",
  "tr5Date": "2026-09-30", "ewpDate": "2026-12-31",
  "phases": [
    { "phase": "KO-TR4", "months": ["2026-01", "2026-02", "2026-03", "2026-04"] },
    { "phase": "TR4-T0", "months": ["2026-05", "2026-06", "2026-07"] },
    { "phase": "T0-TR5", "months": ["2026-08", "2026-09"] },
    { "phase": "TR5-维护", "months": ["2026-10", "2026-11", "2026-12"] }
  ]
}
```

缺少日期或区间倒置的阶段返回空 `months`；R27999 等未立项项目 4 个阶段 `months` 均为空。项目不存在 → 404 `PROJECT_NOT_FOUND`。

#### 5. POST /api/projects

请求（`projectId`、`projectName`、`status` 必填）：

```json
{
  "projectId": "R27002", "projectName": "R27002 新项目", "platform": "Android",
  "projectLevel": "高难度定制", "customer": "客户A", "customerGrade": "S",
  "charterDate": "2026-03-01", "tr4Date": "2026-06-30", "t0Date": "2026-09-30",
  "tr5Date": "2026-11-30", "ewpDate": "2027-03-01",
  "currentNode": "TR4a", "status": "立项完成"
}
```

响应 201：项目对象（回显 `tr4Date/t0Date/tr5Date`）。重复编号 → 409 `PROJECT_EXISTS`；`status` 非法、`projectLevel` 不在 新平台/高难度定制/中等难度定制/低难度定制/纯衍生、`currentNode` 不在 Charter/TR3/TR4/TR4a/TR5/TR6/EWP（或未立项项目使用「未立项」之外的非法值/非未立项项目使用哨兵值）、`customerGrade` 不在 S/A/B/C/D 均返回 400 `VALIDATION_ERROR`。

#### 6. PUT /api/projects/{projectId}

请求：除 `projectId` 外的可编辑字段（同 POST）。响应 200：项目对象。

#### 7. DELETE /api/projects/{projectId}

响应 204。项目下存在任意预算版本 → 409 `PROJECT_HAS_BUDGET`。

#### 8. GET /api/subjects

查询参数：`enabled`（true/false，可选；不传返回全部）。响应 200：

```json
[{
  "subjectCode": "HR", "subjectName": "人力", "category": "人力",
  "ownerDept": "人力资源部", "budgetControllable": true, "enabled": true
}]
```

#### 9. PATCH /api/subjects/{subjectCode}/enabled

请求：`{ "enabled": false }`。响应 200：科目对象。不存在 → 404 `SUBJECT_NOT_FOUND`。

#### 10. GET /api/projects/{projectId}/budget-versions

响应 200：

```json
{
  "projectId": "R27001",
  "effectiveVersion": 1,
  "effectiveVersionLabel": "V1.0",
  "items": [{
    "id": 1, "projectId": "R27001", "version": 1, "versionLabel": "V1.0",
    "status": "已批准", "totalAmount": 1250000.00, "lineCount": 24,
    "approvedBy": "finlead", "approvedAt": "2026-02-01T10:20:00",
    "createdAt": "2026-01-20T09:00:00",
    "lastReturnRemark": null
  }]
}
```

> 版本的 `id` 为 `budget_version.id`（版本头主键）；明细行仍以 `budget_id` 标识。空草稿（无明细）也可通过版本头查询到。

#### 10.1 GET /api/budget-versions（会审列表）

查询参数：`status`（可选，如 `会审中`）、`page`（默认 1）、`size`（默认 10，上限 100）。按 `created_at desc, id desc` 排序，响应 200 为分页结构：

```json
{ "items": [VersionDto...], "total": 1, "page": 1, "size": 10 }
```

列表项与 #10 的 item 结构一致（不含 `lines`）。供预算会审页跨项目查看；AUDITOR 只读，批准/驳回按钮仅 ADMIN、FIN_LEAD 可见。

#### 11. POST /api/projects/{projectId}/budget-versions

无请求体。行为：校验项目状态 ≥ 立项完成；校验无未完成版本；`version = 项目最大版本 + 1`；若存在有效版本，复制其全部明细为草稿（`source='SNAPSHOT'`，`amount` 原值，`approved_by/at` 置空）；否则不生成明细。

响应 201：版本对象（同 #10 的 item）。错误：400 `PROJECT_NOT_INITIATED`「项目未立项」；409 `OPEN_VERSION_EXISTS`「存在未完成的预算版本」。

#### 12. GET /api/budget-versions/{id}

`{id}` 为版本聚合 id（`budget_version.id`）。响应 200：

```json
{
  "id": 1, "projectId": "R27001", "projectName": "R27001 智能终端研发项目",
  "version": 1, "versionLabel": "V1.0", "status": "已批准",
  "totalAmount": 1250000.00, "lineCount": 24,
  "approvedBy": "finlead", "approvedAt": "2026-02-01T10:20:00",
  "createdAt": "2026-01-20T09:00:00", "lastReturnRemark": null,
  "lines": [{
    "budgetId": 1, "subjectCode": "SAMPLE", "subjectName": "样机",
    "phase": "KO-TR4", "month": "2026-01", "bearParty": "公司承担",
    "amount": 120000.00
  }]
}
```

#### 13. PUT /api/budget-versions/{id}/lines

请求（按「月份 × 承担方」切片整体替换，未出现的维度即删除；`amount` 为 null/缺省表示不录）：

```json
{
  "month": "2026-01",
  "bearParty": "公司承担",
  "entries": [
    { "subjectCode": "HR", "phase": "KO-TR4", "amount": 50000.00 },
    { "subjectCode": "SAMPLE", "phase": "KO-TR4", "amount": null }
  ]
}
```

校验：
- 版本必须为 `草稿`（否则 409 `VERSION_NOT_EDITABLE`）；
- 项目须满足 BR-01-1（400 `PROJECT_NOT_INITIATED`）；
- `month` 必须符合 `yyyy-MM`；`bearParty`、`phase` 枚举合法；`subjectCode` 必须存在；
- `amount` ≥ 0，最多两位小数；
- 同一请求内 `(subjectCode, phase)` 重复 → 400 `DUPLICATE_DIMENSION`「存在重复的预算维度」；数据库唯一键作为兜底。

响应 200：更新后的版本详情（同 #12）。写 `audit_log`（BUDGET_SAVE，detail 含版本与行数）。

#### 14. POST /api/budget-versions/{id}/submit

行为：`草稿 → 会审中`；要求至少 1 行明细（否则 400 `EMPTY_VERSION`）。响应 200：版本对象；写 `BUDGET_SUBMIT`。状态不符 → 409 `INVALID_STATUS_TRANSITION`。

#### 15. POST /api/budget-versions/{id}/approve

请求：`{ "remark": "可选" }`。行为：`会审中 → 已批准`；为版本所有行写 `approved_by/approved_at`；将同项目更早的 `已批准` 版本置为 `已冻结`。响应 200：版本对象；写 `BUDGET_APPROVE`（detail 含 remark、版本、金额合计）。权限：ADMIN、FIN_LEAD。

#### 16. POST /api/budget-versions/{id}/return

请求：`{ "remark": "驳回原因" }`（必填）。行为：`会审中 → 草稿`（界面文案为「驳回」，驳回意见记录后在列表中回显）。响应 200：版本对象；写 `BUDGET_RETURN`，remark 进入 `lastReturnRemark` 回读。

#### 17. GET /api/balances

查询参数：`projectId`（必填）、`subjectCode`（必填）。响应 200：

```json
{
  "projectId": "R27001", "subjectCode": "SAMPLE",
  "version": 1, "versionLabel": "V1.0",
  "baseline": 180000.00, "occupied": 0.00, "incurred": 0.00, "available": 180000.00
}
```

规则：`baseline` = 有效版本（最大 version 且已批准/已冻结）下该科目所有行金额合计；`occupied`/`incurred` 本轮恒为 0；`available = baseline - occupied - incurred`。无有效版本时 `version=null`、各金额为 0。

#### 18. GET /api/projects/{projectId}/balances

响应 200：

```json
{
  "projectId": "R27001", "version": 1, "versionLabel": "V1.0",
  "items": [{
    "subjectCode": "HR", "subjectName": "人力",
    "baseline": 200000.00, "occupied": 0.00, "incurred": 0.00, "available": 200000.00
  }]
}
```

`items` 覆盖全部科目（无明细的科目金额为 0）。

#### 19. GET /api/dashboard/summary

响应 200：

```json
{
  "projectCount": 2,
  "approvedBudgetTotal": 1250000.00,
  "availableBalanceTotal": 1250000.00,
  "pendingCount": 0
}
```

`projectCount` 为项目总数；`approvedBudgetTotal` 为所有项目有效版本明细金额合计；`availableBalanceTotal` 为各科目可用余额合计（迭代 1 占用/已发生为 0，故与已批准合计相等）；`pendingCount` 为待办数占位（待办功能后续迭代接入，本轮恒为 0）。

#### 20. GET /api/health

响应 200：`{ "status": "UP" }`（供容器健康检查）。

---

## 6. 前端页面与路由

### 6.1 路由表

| 路径 | 组件 | 菜单 | 允许角色（未列=无权访问） |
| --- | --- | --- | --- |
| `/login` | LoginView | — | 匿名（已登录跳首页） |
| `/` | MainLayout | — | 全部登录角色，重定向 `/dashboard` |
| `/dashboard` | DashboardView | 首页 | 全部 |
| `/projects` | ProjectListView | 项目管理 | 全部（写按钮按角色隐藏） |
| `/projects/new` | ProjectFormView | — | ADMIN, PMO |
| `/projects/:projectId` | ProjectDetailView | — | 全部 |
| `/projects/:projectId/edit` | ProjectFormView | — | ADMIN, PMO |
| `/subjects` | SubjectListView | 科目字典 | ADMIN, FINANCE, FIN_LEAD |
| `/budgets/entry` | BudgetEntryView | 预算录入 | ADMIN, FINANCE, PM |
| `/budgets/review` | BudgetReviewView | 预算会审 | ADMIN, FIN_LEAD, AUDITOR |
| `/403` | ForbiddenView | — | 全部（无权限提示页） |
| `/:pathMatch(.*)*` | — | — | 重定向 `/dashboard` |

守卫规则：无 token 访问任意非 `/login` 路由 → `/login`；已登录但角色不在 `meta.roles` 内 → `/403`；token 失效（接口 401）→ 清除本地状态并跳 `/login`。

### 6.2 菜单（按角色显隐）

菜单由 `constants/roles.js` 的角色 → 菜单键映射生成，与 2.4 矩阵一致：

- ADMIN：首页、项目管理、科目字典、预算录入、预算会审
- FINANCE：首页、项目管理、科目字典、预算录入
- FIN_LEAD：首页、项目管理、科目字典、预算会审
- APPLICANT：首页、项目管理
- PM：首页、项目管理、预算录入
- PMO：首页、项目管理
- AUDITOR：首页、项目管理、预算会审（只读）

### 6.3 页面说明

**登录页**：用户名/密码 + 登录按钮，错误信息内联显示；成功后保存 token 与用户信息（Pinia + localStorage），按角色跳转首页。

**主布局**：顶部栏（系统名、当前用户、角色、退出），左侧菜单按角色渲染；内容区 `<router-view>`。

**首页**：4 个统计卡片——项目数、已批准预算合计、可用余额合计、待办数占位（`GET /api/dashboard/summary`），金额千分位两位小数；布局见 12.8.2。

**项目列表**：单行筛选区（关键词/状态 + 查询/重置）+ 操作按钮行 + 分页表格（分页 10/20/50 条）；列：项目编号、名称、平台、等级、客户、状态、立项日期、操作（详情/编辑/删除，按角色显示）；「新建项目」按钮仅 ADMIN/PMO 可见；布局见 12.8.3。

**项目表单**：新建/编辑共用；项目编号创建后只读；项目状态下拉（未立项/立项中/立项完成/开发中/已结项）；项目等级下拉固定 `新平台/高难度定制/中等难度定制/低难度定制/纯衍生`；客户等级下拉固定 `S/A/B/C/D`；当前节点下拉固定 `Charter/TR3/TR4/TR4a/TR5/TR6/EWP`（状态为「未立项」时节点显示「未立项」哨兵项，切换状态时自动清理不合法节点）；日期选择器含立项日期、TR4 日期、T0 日期、TR5 日期、EWP 日期（均可空，`YYYY-MM-DD`）；必填校验；双列栅格、标签右对齐 120px、保存/取消在底部右侧；布局见 12.8.4。

**项目详情**：基本信息卡片（含 TR4/T0/TR5 节点日期）+ 预算版本列表（版本、状态、合计、批准人/时间）+ 各科目余额表（baseline/occupied/incurred/available）；布局见 12.8.5。

**预算录入**：
1. 工具栏：项目下拉（仅状态 ≥ 立项完成可选；未立项项目禁选并提示「项目未立项，不能录入预算」）、版本下拉、「新建版本」按钮、承担方下拉（公司承担/客户承担）；**不设单独的月份选择器**；
2. 选中项目后调用 #21 获取阶段-月份日历；无草稿版本时显示「新建版本」按钮（调用 #11；失败提示 409/400 信息）；
3. 明细表格为**两层表头**：上层 4 个阶段 `KO-TR4 / TR4-T0 / T0-TR5 / TR5-维护`，下层为各阶段覆盖的自然月列（`YYYY-MM`，从 `charter_date` 所在月到 `ewp_date` 所在月逐月展开，切分规则见 4.3）；行 = 全部启用科目（14 行）；固定列：科目、参考数量（左侧冻结 `fixed="left"`）、行合计（右侧冻结 `fixed="right"`）；各月份单元格为 `el-input-number`（min=0，precision=2，初始为空，不预置金额）；阶段无月份时该分组不渲染列；月份列较多时表格横向滚动且左侧「科目/参考数量」列冻结；
4. 参考数量提示列：样机（SAMPLE）显示「27/235/276/247 台」、手板（TOOL_PROTO）显示「26/38/22 台」，其余科目显示「—」；仅提示，不写库、不参与计算；
5. 底部合计行（`show-summary`）：首个冻结列显示「合计」，各月份列汇总该 (阶段, 月份) 全部科目金额，行合计列显示全表合计；
6. 「保存」按当前承担方遍历日历中的每个月份：前端单元格 `(阶段, 月份)` 映射为对应 `phase`、`month`，对每个月份聚合 `entries` 并调用 #13（整片替换该月×承担方切片；空月份若原已有切片则提交空 `entries` 以清空）；保存后重新拉取版本详情回显；「提交会审」调用 #14（先弹确认 Dialog），成功后版本置为会审中并禁用编辑；
7. 已批准/会审中版本只读（展示金额）；已录入明细按 (科目, 阶段, 月份, 承担方) 回填到两层表格对应单元格；布局见 12.8.7；
8. 未立项或缺少阶段日期的提示：未立项显示警告「项目未立项，不能录入预算」；已立项但节点日期为空导致无任何月份列时显示警告「项目缺少阶段日期（立项/TR4/T0/TR5/EWP），暂无可录入的月份，请在项目编辑中补充日期」，此时不展示表格且保存提示不可保存。

**预算会审**：状态筛选表格（项目、版本、状态、金额合计、行数、创建/批准信息）；行点击打开明细抽屉：明细表 + 合计 + 「批准」/「驳回」操作（FIN_LEAD/ADMIN 可见；AUDITOR 只读）；驳回必须填备注；布局见 12.8.8。

**科目字典**：表格展示 14 个科目（编码、名称、大类、归口、可控、状态）；启停开关仅 ADMIN 可操作，切换即调用 #9 并 Message 提示；其他角色只读；布局见 12.8.6。

**403 页**：居中提示「403 无权限，当前角色无权访问该页面」+「返回首页」按钮；布局见 12.8.9。

### 6.4 前端实现要点

- axios 实例 baseURL `/api`，请求拦截注入 token，响应拦截统一处理 401/403 与 `message` 提示。
- 金额格式化：`utils/format.js` 输出 `1,250,000.00`；输入组件限制两位小数。
- Vite 开发代理：`/api` → `http://localhost:8081`；生产由 nginx 反代。
- 无 UI 框架之外的重型依赖；状态管理仅 Pinia（用户会话）。

---

## 7. Docker Compose 启动方案

### 7.1 `docker-compose.yml` 服务

| 服务 | 镜像/构建 | 端口 | 依赖 | 关键环境变量 |
| --- | --- | --- | --- | --- |
| `mysql` | `mysql:8.0` | `33061:3306` | — | `MYSQL_ROOT_PASSWORD=root123`、`MYSQL_DATABASE=rd_budget`、`TZ=Asia/Shanghai` |
| `backend` | `build: ./backend` | `8081:8081` | mysql healthy | `SPRING_DATASOURCE_URL=jdbc:mysql://mysql:3306/rd_budget?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai`、`SPRING_DATASOURCE_USERNAME=root`、`SPRING_DATASOURCE_PASSWORD=root123`、`JWT_SECRET=<dev-secret>`、`TZ=Asia/Shanghai` |
| `frontend` | `build: ./frontend` | `8080:80` | backend | — |

- 数据卷：`mysql-data:/var/lib/mysql`（命名卷，重启保留数据）。
- mysql 健康检查：`mysqladmin ping -h 127.0.0.1 -uroot -p$$MYSQL_ROOT_PASSWORD`，间隔 5s，重试 20 次；backend `depends_on: mysql: condition: service_healthy`。
- backend 健康检查：`curl -fsS http://localhost:8081/api/health`（镜像内安装 curl 或使用 wget）。
- backend Dockerfile：多阶段 `maven:3.9-eclipse-temurin-21` 构建 → `eclipse-temurin:21-jre` 运行，暴露 8081。
- frontend Dockerfile：`node:20-alpine` 执行 `npm ci && npm run build` → `nginx:1.27-alpine`；`nginx.conf`：`location /api/ { proxy_pass http://backend:8081; }`，`try_files $uri $uri/ /index.html;`。
- Flyway 在 backend 启动时自动按版本顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql`、`V3__project_level_and_customer_grade_enum.sql`（`spring.flyway.enabled=true`，`spring.jpa.hibernate.ddl-auto=none`）；旧库已执行 V1/V2 时仅增量执行未执行版本。

### 7.2 启动与验证

```bash
docker compose up -d --build          # 首次构建
docker compose ps                     # 三服务 healthy/up
open http://localhost:8080            # 登录 admin / admin123
# 直连数据库（可选）
mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget
```

端口：前端 8080、后端 8081、MySQL 宿主 33061（容器内 3306）。

---

## 8. 种子数据（Flyway V1 + V2 + V3 返工修正）

### 8.1 账号（7）

| username | 密码 | display_name | role_code |
| --- | --- | --- | --- |
| admin | admin123 | 系统管理员 | ADMIN |
| finance | 123456 | 财务专员 | FINANCE |
| finlead | 123456 | 财务负责人 | FIN_LEAD |
| applicant | 123456 | 申请人 | APPLICANT |
| pm | 123456 | 项目经理 | PM |
| pmo | 123456 | PMO | PMO |
| auditor | 123456 | 审计员 | AUDITOR |

`password_hash` 为 BCrypt（cost 10）哈希，实现步骤生成后写入 V1 脚本。

### 8.2 科目（14，附录 A）

| 编码 | 名称 | 大类 | 归口部门 | 预算可控 |
| --- | --- | --- | --- | --- |
| HR | 人力 | 人力 | 人力资源部 | 是 |
| TOOL_PROTO | 手板 | 样机手板 | 研发部 | 是 |
| SAMPLE | 样机 | 样机手板 | 研发部 | 是 |
| MOLD_ORIG | 原模 | 模具 | 制造工程部 | 是 |
| MOLD_CHANGE | 改模费 | 模具 | 制造工程部 | 是 |
| MOLD_COPY | 复制模 | 模具 | 制造工程部 | 是 |
| CERT | 认证费 | 认证测试 | 质量部 | 是 |
| FIXTURE | 工装夹具 | 工装 | 制造工程部 | 是 |
| TRANS_LAYOUT | 排版翻译费 | 翻译排版 | 研发部 | 是 |
| TEST | 检验测试费 | 认证测试 | 质量部 | 是 |
| TRAVEL | 差旅费 | 差旅 | 综合管理部 | 否 |
| EXPRESS | 快递费 | 物流 | 综合管理部 | 否 |
| COMP_SAMPLE | 竞品样机费 | 样机手板 | 市场部 | 是 |
| OTHER | 其他 | 其他 | 财务部 | 否 |

> 大类、归口部门、预算可控性为原工单未逐项给出时的设计假设，已记入 `docs/acceptance.md`。

### 8.3 演示项目（2）

| project_id | 名称 | 平台 | project_level | 客户/等级 | charter_date | tr4_date | t0_date | tr5_date | ewp_date | current_node | status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| R27001 | R27001 智能终端研发项目 | Android | 新平台 | 华为 / A | 2026-01-15 | 2026-04-30 | 2026-07-31 | 2026-09-30 | 2026-12-31 | TR4 | 立项完成 |
| R27999 | R27999 预研项目 | Linux | 中等难度定制 | — / C | — | — | — | — | — | 未立项 | 未立项 |

> V1 种子曾将 R27001 写成 `project_level='TR4'`、R27999 写成 `project_level='TR3'`（把项目等级与门禁节点混淆）；V2 增量迁移修正当前节点与里程碑日期；**V3 增量迁移（第 3 轮返工）**按业务口径再次修正：R27001 `project_level='新平台'`（客户华为，`customer_grade='A'` 保持不变）、R27999 `project_level='中等难度定制'`（`customer_grade` 由遗留 `-` 修正为 `C`）；当前节点与阶段-月份逻辑不受影响。

R27001 用于 AC-01-2 / AC-01-3 演示（阶段月份切分为 12 个月分 4 组：KO-TR4 4 个月、TR4-T0 3 个月、T0-TR5 2 个月、TR5-维护 3 个月）；R27999 用于 AC-01-1「项目未立项」演示。

### 8.4 配置项（3）

| config_key | config_value | description |
| --- | --- | --- |
| balance.hard_block_enabled | false | 余额不足硬管控开关（迭代 3 生效） |
| adjust.subject_transfer_cap_ratio | 0.20 | 科目间调拨比例上限（迭代 2 生效） |
| report.execution_rate_threshold | 1.00 | 执行率预警阈值（迭代 4 生效） |

种子明细不预置任何金额（BR-01-5）。

---

## 9. 迭代 1 交付范围与验收映射

### 9.1 范围

1. 工程骨架、Docker Compose、Flyway V1 + 返工增量 V2；
2. 登录 / JWT / RBAC（7 角色、角色菜单）；
3. 项目主数据 CRUD；
4. 科目字典（种子 + 启停维护）；
5. 预算基线：四维录入、防重、草稿→会审中→已批准、版本快照与冻结；
6. 余额服务：单科目与项目科目列表（占用/已发生为 0）；
7. `app_config`、`audit_log`（登录、保存、提交会审、批准、驳回）；
8. 首页卡片、演示文档与 README（账号/端口）。

### 9.2 AC 映射

| AC | 设计落点 | 验证方式 |
| --- | --- | --- |
| AC-01-1 R27999 录入被拒 | #11 校验项目状态，400「项目未立项」 | 对 R27999 新建版本 → 提示 |
| AC-01-2 R27001 按科目×阶段×月份两层表格保存成功 | #21 阶段-月份日历 + #13 按月×承担方切片保存；唯一键保证无重复 | 录入页两层表头：阶段分组 → 月份列；修改后按 (阶段, 月份) 保存并回显 |
| AC-01-3 重复维度拦截 | #13 请求内查重 + DB 唯一键 | 同维度重复提交 |
| AC-01-4 草稿不计余额，批准后计入 | 余额仅汇总有效版本；#15 批准 | 草稿后查余额=0；批准后>0 |
| AC-01-5 金额初始为空 | 明细不预置；输入框 null | 打开录入页 |
| AC-AUTH-1 未登录跳登录/401 | 路由守卫 + 401 拦截 + 后端 401 | 清除 token 访问 /projects |
| AC-AUTH-2 applicant 写 403 / finance 批准 403 | `@PreAuthorize` 角色名单 | 用对应账号直接调接口 |
| AC-AUTH-3 菜单按角色显隐 | roles.js 映射 + 路由 meta.roles | 7 个账号登录对比菜单 |

### 9.3 里程碑（对应提交）

| 里程碑 | 内容 | 提交信息 |
| --- | --- | --- |
| M1 | 骨架 / Compose / Flyway / 认证 / RBAC | `feat: bootstrap stack with auth and rbac` |
| M2 | 项目主数据 + 科目字典 | `feat: project master data and subject dictionary` |
| M3 | 预算基线录入 / 会审 / 版本冻结 + 余额 | `feat: budget baseline entry review and versioning` |
| M4（返工） | 项目等级/当前节点枚举修正 + 里程碑日期 + 预算录入两层表头（阶段分组+月份列） | `fix: project enums and two-level phase-month budget grid` |
| M5（返工第 3 轮） | 项目等级改为 新平台/高难度定制/中等难度定制/低难度定制/纯衍生，客户等级补 S 级，V3 迁移与前后端/测试/文档同步 | `fix: correct project level and customer grade enums` |

各里程碑执行 `mvn test`（无本机 Maven 时用容器）与 `npm ci && npm run build`。

---

## 10. 假设与待确认（迭代 1）

1. 工单附录 A 未逐项给出科目「大类 / 归口 / 是否可控」，按 8.2 表设计，验收时说明。
2. `version` 以整型存储、界面展示 `V{n}.0`（首次批准即 V1.0，修正版本依次 V2.0…）。
3. 驳回意见不新增字段，写入 `audit_log` 并由接口回读 `lastReturnRemark`。
4. 阶段定义 4 个（含「TR5-维护」按 3 个自然月），演示 AC-01-2 覆盖其中 3 个。
5. 样机/手板参考数量仅作录入提示展示，不落库、不参与计算。
6. 演示项目名称、客户等为演示数据，非真实业务数据。
7. 项目删除仅 ADMIN 且项目下无预算版本时允许。
8. JWT 有效期 8 小时；`JWT_SECRET` 通过环境变量注入（compose 中为开发默认值）。
9. 新增 `budget_version` 版本头表承载版本级状态与空草稿；版本聚合 id 为 `budget_version.id`，明细行仍以 `budget_id` 标识。会审页跨项目列表接口 `GET /api/budget-versions`（见 10.1）为设计评审后补充。
10. 首页「待办数」为占位卡片，本轮恒为 0；预算状态不设「已驳回」，驳回后回到草稿并记录驳回意见（「已驳回」红色标签用于后续迭代状态展示）。
11. （返工第 3 轮）项目等级 `project_level` 取值 新平台/高难度定制/中等难度定制/低难度定制/纯衍生，客户等级 `customer_grade` 取值 S/A/B/C/D；当前节点 `current_node` 取值 Charter/TR3/TR4/TR4a/TR5/TR6/EWP；`未立项` 项目节点保留哨兵值「未立项」，哨兵值仅在 `status='未立项'` 时通过校验，其余非法值返回 400 `VALIDATION_ERROR`。
12. （返工）阶段-月份切分按节点日期所在自然月：KO-TR4=charter 月~tr4 月，TR4-T0=tr4 次月~t0 月，T0-TR5=t0 次月~tr5 月，TR5-维护=tr5 次月~ewp 月；边界月归属前一阶段。项目缺少日期时对应阶段无月份，页面提示补充日期且不展示可录入表格；未立项项目不可录入。新增 `GET /api/projects/{projectId}/phase-months` 供两层表头渲染。
13. （返工）保存/审批口径不变：仍按 `(project_id, version, subject_code, phase, month, bear_party)` 唯一保存；前端两层单元格 `(阶段, 月份)` 映射为 `phase`、`month`，保存时按承担方逐月调用 `PUT /api/budget-versions/{id}/lines`；V2.0 新建快照继续全量带入上一有效版本全部明细。
14. （返工）不修改已执行的 `V1__init.sql`，通过 `V2__project_enums_and_milestone_dates.sql` 增量修正列注释、新增 `tr4_date/t0_date/tr5_date` 与种子数据，确保旧库升级与全新库初始化均成功。
15. （返工第 3 轮）V2 已被占用，新增 `V3__project_level_and_customer_grade_enum.sql` 修正项目等级/客户等级列注释与两个种子项目；历史迁移脚本不改动，Flyway 版本唯一。
16. （返工第 3 轮）R27999 客户等级原为遗留非法值 `-`，V3 一并修正为合法值 `C`；旧值或非法值进入编辑页时前端重置为空待选，保存非法枚举由后端返回 400。

---

## 11. 后续迭代预留

- 余额服务接口形态（baseline/occupied/incurred/available）已预留，迭代 3 接入费用申请后 occupied/incurred 将有值；
- `app_config` 中 `balance.hard_block_enabled` 为余额硬管控开关，迭代 3 生效；
- `adjust.subject_transfer_cap_ratio` 供迭代 2 科目调拨上限使用；
- 预算版本全量快照机制支持迭代 2 的版本对比与调整留痕；
- `audit_log` 为后续审计报表提供数据基础。

---

## 12. UI/UE 基线（全迭代统一）

> 来源：迭代 1 需求与设计人工审批补充。迭代 2~4 沿用，实现阶段必须按本基线执行，不再重新设计视觉风格。

### 12.1 视觉规范

- 组件库 Element Plus，默认主题；主色 `#409EFF`，成功 `#67C23A`，警告 `#E6A23C`，危险 `#F56C6C`，页面背景 `#F5F7FA`，卡片白底、圆角 4px。
- 字号：页面标题 18、区块标题 16、正文 14、辅助 12；表格与表单用默认密度。
- 页面最小宽度 1280px，内容区左右留白 24px；不做移动端适配。
- 全中文；按钮统一用词：保存 / 提交会审 / 批准 / 驳回 / 支付核销 / 提交申请 / 导出。

### 12.2 框架与导航

- 左侧固定菜单 220px，白底 + 主色选中条；顶部栏 56px：页面标题、用户菜单（角色名、退出）。
- 菜单按角色显隐（ADMIN/FINANCE/FIN_LEAD/APPLICANT/PM/PMO/AUDITOR），映射见 2.4 / 6.2。
- 未授权路由显示 403 页；未登录跳转 `/login`。

### 12.3 页面布局

- 列表页：筛选区（单行，查询/重置）+ 操作按钮行 + 表格 + 分页（10/20/50）。
- 表单页：双列栅格，标签右对齐 120px，必填红星；保存/取消在底部右侧。
- 登录页：居中卡片 400×360（Logo、用户名、密码、登录按钮），错误提示在表单上方。
- 首页：4 个统计卡片（项目数、已批准预算合计、可用余额合计、待办数占位）。

### 12.4 余额组件（FR-02/03 核心，后续迭代实现）

- 位置：费用申请提交页在「项目+科目」选择区正下方置顶；审批页在页面顶部。
- 三要素横排卡片：预算额 / 已占用+已发生 / 可用余额（字号 24 加粗）。
- 可用余额为负：数字红色 `#F56C6C`，右侧标签「已超支 ¥X」。
- 选择变化即刷新并显示加载态；失败显示重试。
- 点击三要素卡片打开 Drawer：占用明细、核销明细（单号/金额/状态/时间）。

```
┌ 余额组件（费用申请页置顶 / 审批页顶部；点任一卡片打开明细 Drawer） ───────────────┐
│ ┌───────────────┐   ┌────────────────────────┐   ┌────────────────────────────┐ │
│ │ 预算额          │   │ 已占用 + 已发生          │   │ 可用余额（24px 加粗）         │ │
│ │ ¥1,250,000.00  │   │ ¥300,000.00            │   │ ¥950,000.00                │ │
│ └───────────────┘   └────────────────────────┘   └────────────────────────────┘ │
│ 负数示例：可用余额 ¥-20,000.00（红色 #F56C6C） 右侧标签 [已超支 ¥20,000.00]        │
└──────────────────────────────────────────────────────────────────────────────────┘
```

> 迭代 1 不实现本组件；项目详情页以「科目余额表」形式展示同样口径的数据。

### 12.5 余额不足提示（FR-03，后续迭代实现）

- 缺口 > 0 时弹 Dialog，标题「科目余额不足」。
- 内容：科目名、可用余额、本次申请额、缺口金额（红色）。
- 按钮：主按钮「科目调剂」（跳调剂表单并预填项目/科目）、次按钮「预算变更」（跳变更表单）、文字按钮「暂不处理，继续提交」。
- 硬拦截开启（`app_config.balance.hard_block_enabled=true`）时隐藏「暂不处理，继续提交」，只保留两条路径与取消。
- 审批页顶部同步显示黄色 Alert：缺口金额 + 两个路径链接。

```
┌ Dialog「科目余额不足」（宽 480） ──────────────────────────────────────────┐
│ 科目：样机（SAMPLE）                                                       │
│ 可用余额：¥ 30,000.00     本次申请额：¥ 50,000.00                          │
│ 缺口金额：¥ 20,000.00（红色 #F56C6C）                                       │
│                                                                            │
│        [科目调剂]（主按钮）  [预算变更]（次按钮）  [暂不处理，继续提交]（文字）│
└────────────────────────────────────────────────────────────────────────────┘
```

### 12.6 状态与反馈

- 表格空态：插画 + 文案 + 新建按钮；加载用骨架屏。
- 操作反馈：成功 Message 2 秒；失败 Message 4 秒并给出原因。
- 表单校验：字段下方红字，提交时定位第一个错误。
- 状态标签：草稿灰、会审中/待审批蓝、已批准/已冻结绿、已驳回/已作废红、余额不足-待补救橙。
- 余额不足仍提交成功时，列表行显示橙色标签「余额不足-待补救」。

> 迭代 1 预算状态仅草稿/会审中/已批准/已冻结；驳回后回到草稿，列表以辅助文字显示最近驳回意见。

### 12.7 迭代1 页面清单（本轮实现）

登录页、首页、项目列表/表单/详情、科目字典、预算录入（四维可编辑表格 + 参考数量提示列）、预算会审（批准/驳回）、403 页。

### 12.8 迭代1 页面线框（区块级）

#### 12.8.1 登录页

```
┌──────────────────────── 视口（≥1280，背景 #F5F7FA） ────────────────────────────┐
│                                                                                 │
│                  ┌────────── 登录卡片 400×360，白底，圆角 4px ──────────┐          │
│                  │  [Logo]  研发项目预算管理系统                         │          │
│                  │  ┌ 错误提示区（红色，表单上方，默认隐藏）───────────┐  │          │
│                  │  │ 用户名或密码错误                                │  │          │
│                  │  └─────────────────────────────────────────────────┘  │          │
│                  │  用户名  [____________________________]              │          │
│                  │  密码    [____________________________]              │          │
│                  │  [            登录（主色 #409EFF，通栏）          ]  │          │
│                  └─────────────────────────────────────────────────────┘          │
│                                                                                 │
└─────────────────────────────────────────────────────────────────────────────────┘
```

#### 12.8.2 首页

```
┌ 顶部栏 56px：页面标题「首页」                         系统管理员（ADMIN）▾  退出 ┐
├ 左侧菜单 220px ┬ 内容区（留白 24px） ──────────────────────────────────────────┤
│ 首页 ◀ 选中条   │ ┌ 统计卡片区（4 等分，间距 16，白底圆角 4px） ──────────────┐ │
│ 项目管理        │ │ 项目数      │ 已批准预算合计    │ 可用余额合计    │ 待办数   │ │
│ 科目字典        │ │ 2           │ ¥1,250,000.00     │ ¥1,250,000.00   │ 0（占位）│ │
│ 预算录入        │ └───────────────────────────────────────────────────────┘ │
│ 预算会审        │                                                             │
│（按角色显隐）   │                                                             │
└─────────────────┴─────────────────────────────────────────────────────────────┘
```

#### 12.8.3 项目列表

```
┌ 顶部栏：项目管理 ────────────────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ────────────────────────────────────────────────────────┤
│ 项目管理 ◀      │ ┌ 筛选区（单行） ────────────────────────────────────────────┐ │
│ 科目字典        │ │ 关键词 [__________]  状态 [全部 ▾]   [查询]  [重置]          │ │
│ 预算录入        │ └─────────────────────────────────────────────────────────────┘ │
│ 预算会审        │ ┌ 操作按钮行 ─────────────────────────────────────────────────┐ │
│                 │ │ [+ 新建项目]（仅 ADMIN / PMO 显示）                          │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ ┌ 表格 ──────────────────────────────────────────────────────┐ │
│                 │ │ 编号   | 名称       | 平台 | 等级 | 客户 | 状态     | 立项日期   | 操作              │ │
│                 │ │ R27001 | R27001 ... | Android | S | 华为 | [立项完成] | 2026-01-15 | [详情][编辑][删除] │ │
│                 │ │ R27999 | R27999 ... | Linux   | B | —    | [未立项]   | —          | [详情][编辑][删除] │ │
│                 │ │ 空态：插画 + “暂无项目” + [新建项目]；加载：骨架屏          │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ 分页：共 2 条   每页 [10 ▾]（10/20/50）    ‹ 1 ›                  │
└─────────────────┴─────────────────────────────────────────────────────────────────┘
```

> 编辑/删除按钮按角色显隐（编辑仅 ADMIN/PMO，删除仅 ADMIN）。

#### 12.8.4 项目表单（新建 / 编辑）

```
┌ 顶部栏：项目管理 / 新建项目 ────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ────────────────────────────────────────────────────────┤
│                 │ ┌ 区块标题「项目基本信息」（16px） ──────────────────────────┐ │
│                 │ │ 项目编号 *  [__________]      项目名称 *  [______________] │ │
│                 │ │ 平台        [__________]      项目等级    [新平台 ▾]      │ │
│                 │ │ 客户        [__________]      客户等级    [A ▾]            │ │
│                 │ │ 立项日期    [2026-01-15]      当前节点    [TR4 ▾]          │ │
│                 │ │ TR4 日期    [2026-04-30]      T0 日期     [2026-07-31]     │ │
│                 │ │ TR5 日期    [2026-09-30]      EWP 日期    [2026-12-31]     │ │
│                 │ │ 项目状态 *  [立项完成 ▾]                                     │ │
│                 │ │ 标签右对齐 120px；必填红星；校验红字在字段下方              │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │                                      [取消]   [保存]（右下）      │
└─────────────────┴─────────────────────────────────────────────────────────────────┘
```

#### 12.8.5 项目详情

```
┌ 顶部栏：项目管理 / R27001 ──────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ────────────────────────────────────────────────────────┤
│                 │ ┌ 基本信息卡片 ──────────────────────────────────────────────┐ │
│                 │ │ R27001 | R27001 智能终端研发项目 | Android | S | 华为/A     │ │
│                 │ │ 状态 [立项完成] | 立项 2026-01-15 | 节点 TR4 | EWP 2026-12-31│ │
│                 │ │ TR4 2026-04-30 | T0 2026-07-31 | TR5 2026-09-30            │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ ┌ 预算版本列表 ──────────────────────────────────────────────┐ │
│                 │ │ 版本 | 状态标签 | 金额合计 | 行数 | 批准人 | 批准时间         │ │
│                 │ │ V1.0 | [已批准] | ¥1,250,000.00 | 24 | finlead | 2026-02-01 ...│ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ ┌ 科目余额（有效版本 V1.0；迭代 3 起此处嵌入三要素余额组件入口）┐ │
│                 │ │ 科目 | 预算额 | 已占用 | 已发生 | 可用余额（负数红色）        │ │
│                 │ │ 人力 | ¥200,000.00 | ¥0.00 | ¥0.00 | ¥200,000.00              │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
└─────────────────┴─────────────────────────────────────────────────────────────────┘
```

#### 12.8.6 科目字典

```
┌ 顶部栏：科目字典 ───────────────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ────────────────────────────────────────────────────────┤
│ 科目字典 ◀      │ 辅助说明：科目编码与大类随 Flyway 种子维护，页面仅支持启停        │
│                 │ ┌ 表格 ──────────────────────────────────────────────────────┐ │
│                 │ │ 编码 | 名称 | 大类 | 归口部门 | 预算可控 | 状态              │ │
│                 │ │ HR   | 人力 | 人力 | 人力资源部 | 是 | [● 启用]（ADMIN 可切换）│ │
│                 │ │ SAMPLE | 样机 | 样机手板 | 研发部 | 是 | [● 启用]            │ │
│                 │ │ ... 共 14 行；非 ADMIN 角色开关为只读文字                    │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
└─────────────────┴─────────────────────────────────────────────────────────────────┘
```

#### 12.8.7 预算录入

```
┌ 顶部栏：预算录入 ───────────────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ────────────────────────────────────────────────────────┤
│ 预算录入 ◀      │ ┌ 工具栏（单行） ────────────────────────────────────────────┐ │
│                 │ │ 项目 [R27001 ▾] 版本 [V1.0 草稿 ▾] [+ 新建版本]             │ │
│                 │ │ 承担方 [公司承担 ▾]                                         │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ 版本状态：[草稿]（灰） / [会审中]（蓝，只读）                    │
│                 │ ┌ 两层表头录入表格（横向滚动，左侧科目/参考数量列冻结）─────────┐ │
│                 │ │        ┌──────────── KO-TR4 ───────────┐┌─── TR4-T0 ───┐...│ │
│                 │ │ 科目   │ 2026-01 | 2026-02 | 03 | 04  │ 2026-05 | 06 | 07│...│ │
│                 │ │ 参考数量│                                                │ │
│                 │ │ 人力   | [      ] | [      ] | [ ] | [ ] | [      ] | [ ] | [ ]│ │
│                 │ │ 样机   | [      ] | [      ] | [ ] | [ ] | [      ] | [ ] | [ ]│ │
│                 │ │ ...（14 个启用科目；金额框初始为空，min=0，两位小数）        │ │
│                 │ │ 合计   |  月合计  |  月合计  | ... (show-summary 底部合计行)│ │
│                 │ │ 固定列：科目/参考数量（左冻结）、行合计（右冻结）             │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ 底部右侧：[保存]   [提交会审]                                   │ │
│                 │ 提交会审 → Dialog「提交后不可编辑，确认提交？」[取消] [确定]      │ │
└─────────────────┴─────────────────────────────────────────────────────────────────┘
```

> 两层表头：上层 4 个阶段（KO-TR4 / TR4-T0 / T0-TR5 / TR5-维护），下层各阶段覆盖的自然月列（YYYY-MM，来自 `GET /api/projects/{projectId}/phase-months`）；无单独月份选择器。R27001 月份列：KO-TR4 2026-01~04、TR4-T0 2026-05~07、T0-TR5 2026-08~09、TR5-维护 2026-10~12（共 12 个月）。未立项项目提示「项目未立项，不能录入预算」；缺少阶段日期时提示补充日期且不渲染表格。样机/手板参考数量按阶段顺序展示，仅提示，不写库；余额组件不在本页出现（迭代 3 费用申请页使用）。

#### 12.8.8 预算会审

```
┌ 顶部栏：预算会审 ───────────────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ────────────────────────────────────────────────────────┤
│ 预算会审 ◀      │ ┌ 筛选区（单行） ────────────────────────────────────────────┐ │
│                 │ │ 状态 [会审中 ▾]   [查询]  [重置]                             │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ ┌ 表格 ──────────────────────────────────────────────────────┐ │
│                 │ │ 项目 | 版本 | 状态 | 金额合计 | 行数 | 创建时间 | 批准信息    │ │
│                 │ │ R27001 | V2.0 | [会审中] | ¥80,000.00 | 12 | ... | —          │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ ┌ 明细 Drawer（点击行打开，右侧滑出，宽 640） ───────────────┐ │
│                 │ │ 项目/版本/状态/合计；明细表：科目|阶段|月份|承担方|金额     │ │
│                 │ │ 底部：[驳回]  [批准]（FIN_LEAD/ADMIN 可见；AUDITOR 只读）   │ │
│                 │ └─────────────────────────────────────────────────────────────┘ │
│                 │ 驳回 → Dialog「驳回原因 *」（textarea 必填）[取消] [确定驳回]   │
└─────────────────┴─────────────────────────────────────────────────────────────────┘
```

> AUDITOR 无操作按钮；批准/驳回成功 Message，状态标签随之更新。

#### 12.8.9 403 页

```
┌──────────────────────── 内容区（≥1280） ─────────────────────────┐
│                                                                  │
│                         403  无权限                              │
│                   当前角色无权访问该页面                          │
│                       [返回首页]（主色按钮）                       │
│                                                                  │
└──────────────────────────────────────────────────────────────────┘
```

### 12.9 交付要求

- 实现阶段严格按本基线执行，不重新设计视觉风格；组件与样式统一封装（布局、卡片、状态标签、金额格式化）。
- 12.8 覆盖迭代 1 全部页面（登录 / 首页 / 项目列表·表单·详情 / 科目字典 / 预算录入 / 预算会审 / 403）。
- 余额组件（12.4）与余额不足提示（12.5）本轮不实现，迭代 3 按本基线落地。

---

## 13. 迭代 2：预算调整留痕与审计（FR-04）

> 本章为迭代 2 增量设计，叠加在迭代 1 设计之上。技术栈、端口、金额口径、角色、种子账号与 UI/UE 基线（第 12 章）全部沿用，不重新设计。

### 13.1 目标与范围

**目标**：实现预算调整（基线修正 / 科目调剂 / 预算变更）的全程留痕、审批与审计追溯，并交付对账视图，覆盖 FR-04 全部 AC；调整后预算口径与迭代 3 余额公式一致。

**做**：

1. 调整记录表 `budget_adjustment`（append-only：不提供编辑 / 删除接口与 UI）；
2. 三类调整：基线修正、科目调剂（成对转出 + 转入）、预算变更；
3. 调整审批流：FINANCE 发起 → FIN_LEAD 审批；仅「已批准」的 delta 计入调整后预算；
4. 校验：调剂成对守恒、单笔转出 ≤ 转出科目调整后预算 × 20%（`adjust.subject_transfer_cap_ratio`）、预算变更必须有 reason + evidence_doc；
5. 审计检索：项目 / 科目 / 操作人 / 时间段 / 类型，返回完整时间线与前后金额；
6. 对账视图：科目 ×（预算基线 / 调整累计 / 占用 / 已发生 / 余额 / 差异说明），本轮占用与已发生恒为 0；
7. 关键动作写 `audit_log`。

**不做**：费用申请、费用申请页余额三要素组件、报表模块、结算、外部对接、调整记录的编辑/删除/撤回。

**核心口径（全迭代统一）**：

> **调整后预算** = 有效版本基线（公司承担） + Σ「已批准」调整记录的 delta（公司承担）。
>
> - 客户承担基线只展示、不纳入调整后预算，也不参与调剂上限计算。
> - `delta` 带符号：增加为正、减少为负；`after_amount = before_amount + delta`。
> - 待审批 / 已驳回记录不计入调整后预算。

### 13.2 系统架构与代码落点

#### 13.2.1 架构变化

不新增运行时组件：仍为 `nginx(frontend) → Spring Boot 3(backend) → MySQL 8` 三容器。迭代 2 仅新增一个 Flyway 迁移 `V4__budget_adjustment.sql`、新的领域服务与页面；`docker-compose.yml`、端口（8080/8081/33061）、镜像构建方式不变。

- 调整审批与审计写入在同一数据库事务内完成，记录与 `audit_log` 保持一致；
- 调剂成对记录的创建、提交、批准、驳回均以 `pair_group` 为原子单位；
- 对账视图与表单基线查询复用「有效版本 + 已批准调整汇总」的同一计算逻辑，避免口径分叉。

#### 13.2.2 后端模块增量

| 包 | 新增文件 | 职责 |
| --- | --- | --- |
| `entity` | `BudgetAdjustment` | `budget_adjustment` 实体 |
| `repository` | `BudgetAdjustmentRepository` | 调整记录查询、按科目/状态汇总 delta、审计检索分页 |
| `dto` | `AdjustmentDtos`、`ReconciliationDtos` | 调整请求/响应、对账响应 |
| `service` | `BudgetAdjustmentService` | 三类调整创建、守恒/上限/单据校验、审批状态机、审计日志 |
| `service` | `ReconciliationService` | 调整后预算与对账六列计算、差异说明、CSV 导出数据组装 |
| `service` | `AppConfigService`（轻量） | 读取 `app_config` 数值配置（缺失或非法时回退默认值） |
| `controller` | `BudgetAdjustmentController` | 调整记录 API（创建/提交/批准/驳回/列表/详情/表单基线） |
| `controller` | `ReconciliationController` | 对账视图与 CSV 导出 API |
| `common` | `DomainConstants` 增量 | 调整类型、调整状态常量与校验辅助 |

> 现有 `BalanceService` 本轮不改动（迭代 2 不做余额展示）；迭代 3 将把「调整后预算」接入 `/api/balances`。`AuditService` 直接复用。

#### 13.2.3 前端模块增量

| 目录 | 新增文件 | 说明 |
| --- | --- | --- |
| `api` | `adjustments.js` | 调整申请/审批/检索接口封装 |
| `api` | `reconciliation.js` | 对账查询与导出接口封装 |
| `views` | `BudgetAdjustmentView.vue` | 调整申请（三类表单 + 我的调整记录） |
| `views` | `BudgetAdjustmentApprovalView.vue` | 调整审批列表与详情抽屉 |
| `views` | `AuditSearchView.vue` | 审计检索（筛选 + 时间线 + 详情） |
| `views` | `ReconciliationView.vue` | 对账视图（按项目 + 科目展开，六列 + 导出） |
| `constants` | `roles.js` 增量 | 新增四个菜单及角色映射 |
| `router` | `index.js` 增量 | 新增四条路由与角色守卫 |
| `layouts` | `MainLayout.vue` 增量 | `activeMenu` 增加新页面高亮映射 |

#### 13.2.4 目录结构增量

```
backend/src/main/
├── java/com/rdbudget/
│   ├── entity/BudgetAdjustment.java
│   ├── repository/BudgetAdjustmentRepository.java
│   ├── dto/AdjustmentDtos.java
│   ├── dto/ReconciliationDtos.java
│   ├── service/BudgetAdjustmentService.java
│   ├── service/ReconciliationService.java
│   ├── service/AppConfigService.java
│   ├── controller/BudgetAdjustmentController.java
│   └── controller/ReconciliationController.java
└── resources/db/migration/
    └── V4__budget_adjustment.sql

frontend/src/
├── api/adjustments.js
├── api/reconciliation.js
└── views/
    ├── BudgetAdjustmentView.vue
    ├── BudgetAdjustmentApprovalView.vue
    ├── AuditSearchView.vue
    └── ReconciliationView.vue
```

> 迁移版本说明：V1（初始建表）、V2（里程碑日期与枚举首轮修正）、V3（项目等级/客户等级枚举修正）均已执行且不得修改；迭代 2 唯一新增迁移为 `V4__budget_adjustment.sql`。

### 13.3 数据模型（Flyway V4）

#### 13.3.1 `budget_adjustment` 表

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| adjust_id | BIGINT | PK, AUTO_INCREMENT | 调整记录主键 |
| project_id | VARCHAR(20) | NOT NULL, FK→project | 项目编号 |
| subject_code | VARCHAR(30) | NOT NULL, FK→subject | 科目编码 |
| adjust_type | VARCHAR(20) | NOT NULL | `基线修正` / `科目调剂转出` / `科目调剂转入` / `预算变更` |
| before_amount | DECIMAL(14,2) | NOT NULL | 该科目调整前「调整后预算」（公司承担） |
| after_amount | DECIMAL(14,2) | NOT NULL | 该科目调整后金额，恒等于 `before_amount + delta` |
| delta | DECIMAL(14,2) | NOT NULL | 带符号变动额；转出为负、转入为正 |
| reason | VARCHAR(500) | NOT NULL | 调整原因；三类调整均必填 |
| evidence_doc | VARCHAR(255) | NULL | 依据单据/附件引用（文件名或编号）；预算变更必填 |
| pair_group | VARCHAR(40) | NULL | 调剂配对组标识；同一组仅两条记录（转出 + 转入），非调剂为 NULL |
| status | VARCHAR(20) | NOT NULL | `草稿` / `待审批` / `已批准` / `已驳回` |
| operator | VARCHAR(50) | NOT NULL | 发起人 username，系统写入 |
| operated_at | DATETIME | NOT NULL | 发起时间，系统写入 |
| approver | VARCHAR(50) | NULL | 审批人 username（批准或驳回时写入） |
| approved_at | DATETIME | NULL | 审批时间（批准或驳回时写入） |
| approval_remark | VARCHAR(500) | NULL | 审批意见 / 驳回原因（审批动作写入） |

> `approval_remark` 为设计补充字段：工单表结构未列驳回意见列，而审批页需要回显驳回原因；该字段仅在审批动作写入，不提供用户编辑接口。

约束与索引：

```sql
PRIMARY KEY (adjust_id)
KEY idx_adjust_project (project_id)
KEY idx_adjust_subject (subject_code)
KEY idx_adjust_status (status)
KEY idx_adjust_operated (operated_at)
KEY idx_adjust_pair (pair_group)
CONSTRAINT fk_adjust_project FOREIGN KEY (project_id) REFERENCES project (project_id)
CONSTRAINT fk_adjust_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
```

> 不建立 `(pair_group, adjust_type)` 唯一键：转出/转入各一条已由应用层强校验；保留数据库层不做跨行约束，审批以事务 + 应用校验保证成对。金额列统一 `DECIMAL(14,2)`，与迭代 1 一致。

#### 13.3.2 迁移脚本内容

`V4__budget_adjustment.sql`：

1. `CREATE TABLE budget_adjustment (...)`（如上）；
2. `INSERT IGNORE INTO app_config (config_key, config_value, description) VALUES ('adjust.subject_transfer_cap_ratio', '0.20', '科目间调拨比例上限（迭代 2 生效）');`
   - V1 已种入同键值，`INSERT IGNORE` 只保证旧库/新库一致，不覆盖线上已调整配置；
3. 不新增任何调整记录种子（调整数据由演示流程经页面产生，符合 append-only 与留痕要求）。

#### 13.3.3 调整类型与状态机

**存储类型（`adjust_type`，4 个）**：`基线修正`、`科目调剂转出`、`科目调剂转入`、`预算变更`。

**表单类型（创建请求 `adjustType`，3 个）**：`基线修正`、`科目调剂`、`预算变更`；服务端将 `科目调剂` 展开为 `科目调剂转出` + `科目调剂转入` 两条记录。

**状态机**：

```
                 提交申请                   批准
   草稿 ───────────────────► 待审批 ───────────────────► 已批准（delta 生效）
     │                        │
     │                        └──── 驳回 ────► 已驳回（终态，delta 不计入）
     └──（不提交则保持草稿，delta 不计入）
```

- 草稿 / 待审批 / 已驳回均不计入调整后预算；
- 已驳回为终态，不允许再次提交；需重新发起一条新调整；
- 调剂组内两条记录状态始终一致，任何状态迁移作用于整个 `pair_group`。

**符号规则**：

| 调整类型 | delta | before_amount | after_amount |
| --- | --- | --- | --- |
| 基线修正 | 用户输入，非 0，可正可负 | 调整前该科目调整后预算 | before + delta |
| 预算变更 | 用户输入，非 0，可正可负 | 调整前该科目调整后预算 | before + delta |
| 科目调剂转出 | `-X`（X > 0） | 转出科目调整后预算 | before − X |
| 科目调剂转入 | `+X`（X > 0） | 转入科目调整后预算 | before + X |

同一 `pair_group` 恒满足 `Σdelta = 0`。

### 13.4 业务规则与校验

| 规则 | 实现要点 | 错误码 / 提示 |
| --- | --- | --- |
| BR-04-1 只增不改不删 | 仅提供创建/提交/审批状态迁移接口；不存在 PUT/DELETE；`operator/operated_at` 由系统写入而非请求传递 | 集合 PUT/DELETE、详情 PUT/DELETE → 405 |
| BR-04-2 调剂必须成对 | 一次创建请求同时给出转出/转入科目与金额，生成同 `pair_group` 两条记录；`Σdelta ≠ 0` 或缺一边拒绝 | 400 `TRANSFER_PAIR_INVALID`「调剂必须成对提交且转出与转入金额相等」 |
| BR-04-3 变更必须有 reason + evidence_doc | 创建/提交时后端与前端双校验；reason 去空格后非空；evidence_doc 去空格后非空 | 400 `ADJUST_EVIDENCE_REQUIRED`「预算变更必须填写原因与依据单据」 |
| BR-04-4 审计检索 | 支持项目/科目/操作人/时间段/类型组合筛选，按时间线返回前后金额与五要素 | — |
| BR-04-5 对账六列 | 预算基线 / 调整累计 / 占用 / 已发生 / 余额 / 差异说明；本轮占用、已发生恒 0 | — |
| BR-04-6 调剂上限 | `X ≤ 转出科目调整后预算 × adjust.subject_transfer_cap_ratio`；默认 0.20；创建、提交、批准三处校验 | 400 `TRANSFER_CAP_EXCEEDED`「转出金额超出科目调剂上限」 |
| 需有有效基线 | 调整前项目必须存在有效版本（已批准/已冻结）；否则无法计算 before_amount | 409 `NO_EFFECTIVE_BASELINE`「项目尚无已批准预算，无法调整」 |
| 金额合法 | delta / amount 最多两位小数；基线修正/变更 delta ≠ 0；调剂金额 > 0；调整后金额不得为负 | 400 `ADJUST_AMOUNT_INVALID` |
| 科目/项目存在 | 项目、转出/转入科目必须存在且科目启用；转出科目 ≠ 转入科目 | 404 `PROJECT_NOT_FOUND` / `SUBJECT_NOT_FOUND`；400 `TRANSFER_SAME_SUBJECT` |
| 状态迁移合法 | 仅 `草稿→待审批`、`待审批→已批准`、`待审批→已驳回` | 409 `INVALID_STATUS_TRANSITION` |
| 审批权限 | 创建/提交：ADMIN、FINANCE；批准/驳回：ADMIN、FIN_LEAD；查看：见 13.7 矩阵 | 403 `FORBIDDEN` |
| 并发与快照 | 创建时写入预览 before/after；提交时按当时调整后预算重算并冻结；批准时再次校验上限，防止并发超限 | 批准阶段超限 400 `TRANSFER_CAP_EXCEEDED` |

补充说明：

- 只有「公司承担」参与调整。`budget_adjustment` 不设承担方列，所有 delta 均视为公司承担口径；客户承担基线仅在对账视图展示。
- `evidence_doc` 本轮为文本引用（单据名称/编号/路径），不做文件上传与存储（工单未要求附件管理）。
- 审批与审计写入同一事务：先落状态，再写 `audit_log`；`audit_log.detail_json` 记录 `adjustId/pairGroup/projectId/subjectCode/delta/status/remark`，不写令牌等敏感信息。
- 草稿不占用任何审批资源；未提交草稿可长期保留，但不计入任何金额，也不提供删除入口。

### 13.5 API 设计

#### 13.5.1 通用约定

沿用 5.1：Base URL `/api`、JWT 认证、分页 `{items,total,page,size}`、错误结构 `{code,message}`、金额 number 两位小数、时间 ISO-8601。所有调整接口均需登录；未授权角色 403。

#### 13.5.2 接口清单

| # | 方法 | 路径 | 说明 | 允许角色 |
| --- | --- | --- | --- | --- |
| 22 | POST | `/api/budget-adjustments` | 创建调整（草稿）；调剂一次创建成对两条 | ADMIN, FINANCE |
| 23 | POST | `/api/budget-adjustments/{adjustId}/submit` | 提交申请（草稿→待审批） | ADMIN, FINANCE |
| 24 | POST | `/api/budget-adjustments/{adjustId}/approve` | 批准（待审批→已批准，delta 生效） | ADMIN, FIN_LEAD |
| 25 | POST | `/api/budget-adjustments/{adjustId}/reject` | 驳回（待审批→已驳回） | ADMIN, FIN_LEAD |
| 26 | GET | `/api/budget-adjustments` | 调整记录分页检索（审计/审批/我的记录共用） | ADMIN, FINANCE, FIN_LEAD, AUDITOR |
| 27 | GET | `/api/budget-adjustments/{adjustId}` | 调整详情（调剂返回配对两条） | ADMIN, FINANCE, FIN_LEAD, AUDITOR |
| 28 | GET | `/api/projects/{projectId}/adjustment-baseline` | 表单基线：各科目调整后预算、调剂上限 | ADMIN, FINANCE, FIN_LEAD |
| 29 | GET | `/api/projects/{projectId}/reconciliation` | 对账视图六列 | ADMIN, FINANCE, FIN_LEAD, AUDITOR |
| 30 | GET | `/api/projects/{projectId}/reconciliation/export` | 对账视图 CSV 导出 | ADMIN, FINANCE, FIN_LEAD, AUDITOR |

> **无修改/删除接口**：不提供 `PUT/PATCH/DELETE /api/budget-adjustments*`。Spring MVC 对未映射方法返回 405 `METHOD_NOT_ALLOWED`；前端页面亦不渲染编辑/删除按钮。AC-04-2 以「调用 PUT/DELETE → 405」留证。

#### 13.5.3 接口详述

##### 22. POST /api/budget-adjustments

请求（三类形态，`adjustType` 三选一）：

```json
// 基线修正
{
  "projectId": "R27001",
  "adjustType": "基线修正",
  "subjectCode": "CERT",
  "delta": 5000.00,
  "reason": "认证范围扩大，补录基线"
}

// 科目调剂（一次成对）
{
  "projectId": "R27001",
  "adjustType": "科目调剂",
  "fromSubjectCode": "CERT",
  "toSubjectCode": "SAMPLE",
  "amount": 10000.00,
  "reason": "样机费用增加，认证费结余调剂"
}

// 预算变更
{
  "projectId": "R27001",
  "adjustType": "预算变更",
  "subjectCode": "SAMPLE",
  "delta": 3000.00,
  "reason": "客户追加样机需求",
  "evidenceDoc": "客户变更单 CR-2026-012"
}
```

字段校验：

| 字段 | 规则 |
| --- | --- |
| projectId | 必填，项目存在 |
| adjustType | 必填，`基线修正` / `科目调剂` / `预算变更` |
| subjectCode | 基线修正、预算变更必填 |
| fromSubjectCode / toSubjectCode / amount | 科目调剂必填；两科目不同、均存在且启用；amount > 0，两位小数 |
| delta | 基线修正、预算变更必填；≠ 0，两位小数 |
| reason | 必填，去空格后 1–500 字 |
| evidenceDoc | 预算变更必填，1–255 字；其余类型可空 |

行为：

1. 校验项目存在且有有效版本（否则 409 `NO_EFFECTIVE_BASELINE`）；
2. 计算各科目当前调整后预算作为 `before_amount`；
3. 科目调剂生成 `pair_group = ADJ-{yyyyMMdd}-{6位序号}`，写两条记录：转出 `-amount`、转入 `+amount`；
4. 状态置 `草稿`，`operator = 当前登录用户`、`operated_at = now()`；
5. 写 `audit_log`（`ADJUST_CREATE`，entity_type=`BUDGET_ADJUSTMENT`，entity_id=adjustId 或 pairGroup）。

响应 201（组对象；非调剂 `pairGroup=null`、`records` 一条）：

```json
{
  "pairGroup": "ADJ-20261214-000001",
  "projectId": "R27001",
  "projectName": "R27001 智能终端研发项目",
  "requestType": "科目调剂",
  "status": "草稿",
  "totalDelta": 0.00,
  "records": [
    {
      "adjustId": 11, "subjectCode": "CERT", "subjectName": "认证费",
      "adjustType": "科目调剂转出", "beforeAmount": 50000.00,
      "afterAmount": 40000.00, "delta": -10000.00,
      "reason": "样机费用增加，认证费结余调剂", "evidenceDoc": null,
      "status": "草稿", "operator": "finance",
      "operatedAt": "2026-12-14T10:00:00", "approver": null, "approvedAt": null,
      "approvalRemark": null
    },
    {
      "adjustId": 12, "subjectCode": "SAMPLE", "subjectName": "样机",
      "adjustType": "科目调剂转入", "beforeAmount": 0.00,
      "afterAmount": 10000.00, "delta": 10000.00,
      "reason": "样机费用增加，认证费结余调剂", "evidenceDoc": null,
      "status": "草稿", "operator": "finance",
      "operatedAt": "2026-12-14T10:00:00", "approver": null, "approvedAt": null,
      "approvalRemark": null
    }
  ]
}
```

错误：400 `VALIDATION_ERROR` / `ADJUST_AMOUNT_INVALID` / `TRANSFER_PAIR_INVALID` / `TRANSFER_SAME_SUBJECT` / `TRANSFER_CAP_EXCEEDED` / `ADJUST_EVIDENCE_REQUIRED`；404 `PROJECT_NOT_FOUND` / `SUBJECT_NOT_FOUND`；409 `NO_EFFECTIVE_BASELINE`。

> 上限示例（AC-04-6）：CERT 调整后预算 ¥50,000.00，比例 0.20 → 上限 ¥10,000.00；`amount=11000.00` 返回 400 `TRANSFER_CAP_EXCEEDED`，message 含「超出调剂上限 ¥10,000.00」。

##### 23. POST /api/budget-adjustments/{adjustId}/submit

无请求体。按 `adjustId` 定位记录；若为调剂则定位整个 `pair_group`。

行为：校验状态为 `草稿`；重新计算并写回 `before_amount/after_amount`（按当前调整后预算冻结快照）；重新校验守恒、上限与单据要求；状态改为 `待审批`；写 `audit_log`（`ADJUST_SUBMIT`）。响应 200：组对象（状态 `待审批`）。

错误：404 `ADJUST_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`；400 `TRANSFER_CAP_EXCEEDED` / `ADJUST_EVIDENCE_REQUIRED` / `NO_EFFECTIVE_BASELINE`。

##### 24. POST /api/budget-adjustments/{adjustId}/approve

请求：`{ "remark": "可选审批意见" }`。

行为：状态必须为 `待审批`；调剂按整组审批；批准前再次校验转出上限（以当前已批准数据计算）；整组置 `已批准`，写 `approver=当前用户`、`approved_at=now()`、`approval_remark`（如提供）；写 `audit_log`（`ADJUST_APPROVE`）。响应 200：组对象。

错误：404 `ADJUST_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`；400 `TRANSFER_CAP_EXCEEDED`。

##### 25. POST /api/budget-adjustments/{adjustId}/reject

请求：`{ "remark": "驳回原因" }`（必填，1–500 字）。

行为：状态必须为 `待审批`；整组置 `已驳回`，写 `approver/approved_at/approval_remark=remark`；写 `audit_log`（`ADJUST_REJECT`，detail 含 remark）。响应 200：组对象。

错误：400 `VALIDATION_ERROR`（remark 空）；404 `ADJUST_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`。

##### 26. GET /api/budget-adjustments

查询参数：

| 参数 | 说明 |
| --- | --- |
| projectId | 项目编号（可选，精确匹配） |
| subjectCode | 科目编码（可选） |
| operator | 发起人 username（可选，精确匹配） |
| adjustType | 调整类型（可选）：`基线修正`/`科目调剂转出`/`科目调剂转入`/`预算变更`；传 `科目调剂` 时等价匹配转出+转入 |
| status | 状态（可选）：草稿/待审批/已批准/已驳回 |
| from / to | 操作时间范围（`yyyy-MM-dd`，闭区间，按 `operated_at`） |
| order | 排序：`desc`（默认，按 operated_at、adjust_id 倒序）/ `asc`（审计时间线用） |
| page / size | 分页，默认 1/10，最大 100 |

响应 200：`PageResult`，`items` 为调整记录（结构同 #22 的 `records[]`，另含 `projectId/projectName/pairGroup`）。按记录级别分页，前端按 `pairGroup` 聚合展示调剂对。

错误：400 `VALIDATION_ERROR`（日期/类型/状态非法）。

##### 27. GET /api/budget-adjustments/{adjustId}

响应 200：组对象（同 #22 响应）。若为调剂，`records` 返回同组两条，便于详情核对守恒。错误：404 `ADJUST_NOT_FOUND`。

##### 28. GET /api/projects/{projectId}/adjustment-baseline

用途：调整申请表单选择科目后，展示当前调整后预算与调剂上限；调剂表单实时守恒与上限校验的数据源。

响应 200：

```json
{
  "projectId": "R27001",
  "projectName": "R27001 智能终端研发项目",
  "version": 1,
  "versionLabel": "V1.0",
  "capRatio": 0.20,
  "items": [
    {
      "subjectCode": "CERT", "subjectName": "认证费",
      "baselineCompany": 50000.00, "adjustmentTotal": 0.00,
      "adjustedBudget": 50000.00, "transferCap": 10000.00
    },
    {
      "subjectCode": "SAMPLE", "subjectName": "样机",
      "baselineCompany": 0.00, "adjustmentTotal": 0.00,
      "adjustedBudget": 0.00, "transferCap": 0.00
    }
  ]
}
```

规则：`items` 覆盖全部启用科目；`baselineCompany` 只统计 `bear_party='公司承担'`；`adjustmentTotal` 只统计 `status='已批准'` 的 delta；`adjustedBudget = baselineCompany + adjustmentTotal`；`transferCap = adjustedBudget × capRatio`（两位小数，HALF_UP）。无有效版本时 409 `NO_EFFECTIVE_BASELINE`；项目不存在 404 `PROJECT_NOT_FOUND`。

##### 29. GET /api/projects/{projectId}/reconciliation

响应 200：

```json
{
  "projectId": "R27001",
  "projectName": "R27001 智能终端研发项目",
  "version": 1,
  "versionLabel": "V1.0",
  "capRatio": 0.20,
  "items": [
    {
      "subjectCode": "CERT", "subjectName": "认证费",
      "baselineCompany": 50000.00,
      "customerBaseline": 0.00,
      "baselineTotal": 50000.00,
      "adjustmentTotal": -10000.00,
      "adjustedBudget": 40000.00,
      "occupied": 0.00,
      "incurred": 0.00,
      "balance": 40000.00,
      "approvedAdjustCount": 1,
      "pendingAdjustCount": 0,
      "varianceNote": "已批准 1 笔调整，累计 -10,000.00"
    }
  ],
  "totals": {
    "baselineCompany": 50000.00, "customerBaseline": 0.00, "baselineTotal": 50000.00,
    "adjustmentTotal": -10000.00, "adjustedBudget": 40000.00,
    "occupied": 0.00, "incurred": 0.00, "balance": 40000.00
  }
}
```

规则：

- 「预算基线」列 = `baselineCompany`；`customerBaseline` 以辅助文字展示，不参与余额；
- 「调整累计」= 已批准 delta 合计；「占用」「已发生」本轮恒 0；
- 「余额」= `adjustedBudget − occupied − incurred`；
- 「差异说明」自动生成：无调整 → 「无调整」；有已批准 → 「已批准 N 笔调整，累计 ±X」；有在途 → 追加「另有 M 笔待审批（不计入）」；
- `items` 覆盖全部启用科目（无基线/无调整的科目显示 0）；
- 无有效版本时 409 `NO_EFFECTIVE_BASELINE`；项目不存在 404 `PROJECT_NOT_FOUND`。

##### 30. GET /api/projects/{projectId}/reconciliation/export

响应：`text/csv;charset=UTF-8`（带 UTF-8 BOM），`Content-Disposition: attachment; filename="reconciliation-{projectId}-{yyyyMMdd}.csv"`。列：科目编码、科目名称、预算基线(公司承担)、客户承担(仅展示)、调整累计、占用、已发生、余额、差异说明；末行合计。金额输出两位小数不带千分位。权限与 #29 一致。

### 13.6 审计检索设计

- 数据源：`budget_adjustment` 明细 + `audit_log` 关键动作；检索页以调整记录为主体，详情抽屉展示记录五要素与前后金额；
- **五要素**：项目（projectId/projectName）、科目（subjectCode/subjectName）、调整类型、原因（reason + evidenceDoc）、操作人 + 操作时间；
- 筛选组合：项目 / 科目 / 操作人 / 时间段 / 类型（另支持状态，审批页复用）；
- 时间线：按 `operated_at` 升序排列同项目记录，调剂转出与转入相邻展示，金额前后可逐笔核对；
- 关键动作审计：`ADJUST_CREATE`、`ADJUST_SUBMIT`、`ADJUST_APPROVE`、`ADJUST_REJECT` 写 `audit_log`，`entity_type='BUDGET_ADJUSTMENT'`；详情含 pairGroup、adjustId、subject、delta、status、remark；
- 审计页只读：无任何写操作按钮。

### 13.7 前端页面与路由

#### 13.7.1 路由表增量

| 路径 | 组件 | 菜单 | 允许角色 |
| --- | --- | --- | --- |
| `/budgets/adjustments` | BudgetAdjustmentView | 调整申请 | ADMIN, FINANCE |
| `/budgets/adjustment-approval` | BudgetAdjustmentApprovalView | 调整审批 | ADMIN, FIN_LEAD, AUDITOR |
| `/budgets/audit` | AuditSearchView | 审计检索 | ADMIN, FIN_LEAD, AUDITOR |
| `/budgets/reconciliation` | ReconciliationView | 对账视图 | ADMIN, FINANCE, FIN_LEAD, AUDITOR |

守卫复用现有规则：`meta.roles` 不含当前角色 → `/403`；未登录 → `/login`。

#### 13.7.2 角色矩阵增量

| 功能 / 菜单 | ADMIN | FINANCE | FIN_LEAD | APPLICANT | PM | PMO | AUDITOR |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 调整申请（三类表单/提交） | ✓ | ✓ | — | — | — | — | — |
| 调整审批列表/详情 · 查看 | ✓ | — | ✓ | — | — | — | ✓ |
| 调整审批 · 批准/驳回 | ✓ | — | ✓ | — | — | — | — |
| 审计检索 · 查看 | ✓ | — | ✓ | — | — | — | ✓ |
| 对账视图 · 查看/导出 | ✓ | ✓ | ✓ | — | — | — | ✓ |

菜单顺序（在「预算会审」之后追加）：调整申请、调整审批、审计检索、对账视图；按角色显隐。

#### 13.7.3 页面说明

**调整申请（`/budgets/adjustments`）**：顶部三个 Tab——基线修正 / 科目调剂 / 预算变更；公共字段：项目下拉（仅状态 ≥ 立项完成）、原因（必填）；三类表单差异：

- 基线修正：科目下拉、变动额（可正可负）、当前调整后预算 → 调整后预览；
- 科目调剂：转出科目、转入科目、金额；实时展示「转出后 / 转入后 / 守恒校验 / 上限（调整后预算 × 20%）」，不满足时禁用提交并红字提示；
- 预算变更：科目、变动额、依据单据（必填）、当前调整后预算 → 调整后预览。

底部按钮：保存草稿 / 提交申请（先创建再提交）；下方「我的调整记录」表格（状态、项目、类型、科目、前后金额、时间），只读，无编辑/删除。

**调整审批（`/budgets/adjustment-approval`）**：筛选区（状态默认待审批、项目、类型）；表格列：项目、类型、科目、变动额、发起人、发起时间、状态；点击行打开详情抽屉：记录列表（调剂的转出/转入并列）、原因、依据单据、前后金额、守恒结果；底部按钮：驳回（弹窗必填原因）/ 批准（ADMIN、FIN_LEAD 可见）；AUDITOR 只读。已批准/已驳回记录可查看但无操作按钮。

**审计检索（`/budgets/audit`）**：筛选区（项目、科目、操作人、时间段、类型、状态）+ 查询/重置；结果表按时间线展示（项目、科目、类型、前金额、变动、后金额、原因、操作人、时间、状态）；点击行展开详情（五要素 + 依据单据 + 配对信息）。只读。

**对账视图（`/budgets/reconciliation`）**：顶部项目下拉（默认 R27001）+ 版本标签 + 导出按钮；表格六列：预算基线（公司承担，辅助文字展示客户承担）、调整累计、占用、已发生、余额、差异说明；末行合计；点击调整累计可跳转审计检索（携带项目/科目筛选）。只读。

#### 13.7.4 页面线框（沿用 220px 菜单 / 56px 顶栏 / Element Plus 默认主题）

```
调整申请
┌ 顶部栏：调整申请 ─────────────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ───────────────────────────────────────────────────────┤
│ 调整申请 ◀      │ ┌ Tab：基线修正 | 科目调剂 | 预算变更 ─────────────────────┐ │
│ 调整审批        │ │ 项目 [R27001 ▾]                                        │ │
│ 审计检索        │ │ 【科目调剂】转出 [CERT ▾] 转入 [SAMPLE ▾] 金额 [10000.00] │ │
│ 对账视图        │ │ 转出后 ¥40,000.00  转入后 ¥10,000.00  守恒 ✓  上限 ¥10,000│ │
│                 │ │ 原因 [________________________________________]          │ │
│                 │ │ 实时校验：Σdelta = 0.00 ✓  未超上限 ✓                   │ │
│                 │ └────────────────────────────────────────────────────────┘ │
│                 │ 底部右侧：[保存草稿] [提交申请]                              │
│                 │ 我的调整记录：项目|类型|科目|前金额|变动|后金额|状态|时间      │
└─────────────────┴─────────────────────────────────────────────────────────────┘

调整审批
┌ 顶部栏：调整审批 ──────────────────────────────────────────────────────────────┐
│ 筛选：状态 [待审批 ▾] 项目 [全部 ▾] 类型 [全部 ▾] [查询] [重置]                 │
│ 表格：项目|类型|科目|变动额|发起人|发起时间|状态                                │
│ 详情 Drawer（宽 720）：记录两条并列（转出/转入）、原因、单据、前后金额、守恒    │
│ 底部：[驳回] [批准]（ADMIN/FIN_LEAD；AUDITOR 只读）                            │
└────────────────────────────────────────────────────────────────────────────────┘

审计检索
┌ 顶部栏：审计检索 ──────────────────────────────────────────────────────────────┐
│ 项目 [R27001 ▾] 科目 [全部 ▾] 操作人 [____] 时间 [起]~[止] 类型 [全部 ▾]      │
│ [查询] [重置]                                                                  │
│ 时间线表格：项目|科目|类型|前金额|变动|后金额|原因|操作人|时间|状态             │
│ 点击行 → 详情（五要素 + 依据单据 + 配对信息）                                  │
└────────────────────────────────────────────────────────────────────────────────┘

对账视图
┌ 顶部栏：对账视图 ──────────────────────────────────────────────────────────────┐
│ 项目 [R27001 ▾]  有效版本 V1.0                          [导出 CSV]              │
│ 科目 | 预算基线 | 调整累计 | 占用 | 已发生 | 余额 | 差异说明                    │
│ 认证费 | ¥50,000.00 | -¥10,000.00 | ¥0.00 | ¥0.00 | ¥40,000.00 | 已批准1笔...  │
│ 样机   | ¥0.00      | +¥10,000.00 | ¥0.00 | ¥0.00 | ¥10,000.00 | 已批准1笔...  │
│ 合计   | ...                                                                  │
└────────────────────────────────────────────────────────────────────────────────┘
```

交互与反馈沿用基线：加载骨架屏、空态插画 + 文案、成功 Message 2 秒、失败 4 秒并给出后端 message；状态标签：草稿灰、待审批蓝、已批准绿、已驳回红；金额千分位两位小数，负数红色。

### 13.8 Docker Compose 启动方案

`docker-compose.yml` 不变（mysql 33061→3306、backend 8081、frontend 8080，命名卷 `mysql-data`）。迭代 2 仅需重新构建 backend 镜像，使 Flyway 执行 `V4__budget_adjustment.sql`。

```bash
# 首次或代码更新后
docker compose up -d --build
docker compose ps                       # mysql healthy、backend healthy、frontend up
open http://localhost:8080              # admin / admin123

# 确认迁移
docker compose logs backend | grep -i flyway
# 预期包含 "Migrating schema `rd_budget` to version 4 - budget adjustment"

# 直连确认表
mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget \
  -e "SHOW TABLES LIKE 'budget_adjustment'; SELECT config_value FROM app_config WHERE config_key='adjust.subject_transfer_cap_ratio';"
```

注意：

- 旧库（已执行 V1–V3）启动后只执行 V4，不重跑历史迁移；
- 全新库按 V1→V2→V3→V4 顺序执行；
- 前端镜像需重新构建以包含新路由与页面。

### 13.9 种子数据

- 账号、科目、演示项目、基础配置全部沿用迭代 1（第 8 章），不新增账号与科目；
- `budget_adjustment` **不预置任何记录**；演示数据通过页面流程产生（R27001 录入 CERT ¥50,000 并批准 → 发起 CERT→SAMPLE ¥10,000 调剂 → 批准），确保留痕真实；
- 配置项 `adjust.subject_transfer_cap_ratio = 0.20` 由 V1 种入，V4 以 `INSERT IGNORE` 兜底，不覆盖既有值；
- R27001 的预算基线仍由演示流程录入，本轮不新增预算种子（保持 BR-01-5）。

### 13.10 测试设计（自测步执行）

| 层级 | 用例 |
| --- | --- |
| 单元测试 | `BudgetAdjustmentServiceTest`：三类创建、调剂守恒（Σdelta=0）、转出上限 10,000 通过 / 11,000 拒绝、变更缺 reason/evidence 拒绝、状态机非法迁移拒绝、审批后 delta 计入 |
| 单元测试 | `ReconciliationServiceTest`：调整后预算 = 公司承担基线 + 已批准 delta；待审批/驳回不计；客户承担不纳入；六列与合计；差异说明文案 |
| 单元测试 | `AppConfigServiceTest`：配置存在取值、缺失/非法回退 0.20 |
| MockMvc | 调整 API 权限（APPLICANT/PM 403）、参数校验 400、无有效基线 409、PUT/DELETE 调整接口 405（AC-04-2 留证） |
| MockMvc | 审计检索组合筛选、时间排序、分页；对账接口与 CSV 导出（含 BOM、合计行） |
| 回归 | 迭代 1 既有 `mvn test` 全绿；前端 `npm ci && npm run build` 成功 |

### 13.11 AC 映射

| AC | 设计落点 | 验证方式 |
| --- | --- | --- |
| AC-04-1 CERT −10,000 → SAMPLE +10,000 | #22 一次创建生成同 pair_group 两条；#24 批准整组生效 | 创建后两条记录、Σdelta=0；批准后对账 CERT 40,000 / SAMPLE 10,000 |
| AC-04-2 无修改/删除通道 | 接口清单无 PUT/DELETE；页面无编辑/删除按钮 | 调 `PUT/DELETE /api/budget-adjustments/{id}` → 405，记录响应 |
| AC-04-3 变更缺 reason/evidence 不可提交 | 前端表单必填 + 后端 #22/#23 双校验 | 空原因/空单据分别提交 → 400 `ADJUST_EVIDENCE_REQUIRED` |
| AC-04-4 R27001 审计检索 | #26 组合筛选 + #27 详情 | 按 R27001 检索返回全部记录，时间线与前后金额可核对 |
| AC-04-5 对账六列 | #29 六列 + #30 CSV 导出 | 页面与导出均含六列，调整累计与明细逐笔核对 |
| AC-04-6 超限拒绝 | #22/#23/#24 上限校验，cap=20% | CERT 基线 50,000，转出 11,000 → 400 `TRANSFER_CAP_EXCEEDED` |

### 13.12 里程碑与提交

| 里程碑 | 内容 | 提交信息 |
| --- | --- | --- |
| 本轮设计 | `docs/design.md` 追加迭代 2 章节 | `feat: add design docs` |
| M1 | 调整记录表 V4、三类表单、守恒/上限/单据校验 | `feat: budget adjustment with conservation rules` |
| M2 | 审批流与调整后预算生效、审计日志 | `feat: budget adjustment approval workflow` |
| M3 | 审计检索、对账视图与导出 | `feat: audit trail search and reconciliation view` |

每个里程碑执行容器内 `mvn test` 与前端 `npm ci && npm run build`。

### 13.13 迭代 2 假设

1. 调整仅作用于「公司承担」预算；`budget_adjustment` 不设承担方列，客户承担仅在对账视图展示，不纳入调整后预算与调剂上限。
2. 调整后预算以「有效版本（最大 version 且已批准/已冻结）基线」为起点；无有效版本时不允许发起调整（409）。
3. 调剂金额 `X > 0`，转出记录 `delta=-X`、转入 `+X`；一次创建请求完成成对落库，`Σdelta=0` 由服务端校验。
4. 上限 `X ≤ 调整后预算(转出科目) × adjust.subject_transfer_cap_ratio`，创建、提交、批准三处校验；比例缺失或非法时回退 0.20。
5. `before_amount/after_amount` 在提交时按当时调整后预算冻结；批准时再次校验上限，避免并发超限；不对已冻结快照做用户可编辑修改。
6. 状态流转仅 `草稿→待审批→已批准/已驳回`；已驳回为终态，需重新发起；草稿不提供删除/撤回入口。
7. 驳回原因写入补充字段 `approval_remark`，同时写 `audit_log`；不新增其他表。
8. `evidence_doc` 为文本引用（单据名/编号），本迭代不做附件上传、预览与存储。
9. 对账导出以 CSV 满足 AC-04-5 的「导出/查看」，不建设报表模块；导出列为六列 + 客户承担辅助列 + 合计行。
10. 审批人允许为 ADMIN 或 FIN_LEAD；系统不额外禁止发起人自审（角色分离已由 FINANCE→FIN_LEAD 保证），如需强制禁止可作为后续迭代增强。
11. 调整记录 append-only 指业务字段与记录集合只增不改不删；状态迁移、`approver/approved_at/approval_remark` 由审批动作写入属于流程字段更新。
12. 现有 `/api/balances` 在迭代 2 保持不变；迭代 3 费用申请将复用同一「调整后预算」公式接入占用/已发生。

---

## 14. 迭代 3：费用申请 + 实时余额 + 余额不足软提示与两条补救路径（FR-02 / FR-03）

> 本章为迭代 3 增量设计，叠加在迭代 1、迭代 2 设计之上。技术栈、端口、金额规范、角色体系、种子账号与 UI/UE 基线（第 12 章，重点 12.4 / 12.5 / 12.6）全部沿用，不重新设计。

### 14.1 目标与范围

**目标**：实现费用申请的提交 / 审批 / 核销闭环，在费用申请提交页与审批页实时展示科目余额三要素（预算额 / 已占用+已发生 / 可用余额），余额不足时给出软提示并按基线提供两条补救路径（跳转迭代 2 已实现的科目调剂 / 预算变更表单并预填项目与科目），覆盖 FR-02、FR-03 全部 AC。

**做**：

1. 费用申请状态闭环：`草稿 → 提交待审 → 审批通过占用 → 已支付核销`；`提交待审 → 已驳回`；`草稿 / 提交待审 / 审批通过占用 → 已作废`；驳回 / 作废即时释放占用；
2. 余额口径统一接入：调整后预算（有效版本公司承担基线 + Σ 已批准调整 delta）、占用额（Σ `提交待审` + `审批通过占用` 的 amount）、已发生额（Σ `已支付核销` 的 amount）、可用余额 = 调整后预算 − 占用额 − 已发生额；
3. 余额组件（沿用 12.4）：提交页（项目+科目选择区正下方置顶）与审批页（页面顶部）展示三要素，实时刷新（无缓存）、负数红色并标「已超支 ¥X」、可点击下钻占用明细 / 核销明细；
4. 余额不足软提示（沿用 12.5）：缺口 = `max(0, 本次申请额 − 可用余额)`；Dialog 给出「科目调剂」「预算变更」「暂不处理，继续提交」；两按钮跳转迭代 2 表单并预填项目 / 科目；审批页顶部同步黄色 Alert（缺口 + 两个路径链接）；
5. 不足申请标记 `insufficient_flag=1`（页面橙色标签「余额不足-待补救」）；默认软提示不阻断；`balance.hard_block_enabled` 开关可切换，开启后不足即拒绝提交（409）；
6. 并发控制：`balance_lock(project_id, subject_code)` 行锁（`SELECT ... FOR UPDATE`），同项目同科目提交串行化，重读余额后再判定，无重复占用 / 丢失更新；
7. 关键动作写 `audit_log`（创建、更新草稿、提交、批准、驳回、作废、支付核销、硬拦截开关变更）；
8. 一致性收口：`/api/balances`、项目余额表、对账视图 / CSV、首页可用余额合计统一复用同一余额口径（接口路径与页面结构不变）。

**不做**：报表、结算、外部系统对接、真实支付通道、移动端适配、费用申请种子数据、费用申请编辑历史版本。

**核心口径（全局统一，全迭代一致）**：

> **调整后预算** = 有效版本基线（`bear_party='公司承担'`） + Σ `status='已批准'` 的 `budget_adjustment.delta`
>
> **占用额** = Σ `expense_request.amount`，其中 `status IN ('提交待审', '审批通过占用')`
>
> **已发生额** = Σ `expense_request.amount`，其中 `status = '已支付核销'`
>
> **可用余额** = 调整后预算 − 占用额 − 已发生额
>
> - 客户承担预算只展示（`customerBaseline`），不进入任何余额管控与缺口计算；
> - 所有金额 `DECIMAL(14,2)`，服务端 `BigDecimal` 两位小数 `HALF_UP`；接口金额为 number；
> - 余额实时查询数据库聚合，不设缓存、无 >5 分钟滞后；
> - 提交待审即占用（BR-02-4）；驳回 / 作废后不再属于占用状态，占用自然释放；支付核销后由占用转为已发生（可用余额不变）。

### 14.2 系统架构与代码落点

#### 14.2.1 架构变化

不新增运行时组件：仍为 `nginx(frontend) → Spring Boot 3(backend) → MySQL 8` 三容器。迭代 3 新增一个 Flyway 迁移 `V5__expense_request.sql`、费用申请领域服务与页面；`docker-compose.yml`、端口（8080 / 8081 / 33061）、镜像构建方式不变。

- 费用申请的「提交 / 驳回 / 作废 / 支付核销 / 批准」与余额判定、`audit_log` 写入在同一数据库事务内完成；
- 余额由 `expense_request` 按状态实时聚合 + `budget_adjustment` 已批准 delta 汇总计算，不设冗余余额表，避免双写不一致；
- 提交事务通过 `balance_lock` 行锁将同项目同科目的余额判定与状态落库串行化；
- `BalanceService` 成为余额唯一计算入口：`ReconciliationService`、`DashboardService`、费用申请服务统一复用其口径（或复用同一汇总仓储方法），避免口径分叉。

#### 14.2.2 后端模块增量

| 包 | 新增 / 变更文件 | 职责 |
| --- | --- | --- |
| `entity` | `ExpenseRequest`（新增） | `expense_request` 实体 |
| `entity` | `BalanceLock`（新增） | `balance_lock` 复合主键实体（或由仓储原生 SQL 使用，二选一但保持单一实现） |
| `repository` | `ExpenseRequestRepository`（新增） | 列表分页筛选、占用 / 已发生汇总（按项目+科目、按科目、全项目）、下钻明细查询 |
| `repository` | `BalanceLockRepository`（新增） | `ensureRow`（`INSERT IGNORE`，独立事务）+ `lockRow`（`SELECT ... FOR UPDATE`，原生 SQL） |
| `dto` | `ExpenseDtos`（新增） | 创建 / 更新草稿、动作备注、费用申请 DTO、详情 DTO（含余额 / 缺口） |
| `dto` | `BalanceDtos`（升级） | 单科目 / 项目余额字段扩展（调整后预算、已发生、已用、超支） |
| `dto` | `ConfigDtos`（新增） | 硬拦截开关响应 |
| `service` | `ExpenseRequestService`（新增） | 草稿、提交、批准、驳回、作废、支付核销状态机；余额不足判定与硬拦截；行锁编排；审计 |
| `service` | `BalanceService`（升级） | 调整后预算 + 占用 + 已发生 + 可用余额 + 超支；下钻数据组装；项目余额批量汇总 |
| `service` | `ReconciliationService`（轻量升级） | 对账六列中的占用 / 已发生 / 余额接入费用申请实时聚合（口径与 `BalanceService` 一致） |
| `service` | `DashboardService`（轻量升级） | 首页「可用余额合计」按统一余额口径汇总，其余指标不变 |
| `service` | `AppConfigService`（升级） | 新增 `hardBlockEnabled()`（缺失 / 非法回退 `false`）与 `setHardBlockEnabled(boolean)` |
| `service` | `AuditService`（复用） | 费用申请 / 配置变更审计写入，沿用 `audit_log` |
| `controller` | `ExpenseRequestController`（新增） | 费用申请 API（#32–#40） |
| `controller` | `BalanceController`（升级） | 既有 #17 / #18 返回新字段；新增下钻接口 #31 |
| `controller` | `ConfigController`（新增） | 硬拦截开关读取与切换（#41 / #42） |
| `common` | `DomainConstants`（增量） | 费用申请状态常量、占用状态集合、已发生状态集合、`余额不足-待补救` 标签常量 |

> `BalanceService` 在迭代 2 未改动，本轮升级为全局唯一余额口径入口；`ReconciliationService` 仍保留 `adjustedBudget(projectId, subjectCode)` 供迭代 2 表单基线使用，其调整后预算公式与迭代 3 余额口径一致。`AuditService` 直接复用。

#### 14.2.3 前端模块增量

| 目录 | 新增 / 变更文件 | 说明 |
| --- | --- | --- |
| `api` | `expenses.js`（新增） | 费用申请 CRUD / 提交 / 审批 / 驳回 / 作废 / 支付核销接口封装 |
| `api` | `balances.js`（新增） | 单科目余额、余额下钻接口封装 |
| `api` | `configs.js`（新增） | 硬拦截开关读取 / 切换 |
| `components` | `BalancePanel.vue`（新增） | 余额三要素组件（沿用 12.4，可复用） |
| `components` | `BalanceDrilldownDrawer.vue`（新增） | 余额下钻 Drawer（占用明细 / 核销明细） |
| `components` | `InsufficientBalanceDialog.vue`（新增） | 余额不足 Dialog（沿用 12.5 文案与按钮顺序） |
| `views` | `ExpenseRequestView.vue`（新增） | 费用申请列表（我的申请 / 新建 / 详情 / 编辑入口） |
| `views` | `ExpenseFormView.vue`（新增） | 费用申请提交页（顶部余额组件 + 表单 + 余额不足 Dialog） |
| `views` | `ExpenseDetailView.vue`（新增） | 申请详情（状态、时间线、余额组件、按状态操作） |
| `views` | `ExpenseApprovalView.vue`（新增） | 审批列表（默认提交待审筛选） |
| `views` | `ExpenseApprovalDetailView.vue`（新增） | 审批页（顶部余额组件 + 缺口黄色 Alert + 批准 / 驳回 / 支付核销） |
| `views` | `BudgetAdjustmentView.vue`（升级） | 读取路由 query 预填项目 / 科目 / Tab（补救路径落点） |
| `constants` | `roles.js`（增量） | 新增「费用申请」「费用审批」菜单；调整申请路由权限在 `router` 中扩展 |
| `router` | `index.js`（增量） | 新增费用申请 / 审批路由；`/budgets/adjustments` 的 `meta.roles` 扩展 APPLICANT、FIN_LEAD |
| `layouts` | `MainLayout.vue`（增量） | `activeMenu` 增加 `/expenses` 系列路径高亮映射 |
| `utils` | `format.js`（增量） | `EXPENSE_STATUS_TYPES`（草稿灰、提交待审蓝、审批通过占用绿/蓝、已支付核销绿、已驳回/已作废红）与「余额不足-待补救」橙色标签样式 |

#### 14.2.4 目录结构增量

```
backend/src/main/
├── java/com/rdbudget/
│   ├── entity/ExpenseRequest.java
│   ├── entity/BalanceLock.java
│   ├── repository/ExpenseRequestRepository.java
│   ├── repository/BalanceLockRepository.java
│   ├── dto/ExpenseDtos.java
│   ├── dto/ConfigDtos.java
│   ├── dto/BalanceDtos.java                （升级）
│   ├── service/ExpenseRequestService.java
│   ├── service/BalanceService.java         （升级）
│   ├── service/ReconciliationService.java  （轻量升级）
│   ├── service/DashboardService.java       （轻量升级）
│   ├── service/AppConfigService.java       （升级）
│   ├── controller/ExpenseRequestController.java
│   ├── controller/BalanceController.java   （升级）
│   └── controller/ConfigController.java
└── resources/db/migration/
    └── V5__expense_request.sql

frontend/src/
├── api/expenses.js
├── api/balances.js
├── api/configs.js
├── components/
│   ├── BalancePanel.vue
│   ├── BalanceDrilldownDrawer.vue
│   └── InsufficientBalanceDialog.vue
└── views/
    ├── ExpenseRequestView.vue
    ├── ExpenseFormView.vue
    ├── ExpenseDetailView.vue
    ├── ExpenseApprovalView.vue
    └── ExpenseApprovalDetailView.vue
```

> 迁移版本说明：V1（初始建表）、V2（里程碑日期与枚举首轮修正）、V3（项目等级 / 客户等级枚举修正）、V4（预算调整）均已执行且不得修改；迭代 3 唯一新增迁移为 `V5__expense_request.sql`。

### 14.3 数据模型（Flyway V5）

#### 14.3.1 `expense_request` 表

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| request_id | BIGINT | PK, AUTO_INCREMENT | 费用申请主键（页面「单号」展示该 ID） |
| project_id | VARCHAR(20) | NOT NULL, FK→project | 项目编号 |
| subject_code | VARCHAR(30) | NOT NULL, FK→subject | 科目编码 |
| amount | DECIMAL(14,2) | NOT NULL | 申请金额，> 0，最多两位小数 |
| applicant | VARCHAR(50) | NOT NULL | 申请人 username，系统按当前登录用户写入 |
| dept | VARCHAR(50) | NOT NULL | 申请部门（前端必填，默认预填科目归口部门） |
| status | VARCHAR(20) | NOT NULL | `草稿` / `提交待审` / `审批通过占用` / `已支付核销` / `已驳回` / `已作废` |
| insufficient_flag | TINYINT(1) | NOT NULL DEFAULT 0 | 余额不足标记：1 = 余额不足-待补救（提交时判定写入） |
| remark | VARCHAR(500) | NULL | 申请备注 / 用途（用户填写） |
| created_at | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |
| approved_at | DATETIME | NULL | 审批时间（批准或驳回时写入） |
| paid_at | DATETIME | NULL | 支付核销时间（支付核销动作写入） |
| approver | VARCHAR(50) | NULL | **设计补充字段**：批准 / 驳回操作人 username |
| paid_by | VARCHAR(50) | NULL | **设计补充字段**：支付核销操作人 username |
| approval_remark | VARCHAR(500) | NULL | **设计补充字段**：流程意见（批准 / 驳回 / 支付核销 / 作废动作写入；驳回必填） |

> `approver`、`paid_by`、`approval_remark` 为设计补充字段：工单表结构未列审批人 / 驳回原因 / 核销操作人列，而审批页与详情页需要回显操作人与驳回原因；这些字段仅由流程动作写入，不提供用户直接编辑接口。`remark` 保持申请备注语义，不与审批意见混用。

约束与索引：

```sql
PRIMARY KEY (request_id)
KEY idx_expense_project_subject_status (project_id, subject_code, status)
KEY idx_expense_created (created_at)
CONSTRAINT fk_expense_project FOREIGN KEY (project_id) REFERENCES project (project_id)
CONSTRAINT fk_expense_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
```

> 索引 `(project_id, subject_code, status)` 支撑余额占用 / 已发生汇总与下钻查询；`(created_at)` 支撑列表时间排序。

#### 14.3.2 `balance_lock` 表

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| project_id | VARCHAR(20) | NOT NULL | 项目编号 |
| subject_code | VARCHAR(30) | NOT NULL | 科目编码 |

```sql
PRIMARY KEY (project_id, subject_code)
```

- 每行代表一个「项目 + 科目」余额并发锁；含项目 / 科目外键（`fk_balance_lock_project` → `project.project_id`、`fk_balance_lock_subject` → `subject.subject_code`）；
- 不存余额值，仅用于事务内 `SELECT ... FOR UPDATE` 串行化同科目余额变更；
- 锁行按需创建：提交事务开始前通过独立事务 `INSERT IGNORE INTO balance_lock (project_id, subject_code) VALUES (?, ?)` 保证行存在并提交，再在业务事务中执行 `SELECT project_id, subject_code FROM balance_lock WHERE project_id = ? AND subject_code = ? FOR UPDATE`；这样避免并发首次插入时的共享锁升级死锁，也不预置任何数据行。

#### 14.3.3 迁移脚本内容

`V5__expense_request.sql`：

```sql
CREATE TABLE expense_request (
    request_id        BIGINT        NOT NULL AUTO_INCREMENT,
    project_id        VARCHAR(20)   NOT NULL,
    subject_code      VARCHAR(30)   NOT NULL,
    amount            DECIMAL(14,2) NOT NULL,
    applicant         VARCHAR(50)   NOT NULL,
    dept              VARCHAR(50)   NOT NULL,
    status            VARCHAR(20)   NOT NULL,
    insufficient_flag TINYINT(1)    NOT NULL DEFAULT 0,
    remark            VARCHAR(500)  NULL,
    created_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    approved_at       DATETIME      NULL,
    paid_at           DATETIME      NULL,
    approver          VARCHAR(50)   NULL,
    paid_by           VARCHAR(50)   NULL,
    approval_remark   VARCHAR(500)  NULL,
    PRIMARY KEY (request_id),
    KEY idx_expense_project_subject_status (project_id, subject_code, status),
    KEY idx_expense_created (created_at),
    CONSTRAINT fk_expense_project FOREIGN KEY (project_id) REFERENCES project (project_id),
    CONSTRAINT fk_expense_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '费用申请（草稿→提交待审→审批通过占用→已支付核销）';

CREATE TABLE balance_lock (
    project_id   VARCHAR(20) NOT NULL,
    subject_code VARCHAR(30) NOT NULL,
    PRIMARY KEY (project_id, subject_code),
    CONSTRAINT fk_balance_lock_project FOREIGN KEY (project_id) REFERENCES project (project_id),
    CONSTRAINT fk_balance_lock_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '余额并发锁（提交事务 SELECT ... FOR UPDATE）';

INSERT IGNORE INTO app_config (config_key, config_value, description)
VALUES ('balance.hard_block_enabled', 'false', '余额不足硬拦截开关（迭代3生效）');
```

1. V1 已种入 `balance.hard_block_enabled='false'`，`INSERT IGNORE` 只保证旧库 / 新库一致，不覆盖线上已调整的开关值；
2. 不新增任何费用申请种子记录与 `balance_lock` 记录（演示数据由页面流程产生）。

#### 14.3.4 状态机与余额口径

**费用申请状态（6 个，存储中文）**：`草稿`、`提交待审`、`审批通过占用`、`已支付核销`、`已驳回`、`已作废`。

```
                 提交申请（校验余额；锁 balance_lock）
   草稿 ───────────────────────────────────────────► 提交待审
     │  保存/更新草稿                                    │
     │                                                  ├──── 批准 ────► 审批通过占用 ──── 支付核销 ────► 已支付核销（终态）
     │                                                  │                    │
     ├──── 作废 ────► 已作废（终态）                      └──── 驳回 ────► 已驳回（终态）
     │                ▲                                       ▲
     │                │ 作废（提交待审 / 审批通过占用）          │ 作废（提交待审）
```

| 当前状态 | 动作 | 目标状态 | 允许角色 | 占用 / 已发生变化 |
| --- | --- | --- | --- | --- |
| （新建） | 创建草稿 | 草稿 | ADMIN, APPLICANT | 无 |
| 草稿 | 更新草稿（PUT） | 草稿 | ADMIN, APPLICANT（本人） | 无 |
| 草稿 | 提交申请 | 提交待审 | ADMIN, APPLICANT（本人） | 占用 +amount；`insufficient_flag` 写入 |
| 提交待审 | 批准 | 审批通过占用 | ADMIN, FIN_LEAD | 不变（仍在占用） |
| 提交待审 | 驳回 | 已驳回（终态） | ADMIN, FIN_LEAD | 占用 −amount（释放） |
| 草稿 / 提交待审 / 审批通过占用 | 作废 | 已作废（终态） | ADMIN, APPLICANT（本人） | 原为提交待审 / 审批通过占用则占用 −amount（释放） |
| 审批通过占用 | 支付核销 | 已支付核销（终态） | ADMIN, FIN_LEAD | 占用 −amount，已发生 +amount（可用余额不变） |

- 已驳回、已作废、已支付核销为终态，不可再流转；被驳回后需重新发起新申请；
- 非草稿状态不提供编辑接口（PUT 仅接受草稿，否则 409 `INVALID_STATUS_TRANSITION`）；
- 占用 / 已发生由状态聚合即时计算，不存余额快照；驳回 / 作废后的占用释放通过状态迁移自然生效。

**余额口径**：

| 指标 | 公式 |
| --- | --- |
| 调整后预算（预算额） | 有效版本（最大 version 且状态为已批准 / 已冻结）`bear_party='公司承担'` 基线合计 + Σ `budget_adjustment`（同项目+科目，`status='已批准'`）`delta` |
| 客户承担预算（仅展示） | 有效版本基线 `bear_party='客户承担'` 合计，不参与任何余额、缺口、硬拦截计算 |
| 占用额 | Σ `expense_request.amount`（同项目+科目，`status IN ('提交待审','审批通过占用')`） |
| 已发生额 | Σ `expense_request.amount`（同项目+科目，`status='已支付核销'`） |
| 已占用+已发生（组件中间卡片） | `used = occupied + incurred` |
| 可用余额 | `available = adjustedBudget − occupied − incurred` |
| 已超支金额 | `overSpent = max(0, −available)`；`overSpentFlag = available < 0` |
| 本次申请缺口（提交前） | `gap = max(0, amount − available)` |
| 已有申请缺口（详情 / 审批） | `availableExcludingSelf = available + (status ∈ {提交待审, 审批通过占用} ? amount : 0)`；`gap = max(0, amount − availableExcludingSelf)` |

> 已有申请在 `提交待审` / `审批通过占用` 状态下其金额已计入占用，故审批页用 `availableExcludingSelf` 计算「本申请造成的缺口」，避免把本申请自身的占用重复计为缺口。例如：预算额 100,000、占用 30,000、已发生 20,000，提交 60,000 前后：提交前可用 50,000、缺口 10,000；提交后当前可用 −10,000（红色「已超支 ¥10,000.00」），审批页 Alert 展示「可用余额（不含本申请）¥50,000.00、本次申请额 ¥60,000.00、缺口 ¥10,000.00」。

### 14.4 业务规则与校验

| 规则 | 实现要点 | 错误码 / 提示 |
| --- | --- | --- |
| BR-02-1 余额展示位置 | 费用申请提交页在「项目+科目」选择区正下方置顶；审批页在页面顶部；选项目 / 科目后即时刷新；审批页余额三要素与提交页同一接口、同一时刻一致 | — |
| BR-02-2 按项目+科目汇总可下钻 | 余额以 `(project_id, subject_code)` 聚合；点击三要素卡片打开 Drawer，展示占用明细（提交待审+审批通过占用）与核销明细（已支付核销），字段：单号 / 金额 / 状态 / 时间 | — |
| BR-02-3 负余额红色标识 | 可用余额 < 0：数字 `#F56C6C`，右侧标签「已超支 ¥X」（X 为两位小数千分位）；接口给 `overSpent / overSpentFlag` | — |
| BR-02-4 占用 / 释放 / 核销 | 提交 → 占用 +amount；驳回 / 作废 → 占用释放；支付核销 → 占用转已发生；均由状态聚合自动体现，不手工改余额 | — |
| BR-02-5 实时计算与并发 | 无缓存实时查询；提交 / 驳回 / 作废 / 支付核销 / 批准在事务内对 `balance_lock` 行 `SELECT ... FOR UPDATE`，锁内重读申请并重算余额 | 并发未丢失更新 |
| BR-03-1 默认软提示不阻断 | 默认 `balance.hard_block_enabled=false`：缺口 > 0 时提交页弹 Dialog，审批页顶部显示黄色 Alert；点击「暂不处理，继续提交」仍可提交成功 | — |
| BR-03-2 提示四要素 | Dialog 与审批页 Alert 均包含：科目名（编码）、可用余额、本次申请额、缺口金额（红色） | — |
| BR-03-3 两条补救路径 | 按钮「科目调剂」→ `/budgets/adjustments?tab=科目调剂&projectId=..&toSubjectCode=..`；「预算变更」→ `/budgets/adjustments?tab=预算变更&projectId=..&subjectCode=..`；表单预填项目 / Tab / 科目 | 路由与接口权限扩展见 14.7.5 |
| BR-03-4 不足申请标记 | 提交时 `gap > 0` 且软模式：`insufficient_flag=1`，状态 `提交待审`，列表 / 详情 / 审批页显示橙色标签「余额不足-待补救」 | 接口字段 `insufficientFlag` + `insufficientLabel` |
| BR-03-5 硬拦截开关 | `balance.hard_block_enabled=true` 时：提交页 Dialog 隐藏「暂不处理，继续提交」（保留两条路径与取消）；后端提交锁内校验不足直接拒绝，申请保持草稿；默认关闭 | 409 `BALANCE_INSUFFICIENT`「科目余额不足，缺口 ¥X（硬拦截已开启）」 |
| 状态迁移合法 | 仅允许 14.3.4 表中的迁移；重复提交、非草稿编辑、非待审批批准 / 驳回、非审批通过占用核销、已终态作废均拒绝 | 409 `INVALID_STATUS_TRANSITION` |
| 金额合法 | `amount` 必填、> 0、最多两位小数且整数位 ≤ 12；`DECIMAL(14,2)` | 400 `EXPENSE_AMOUNT_INVALID`「申请金额必须大于 0 且最多两位小数」 |
| 字段完整 | `projectId / subjectCode / dept` 非空；`remark` ≤ 500；`dept` ≤ 50；动作 `remark` ≤ 500，驳回时必填非空 | 400 `VALIDATION_ERROR` / 400 `EXPENSE_REMARK_REQUIRED`「驳回必须填写原因」 |
| 项目 / 科目存在 | 项目存在；科目存在且启用 | 404 `PROJECT_NOT_FOUND` / 404 `SUBJECT_NOT_FOUND` |
| 申请存在与归属 | `requestId` 不存在 → 404；APPLICANT 只能访问 / 操作本人申请，越权 → 403 | 404 `EXPENSE_NOT_FOUND`；403 `FORBIDDEN` |
| 角色权限 | 创建 / 提交 / 作废：ADMIN、APPLICANT；批准 / 驳回 / 核销：ADMIN、FIN_LEAD；查看：见 14.7.2 | 403 `FORBIDDEN` |
| 无有效预算版本 | 调整后预算按 0 计算（不报 409）；提交时视为余额不足（软模式标记 / 硬拦截拒绝） | — |
| 重复请求保护 | 同申请并发提交 / 审批：锁内重读申请状态，后到事务返回 409 `INVALID_STATUS_TRANSITION` | 409 `INVALID_STATUS_TRANSITION` |
| 对账 / 首页口径一致 | 对账视图与 CSV 的占用 / 已发生 / 余额改为费用申请实时聚合（`提交待审`+`审批通过占用` / `已支付核销`）；首页 `availableBalanceTotal` 按统一可用余额汇总 | — |

补充说明：

- **缺口判定顺序**：先做字段校验与权限校验；提交事务内获取行锁并重读申请后，使用锁内最新数据计算 `available` 与 `gap`；软模式下即使 `gap > 0` 也提交成功并写入 `insufficient_flag=1`，硬拦截开启且 `gap > 0` 时抛 409 并回滚，申请仍为草稿且不写 `audit_log`；
- **服务端为准**：前端在提交前用最新余额预判并弹 Dialog，避免无效提交体验；但最终判定以服务端锁内计算为准（并发提交时第二笔可能由前端判足、服务端判不足，按服务端结果执行：软模式标记 `insufficient_flag=1`，硬拦截模式 409）；
- **硬拦截切换 API**：`GET /api/configs/balance-hard-block`（所有登录用户可读）与 `PUT /api/configs/balance-hard-block`（仅 ADMIN）；`app_config` 值 `'true'`（忽略大小写与首尾空格）视为开启，其余 / 缺失视为关闭；变更写 `audit_log`（`CONFIG_UPDATE`）；同时保留直接修改数据库配置的方式供演示使用；
- **`insufficient_flag` 语义**：提交时点快照标记，后续不自动清除；驳回 / 作废 / 已支付核销后仍可在历史记录中看到该标记；审批页 Alert 在 `insufficientFlag=true` 或实时 `gap > 0` 时展示；
- **审计一致**：费用申请所有状态动作与 `audit_log` 写入同一事务，detail 含 `requestId/projectId/subjectCode/amount/status/insufficientFlag/gap/available/remark`，不写令牌等敏感信息；
- **审批人 / 核销人**：批准与驳回写 `approver/approved_at/approval_remark`；支付核销写 `paid_by/paid_at`（`approval_remark` 可写核销备注）；作废写 `approval_remark`（如提供）；`applicant` 始终取当前登录用户，不接受请求体传入。

### 14.5 API 设计

#### 14.5.1 通用约定

沿用 5.1：Base URL `/api`、JWT 认证、分页 `{items,total,page,size}`、错误结构 `{code,message}`、金额 number 两位小数、时间 ISO-8601。所有接口均需登录；未授权角色 403。

**对迭代 2 接口的权限增量（支撑 BR-03-3 补救路径）**：

| # | 接口 | 迭代 2 角色 | 迭代 3 调整后 | 说明 |
| --- | --- | --- | --- | --- |
| 22 | POST `/api/budget-adjustments` | ADMIN, FINANCE | ADMIN, FINANCE, APPLICANT, FIN_LEAD | 补救路径从费用页跳转后可直接在表单保存 / 提交 |
| 23 | POST `/api/budget-adjustments/{adjustId}/submit` | ADMIN, FINANCE | ADMIN, FINANCE, APPLICANT, FIN_LEAD | 同上 |
| 26 | GET `/api/budget-adjustments` | ADMIN, FINANCE, FIN_LEAD, AUDITOR | + APPLICANT（服务端强制 `operator=当前用户`） | 「我的调整记录」对 APPLICANT 可用 |
| 27 | GET `/api/budget-adjustments/{adjustId}` | ADMIN, FINANCE, FIN_LEAD, AUDITOR | + APPLICANT（仅本人发起记录） | 与 #26 一致 |
| 28 | GET `/api/projects/{projectId}/adjustment-baseline` | ADMIN, FINANCE, FIN_LEAD | + APPLICANT | 表单加载科目基线 |

> 调整审批（#24 / #25）仍为 ADMIN、FIN_LEAD；调整申请菜单（侧边栏）仍按迭代 2（ADMIN、FINANCE）显隐，但 `/budgets/adjustments` 路由守卫允许 APPLICANT、FIN_LEAD 直接进入（由补救按钮跳转）；其余迭代 2 接口与行为不变。

#### 14.5.2 接口清单

**既有接口升级（路径不变）**：

| # | 方法 | 路径 | 说明 | 允许角色 |
| --- | --- | --- | --- | --- |
| 17 | GET | `/api/balances` | 单科目实时余额：三要素 + 调整后预算明细 + 超支（字段扩展，兼容 `baseline`） | 所有登录角色 |
| 18 | GET | `/api/projects/{projectId}/balances` | 项目各科目余额列表（字段扩展） | 所有登录角色 |
| 19 | GET | `/api/dashboard/summary` | 首页统计；`availableBalanceTotal` 改为统一可用余额口径，其余字段不变 | 所有登录角色 |

**新增接口（#31 起）**：

| # | 方法 | 路径 | 说明 | 允许角色 |
| --- | --- | --- | --- | --- |
| 31 | GET | `/api/balances/drilldown` | 余额下钻：占用明细（提交待审 + 审批通过占用）与核销明细（已支付核销） | 所有登录角色 |
| 32 | GET | `/api/expense-requests` | 费用申请分页列表（筛选项目 / 科目 / 状态 / 申请人 / 时间段） | ADMIN, APPLICANT（仅本人）, FIN_LEAD, AUDITOR |
| 33 | POST | `/api/expense-requests` | 创建费用申请（草稿） | ADMIN, APPLICANT |
| 34 | GET | `/api/expense-requests/{requestId}` | 费用申请详情（含实时余额、缺口、硬拦截开关） | ADMIN, APPLICANT（仅本人）, FIN_LEAD, AUDITOR |
| 35 | PUT | `/api/expense-requests/{requestId}` | 更新草稿（仅草稿状态） | ADMIN, APPLICANT（仅本人） |
| 36 | POST | `/api/expense-requests/{requestId}/submit` | 提交申请（草稿→提交待审；占用；不足判定 / 硬拦截） | ADMIN, APPLICANT（仅本人） |
| 37 | POST | `/api/expense-requests/{requestId}/approve` | 批准（提交待审→审批通过占用） | ADMIN, FIN_LEAD |
| 38 | POST | `/api/expense-requests/{requestId}/reject` | 驳回（提交待审→已驳回；释放占用；原因必填） | ADMIN, FIN_LEAD |
| 39 | POST | `/api/expense-requests/{requestId}/void` | 作废（草稿 / 提交待审 / 审批通过占用→已作废；释放占用） | ADMIN, APPLICANT（仅本人） |
| 40 | POST | `/api/expense-requests/{requestId}/pay` | 支付核销（审批通过占用→已支付核销；占用转已发生） | ADMIN, FIN_LEAD |
| 41 | GET | `/api/configs/balance-hard-block` | 读取硬拦截开关 | 所有登录角色 |
| 42 | PUT | `/api/configs/balance-hard-block` | 切换硬拦截开关（`balance.hard_block_enabled`） | ADMIN |

#### 14.5.3 接口详述

##### 既有 #17 GET /api/balances（升级）

查询参数：`projectId`（必填）、`subjectCode`（必填）。

响应 200（示例：样机基线 ¥100,000、占用 ¥30,000、已发生 ¥20,000）：

```json
{
  "projectId": "R27001",
  "subjectCode": "SAMPLE",
  "subjectName": "样机",
  "version": 1,
  "versionLabel": "V1.0",
  "baseline": 100000.00,
  "baselineCompany": 100000.00,
  "adjustmentTotal": 0.00,
  "adjustedBudget": 100000.00,
  "customerBaseline": 0.00,
  "occupied": 30000.00,
  "incurred": 20000.00,
  "used": 50000.00,
  "available": 50000.00,
  "overSpent": 0.00,
  "overSpentFlag": false
}
```

规则：

- `baselineCompany` = 有效版本 `公司承担` 基线合计；`adjustmentTotal` = Σ 已批准调整 delta；`adjustedBudget = baselineCompany + adjustmentTotal`；`baseline` 为兼容保留字段，恒等于 `adjustedBudget`（即三要素中的「预算额」）；
- `customerBaseline` 仅展示，不参与 `available` 计算；
- `occupied` = `提交待审` + `审批通过占用` 金额合计；`incurred` = `已支付核销` 金额合计；`used = occupied + incurred`；
- `available = adjustedBudget − occupied − incurred`；`overSpent = max(0, −available)`；`overSpentFlag = available < 0`（负余额时前端数字红色 + 右侧标签「已超支 ¥X」）；
- 无有效版本时不报错：`version/versionLabel=null`，金额字段全为 `0.00`，`overSpentFlag=false`；
- 每次请求实时聚合，无缓存；项目不存在 404 `PROJECT_NOT_FOUND`，科目不存在 404 `SUBJECT_NOT_FOUND`。

##### 既有 #18 GET /api/projects/{projectId}/balances（升级）

响应 200：`{ projectId, version, versionLabel, items[] }`；`items` 覆盖全部科目，字段与 #17 对齐：

```json
{
  "subjectCode": "SAMPLE",
  "subjectName": "样机",
  "baseline": 100000.00,
  "baselineCompany": 100000.00,
  "adjustmentTotal": 0.00,
  "adjustedBudget": 100000.00,
  "customerBaseline": 0.00,
  "occupied": 30000.00,
  "incurred": 20000.00,
  "used": 50000.00,
  "available": 50000.00,
  "overSpent": 0.00,
  "overSpentFlag": false
}
```

项目详情页既有「科目余额表」继续展示 `baseline / occupied / incurred / available`，其中 `baseline` 自本轮起为调整后预算口径，`occupied / incurred / available` 为费用申请实时数据。项目不存在 404 `PROJECT_NOT_FOUND`。

##### 31. GET /api/balances/drilldown

用途：点击余额组件任一卡片打开 Drawer，下钻占用明细与核销明细（BR-02-2）。

查询参数：`projectId`（必填）、`subjectCode`（必填）。

响应 200：

```json
{
  "projectId": "R27001",
  "subjectCode": "SAMPLE",
  "subjectName": "样机",
  "version": 1,
  "versionLabel": "V1.0",
  "adjustedBudget": 100000.00,
  "occupied": 30000.00,
  "incurred": 20000.00,
  "used": 50000.00,
  "available": 50000.00,
  "overSpent": 0.00,
  "overSpentFlag": false,
  "occupiedItems": [
    {
      "requestId": 1, "amount": 30000.00, "status": "审批通过占用",
      "applicant": "applicant", "dept": "研发部",
      "createdAt": "2026-12-15T09:00:00", "approvedAt": "2026-12-15T09:10:00"
    }
  ],
  "incurredItems": [
    {
      "requestId": 2, "amount": 20000.00, "status": "已支付核销",
      "applicant": "applicant", "dept": "研发部",
      "createdAt": "2026-12-15T09:20:00", "paidAt": "2026-12-15T09:30:00"
    }
  ],
  "occupiedTotal": 30000.00,
  "incurredTotal": 20000.00
}
```

规则：

- `occupiedItems`：同项目 + 科目、`status IN ('提交待审','审批通过占用')` 的申请，按 `created_at DESC, request_id DESC`；Drawer 展示「单号（requestId）/ 金额 / 状态 / 时间（createdAt）」；
- `incurredItems`：同项目 + 科目、`status='已支付核销'` 的申请，按 `paid_at DESC, request_id DESC`；Drawer 展示「单号 / 金额 / 状态 / 时间（paidAt）」；
- 无记录返回空数组；金额字段与 #17 一致；项目 / 科目不存在 404。

##### 32. GET /api/expense-requests

查询参数：

| 参数 | 说明 |
| --- | --- |
| projectId | 项目编号（可选，精确匹配） |
| subjectCode | 科目编码（可选） |
| status | 状态（可选）：草稿 / 提交待审 / 审批通过占用 / 已支付核销 / 已驳回 / 已作废 |
| applicant | 申请人 username（可选，精确匹配）；APPLICANT 角色调用时服务端强制为当前登录用户，忽略传入值 |
| from / to | 创建时间范围（`yyyy-MM-dd`，闭区间，按 `created_at` 的日期部分） |
| page / size | 分页，默认 1 / 10，最大 100 |

排序：`created_at DESC, request_id DESC`。

响应 200：`PageResult`，`items` 为 `ExpenseRequestDto`：

```json
{
  "items": [
    {
      "requestId": 3,
      "projectId": "R27001",
      "projectName": "R27001 智能终端研发项目",
      "subjectCode": "SAMPLE",
      "subjectName": "样机",
      "amount": 60000.00,
      "applicant": "applicant",
      "dept": "研发部",
      "status": "提交待审",
      "insufficientFlag": true,
      "insufficientLabel": "余额不足-待补救",
      "remark": "样机试制费用",
      "createdAt": "2026-12-15T10:00:00",
      "approvedAt": null,
      "paidAt": null,
      "approver": null,
      "paidBy": null,
      "approvalRemark": null
    }
  ],
  "total": 1,
  "page": 1,
  "size": 10
}
```

- `insufficientFlag`：布尔值（DB `insufficient_flag=1` → `true`）；`insufficientLabel`：`true` 时为 `"余额不足-待补救"`，否则 `null`；
- 列表不返回余额（实时余额在详情 / 提交页 / 审批页获取），避免分页 N+1 查询；
- 错误：400 `VALIDATION_ERROR`（日期 / 状态非法）。

##### 33. POST /api/expense-requests

请求：

```json
{
  "projectId": "R27001",
  "subjectCode": "SAMPLE",
  "amount": 60000.00,
  "dept": "研发部",
  "remark": "样机试制费用"
}
```

字段校验：

| 字段 | 规则 |
| --- | --- |
| projectId | 必填，项目存在（404 `PROJECT_NOT_FOUND`） |
| subjectCode | 必填，科目存在且启用（404 `SUBJECT_NOT_FOUND`） |
| amount | 必填，> 0，最多 12 位整数 + 2 位小数（400 `EXPENSE_AMOUNT_INVALID`） |
| dept | 必填，去空格后 1–50 字 |
| remark | 可选，0–500 字 |

行为：

1. 校验角色（ADMIN / APPLICANT）与字段；
2. `applicant = 当前登录用户`，`status = 草稿`，`insufficient_flag = 0`，`created_at = now()`；
3. 保存记录并写 `audit_log`（`EXPENSE_CREATE`，entity_type=`EXPENSE_REQUEST`，entity_id=requestId）；
4. 草稿不占用余额，不影响任何余额接口。

响应 201：`ExpenseRequestDto`（状态 `草稿`）。错误：400 `VALIDATION_ERROR` / `EXPENSE_AMOUNT_INVALID`；404 `PROJECT_NOT_FOUND` / `SUBJECT_NOT_FOUND`；403 `FORBIDDEN`。

##### 34. GET /api/expense-requests/{requestId}

响应 200：`ExpenseDetailDto` = `ExpenseRequestDto` 全部字段 + 实时余额与缺口字段：

```json
{
  "requestId": 3,
  "projectId": "R27001",
  "projectName": "R27001 智能终端研发项目",
  "subjectCode": "SAMPLE",
  "subjectName": "样机",
  "amount": 60000.00,
  "applicant": "applicant",
  "dept": "研发部",
  "status": "提交待审",
  "insufficientFlag": true,
  "insufficientLabel": "余额不足-待补救",
  "remark": "样机试制费用",
  "createdAt": "2026-12-15T10:00:00",
  "approvedAt": null,
  "paidAt": null,
  "approver": null,
  "paidBy": null,
  "approvalRemark": null,
  "balance": {
    "projectId": "R27001", "subjectCode": "SAMPLE", "subjectName": "样机",
    "version": 1, "versionLabel": "V1.0",
    "baseline": 100000.00, "baselineCompany": 100000.00, "adjustmentTotal": 0.00,
    "adjustedBudget": 100000.00, "customerBaseline": 0.00,
    "occupied": 90000.00, "incurred": 20000.00, "used": 110000.00,
    "available": -10000.00, "overSpent": 10000.00, "overSpentFlag": true
  },
  "availableExcludingSelf": 50000.00,
  "gap": 10000.00,
  "hardBlockEnabled": false
}
```

规则：

- `balance` 为当前时刻实时余额（含本申请占用，若其处于提交待审 / 审批通过占用）；
- `availableExcludingSelf = available + (status ∈ {提交待审, 审批通过占用} ? amount : 0)`；`gap = max(0, amount − availableExcludingSelf)`；
- `hardBlockEnabled` 读取当前开关；权限：ADMIN、FIN_LEAD、AUDITOR 任意查看；APPLICANT 仅本人记录，否则 403 `FORBIDDEN`；不存在 404 `EXPENSE_NOT_FOUND`。

##### 35. PUT /api/expense-requests/{requestId}

请求体同 #33（全量更新 `projectId / subjectCode / amount / dept / remark`）。仅 `草稿` 状态允许更新（ADMIN 或 APPLICANT 本人）。更新后写 `audit_log`（`EXPENSE_UPDATE`）。响应 200：`ExpenseRequestDto`。

错误：400 `VALIDATION_ERROR` / `EXPENSE_AMOUNT_INVALID`；403 `FORBIDDEN`；404 `PROJECT_NOT_FOUND` / `SUBJECT_NOT_FOUND` / `EXPENSE_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`（非草稿）。

##### 36. POST /api/expense-requests/{requestId}/submit

无请求体或空 JSON。核心流程（同一数据库事务，除独立事务的锁行保证外）：

1. 读取申请获取项目 / 科目，校验角色与归属（ADMIN；APPLICANT 本人）；
2. 独立事务确保锁行存在：`INSERT IGNORE INTO balance_lock (project_id, subject_code) VALUES (?, ?)` 并提交；
3. 开启提交事务，执行 `SELECT project_id, subject_code FROM balance_lock WHERE project_id = ? AND subject_code = ? FOR UPDATE`（同项目同科目并发提交在此串行化）；
4. 锁内重读申请（`SELECT ... FOR UPDATE` 或重查），校验状态必须为 `草稿`，否则 409 `INVALID_STATUS_TRANSITION`；
5. 锁内实时计算余额（调整后预算 / 占用 / 已发生 / 可用，此时本申请仍为草稿不计入占用）；`gap = max(0, amount − available)`；
6. 若 `gap > 0` 且 `hardBlockEnabled = true`：抛 409 `BALANCE_INSUFFICIENT`「科目余额不足，缺口 ¥X（硬拦截已开启）」，事务回滚，申请保持 `草稿`，`insufficient_flag` 不变，不写审计；
7. 否则：`status = 提交待审`；`insufficient_flag = (gap > 0 ? 1 : 0)`；写 `audit_log`（`EXPENSE_SUBMIT`，detail 含 `gap / available / insufficientFlag`）；提交事务；
8. 返回 `ExpenseDetailDto`（含提交后余额：本申请已计入占用）。

响应 200（示例：提交前可用 ¥50,000、提交 ¥60,000 → 提交后占用 ¥90,000、可用 −¥10,000、缺口 ¥10,000、标记不足）：

```json
{
  "requestId": 3,
  "projectId": "R27001",
  "projectName": "R27001 智能终端研发项目",
  "subjectCode": "SAMPLE",
  "subjectName": "样机",
  "amount": 60000.00,
  "applicant": "applicant",
  "dept": "研发部",
  "status": "提交待审",
  "insufficientFlag": true,
  "insufficientLabel": "余额不足-待补救",
  "remark": "样机试制费用",
  "createdAt": "2026-12-15T10:00:00",
  "approvedAt": null,
  "paidAt": null,
  "approver": null,
  "paidBy": null,
  "approvalRemark": null,
  "balance": {
    "projectId": "R27001", "subjectCode": "SAMPLE", "subjectName": "样机",
    "version": 1, "versionLabel": "V1.0",
    "baseline": 100000.00, "baselineCompany": 100000.00, "adjustmentTotal": 0.00,
    "adjustedBudget": 100000.00, "customerBaseline": 0.00,
    "occupied": 90000.00, "incurred": 20000.00, "used": 110000.00,
    "available": -10000.00, "overSpent": 10000.00, "overSpentFlag": true
  },
  "availableExcludingSelf": 50000.00,
  "gap": 10000.00,
  "hardBlockEnabled": false
}
```

错误：403 `FORBIDDEN`；404 `EXPENSE_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`；409 `BALANCE_INSUFFICIENT`。

> **并发说明（AC-02-5）**：两笔并发提交同项目同科目时，第二笔在 `SELECT ... FOR UPDATE` 处等待第一笔提交；第一笔提交后占用已更新，第二笔在锁内重读最新余额再判定：软模式仍提交成功但 `insufficient_flag=1`、可用余额转负并触发提示；硬拦截模式第二笔返回 409。两笔均正确落库且无丢失更新。

##### 37. POST /api/expense-requests/{requestId}/approve

请求：`{ "remark": "同意" }`（`remark` 可选，0–500 字）。

行为：角色 ADMIN / FIN_LEAD；行锁流程同 #36（确保锁行 → `FOR UPDATE` → 锁内重读）；状态必须为 `提交待审`，否则 409；置 `status=审批通过占用`、`approver=当前用户`、`approved_at=now()`、`approval_remark=remark`（如提供）；占用口径不变（仍计入占用）；写 `audit_log`（`EXPENSE_APPROVE`）；返回 200 `ExpenseDetailDto`。

错误：400 `VALIDATION_ERROR`；403 `FORBIDDEN`；404 `EXPENSE_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`。

##### 38. POST /api/expense-requests/{requestId}/reject

请求：`{ "remark": "超出预算且未完成调剂" }`（**必填**，去空格后 1–500 字；缺失 / 空白 → 400 `EXPENSE_REMARK_REQUIRED`）。

行为：角色 ADMIN / FIN_LEAD；行锁流程同 #36；状态必须为 `提交待审`；置 `status=已驳回`、`approver=当前用户`、`approved_at=now()`、`approval_remark=remark`；占用自动释放（不再属于占用状态）；写 `audit_log`（`EXPENSE_REJECT`）；返回 200 `ExpenseDetailDto`（`balance` 为释放后的实时余额）。

错误：400 `EXPENSE_REMARK_REQUIRED` / `VALIDATION_ERROR`；403 `FORBIDDEN`；404 `EXPENSE_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`。

##### 39. POST /api/expense-requests/{requestId}/void

请求：`{ "remark": "取消申请" }`（`remark` 可选，0–500 字，写入 `approval_remark` 与审计）。

行为：角色 ADMIN（任意）或 APPLICANT（仅本人）；行锁流程同 #36；允许状态 `草稿` / `提交待审` / `审批通过占用`，其余（含已终态）409 `INVALID_STATUS_TRANSITION`；置 `status=已作废`、`approval_remark=remark`（如提供）；原为 `提交待审` / `审批通过占用` 时占用即时释放；写 `audit_log`（`EXPENSE_VOID`）；返回 200 `ExpenseDetailDto`。

错误：400 `VALIDATION_ERROR`；403 `FORBIDDEN`；404 `EXPENSE_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`。

##### 40. POST /api/expense-requests/{requestId}/pay

请求：`{ "remark": "已付款核销" }`（`remark` 可选，0–500 字）。

行为：角色 ADMIN / FIN_LEAD；行锁流程同 #36；状态必须为 `审批通过占用`，否则 409；置 `status=已支付核销`、`paid_at=now()`、`paid_by=当前用户`、`approval_remark=remark`（如提供）；占用 −amount、已发生 +amount，可用余额不变；写 `audit_log`（`EXPENSE_PAY`）；返回 200 `ExpenseDetailDto`。

错误：400 `VALIDATION_ERROR`；403 `FORBIDDEN`；404 `EXPENSE_NOT_FOUND`；409 `INVALID_STATUS_TRANSITION`。

##### 41. GET /api/configs/balance-hard-block

响应 200：

```json
{
  "key": "balance.hard_block_enabled",
  "enabled": false
}
```

规则：读取 `app_config.balance.hard_block_enabled`；`trim` 后忽略大小写等于 `"true"` → `true`，其余或缺失 → `false`。所有登录角色可读。

##### 42. PUT /api/configs/balance-hard-block

请求：`{ "enabled": true }`（必填 boolean）。

行为：仅 ADMIN；写回 `app_config.config_value = enabled ? "true" : "false"`（缺失则插入），写 `audit_log`（`CONFIG_UPDATE`，entity_type=`APP_CONFIG`，entity_id=`balance.hard_block_enabled`，detail 含 oldValue / newValue）；返回 200 `{ "key": "balance.hard_block_enabled", "enabled": true }`。

错误：400 `VALIDATION_ERROR`（enabled 为 null）；403 `FORBIDDEN`。

### 14.6 审计设计

- 复用 `AuditService.log(action, entityType, entityId, operator, detail)` 写入 `audit_log`；费用申请动作与状态更新同事务，保证有状态变更必有审计；
- `entity_type = 'EXPENSE_REQUEST'`，`entity_id = String.valueOf(requestId)`；配置动作 `entity_type = 'APP_CONFIG'`，`entity_id = 'balance.hard_block_enabled'`；`operator = 当前登录用户`，`ip` 由既有 `AuditService` 解析；
- `detail_json` 关键字段：`requestId, projectId, subjectCode, amount, fromStatus, toStatus, status, insufficientFlag, gap, available, remark`（按动作取用）；不记录令牌、密码等敏感信息。

| 动作 | action | entity_type | detail_json 关键字段 |
| --- | --- | --- | --- |
| 创建草稿 | `EXPENSE_CREATE` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, dept, status=草稿 |
| 更新草稿 | `EXPENSE_UPDATE` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, dept, remark |
| 提交申请 | `EXPENSE_SUBMIT` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, status=提交待审, insufficientFlag, gap, available |
| 批准 | `EXPENSE_APPROVE` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, status=审批通过占用, availability, remark |
| 驳回 | `EXPENSE_REJECT` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, status=已驳回, remark, gap, available |
| 作废 | `EXPENSE_VOID` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, fromStatus, status=已作废, remark |
| 支付核销 | `EXPENSE_PAY` | EXPENSE_REQUEST | requestId, projectId, subjectCode, amount, status=已支付核销, remark |
| 硬拦截开关变更 | `CONFIG_UPDATE` | APP_CONFIG | key=balance.hard_block_enabled, oldValue, newValue |

> 既有「审计检索」页面（13.6）仍以调整记录为主体，本轮不改造其界面；费用申请审计数据可在 `audit_log` 中按 action / entity_type 检索，供后续审计页面扩展。

### 14.7 前端页面与路由

#### 14.7.1 路由表增量

| 路径 | 组件 | 菜单 | 允许角色 |
| --- | --- | --- | --- |
| `/expenses` | `ExpenseRequestView.vue` | 费用申请 | ADMIN, APPLICANT |
| `/expenses/new` | `ExpenseFormView.vue` | —（费用申请页内入口） | ADMIN, APPLICANT |
| `/expenses/:requestId/edit` | `ExpenseFormView.vue` | —（本人草稿编辑） | ADMIN, APPLICANT |
| `/expenses/:requestId` | `ExpenseDetailView.vue` | —（列表 / 审批页跳转） | ADMIN, APPLICANT, FIN_LEAD, AUDITOR |
| `/expenses/approval` | `ExpenseApprovalView.vue` | 费用审批 | ADMIN, FIN_LEAD, AUDITOR |
| `/expenses/:requestId/approval` | `ExpenseApprovalDetailView.vue` | —（审批列表跳转） | ADMIN, FIN_LEAD, AUDITOR |
| `/budgets/adjustments`（既有，权限扩展） | `BudgetAdjustmentView.vue` | 调整申请（菜单显隐保持 ADMIN, FINANCE） | ADMIN, FINANCE, APPLICANT, FIN_LEAD |

守卫沿用现有规则（`meta.roles` 不含当前角色 → `/403`；未登录 → `/login`）。注意静态段路由 `/expenses/new`、`/expenses/approval` 需声明在 `/expenses/:requestId` 之前（或依赖 Vue Router 静态优先匹配），避免被参数路由吞掉。

`MainLayout.vue` 的 `activeMenu` 增量映射：

- `/expenses/approval`、`/expenses/:id/approval` → `/expenses/approval`（需在 `/expenses` 前缀判断之前匹配）；
- 其余 `/expenses*` → `/expenses`。

菜单顺序：在「对账视图」之后追加「费用申请」（ADMIN、APPLICANT）、「费用审批」（ADMIN、FIN_LEAD、AUDITOR），按角色显隐。

#### 14.7.2 角色矩阵增量

| 功能 / 菜单 | ADMIN | FINANCE | FIN_LEAD | APPLICANT | PM | PMO | AUDITOR |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 费用申请（列表 / 新建 / 编辑草稿 / 提交 / 作废 / 详情） | ✓ | — | — | ✓（仅本人） | — | — | — |
| 费用审批列表 / 审批页 · 查看 | ✓ | — | ✓ | — | — | — | ✓ |
| 费用审批 · 批准 / 驳回 / 支付核销 | ✓ | — | ✓ | — | — | — | — |
| 余额组件 / 余额下钻（只读） | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| 硬拦截开关 · 查看 | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| 硬拦截开关 · 切换 | ✓ | — | — | — | — | — | — |
| 调整申请（迭代 2 既有，补救路径入口增量） | ✓ | ✓ | ✓（仅入口） | ✓（仅入口） | — | — | — |

> APPLICANT 的「仅本人」由前端隐藏他人入口 + 后端强制归属校验双保证；AUDITOR 在审批页无任何写操作按钮。FINANCE、PM、PMO 无费用申请 / 审批菜单，调用对应接口返回 403。

#### 14.7.3 页面与组件说明

**公共组件 `BalancePanel.vue`（沿用 12.4，不重新设计视觉）**：

- 位置：由页面放置——提交页在「项目+科目」选择区正下方置顶；审批页在页面顶部；
- 三要素横排卡片：`预算额`（`balance.adjustedBudget`）/ `已占用+已发生`（`balance.used`）/ `可用余额`（`balance.available`，字号 24 加粗）；金额千分位两位小数；
- 可用余额为负：数字 `#F56C6C`，右侧标签「已超支 ¥X」（X = `balance.overSpent`）；
- props：`balance`、`loading`、`error`；事件：`retry`、`open-detail`；选择变化即刷新并显示加载态，失败显示重试按钮；
- 点击任一卡片触发 `open-detail`，由页面打开 `BalanceDrilldownDrawer`（不自行请求数据）。

**`BalanceDrilldownDrawer.vue`**：

- 点击三要素卡片打开 Drawer（宽 720 / 60%），标题「余额构成明细 · {科目名}（{科目编码}）」；
- 顶部展示预算额 / 占用合计 / 已发生合计 / 可用余额；下方两块表格（或 Tab）：
  - 占用明细：单号（requestId）、金额、状态（提交待审 / 审批通过占用）、时间（createdAt）；
  - 核销明细：单号、金额、状态（已支付核销）、时间（paidAt）；
- 数据来自 `GET /api/balances/drilldown`；加载态 / 空态（「暂无占用明细」/「暂无核销明细」）/ 失败重试；只读。

**`InsufficientBalanceDialog.vue`（沿用 12.5，宽 480）**：

- 标题「科目余额不足」；内容：科目名（编码）、可用余额、本次申请额、缺口金额（红色 `#F56C6C`）；
- 按钮顺序：主按钮「科目调剂」、次按钮「预算变更」、文字按钮「暂不处理，继续提交」；
- `hardBlockEnabled = true`：隐藏「暂不处理，继续提交」，仅保留「科目调剂」「预算变更」与「取消」；
- 事件：`remediate(type)`（type = `科目调剂` / `预算变更`，由父组件跳转）、`continue-submit`、`cancel`；关闭按钮 / 取消不提交。点「科目调剂」「预算变更」直接跳转（不自动保存草稿；用户可先在提交页保存草稿）。

**费用申请列表 `ExpenseRequestView.vue`（`/expenses`）**：

- 筛选区单行：项目下拉、科目下拉、状态下拉（全部 + 6 状态）、时间段、查询 / 重置；操作按钮行：`新建申请`（跳 `/expenses/new`）；
- 表格列：单号、项目、科目、申请额、申请人、部门、提交时间（createdAt）、状态、余额标记、操作；分页 10/20/50；
- APPLICANT 仅展示本人记录（后端强制）；
- 状态列：草稿灰、提交待审蓝、审批通过占用绿、已支付核销绿、已驳回红、已作废红；`insufficient_flag=1` 时行内显示橙色标签「余额不足-待补救」（12.6）；
- 操作列：`详情`（全部）；`编辑`、`提交`、`作废` 仅草稿且本人 / ADMIN；`作废` 亦对本人提交待审 / 审批通过占用记录可用；无删除按钮；
- 空态插画 + 「暂无费用申请」+ 新建按钮；加载骨架屏；成功 Message 2 秒、失败 4 秒。

**费用申请提交页 `ExpenseFormView.vue`（`/expenses/new`、`/expenses/:requestId/edit`）**：

- 顶部选择区：项目下拉（沿用调整申请口径，仅状态 ≥ 立项完成可选；默认预选 R27001，编辑草稿时取草稿项目）、科目下拉（启用科目）；
- 选择区正下方置顶 `BalancePanel`：项目 + 科目均选定后调用 `GET /api/balances`；切换项目 / 科目时立即清空旧余额并显示加载态，使用递增请求序号丢弃过期响应，确保不串显（AC-02-2）；失败显示重试；
- 表单字段：申请金额（`el-input-number` 两位小数，> 0）、申请部门（必填，默认随科目预填 `subject.ownerDept`，可修改）、申请备注（textarea ≤ 500，可选）；
- 工具栏右侧（仅 ADMIN 可见）：`el-switch`「余额不足硬拦截」，绑定 `GET/PUT /api/configs/balance-hard-block`，切换成功 Message 提示并刷新本地开关，失败回滚；
- 底部按钮（右对齐）：保存草稿、提交申请、取消；
- 保存草稿：校验项目 / 科目 / 金额 / 部门后 `POST /api/expense-requests`（编辑时为 `PUT`），成功提示并跳转详情或留在页面（设计：跳转 `/expenses/:requestId`）；
- 提交申请：先做本地校验，再刷新一次余额（`GET /api/balances`）并读取开关；计算 `gap = max(0, amount − available)`：
  - `gap > 0`：打开 `InsufficientBalanceDialog`（传入最新 subjects/科目名、可用余额、申请额、缺口）；
    - 「科目调剂」→ 跳转 `/budgets/adjustments?tab=科目调剂&projectId={projectId}&toSubjectCode={subjectCode}`；
    - 「预算变更」→ 跳转 `/budgets/adjustments?tab=预算变更&projectId={projectId}&subjectCode={subjectCode}`；
    - 「暂不处理，继续提交」（仅软模式可见）→ 创建 / 更新草稿后调用 `POST /submit`；
    - 硬拦截模式隐藏继续提交；即使前端放行，后端仍会 409 拒绝，页面展示后端 message 并刷新余额；
  - `gap ≤ 0`：创建 / 更新草稿后调用 `POST /submit`；
- 提交成功：Message「已提交」；若返回 `insufficientFlag=true`，Message 提示「已提交并标记：余额不足-待补救」；跳转 `/expenses/:requestId`（或刷新当前草稿为待审信息）；
- 后端返回 409 `BALANCE_INSUFFICIENT`（并发 + 硬拦截）：ElMessage 4 秒展示后端 message，重新拉取余额与开关，不改变页面已有输入。

**申请详情 `ExpenseDetailView.vue`（`/expenses/:requestId`）**：

- 顶部信息卡：单号、项目、科目、申请金额、申请人、部门、状态标签（含「余额不足-待补救」橙标）、申请备注、创建 / 审批 / 核销时间、`approver`、`paidBy`、`approvalRemark`；
- 实时余额区：`BalancePanel` + Drawer（只读，口径同提交页）；
- 若 `insufficientFlag=true` 或 `gap > 0`：显示黄色 Alert（同审批页文案，不含审批操作）；
- 底部操作按钮（按状态与角色）：
  - 草稿 + 本人 / ADMIN：编辑（跳 `/expenses/:requestId/edit`）、提交申请（若缺口 > 0 弹 `InsufficientBalanceDialog`）、作废；
  - 提交待审 + 本人 / ADMIN：作废；
  - 审批通过占用 + 本人 / ADMIN：作废；
  - 其他状态只读；FIN_LEAD / AUDITOR 查看详情时只读（审批动作在审批页完成）。

**审批列表 `ExpenseApprovalView.vue`（`/expenses/approval`）**：

- 筛选区：状态下拉（默认 `提交待审`；可选全部 / 提交待审 / 审批通过占用 / 已支付核销 / 已驳回 / 已作废）、项目、科目、时间段、查询 / 重置；
- 表格列：单号、项目、科目、申请额、申请人、部门、提交时间、状态、余额标记、操作（查看 / 审批）；`insufficient_flag=1` 显示橙色「余额不足-待补救」；
- 点击「审批」或行跳转 `/expenses/:requestId/approval`；AUDITOR 进入审批页只读；分页 10/20/50。

**审批页 `ExpenseApprovalDetailView.vue`（`/expenses/:requestId/approval`）**：

- 页面顶部置顶 `BalancePanel`（实时余额三要素，数据来自详情接口 `balance`，可点击下钻 Drawer）；
- 当 `insufficientFlag=true` 或 `gap > 0`：紧接余额组件下方显示黄色 Alert：`科目余额不足：{科目名}（{科目编码}）｜可用余额（不含本申请）：¥{availableExcludingSelf}｜本次申请额：¥{amount}｜缺口金额：¥{gap}`（缺口红色），右侧/下方两个路径链接「科目调剂」「预算变更」，跳转 URL 同 14.7.5；
- 申请信息区：单号、项目、科目、申请额、申请人、部门、申请备注、状态、`insufficientFlag` 标签、时间线（创建 / 审批 / 核销）、审批意见；
- 底部操作按钮（ADMIN、FIN_LEAD 可见；AUDITOR 只读）：
  - 状态 `提交待审`：`批准`、`驳回`（弹窗必填原因 1–500 字，确认后 `POST /reject`）；
  - 状态 `审批通过占用`：`支付核销`（确认弹窗可填备注 → `POST /pay`）；
  - 其他状态不显示操作按钮；
- 每次动作完成后刷新详情（余额、状态、Alert 随之更新）；失败 ElMessage 4 秒展示后端 message。

#### 14.7.4 页面线框（沿用 220px 菜单 / 56px 顶栏 / Element Plus 默认主题）

```
费用申请提交页（/expenses/new）
┌ 顶部栏：费用申请 ──────────────────────────────────────────────────────────────┐
├ 左侧菜单 220px ┬ 内容区 ───────────────────────────────────────────────────────┤
│ 费用申请 ◀      │ 项目 [R27001 智能终端研发项目 ▾]  科目 [SAMPLE 样机 ▾]        │
│                 │ ┌ 余额组件（置顶，选择区正下方）────────────────────────────┐ │
│                 │ │ 预算额            │ 已占用+已发生      │ 可用余额（24px 加粗）│ │
│                 │ │ ¥100,000.00       │ ¥50,000.00         │ ¥50,000.00        │ │
│                 │ └────────────────────────────────────────────────────────┘ │
│                 │ 申请金额 [60000.00]    申请部门 [研发部]                        │
│                 │ 申请备注 [样机试制费用__________________________________]      │
│                 │ 底部右侧：[保存草稿] [提交申请] [取消]                          │
└─────────────────┴──────────────────────────────────────────────────────────────┘

余额不足 Dialog（宽 480，基线 12.5）
┌ Dialog「科目余额不足」 ────────────────────────────────────────────────────────┐
│ 科目：样机（SAMPLE）                                                           │
│ 可用余额：¥50,000.00        本次申请额：¥60,000.00                             │
│ 缺口金额：¥10,000.00（红色 #F56C6C）                                           │
│        [科目调剂]（主按钮）  [预算变更]（次按钮）  [暂不处理，继续提交]（文字）  │
│  （硬拦截开启：隐藏「暂不处理，继续提交」，显示 [取消]）                         │
└────────────────────────────────────────────────────────────────────────────────┘

审批页（/expenses/:requestId/approval）
┌ 顶部栏：费用审批 ──────────────────────────────────────────────────────────────┐
│ ┌ 余额组件（页面顶部）──────────────────────────────────────────────────────┐ │
│ │ 预算额 ¥100,000.00 │ 已占用+已发生 ¥110,000.00 │ 可用余额 ¥-10,000.00 红色 │ │
│ │                                              [已超支 ¥10,000.00]           │ │
│ └────────────────────────────────────────────────────────────────────────────┘ │
│ ⚠ 黄色 Alert：科目余额不足：样机（SAMPLE）｜可用余额（不含本申请）¥50,000.00   │
│   本次申请额 ¥60,000.00｜缺口金额 ¥10,000.00  [科目调剂] [预算变更]            │
│ 申请单号：3  项目 R27001  科目 SAMPLE 样机  金额 ¥60,000.00  申请人 applicant   │
│ 状态：提交待审  [余额不足-待补救]                                               │
│ 底部右侧：[驳回] [批准]（提交待审）；或 [支付核销]（审批通过占用）；AUDITOR 只读 │
└────────────────────────────────────────────────────────────────────────────────┘

余额下钻 Drawer（点击任一余额卡片打开）
┌ Drawer「余额构成明细 · 样机（SAMPLE）」──────────────────────────────────────┐
│ 预算额 ¥100,000.00  占用 ¥30,000.00  已发生 ¥20,000.00  可用余额 ¥50,000.00   │
│ 占用明细：单号 | 金额 | 状态 | 时间                                            │
│   1 | ¥30,000.00 | 审批通过占用 | 2026-12-15 09:00                            │
│ 核销明细：单号 | 金额 | 状态 | 时间                                            │
│   2 | ¥20,000.00 | 已支付核销 | 2026-12-15 09:30                              │
└────────────────────────────────────────────────────────────────────────────────┘
```

交互与反馈沿用基线：加载骨架屏、空态插画 + 文案、成功 Message 2 秒、失败 4 秒并给出后端 message；状态标签 12.6（草稿灰、提交待审蓝、审批通过占用绿、已支付核销绿、已驳回 / 已作废红、余额不足-待补救橙）；金额千分位两位小数，负数红色。

#### 14.7.5 补救路径跳转与预填契约

两条补救路径统一落到既有 `/budgets/adjustments` 页面（`BudgetAdjustmentView.vue`），不新建表单页：

| 来源按钮 | 跳转 URL（query 契约） | 表单预填 |
| --- | --- | --- |
| 科目调剂（Dialog 主按钮 / 审批页 Alert 链接） | `/budgets/adjustments?tab=科目调剂&projectId={projectId}&toSubjectCode={subjectCode}` | 切到「科目调剂」Tab；项目下拉选中 `projectId` 并加载基线；**转入科目**预填当前余额不足科目 `subjectCode`；转出科目、金额、原因留空由用户填写 |
| 预算变更（Dialog 次按钮 / 审批页 Alert 链接） | `/budgets/adjustments?tab=预算变更&projectId={projectId}&subjectCode={subjectCode}` | 切到「预算变更」Tab；项目下拉选中 `projectId` 并加载基线；科目预填 `subjectCode`；变动额、依据单据、原因留空由用户填写 |

`BudgetAdjustmentView.vue` 增量改造：

1. 读取 `route.query.tab`（`基线修正` / `科目调剂` / `预算变更`）设置 `formType`；
2. 读取 `route.query.projectId`：`loadProjects()` 优先选中该 `projectId`（不再固定优先 R27001），选中后调用 `loadBaseline()`；若不存在或不满足 `eligible(status)` 则不预填并给出提示；
3. 读取 `subjectCode` / `toSubjectCode` 写入对应表单字段（`form.toSubjectCode` 或 `form.subjectCode`）；若 query 中的科目不在 `subjectItems`（无有效基线）则忽略并提示；
4. 原因、金额、变动额、依据单据不预填；用户提交后走迭代 2 既有调整创建 / 审批流程；
5. 预填仅依赖 query 与现有接口，不需要新增后端预填接口；所需权限扩展见 14.5.1（路由 `meta.roles` + 调整创建 / 提交 / 列表 / 表单基线接口允许 APPLICANT、FIN_LEAD）。

> 设计取舍：余额不足科目需要增加预算，因此「科目调剂」预填为**转入科目 = 当前科目**（从其他科目转入），而非转出科目；如需从当前科目调出由用户在表单中调整。该取舍记录于 14.13 假设。

### 14.8 Docker Compose 启动方案

`docker-compose.yml` 不变（mysql 33061→3306、backend 8081、frontend 8080，命名卷 `mysql-data`）。迭代 3 需重新构建 backend（Flyway 执行 `V5__expense_request.sql`）与 frontend（新增页面 / 路由）。

```bash
# 首次或代码更新后
docker compose up -d --build
docker compose ps                       # mysql healthy、backend healthy、frontend up
open http://localhost:8080              # applicant / 123456、finlead / 123456、admin / admin123

# 确认迁移
docker compose logs backend | grep -i flyway
# 预期包含 "Migrating schema `rd_budget` to version 5 - expense request"

# 直连确认表结构、索引与配置
mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget \
  -e "SHOW TABLES LIKE 'expense_request'; SHOW TABLES LIKE 'balance_lock'; SHOW INDEX FROM expense_request; SELECT config_key, config_value FROM app_config WHERE config_key='balance.hard_block_enabled';"
```

注意：

- 旧库（已执行 V1–V4）启动后只执行 V5，不重跑历史迁移；全新库按 V1→V2→V3→V4→V5 顺序执行；
- 迁移日志描述由文件名 `V5__expense_request.sql` 生成，为 `expense request`；
- 前端镜像需重新构建以包含费用申请 / 审批路由与组件；
- 工作空间既有构建方式（容器内构建 / 源码流式传入）沿用迭代 2 验收记录，不在本轮变更部署结构；
- 若无需重启，演示时也可直接更新配置文件或执行 `UPDATE app_config SET config_value='true' WHERE config_key='balance.hard_block_enabled'` 切换硬拦截（页面 ADMIN 开关亦调用 #42 等价更新）。

### 14.9 种子数据

- 账号、科目、演示项目、基础配置全部沿用迭代 1（第 8 章），不新增账号与科目；
  - 演示账号：`applicant / 123456`（APPLICANT，申请人）、`finlead / 123456`（FIN_LEAD，财务负责人）、`admin / admin123`（ADMIN）、`finance / 123456`（FINANCE）；
  - 演示项目：`R27001 智能终端研发项目`（立项完成）；`R27999 预研项目`（未立项）；
  - 科目：`SAMPLE 样机`（归口研发部，用于演示余额与费用流程）；其余 13 个科目启用；
- `expense_request`、`balance_lock` **不预置任何记录**；费用申请的占用 / 已发生数据由演示流程经页面产生（见 demo-guide 迭代 3 章节：样机基线 ¥100,000 由迭代 1 页面录入并批准 → 30,000 提交/批准占用 → 20,000 提交/批准并支付核销已发生 → 60,000 余额不足演示 → 并发两笔提交验证 → 切换硬拦截开关验证）；
- 配置 `balance.hard_block_enabled = false` 由 V1 种入，V5 以 `INSERT IGNORE` 兜底，不覆盖既有值；
- 不新增预算金额种子（保持 BR-01-5）；`balance_lock` 锁行在首次提交时按需创建（`INSERT IGNORE`）。

### 14.10 测试设计（自测步执行）

| 层级 | 用例 |
| --- | --- |
| 单元测试 | `ExpenseRequestServiceTest`：创建草稿不占余额；提交足额 → `提交待审`、`insufficient_flag=0`；提交不足软模式 → `提交待审`、`insufficient_flag=1`、返回 gap；硬拦截开启不足 → 409 `BALANCE_INSUFFICIENT` 且保持草稿；批准仅 `提交待审`；驳回必填原因且释放占用；作废释放占用、终态拒绝；支付核销仅 `审批通过占用`（占用转已发生、可用不变）；非法状态迁移 409；APPLICANT 越权 403；每步写审计 |
| 单元测试 | `BalanceServiceTest`（升级）：调整后预算 = 公司承担基线 + 已批准 delta（待审批 / 驳回不计、客户承担不纳入）；占用 = 提交待审 + 审批通过占用；已发生 = 已支付核销；可用 = 调整后 − 占用 − 已发生；样机 100,000 / 30,000 / 20,000 → 可用 50,000（AC-02-1）；负余额 `overSpent/overSpentFlag`；无有效版本返回 0；下钻明细与合计 |
| 单元测试 | `AppConfigServiceTest`（扩展）：`hardBlockEnabled` 解析 `true/false`（含大小写 / 空格 / 缺失 / 非法回退 false）；`setHardBlockEnabled` 写回；`ConfigController` 权限（非 ADMIN PUT → 403） |
| 单元测试 | `ReconciliationServiceTest`（更新）：对账占用 / 已发生 / 余额接入费用聚合，六列与合计一致；CSV 数值同步 |
| MockMvc | `ExpenseRequestControllerTest`：角色权限（APPLICANT 仅本人；FINANCE / PM → 403；AUDITOR 可读不可写）；参数校验 400（金额 ≤ 0、两位小数、缺部门、驳回空原因）；404 申请 / 项目 / 科目；409 状态迁移；硬拦截 409；#17 / #18 / #31 返回字段与口径；#41 / #42 开关读写 |
| 并发验证 | 服务层单测验证提交路径调用 `ensureRow` + `lockRow` 并在锁内重算；自测步在运行容器上以两会话并发提交（余额仅够一笔边界）验证：两笔均正确入账、占用合计等于两笔金额、第二笔 `insufficient_flag=1`、可用余额转负、无丢失更新（记录于 `docs/test-report.md`，AC-02-5） |
| 回归 | 迭代 1、迭代 2 既有 `mvn test` 全绿（既有 Balance / Reconciliation 用例随构造参数与口径更新）；前端 `npm ci && npm run build` 成功 |

### 14.11 AC 映射

| AC | 设计落点 | 验证方式 |
| --- | --- | --- |
| AC-02-1 样机基线 ¥100,000、占用 ¥30,000、已发生 ¥20,000 → 提交页可用 ¥50,000 | 14.3.4 余额口径；#17 升级；`BalancePanel` 置于提交页选择区正下方 | 按演示流程构造数据后打开提交页（R27001 + SAMPLE），三卡片显示 100,000 / 50,000 / 50,000；接口 #17 返回值核对 |
| AC-02-2 切换项目 / 科目余额即时刷新且不串显 | 提交页 `@change` 清空旧值 + 加载态 + 请求序号丢弃过期响应；#17 按项目+科目实时聚合 | 快速切换项目 / 科目，观察余额随选择变化、无旧科目残留；失败可重试 |
| AC-02-3 审批页三要素与提交页一致 | 审批页详情接口 `balance` 复用同一 `BalanceService` 口径；同一时刻两页显示相同三要素 | 打开提交页与审批页（同项目+科目）对比 预算额 / 已占用+已发生 / 可用余额 |
| AC-02-4 提交后占用增加，驳回后占用释放余额回退 | #36 提交进入占用状态；#38 驳回 / #39 作废移出占用状态；占用实时聚合 | 提交后查 #17/下钻确认占用 +amount；驳回后再查占用恢复、可用回退 |
| AC-02-5 两笔并发余额仅够一笔，均正确入账无丢失更新，第二笔可用转负并触发提示 | `balance_lock` 行锁 + 独立事务 `INSERT IGNORE` + 事务内 `SELECT ... FOR UPDATE` 锁内重算；软模式落库并标记不足 | 容器双会话并发提交边界金额：两笔记录均存在、占用合计正确、第二笔 `insufficient_flag=1`、可用余额为负、无异常 |
| AC-03-1 可用 ¥50,000 申请 ¥60,000 → 缺口 ¥10,000 | `gap = max(0, amount − available)`；`InsufficientBalanceDialog` 展示四要素 | 提交页输入 60,000 点提交，Dialog 显示 科目 样机（SAMPLE）、可用 50,000、申请额 60,000、缺口 10,000 红色 |
| AC-03-2 两按钮可见可点，跳转对应表单并预填项目 / 科目 | 14.7.5 query 契约 + `BudgetAdjustmentView` prefill + 路由 / 接口权限扩展 | 点「科目调剂」→ `/budgets/adjustments?tab=科目调剂&projectId=R27001&toSubjectCode=SAMPLE` 且转入科目预填 SAMPLE；点「预算变更」→ `tab=预算变更` 且科目预填 SAMPLE |
| AC-03-3 不足仍提交成功并标记「余额不足-待补救」 | 软模式提交：`status=提交待审`、`insufficient_flag=1`；列表 / 详情 / 审批页橙色标签 | Dialog 点「暂不处理，继续提交」→ 成功；接口返回 `insufficientFlag=true`、`insufficientLabel=余额不足-待补救`；列表行显示橙标 |
| AC-03-4 审批页同样显示提示与两入口 | 审批页顶部 `BalancePanel` + 黄色 Alert（四要素 + 两链接，缺口红色）；`availableExcludingSelf` 口径 | FIN_LEAD 打开该申请审批页：顶部三要素与 Alert 缺口 ¥10,000、两链接可跳转并预填 |
| AC-03-5 切换硬拦截开关行为随之变化（默认关闭） | #41 / #42 + 提交页 ADMIN 开关；开启时 Dialog 隐藏继续提交、后端 409 `BALANCE_INSUFFICIENT`；默认 `false`（V1 / V5） | 默认不足可提交；切 `true` 后不足提交被拒并提示缺口，申请仍草稿；再切回 `false` 恢复软提示 |

### 14.12 里程碑与提交

| 里程碑 | 内容 | 提交信息 |
| --- | --- | --- |
| 本轮设计 | `docs/design.md` 追加迭代 3 章节 | `feat: add design docs` |
| M1 | V5 迁移、`expense_request` 实体 / 仓储、费用申请状态机 API（创建 / 更新草稿 / 提交 / 批准 / 驳回 / 作废 / 支付核销）、余额服务接入调整后预算与占用 / 已发生、审计日志、对账 / 首页口径统一 | `feat: expense request workflow with occupancy` |
| M2 | 余额组件（BalancePanel）、余额不足 Dialog 与两补救路径跳转预填、审批页 Alert 与两入口、硬拦截开关 API / 页面开关、调整申请预填与权限扩展 | `feat: insufficient balance soft alert and remediation paths` |
| M3 | `balance_lock` 并发行锁串行化（独立事务 `INSERT IGNORE` + `SELECT ... FOR UPDATE`）与并发验证、余额下钻 API 与 Drawer | `feat: concurrency lock and balance drilldown` |

每个里程碑执行容器内 `mvn test` 与前端 `npm ci && npm run build`，提交并推送 `main`。

### 14.13 迭代 3 假设

1. 全局余额口径按工单与 14.1 公式执行：调整后预算 = 有效版本（最大 version 且已批准 / 已冻结）公司承担基线 + Σ 已批准调整 delta；占用 = `提交待审` + `审批通过占用`；已发生 = `已支付核销`；可用 = 调整后预算 − 占用 − 已发生；客户承担预算仅展示。
2. 费用申请状态与流转：`草稿 → 提交待审 → 审批通过占用 → 已支付核销`；`提交待审 → 已驳回`；`草稿 / 提交待审 / 审批通过占用 → 已作废`；已驳回 / 已作废 / 已支付核销为终态；被驳回后需重新发起新申请，不提供驳回后再次提交。
3. 不设冗余余额字段 / 缓存，占用与已发生由 `expense_request` 状态实时聚合；`/api/balances`、`/api/projects/{projectId}/balances`、下钻、审批详情、对账视图 / CSV、首页可用余额合计统一同一口径（无 5 分钟以上缓存或滞后）。
4. 工单表结构未列的 `approver`、`paid_by`、`approval_remark` 作为设计补充字段，用于审批 / 核销 / 作废回显与审计；`approval_remark` 保存流程意见（驳回必填 1–500 字，其余动作可选），`remark` 保持申请备注语义。
5. `dept` 必填，前端默认预填所选科目的 `owner_dept`（归口部门）并可修改；`applicant` 由服务端取当前登录用户写入，不接受请求体传入。
6. 余额不足判定在锁内以「提交前可用余额」计算：`gap = max(0, amount − available)`；软模式写入 `insufficient_flag = gap > 0 ? 1 : 0` 并进入 `提交待审`（占用立即增加，可用余额可能为负并按 12.4 展示「已超支 ¥X」）；硬拦截开启且 `gap > 0` 时返回 409 `BALANCE_INSUFFICIENT`，申请保持草稿且不写提交审计。
7. `insufficient_flag` 为提交时点快照标记，后续不自动清除；审批页 Alert 在 `insufficientFlag=true` 或实时 `gap > 0` 时展示；详情 / 审批缺口按 `availableExcludingSelf = available + (本申请处于提交待审或审批通过占用 ? amount : 0)` 计算，避免把本申请自身占用重复计为缺口（演示中提交 60,000 后：当前可用 −10,000，Alert 可用余额（不含本申请）50,000、缺口 10,000）。
8. 硬拦截开关：`balance.hard_block_enabled` 由 `app_config` 存储 `'true'/'false'`，读取时忽略大小写与首尾空格，缺失 / 非法默认 `false`；读取接口对所有登录角色开放，切换仅 ADMIN；也允许演示通过直接改库切换；开关变更写 `audit_log`（`CONFIG_UPDATE`）。
9. 并发控制仅针对同项目 + 同科目：提交、批准、驳回、作废、支付核销事务均走 `balance_lock` 行锁（独立事务 `INSERT IGNORE` 保证行存在后，业务事务 `SELECT ... FOR UPDATE`，锁内重读申请状态并重算余额；状态非预期返回 409）；跨科目不互斥；调整审批改变调整后预算不持有 `balance_lock`，余额在锁内按最新已提交数据实时计算。
10. 权限矩阵按 14.7.2 执行：费用申请 / 提交 / 作废为 ADMIN、APPLICANT（仅本人）；批准 / 驳回 / 支付核销为 ADMIN、FIN_LEAD；审批页与详情查看含 AUDITOR 只读；FINANCE、PM、PMO 无费用申请权限。
11. 为落地 BR-03-3「跳转迭代 2 表单并预填项目 / 科目」，将调整申请路由及调整创建 / 提交 / 列表 / 详情 / 表单基线接口权限扩展至 APPLICANT、FIN_LEAD（菜单显隐与调整审批权限不变）；预填 query 约定为科目调剂 `tab=科目调剂&projectId&toSubjectCode`、预算变更 `tab=预算变更&projectId&subjectCode`；科目调剂将当前不足科目预填为「转入科目」；不自动预填金额与原因。
12. 硬拦截开关开启时，余额不足 Dialog 隐藏「暂不处理，继续提交」，仅保留「科目调剂」「预算变更」与「取消」；审批页 Alert 的两个路径链接不受硬拦截开关影响，始终展示。
13. 金额合法性：`amount > 0`、最多两位小数、整数位不超过 12 位；全链路 `BigDecimal` 两位小数 `HALF_UP`；非法金额 400 `EXPENSE_AMOUNT_INVALID`。
14. 无有效预算版本的项目余额按 0 返回（不报 409）；费用提交按不足处理（软模式标记 / 硬拦截拒绝）；R27999 不参与本迭代演示流程；费用申请不做项目状态限制的前端硬拦（提交页项目下拉沿用状态 ≥ 立项完成的可选口径，与调整申请页一致）。
15. 支付核销仅为状态流转（记录 `paid_at` / `paid_by` / 审计），不对接真实支付或财务外部系统；不新增费用申请 / 预算种子数据（BR-01-5）；草稿不占余额；`balance_lock` 行按需创建。
16. 对账视图与首页统计仅统一余额口径，不新增报表页面 / 导出格式（沿用迭代 2 CSV 列结构，占用 / 已发生数值接入实时费用数据）。
