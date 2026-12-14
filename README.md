# rd-budget-system

研发项目预算管理系统（IPD 全周期 · 科目余额管控）。迭代 1 交付：登录与角色菜单、项目主数据、科目字典、预算基线的四维度录入与会审（版本快照/冻结）、科目余额查询、首页概览。

## 一键启动

```bash
docker compose up -d --build
```

| 服务 | 地址 | 说明 |
| --- | --- | --- |
| 前端 | http://localhost:8080 | nginx 托管 SPA，`/api` 反向代理到后端 |
| 后端 | http://localhost:8081 | Spring Boot 3，健康检查 `GET /api/health` |
| MySQL | localhost:33061 | 库 `rd_budget`，Flyway 启动时自动建表并写入种子数据 |

首次启动需等待镜像构建与 Flyway 迁移完成（前端容器在 backend 健康后启动）。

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

种子项目：R27001（立项完成，可录入预算）、R27999（未立项，仅能查看）。种子科目 14 个，`SAMPLE`、`TOOL_PROTO` 带参考数量提示。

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

## 验证路径

1. `admin / admin123` 登录，首页展示 4 张概览卡片；
2. 项目管理 → R27001 → 新建预算版本 → 预算录入：两层表头（阶段分组 KO-TR4/TR4-T0/T0-TR5/TR5-维护 → 自然月列）按承担方填写金额并保存；
   项目表单单据字段：项目等级 S/A/B/C、当前节点 Charter/TR3/TR4/TR4a/TR5/TR6/EWP、里程碑日期（立项/TR4/T0/TR5/EWP）；
3. 预算录入页提交会审；用 `finlead / 123456` 登录进入预算会审，查看明细后批准或驳回（驳回意见必填）；
4. 批准后项目详情页的科目余额显示预算额，已占用/已发生为 0，版本状态冻结不可编辑；
5. R27999 在预算录入中不可选，直接访问提示“项目未立项，不能录入预算”；已立项但缺少节点日期的项目提示补充日期、不展示录入表格。

## 目录结构

```
backend/   Spring Boot 3 + JPA + Flyway（db/migration/V1__init.sql 含种子 + V2__project_enums_and_milestone_dates.sql 返工增量）
frontend/  Vue3 + Vite + Element Plus + Pinia
docs/      迭代设计与 UI/UE 基线（design.md）
```

## 配置说明

- 后端通过 `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`、`JWT_SECRET` 环境变量覆盖默认配置；
- 预算余额硬阻断开关 `balance.hard_block_enabled` 默认 `false`（迭代 2 启用）；
- 审计日志记录登录、保存、提交、批准等关键动作。
