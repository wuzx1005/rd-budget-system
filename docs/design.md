# 研发项目预算管理系统 · 系统设计

> 文档性质：系统总设计（逐迭代累积）。本文件由各迭代设计步骤持续追加章节，当前包含「迭代 1」。

| 项目 | 内容 |
| --- | --- |
| 系统名称 | 研发项目预算管理系统（IPD 全周期 · 科目余额管控） |
| 仓库 | `rd-budget-system` |
| 主分支 | `main` |
| 当前迭代 | 迭代 1：工程骨架 + 登录/RBAC + 项目主数据 + 科目字典 + 预算基线（FR-01） |
| 金额规范 | 人民币元，`DECIMAL(14,2)`，页面两位小数 + 千分位 |
| 时间规范 | 后端 `Asia/Shanghai`；接口日期 `yyyy-MM-dd`，时间 ISO-8601 |

---

## 1. 概述与迭代路线

研发项目预算管理系统覆盖 IPD 全生命周期（KO → TR4 → T0 → TR5 → 维护），按「科目 × 阶段 × 月份 × 承担方」管理预算基线、预算调整、费用申请与余额管控。

迭代路线（4 轮）：

| 迭代 | 范围 |
| --- | --- |
| 迭代 1（本轮） | 工程骨架、Docker Compose、Flyway V1、登录/JWT/RBAC、项目主数据、科目字典、预算基线录入→会审→冻结（FR-01）、余额计算服务基础、配置与审计日志 |
| 迭代 2 | 预算调整留痕（科目间调拨、版本对比） |
| 迭代 3 | 费用申请与占用/已发生余额联动 |
| 迭代 4 | 报表、结算、执行率监控 |

本轮**不做**：预算调整、费用申请、报表、结算、任何外部系统对接。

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
| `entity` | 6 张表的实体 |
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
| 预算会审 · 批准/退回 | ✓ | — | ✓ | — | — | — | — |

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
│       │   └── db/migration/V1__init.sql   # DDL + 种子数据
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

project 1 ──── * budget_baseline * ──── 1 subject
   (project_id)      (project_id, version, subject_code, phase, month, bear_party)

app_config（独立键值配置）
audit_log（独立审计日志，entity_id 弱引用业务对象）
```

### 4.2 表结构（Flyway `V1__init.sql`）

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
| project_level | VARCHAR(20) | NULL | TR3 / TR4 等 |
| customer | VARCHAR(100) | NULL | 客户 |
| customer_grade | VARCHAR(10) | NULL | 客户等级 |
| charter_date | DATE | NULL | 立项日期 |
| current_node | VARCHAR(20) | NULL | 当前节点：KO/TR4/T0/TR5/维护 |
| ewp_date | DATE | NULL | EWP 日期 |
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

**预算状态机**（版本内所有行同状态）：

```
           提交会审                批准
  草稿 ───────────────► 会审中 ───────────────► 已批准
    ▲                     │
    └──────── 退回 ────────┘                 （新版本批准后，旧已批准版本 → 已冻结）
```

- `草稿`：可编辑金额；不计入余额。
- `会审中`：不可编辑；不计入余额。
- `已批准`：生效，计入余额；内容不可修改。
- `已冻结`：历史已批准版本，被更新版本取代后归档；仍参与「有效版本」计算的历史查询，但有效版本取最大版本。
- 有效版本 = 项目下 `version` 最大且 `status IN ('已批准','已冻结')` 的版本；首次批准即形成 `V1.0`。

**阶段**（4 个）：`KO-TR4`、`TR4-T0`、`T0-TR5`、`TR5-维护`（维护期按 3 个自然月录入）。演示用例覆盖其中 3 个阶段。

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

退回意见不新增字段：写入 `audit_log`（`BUDGET_RETURN`，detail_json 含 remark），版本查询接口联查最近一次退回备注返回给前端。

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
| 16 | POST | `/api/budget-versions/{id}/return` | 退回草稿 | ADMIN, FIN_LEAD |
| 17 | GET | `/api/balances` | 单科目余额 | 全部登录角色 |
| 18 | GET | `/api/projects/{projectId}/balances` | 项目各科目余额列表 | 全部登录角色 |
| 19 | GET | `/api/dashboard/summary` | 首页卡片 | 全部登录角色 |
| 20 | GET | `/api/health` | 健康检查（容器探针） | 匿名 |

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
    "platform": "Android", "projectLevel": "TR4", "customer": "华为",
    "customerGrade": "A", "charterDate": "2026-01-15", "currentNode": "TR4",
    "ewpDate": "2026-12-31", "status": "立项完成",
    "createdAt": "2026-01-15T10:00:00", "updatedAt": "2026-01-15T10:00:00"
  }],
  "total": 2, "page": 1, "size": 10
}
```

#### 4. GET /api/projects/{projectId}

响应 200：单个项目对象（字段同上）。不存在 → 404 `PROJECT_NOT_FOUND`。

#### 5. POST /api/projects

请求（`projectId`、`projectName`、`status` 必填）：

```json
{
  "projectId": "R27002", "projectName": "R27002 新项目", "platform": "Android",
  "projectLevel": "TR4", "customer": "客户A", "customerGrade": "B",
  "charterDate": "2026-03-01", "currentNode": "KO", "ewpDate": "2027-03-01",
  "status": "立项完成"
}
```

响应 201：项目对象。重复编号 → 409 `PROJECT_EXISTS`；status 非法 → 400 `VALIDATION_ERROR`。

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

> 版本的 `id` 取该版本任意一行（通常 `MIN(budget_id)`）作为版本聚合标识；明细行本身仍以 budget_id 标识。

#### 11. POST /api/projects/{projectId}/budget-versions

无请求体。行为：校验项目状态 ≥ 立项完成；校验无未完成版本；`version = 项目最大版本 + 1`；若存在有效版本，复制其全部明细为草稿（`source='SNAPSHOT'`，`amount` 原值，`approved_by/at` 置空）；否则不生成明细。

响应 201：版本对象（同 #10 的 item）。错误：400 `PROJECT_NOT_INITIATED`「项目未立项」；409 `OPEN_VERSION_EXISTS`「存在未完成的预算版本」。

#### 12. GET /api/budget-versions/{id}

`{id}` 为版本聚合 id（任意 budget_id）。响应 200：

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

请求：`{ "remark": "退回原因" }`（必填）。行为：`会审中 → 草稿`。响应 200：版本对象；写 `BUDGET_RETURN`，remark 进入 `lastReturnRemark` 回读。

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
{ "projectCount": 2, "approvedBudgetTotal": 1250000.00 }
```

`projectCount` 为项目总数；`approvedBudgetTotal` 为所有项目有效版本明细金额合计。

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

**首页**：两张卡片——项目数、已批准预算合计（`GET /api/dashboard/summary`），金额千分位两位小数。

**项目列表**：关键词/状态筛选 + 分页表格；列：项目编号、名称、平台、等级、客户、状态、立项日期、操作（详情/编辑/删除，按角色显示）；「新建项目」按钮仅 ADMIN/PMO 可见。

**项目表单**：新建/编辑共用；项目编号创建后只读；状态使用下拉；日期选择器；必填校验。

**项目详情**：基本信息卡片 + 预算版本列表（版本、状态、合计、批准人/时间）+ 各科目余额表（baseline/occupied/incurred/available）。

**预算录入**：
1. 工具栏：项目下拉（仅状态 ≥ 立项完成可选；含未立项项目时禁选并提示「项目未立项」）、版本下拉、月份选择（`yyyy-MM`）、承担方下拉；
2. 无草稿版本时显示「新建版本」按钮（调用 #11；失败提示 409/400 信息）；
3. 明细表格：行 = 全部启用科目（14 行），列 = 4 个阶段 + 行合计；单元格为 `el-input-number`（min=0，precision=2，初始为空），显示两位小数；
4. 样机（SAMPLE）、手板（TOOL_PROTO）行显示参考数量提示（样机 27/235/276/247 台，手板 26/38/22 台；仅提示，不写库）；
5. 「保存」按当前月份×承担方调用 #13（整片替换）；「提交会审」调用 #14，成功后版本置为会审中并禁用编辑；
6. 已批准/会审中版本只读（展示金额）。

**预算会审**：状态筛选表格（项目、版本、状态、金额合计、行数、创建/批准信息）；行点击打开明细抽屉：明细表 + 合计 + 批准/退回操作（FIN_LEAD/ADMIN 可见；退回必须填备注）；AUDITOR 只读。

**科目字典**：表格展示 14 个科目（编码、名称、大类、归口、可控、状态）；启停开关仅 ADMIN 可操作，切换即调用 #9。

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
- Flyway 在 backend 启动时自动执行 `V1__init.sql`（`spring.flyway.enabled=true`，`spring.jpa.hibernate.ddl-auto=none`）。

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

## 8. 种子数据（Flyway V1）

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

| project_id | 名称 | 平台 | 等级 | 客户/等级 | charter_date | current_node | ewp_date | status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| R27001 | R27001 智能终端研发项目 | Android | TR4 | 华为 / A | 2026-01-15 | TR4 | 2026-12-31 | 立项完成 |
| R27999 | R27999 预研项目 | Linux | TR3 | — | — | 未立项 | — | 未立项 |

R27001 用于 AC-01-2 / AC-01-3 演示；R27999 用于 AC-01-1「项目未立项」演示。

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

1. 工程骨架、Docker Compose、Flyway V1；
2. 登录 / JWT / RBAC（7 角色、角色菜单）；
3. 项目主数据 CRUD；
4. 科目字典（种子 + 启停维护）；
5. 预算基线：四维录入、防重、草稿→会审中→已批准、版本快照与冻结；
6. 余额服务：单科目与项目科目列表（占用/已发生为 0）；
7. `app_config`、`audit_log`（登录、保存、提交会审、批准、退回）；
8. 首页卡片、演示文档与 README（账号/端口）。

### 9.2 AC 映射

| AC | 设计落点 | 验证方式 |
| --- | --- | --- |
| AC-01-1 R27999 录入被拒 | #11 校验项目状态，400「项目未立项」 | 对 R27999 新建版本 → 提示 |
| AC-01-2 R27001 4 科目×3 阶段保存成功 | #13 切片保存；唯一键保证无重复 | 录入 2026-01/公司承担 下 4 科目 × 3 阶段 |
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

各里程碑执行 `mvn test`（无本机 Maven 时用容器）与 `npm ci && npm run build`。

---

## 10. 假设与待确认（本轮）

1. 工单附录 A 未逐项给出科目「大类 / 归口 / 是否可控」，按 8.2 表设计，验收时说明。
2. `version` 以整型存储、界面展示 `V{n}.0`（首次批准即 V1.0，修正版本依次 V2.0…）。
3. 退回意见不新增字段，写入 `audit_log` 并由接口回读 `lastReturnRemark`。
4. 阶段定义 4 个（含「TR5-维护」按 3 个自然月），演示 AC-01-2 覆盖其中 3 个。
5. 样机/手板参考数量仅作录入提示展示，不落库、不参与计算。
6. 演示项目名称、客户等为演示数据，非真实业务数据。
7. 项目删除仅 ADMIN 且项目下无预算版本时允许。
8. JWT 有效期 8 小时；`JWT_SECRET` 通过环境变量注入（compose 中为开发默认值）。
9. 版本聚合 id 使用该版本 `MIN(budget_id)`，明细行仍以 `budget_id` 标识。

---

## 11. 后续迭代预留

- 余额服务接口形态（baseline/occupied/incurred/available）已预留，迭代 3 接入费用申请后 occupied/incurred 将有值；
- `app_config` 中 `balance.hard_block_enabled` 为余额硬管控开关，迭代 3 生效；
- `adjust.subject_transfer_cap_ratio` 供迭代 2 科目调拨上限使用；
- 预算版本全量快照机制支持迭代 2 的版本对比与调整留痕；
- `audit_log` 为后续审计报表提供数据基础。
