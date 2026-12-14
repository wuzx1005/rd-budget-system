# 研发项目预算管理系统 · 系统设计

> 文档性质：系统总设计（逐迭代累积）。本文件由各迭代设计步骤持续追加章节，当前包含「迭代 1」。

| 项目 | 内容 |
| --- | --- |
| 系统名称 | 研发项目预算管理系统（IPD 全周期 · 科目余额管控） |
| 仓库 | `rd-budget-system` |
| 主分支 | `main` |
| 当前迭代 | 迭代 2：预算调整留痕与审计（FR-04） |
| 金额规范 | 人民币元，`DECIMAL(14,2)`，页面两位小数 + 千分位 |
| 时间规范 | 后端 `Asia/Shanghai`；接口日期 `yyyy-MM-dd`，时间 ISO-8601 |

---

## 1. 概述与迭代路线

研发项目预算管理系统覆盖 IPD 全生命周期（KO → TR4 → T0 → TR5 → 维护），按「科目 × 阶段 × 月份 × 承担方」管理预算基线、预算调整、费用申请与余额管控。

迭代路线（4 轮）：

| 迭代 | 范围 |
| --- | --- |
| 迭代 1（已交付） | 工程骨架、Docker Compose、Flyway V1、登录/JWT/RBAC、项目主数据、科目字典、预算基线录入→会审→冻结（FR-01）、余额计算服务基础、配置与审计日志 |
| 迭代 2（本轮） | 预算调整留痕与审计（FR-04）：三类调整、成对守恒、审批生效、审计检索、对账视图 |
| 迭代 3 | 费用申请与占用/已发生余额联动 |
| 迭代 4 | 报表、结算、执行率监控 |

本轮**不做**：费用申请、余额展示（费用申请页三要素组件）、报表、结算、任何外部系统对接。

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
