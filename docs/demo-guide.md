# 演示指引（迭代 1，含返工）

> 前置：`docker compose up -d --build` 完成，浏览器打开 http://localhost:8080。
> 数据库：Flyway 顺序执行 `V1__init.sql`、`V2__project_enums_and_milestone_dates.sql` 与 `V3__project_level_and_customer_grade_enum.sql`（旧库按未执行版本增量迁移）。

## 1. 登录与首页

1. 使用 `admin / admin123` 登录，进入首页；
2. 首页展示 4 张卡片：项目数 2、已批准预算合计 ¥0.00（尚未批准预算）、可用余额合计 ¥0.00、待办数 0（占位）；
3. 左侧菜单包含首页、项目管理、科目字典、预算录入、预算会审；
4. 退出后用 `applicant / 123456` 登录，菜单仅首页与项目管理，访问 `/subjects` 显示 403 页。

## 2. 项目主数据（等级 / 节点 / 里程碑日期）

1. 以 `pmo / 123456` 登录，进入项目管理 → 新建项目，填写编号 R27002、名称与状态「立项完成」；
2. 项目表单下拉：项目等级恰好为 `新平台 / 高难度定制 / 中等难度定制 / 低难度定制 / 纯衍生` 5 项，客户等级恰好为 `S / A / B / C / D` 5 项，当前节点为 `Charter / TR3 / TR4 / TR4a / TR5 / TR6 / EWP`；日期选择器含立项日期、TR4 日期、T0 日期、TR5 日期、EWP 日期；编辑已有项目时旧值/非法值（如历史 `S` 项目等级或 `-` 客户等级）会被重置为空待选，保存非法值由后端返回 400；
3. 列表检索 R27002，进入详情可看到项目等级、当前节点与 TR4/T0/TR5 日期，再编辑修改名称；
4. 列表/详情中种子数据：R27001 项目等级 `新平台`、客户等级 `A`、当前节点 `TR4`、TR4 日期 2026-04-30、T0 日期 2026-07-31、TR5 日期 2026-09-30、EWP 日期 2026-12-31；R27999 项目等级 `中等难度定制`、客户等级 `C`、当前节点「未立项」且里程碑日期为空；
5. 状态为「未立项」时当前节点显示「未立项」；将 R27999 状态改为「立项完成」时节点自动清空，需选择合法节点后才能保存；
6. 以 `admin` 登录可删除 R27002；存在预算版本的项目删除会提示「项目存在预算数据，不能删除」。

> 自测证据：`docs/test-report.md` §3.4 记录本轮 headless Chrome 实际打开登录页与编辑项目页的截图（`evidence/ui-project-edit.png`），两个下拉选项与上述 5+5 项一致。

## 3. 科目字典

1. 以 `admin` 打开科目字典，共 14 个科目；
2. 关闭「快递费」开关，状态保存成功；
3. 打开预算录入，录入选项目中「快递费」不再出现；
4. 重新启用恢复。

## 4. 预算基线录入（两层表头，主流程）

1. 以 `finance / 123456` 进入预算录入；
2. 项目选择 R27001，点击「新建版本」，生成 V1.0 草稿；
3. 工具栏无月份选择器：项目、版本、新建版本、承担方（公司承担/客户承担）；
4. 表格为两层表头：上层 `KO-TR4 / TR4-T0 / T0-TR5 / TR5-维护`，下层为自然月列——KO-TR4 `2026-01~04`、TR4-T0 `2026-05~07`、T0-TR5 `2026-08~09`、TR5-维护 `2026-10~12`（共 12 个月，符合维护 3 个月）；
5. 行 = 14 个启用科目；固定列：科目、参考数量（样机「27/235/276/247 台」、手板「26/38/22 台」提示，其余「—」）；金额格初始为空；
6. 在 KO-TR4 × 2026-01 填人力 50000、样机 120000；在 TR4-T0 × 2026-05 填样机 20000；在 TR5-维护 × 2026-10 填样机 10000；切到「客户承担」在 KO-TR4 × 2026-02 填样机 30000；
7. 表格可横向滚动，左侧「科目/参考数量」列与右侧「行合计」列冻结；底部合计行按月份列汇总并显示总计；
8. 点击「保存」：前端按承担方逐月调用保存接口（每个自然月一个切片），保存后回显所有 (阶段, 月份) 金额；切换承担方切片互不影响；
9. 项目下拉中 R27999 为禁用（未立项）；若把 R27001 的节点日期清空后进入录入页，会提示「项目缺少阶段日期（立项/TR4/T0/TR5/EWP），暂无可录入的月份，请在项目编辑中补充日期」，且不展示录入表格。

## 5. 提交与会审（版本冻结）

1. 草稿版本点击「提交会审」，确认后状态变为会审中，录入框只读；
2. 以 `finlead / 123456` 登录 → 预算会审，筛选会审中，点击行查看明细抽屉（明细含科目/阶段/月份/承担方/金额）；
3. 选择「驳回」并填写原因，版本回到草稿；`finance` 重新打开可看到驳回意见，修改后可再次提交；
4. 再次提交后，`finlead` 在抽屉中点击「批准」，版本变为已批准；
5. 回到项目详情：预算版本列表显示已批准与批准人/时间，科目余额显示有效版本 V1.0 的预算额（样机 = 120000+30000+20000+10000 = 180000），已占用/已发生为 0；
6. 再新建版本 V2.0（自动带入 V1.0 全部明细，包含各阶段×月份明细），两层表格按月份列回显；批准后 V1.0 变为已冻结；
7. 以 `auditor / 123456` 打开预算会审，可查看明细，但无批准/驳回按钮。

## 6. 阶段-月份日历与余额接口（可选）

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
curl -s "http://localhost:8081/api/projects/R27001/phase-months" \
  -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8081/api/balances?projectId=R27001&subjectCode=SAMPLE" \
  -H "Authorization: Bearer $TOKEN"
```

第一段期望返回 4 个阶段分组与 12 个自然月（R27001）；第二段期望返回有效版本号与 `baseline`，`occupied/incurred` 为 0。

## 7. 审计

登录 MySQL 查询 `audit_log`，可看到 `LOGIN`、`BUDGET_SAVE`、`BUDGET_SUBMIT`、`BUDGET_APPROVE`、`BUDGET_RETURN` 等记录（含操作人、IP、时间与精简 JSON）。

---

# 迭代 2 演示指引（预算调整留痕与审计）

> 前置：`docker compose up -d --build` 完成，Flyway 新增执行 `V4__budget_adjustment.sql`（创建 `budget_adjustment` 表与 `adjust.subject_transfer_cap_ratio=0.20` 配置）。以下基于迭代 1 已批准 R27001 预算版本数据。

## 1. 准备基线（R27001：CERT ¥50,000）

1. 以 `finance / 123456` 登录 → 预算录入 → R27001 录入并保存 CERT（认证费）公司承担 ¥50,000 → 提交会审；
2. 以 `finlead / 123456` 登录 → 预算会审 → 批准，使 R27001 具备有效版本（V1.0）。

## 2. 科目调剂（AC-04-1、AC-04-6、BR-04-2/6）

1. `finance` 登录 → 调整申请 → 选择项目 R27001 → 切换「科目调剂」页签；
2. 转出科目选 CERT、转入科目选 SAMPLE，金额输入 `10000`，填写原因；
3. 表单实时预览：转出后 ¥40,000、转入后 +¥10,000、守恒校验 Σdelta=0、调剂上限 ¥10,000（CERT 调整后预算 50,000×20%）；
4. 点击「保存草稿」或「提交申请」→ 生成 2 条配对记录（转出 −¥10,000 / 转入 +¥10,000），配对组号相同，含操作人与时间；
5. 验证 AC-04-6：重新发起 CERT→SAMPLE 金额 `11000` → 前端/后端拒绝并提示「转出金额超出调剂上限 ¥10,000.00」；
6. 提交后以 `finlead / 123456` 登录 → 调整审批 → 打开待审批详情 → 校验守恒提示「Σdelta = 0.00」→ 批准；
7. 批准后对账视图中 CERT 调整累计 −¥10,000、SAMPLE 调整累计 +¥10,000，余额分别随之变化；`auditor / 123456` 在调整审批/审计检索中只读（无批准/驳回按钮）。

## 3. 预算变更（AC-04-3、BR-04-3）

1. `finance` 进入调整申请 → 切换「预算变更」页签 → 选择 SAMPLE，输入变动金额与原因，不填依据单据 → 提交被拒（前后端双校验）；
2. 补填依据单据（如 `CR-2026-001`）后保存草稿并提交；
3. `finlead` 审批驳回时必须填写驳回原因；批准后 delta 计入调整后预算。

## 4. 审计检索（AC-04-4、BR-04-4）

1. `auditor` 或 `finlead` 登录 → 审计检索 → 项目筛选 R27001 → 查询；
2. 时间线按操作时间升序展示，包含类型、前金额、变动、后金额、原因、操作人、操作时间、状态；
3. 支持按科目、操作人、时间段、类型（基线修正/科目调剂/预算变更）、状态过滤；展开行可查看五要素、依据单据、配对组与审批意见；
4. 从对账视图点击某科目「调整累计」可携带项目与科目条件跳转到审计检索。

## 5. 对账视图与 CSV 导出（AC-04-5、BR-04-5）

1. `finance`/`finlead`/`auditor` 登录 → 对账视图 → 选择 R27001；
2. 六列齐全：科目、预算基线（公司承担，附客户承担展示）、调整累计、占用（0）、已发生（0）、余额、差异说明；底部合计行；
3. 调整累计与审计检索明细逐笔可核对；差异说明显示已批准笔数、累计金额与待审批提示（不计入）；
4. 点击「导出 CSV」下载 `reconciliation-R27001-<yyyyMMdd>.csv`，UTF-8 BOM 表头含六列与合计行。

## 6. 无删改通道验证（AC-04-2、BR-04-1）

- 前端：调整申请/调整审批/审计检索/对账视图均无编辑、删除入口；
- 后端：`PUT/DELETE /api/budget-adjustments/{id}` 返回 405 `METHOD_NOT_ALLOWED`（仅提供创建、提交、批准、驳回、查询接口），调整记录业务字段只增不改不删。

## 7. 审计日志

查询 `audit_log` 可看到调整关键动作：`ADJUST_CREATE`、`ADJUST_SUBMIT`、`ADJUST_APPROVE`、`ADJUST_REJECT`（entity_type=`BUDGET_ADJUSTMENT`，含配对组、科目、金额、状态等详情）。

---

# 迭代 3 演示指引（费用申请 + 实时余额 + 余额不足软提示与两条补救路径）

> 前置：`docker compose up -d --build` 完成，Flyway 新增执行 `V5__expense_request.sql`（创建 `expense_request`、`balance_lock` 表，并兜底 `balance.hard_block_enabled=false`）。建议使用全新库或此前未产生费用数据的 R27001。演示账号：`applicant / 123456`（APPLICANT）、`finlead / 123456`（FIN_LEAD）、`admin / admin123`（ADMIN）、`auditor / 123456`（AUDITOR）。

## 1. 准备基线（R27001：SAMPLE 样机 ¥100,000，公司承担）

1. 若系统中尚无 R27001 有效预算版本：以 `finance / 123456` 登录 → 预算录入 → R27001 录入 SAMPLE（样机）公司承担 ¥100,000 → 提交会审；
2. 以 `finlead / 123456` 登录 → 预算会审 → 批准，使 R27001 具备有效版本；
3. 以 `applicant / 123456` 登录 → 费用申请 → 新建申请，选择 R27001 + SAMPLE，页面顶部余额组件应显示 预算额 ¥100,000 / 已占用+已发生 ¥0 / 可用余额 ¥100,000。若此前已有占用/已发生数据，可先作废或另行准备干净科目。

## 2. 提交占用 ¥30,000 与支付核销 ¥20,000（BR-02-4、AC-02-4）

1. `applicant` 新建 R27001 + SAMPLE 申请，金额 `30000`（部门默认带出所选科目归口部门，可修改），保存草稿 → 在列表/详情点击提交（或保存后直接提交）；提交后余额显示占用 ¥30,000、可用 ¥70,000；
2. `finlead` 登录 → 费用审批 → 打开该申请 → 点击「批准」（可选填写审批意见）；批准后状态为 `审批通过占用`，余额仍为 占用 ¥30,000、可用 ¥70,000；
3. `applicant` 再提交一笔 R27001 + SAMPLE 申请，金额 `20000` → `finlead` 批准 → 在审批详情点击「支付核销」（可选填写核销意见）；核销后状态为 `已支付核销`，占用仍为 ¥30,000、已发生 ¥20,000、可用 ¥50,000。

## 3. 实时余额三要素与切换刷新（AC-02-1、AC-02-2、AC-02-3）

1. `applicant` 登录 → 费用申请 → 新建申请，选择 R27001 + SAMPLE：顶部余额组件显示 **预算额 ¥100,000 / 已占用+已发生 ¥50,000 / 可用余额 ¥50,000**；
2. 切换项目或科目，观察余额组件即时刷新、不残留上一选择的数据（加载中有状态提示，失败可重试）；切回 R27001 + SAMPLE 恢复上述数值；
3. `finlead` 打开同项目同科目的申请审批页，顶部余额组件三要素与提交页同一口径显示一致；
4. 点击余额卡片打开余额下钻 Drawer：占用明细含 ¥30,000（审批通过占用），核销明细含 ¥20,000（已支付核销），合计与三要素一致。

## 4. 余额不足软提示与两条补救路径（AC-03-1、AC-03-2、AC-03-3）

1. `applicant` 在提交页选择 R27001 + SAMPLE，输入申请金额 `60000`，点击「提交」；
2. 弹出「科目余额不足」Dialog，显示科目 样机（SAMPLE）、可用余额 ¥50,000、本次申请额 ¥60,000、缺口 **¥10,000**（红色）；
3. 两条补救按钮可见可点：
   - 点击「科目调剂」→ 跳转 `/budgets/adjustments?tab=科目调剂&projectId=R27001&toSubjectCode=SAMPLE`，页面停留在「科目调剂」页签，项目为 R27001，转入科目预填 SAMPLE（当前不足科目）；
   - 点击「预算变更」→ 跳转 `/budgets/adjustments?tab=预算变更&projectId=R27001&subjectCode=SAMPLE`，页面停留在「预算变更」页签，项目为 R27001，科目预填 SAMPLE；
   - 两条路径均不自动预填金额与原因，可返回原申请页重新提交；
4. 回到 Dialog 点击「暂不处理，继续提交」→ 提交成功，状态为 `提交待审`，列表、详情、审批页显示橙色标签 **「余额不足-待补救」**，接口返回 `insufficientFlag=true`；
5. 提交后该申请立即占用 ¥60,000，可用余额变为 −¥10,000；详情页顶部余额组件负数红色并显示 **「已超支 ¥10,000」**，黄色 Alert 显示可用余额（不含本申请）¥50,000、申请额 ¥60,000、缺口 ¥10,000 与两条补救链接。

## 5. 审批页提示与两入口（AC-03-4）

1. `finlead / 123456` 登录 → 费用审批 → 打开该 ¥60,000 申请（状态 `提交待审`）；
2. 顶部余额组件与黄色 Alert 均显示余额不足提示：科目、可用余额（不含本申请）¥50,000、申请额 ¥60,000、缺口 ¥10,000，以及「科目调剂」「预算变更」两个可点击入口（跳转与预填同上）；
3. 审批人可点击「批准」（可选意见）进入 `审批通过占用`；或点击「驳回」，驳回原因必填（留空会被拦截并提示「驳回原因不能为空」）；
4. `auditor / 123456` 登录可进入费用审批查看详情，页面只读、无批准/驳回/支付核销按钮。

## 6. 释放占用与并发提交验证（AC-02-4、AC-02-5）

1. `finlead` 在该 ¥60,000 申请的审批详情点击「驳回」并填写原因（如「预算不足暂缓」）；驳回后状态 `已驳回`，占用释放，余额回到 预算额 ¥100,000 / 已占用+已发生 ¥50,000 / 可用余额 ¥50,000；
2. 并发验证（余额仅够一笔）：在两个浏览器会话（或两个无痕窗口）分别以 `applicant` 登录，都先打开新建申请页选择 R27001 + SAMPLE、金额填 `40000`，然后几乎同时点击提交（各次提交前表单显示可用 ¥50,000、缺口为 0，不弹不足提示）；
3. 提交后刷新费用申请列表与余额：两笔 ¥40,000 申请均成功入账（均为 `提交待审`），占用变为 ¥30,000 + ¥80,000 = ¥110,000，已发生 ¥20,000，可用余额 **−¥30,000**，无丢失更新；后落入的一笔带「余额不足-待补救」标签（具体哪一笔取决于提交先后，列表应有且仅有一笔被标记不足，另一笔足额提交）；
4. 可点击余额下钻核对两笔 ¥40,000 占用明细与合计；随后可将这两笔作废（`applicant`）或驳回（`finlead`）释放占用。

## 7. 切换硬拦截开关（AC-03-5、BR-03-5）

1. 默认 `balance.hard_block_enabled=false`（软提示模式）；可先确认：`GET /api/configs/balance-hard-block` 返回 `enabled=false`；
2. 以 `admin / admin123` 登录 → 费用申请 → 新建申请页顶部（仅在 ADMIN 可见）打开「硬拦截」开关，或调用 `PUT /api/configs/balance-hard-block` body `{"enabled":true}`；
3. `applicant` 在 R27001 + SAMPLE 输入金额 `60000`（若此时可用余额为 ¥50,000，则缺口 ¥10,000）并点击提交：不足 Dialog 中 **不再显示「暂不处理，继续提交」**，仅保留「科目调剂」「预算变更」「取消」；若直接调用 `POST /api/expense-requests/{id}/submit` 返回 HTTP 409 `BALANCE_INSUFFICIENT`（消息含缺口金额），申请保持 `草稿` 且不写提交审计；
4. `admin` 关闭开关（页面开关或 `PUT /api/configs/balance-hard-block` body `{"enabled":false}`），申请可再次按软提示模式提交成功并标记「余额不足-待补救」。

## 8. 审计日志与接口核对

- 审计：查询 `audit_log` 可见 `EXPENSE_CREATE`、`EXPENSE_UPDATE`、`EXPENSE_SUBMIT`、`EXPENSE_APPROVE`、`EXPENSE_REJECT`、`EXPENSE_VOID`、`EXPENSE_PAY` 以及开关变更 `CONFIG_UPDATE`（entity_type=`APP_CONFIG`），含申请人、金额、缺口、状态等详情；
- 余额接口：

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"applicant","password":"123456"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
curl -s "http://localhost:8081/api/balances?projectId=R27001&subjectCode=SAMPLE" -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8081/api/balances/drilldown?projectId=R27001&subjectCode=SAMPLE" -H "Authorization: Bearer $TOKEN"
```

- 口径核对：调整后预算 = 有效版本（已批准/已冻结）公司承担基线 + Σ已批准调整 delta；占用 = Σ（`提交待审` + `审批通过占用`）；已发生 = Σ（`已支付核销`）；可用 = 调整后预算 − 占用 − 已发生；客户承担仅展示。

---

# 迭代 4 演示指引（四维报表 + Excel 导出 + EWP 结算与锁定，FR-05 + 全量回归）

> 前置：`docker compose up -d --build` 完成，Flyway 追加执行 `V6__settlement.sql`（`settlement` 表、项目状态扩展、`report.execution_rate_threshold=1.00`）。建议使用全新数据库或此前未产生 R27001 费用/结算数据的演示库。以下脚本以 `bash` + `curl` + `python3` 编写，`BASE=http://localhost:8081`；页面入口为 http://localhost:8080。

## 1. 启动与迁移确认

```bash
docker compose up -d --build
docker compose ps
docker compose logs backend | grep -i flyway
# 预期包含 "Migrating schema `rd_budget` to version 6 - settlement"

docker compose exec -T mysql mysql -uroot -proot123 rd_budget -e \
  "SHOW TABLES LIKE 'settlement'; SHOW INDEX FROM settlement; SELECT config_key, config_value FROM app_config WHERE config_key='report.execution_rate_threshold';"
```

## 2. 一键复现脚本（基线、费用、报表、导出、120% 高亮）

```bash
BASE=http://localhost:8081
login() {
  curl -s -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" |
    python3 -c 'import sys,json; print(json.load(sys.stdin)["token"])'
}
ADMIN=$(login admin admin123)
FINANCE=$(login finance 123456)
FINLEAD=$(login finlead 123456)
APPLICANT=$(login applicant 123456)
PMO=$(login pmo 123456)

# 2.1 准备 R27001 有效预算：SAMPLE ¥100,000、TOOL_PROTO ¥10,000（公司承担，KO-TR4，2026-01）
VID=$(curl -s -X POST "$BASE/api/projects/R27001/budget-versions" \
  -H "Authorization: Bearer $FINANCE" |
  python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')
curl -s -X PUT "$BASE/api/budget-versions/$VID/lines" \
  -H "Authorization: Bearer $FINANCE" -H 'Content-Type: application/json' \
  -d '{"month":"2026-01","bearParty":"公司承担","entries":[{"subjectCode":"SAMPLE","phase":"KO-TR4","amount":100000},{"subjectCode":"TOOL_PROTO","phase":"KO-TR4","amount":10000}]}' > /dev/null
curl -s -X POST "$BASE/api/budget-versions/$VID/submit" -H "Authorization: Bearer $FINANCE" > /dev/null
curl -s -X POST "$BASE/api/budget-versions/$VID/approve" \
  -H "Authorization: Bearer $FINLEAD" -H 'Content-Type: application/json' -d '{}' > /dev/null

# 2.2 准备费用数据（SAMPLE 占用 ¥30,000 + 已发生 ¥20,000；TOOL_PROTO 已发生 ¥12,000 构造 120%）
expense_flow() { # project subject amount pay|nopay
  RID=$(curl -s -X POST "$BASE/api/expense-requests" \
    -H "Authorization: Bearer $APPLICANT" -H 'Content-Type: application/json' \
    -d "{\"projectId\":\"$1\",\"subjectCode\":\"$2\",\"amount\":$3,\"dept\":\"研发部\",\"remark\":\"iter4-demo\"}" |
    python3 -c 'import sys,json; print(json.load(sys.stdin)["requestId"])')
  curl -s -X POST "$BASE/api/expense-requests/$RID/submit" -H "Authorization: Bearer $APPLICANT" > /dev/null
  curl -s -X POST "$BASE/api/expense-requests/$RID/approve" \
    -H "Authorization: Bearer $FINLEAD" -H 'Content-Type: application/json' -d '{}' > /dev/null
  if [ "$4" = "pay" ]; then
    curl -s -X POST "$BASE/api/expense-requests/$RID/pay" \
      -H "Authorization: Bearer $FINLEAD" -H 'Content-Type: application/json' -d '{}' > /dev/null
  fi
  echo "$RID"
}
expense_flow R27001 SAMPLE 30000 nopay     # 提交 + 批准，保持占用 ¥30,000
expense_flow R27001 SAMPLE 20000 pay       # 提交 + 批准 + 支付核销，已发生 ¥20,000
expense_flow R27001 TOOL_PROTO 12000 pay   # 基线 ¥10,000 核销 ¥12,000 → 执行率 120%

# 2.3 AC-05-1：R27001 + SAMPLE 筛选（预期预算额 100000、占用 30000、已发生 20000、可用 50000、执行率 0.2000）
curl -s "$BASE/api/reports/budget-execution?projectId=R27001&subjectCode=SAMPLE" \
  -H "Authorization: Bearer $ADMIN" | python3 -m json.tool

# 2.4 AC-05-3：R27001 + TOOL_PROTO（预期 executionRate=1.2000、highlight=true、overBudgetSubjectCount=1）
curl -s "$BASE/api/reports/budget-execution?projectId=R27001&subjectCode=TOOL_PROTO" \
  -H "Authorization: Bearer $ADMIN" | python3 -m json.tool

# 2.5 AC-05-2：导出 Excel（响应头为 xlsx 附件 + 时间戳文件名）
curl -sS -D /tmp/budget-report.headers -o /tmp/budget-execution-report.xlsx \
  "$BASE/api/reports/budget-execution/export?projectId=R27001&subjectCode=TOOL_PROTO" \
  -H "Authorization: Bearer $ADMIN"
grep -iE 'content-type|content-disposition' /tmp/budget-report.headers
ls -l /tmp/budget-execution-report.xlsx
```

页面核对（任意登录角色，如 `admin / admin123`）：

1. 菜单「执行报表」→ `/reports/execution`，筛选项目 R27001 + 科目 SAMPLE → 表格仅 1 行，预算额 ¥100,000.00、调整累计 ¥0.00、调整后预算 ¥100,000.00、占用 ¥30,000.00、已发生 ¥20,000.00、可用余额 ¥50,000.00、执行率 20.00%、超支标记「否」；
2. 切换科目 TOOL_PROTO → 执行率 120.00%、超支标记「是」，该行高亮底色 `#E6A23C`（浅色背景 + 左侧色条），顶部「超支科目数」卡片为 1；
3. 筛选阶段 `KO-TR4`、月份 `2026-01` 可组合查询，页面提示「阶段 / 月份仅作用于预算基线」；非法月份或阶段由接口返回 400；
4. 点击「导出 Excel」下载 `budget-execution-report-yyyyMMdd-HHmmss.xlsx`：表头 12 列与页面一致（项目编号、项目名称、科目编码、科目名称、预算额、调整累计、调整后预算、占用、已发生、可用余额、执行率、超支标记），金额千分位两位小数（`#,##0.00`），执行率 `120.00%`，超支行整行填充 `#E6A23C`，下方含合计行、超支科目数、执行率阈值。

## 3. EWP 结算、结算锁定与重开审计（AC-05-4、AC-05-5）

```bash
# 3.1 将 R27001 当前节点设为 EWP（使用 ADMIN 或 PMO）
curl -s -X PUT "$BASE/api/projects/R27001" \
  -H "Authorization: Bearer $PMO" -H 'Content-Type: application/json' \
  -d '{"projectName":"R27001 智能终端研发项目","platform":"Android","projectLevel":"中等难度定制","customer":"华为","customerGrade":"A","charterDate":"2026-01-15","tr4Date":"2026-04-30","t0Date":"2026-07-31","tr5Date":"2026-09-30","ewpDate":"2026-12-31","currentNode":"EWP","status":"立项完成"}' > /dev/null

# 3.2 PMO 标记待结算（进入预算锁定）；非 EWP 项目会返回 409 EWP_REQUIRED
curl -s -X POST "$BASE/api/projects/R27001/mark-pending-settlement" \
  -H "Authorization: Bearer $PMO" | python3 -m json.tool

# 3.3 锁定验证：预算版本 / 调整 / 项目编辑写接口均返回 409 SETTLEMENT_LOCKED「项目已锁定结算，需先重开结算」
curl -s -w '\nHTTP %{http_code}\n' -X POST "$BASE/api/projects/R27001/budget-versions" \
  -H "Authorization: Bearer $FINANCE"
curl -s -w '\nHTTP %{http_code}\n' -X POST "$BASE/api/budget-adjustments" \
  -H "Authorization: Bearer $FINANCE" -H 'Content-Type: application/json' \
  -d '{"projectId":"R27001","adjustType":"预算变更","subjectCode":"SAMPLE","delta":1000,"reason":"锁定验证","evidenceDoc":"EV-LOCK"}'
curl -s -w '\nHTTP %{http_code}\n' -X PUT "$BASE/api/projects/R27001" \
  -H "Authorization: Bearer $PMO" -H 'Content-Type: application/json' \
  -d '{"projectName":"R27001 智能终端研发项目","platform":"Android","projectLevel":"中等难度定制","customer":"华为","customerGrade":"A","charterDate":"2026-01-15","tr4Date":"2026-04-30","t0Date":"2026-07-31","tr5Date":"2026-09-30","ewpDate":"2026-12-31","currentNode":"EWP","status":"立项完成"}'

# 3.4 PMO 生成结算单（201）：budget_total=110000、adjustment_total=0、actual_total=32000、balance=78000；details 覆盖 14 个科目
SETTLE_ID=$(curl -s -X POST "$BASE/api/projects/R27001/settlements" \
  -H "Authorization: Bearer $PMO" |
  python3 -c 'import sys,json; d=json.load(sys.stdin); print(d["settlementId"]); import sys as s; s.stderr.write("details="+str(len(d["details"]))+" budget="+str(d["budgetTotal"])+" actual="+str(d["actualTotal"])+" balance="+str(d["balance"])+" status="+d["projectStatus"]+" effective="+str(d["effective"])+"\n")')

# 3.5 结算单列表 / 详情 / 只读方法校验（PUT/PATCH/DELETE → 405 METHOD_NOT_ALLOWED）
curl -s "$BASE/api/settlements?projectId=R27001&page=1&size=10" -H "Authorization: Bearer $PMO" | python3 -m json.tool
curl -s "$BASE/api/settlements/$SETTLE_ID" -H "Authorization: Bearer $PMO" | python3 -m json.tool
curl -s -w '\nHTTP %{http_code}\n' -X DELETE "$BASE/api/settlements/$SETTLE_ID" -H "Authorization: Bearer $PMO"

# 3.6 PMO 重开结算：项目恢复 status=进行中，结算行保留且 effective=false，审计 SETTLEMENT_REOPEN 含 remark
curl -s -X POST "$BASE/api/settlements/$SETTLE_ID/reopen" \
  -H "Authorization: Bearer $PMO" -H 'Content-Type: application/json' \
  -d '{"remark":"演示重开：补充结算材料"}' | python3 -m json.tool
```

页面核对（`pmo / 123456` 或 `admin / admin123`）：

1. 菜单「EWP 结算」→ `/settlements`，上方 EWP 项目列表显示 R27001（当前节点 EWP、状态待结算/已结算），点击「标记待结算」→ 确认后项目状态为「待结算」；
2. 点击「生成结算单」→ 确认后弹出结算单明细 Drawer，展示预算总额 ¥110,000.00、调整累计 ¥0.00、调整后预算 ¥110,000.00、实际发生 ¥32,000.00、结余 ¥78,000.00，明细表列出全部 14 个科目（含占用补充列，不参与结余）；
3. 结算后（项目「已结算」）尝试在「预算录入」保存或在「调整申请」提交新调整，接口返回 409 `SETTLEMENT_LOCKED` 与提示「项目已锁定结算，需先重开结算」；项目编辑页状态只读并提示到 EWP 结算页重开；
4. 在结算记录列表点击「查看明细」核对只读详情，页面没有编辑/删除入口；点击「重开结算」填写说明并确认 → 成功提示「已重开结算，项目状态恢复为进行中」，记录生效状态变为「已重开」，项目状态恢复「进行中」；
5. 其他角色（如 `finance`）访问 `/settlements` 无菜单入口，直接访问路由显示无权限；直接调用结算接口返回 403 `FORBIDDEN`。

审计核对：

```bash
docker compose exec -T mysql mysql -uroot -proot123 rd_budget -e \
  "SELECT action, entity_type, entity_id, operator, detail_json, created_at FROM audit_log WHERE action IN ('SETTLEMENT_PENDING','SETTLEMENT_CREATE','SETTLEMENT_REOPEN') ORDER BY id DESC;"
```

## 4. FR-01~FR-04 回归抽查（重开后）

```bash
# FR-02/03：实时余额与不足软提示（SAMPLE 可用 ¥50,000；申请 ¥60,000 提交后标记余额不足，再作废释放）
curl -s "$BASE/api/balances?projectId=R27001&subjectCode=SAMPLE" -H "Authorization: Bearer $APPLICANT" | python3 -m json.tool
INS_ID=$(curl -s -X POST "$BASE/api/expense-requests" \
  -H "Authorization: Bearer $APPLICANT" -H 'Content-Type: application/json' \
  -d '{"projectId":"R27001","subjectCode":"SAMPLE","amount":60000,"dept":"研发部","remark":"soft-check"}' |
  python3 -c 'import sys,json; print(json.load(sys.stdin)["requestId"])')
curl -s -X POST "$BASE/api/expense-requests/$INS_ID/submit" -H "Authorization: Bearer $APPLICANT" | python3 -m json.tool
curl -s -X POST "$BASE/api/expense-requests/$INS_ID/void" \
  -H "Authorization: Bearer $APPLICANT" -H 'Content-Type: application/json' -d '{"remark":"回归释放占用"}' > /dev/null

# FR-01：重开后新建预算版本可保存；重复维度被拦截 400 DUPLICATE_DIMENSION
NEW_VID=$(curl -s -X POST "$BASE/api/projects/R27001/budget-versions" \
  -H "Authorization: Bearer $FINANCE" |
  python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')
curl -s -w '\nHTTP %{http_code}\n' -X PUT "$BASE/api/budget-versions/$NEW_VID/lines" \
  -H "Authorization: Bearer $FINANCE" -H 'Content-Type: application/json' \
  -d '{"month":"2026-02","bearParty":"公司承担","entries":[{"subjectCode":"TRAVEL","phase":"KO-TR4","amount":100},{"subjectCode":"TRAVEL","phase":"KO-TR4","amount":200}]}'

# FR-04：重开后调整恢复可用；预算变更批准后调整累计生效，审计检索可见
ADJ_ID=$(curl -s -X POST "$BASE/api/budget-adjustments" \
  -H "Authorization: Bearer $FINANCE" -H 'Content-Type: application/json' \
  -d '{"projectId":"R27001","adjustType":"预算变更","subjectCode":"SAMPLE","delta":1000,"reason":"重开后补充样机费","evidenceDoc":"EV-DEMO-4"}' |
  python3 -c 'import sys,json; print(json.load(sys.stdin)["records"][0]["adjustId"])')
curl -s -X POST "$BASE/api/budget-adjustments/$ADJ_ID/submit" -H "Authorization: Bearer $FINANCE" > /dev/null
curl -s -X POST "$BASE/api/budget-adjustments/$ADJ_ID/approve" \
  -H "Authorization: Bearer $FINLEAD" -H 'Content-Type: application/json' -d '{"remark":"同意"}' > /dev/null
curl -s "$BASE/api/budget-adjustments?projectId=R27001&adjustType=预算变更" \
  -H "Authorization: Bearer $AUDITOR" | python3 -m json.tool
curl -s "$BASE/api/projects/R27001/reconciliation" -H "Authorization: Bearer $AUDITOR" | python3 -m json.tool
curl -s -o /tmp/reconciliation.csv "$BASE/api/projects/R27001/reconciliation/export" -H "Authorization: Bearer $AUDITOR"
head -5 /tmp/reconciliation.csv
```

页面抽查：预算录入重复维度提示拦截；费用申请提交 ¥60,000 时弹出「科目余额不足」Dialog（缺口 ¥10,000）并显示两条补救路径；审批页显示黄色缺口 Alert；审计检索可按 R27001 查到上述调整记录与前后金额；对账视图与 CSV 导出正常。

## 5. 性能验证（AC-NFR-6，10,000 条费用申请）

> 造数会向 R27001 写入 10,000 条 `remark='perf-seed'` 的已支付核销记录（合计 ¥10,000），请在演示结算前清理或使用独立测试库。

```bash
docker compose exec -T mysql mysql -uroot -proot123 rd_budget < scripts/perf/seed-10000-expenses.sql
# 输出的 perf_seed_count 应为 10000

curl -s -o /dev/null -w 'GET /api/balances: %{time_total}s\n' \
  "$BASE/api/balances?projectId=R27001&subjectCode=SAMPLE" -H "Authorization: Bearer $ADMIN"
curl -s -o /dev/null -w 'GET /api/reports/budget-execution: %{time_total}s\n' \
  "$BASE/api/reports/budget-execution" -H "Authorization: Bearer $ADMIN"
# 两者均应 ≤ 3s

# 清理造数
docker compose exec -T mysql mysql -uroot -proot123 rd_budget \
  -e "DELETE FROM expense_request WHERE remark='perf-seed';"
```

## 6. 回归与结果核对摘要

- 迭代 1~4 后端单元测试与 MockMvc 用例在容器内执行 `mvn test` 全绿，前端 `npm ci && npm run build` 成功；
- 报表指标、Excel 导出（12 列、`#,##0.00`、`0.00%`、高亮 `#E6A23C`）、结算结余公式与 14 科目明细、锁定 409 与重开审计均按上文明细核对；
- 完整测试记录与实测耗时见 `docs/test-report.md`，验收对照见 `docs/acceptance.md`，接口契约见 `docs/openapi.yaml`。
