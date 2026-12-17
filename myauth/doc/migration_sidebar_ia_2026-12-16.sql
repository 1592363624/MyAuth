-- ============================================================================
-- MyAuth 侧边栏信息架构（IA）重构迁移脚本 —— 2026-12-16
--
-- 【执行前必须备份】
--   CREATE TABLE ma_menu_bak_20261216 AS SELECT * FROM ma_menu;
--   CREATE TABLE ma_role_bak_20261216 AS SELECT * FROM ma_role;
--   本脚本会改写 ma_menu 的 parent_id/level/sort/title/icon/description，
--   并改写 ma_role.meun_ids（JSON 字符串数组）。请务必先备份这两张表。
--
-- 【执行方式】
--   这是【手动执行脚本】，程序启动时【不会】自动执行本文件；
--   请在 MyAuth 连接的 MySQL 库中手动执行（建议先在测试库演练）。
--   需要 MySQL 5.7+（使用 JSON_CONTAINS / JSON_ARRAY_APPEND / JSON_VALID）。
--
-- 【为什么必须同步补全角色授权】
--   MenuServiceImpl.getMenuList() 严格按角色 meun_ids 过滤菜单后再按 parent_id 建树；
--   角色缺少祖先分组 id 时，叶子会变成孤儿节点甚至整块消失。
--   getMenuListEx() 使用 MenuMapper.treeList：根节点按 ids + parent_id='0' 过滤，
--   递归子节点只传 parentId，因此一级目录 id 必须存在于角色 meun_ids 中。
--   所以下面第 3 节的角色补全是必须项，不是可选操作。
--
-- 【幂等性】
--   新节点用 INSERT IGNORE；旧节点用固定 id 的 UPDATE；
--   角色授权用 NOT JSON_CONTAINS + JSON_ARRAY_APPEND，重复执行不会产生重复项。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. 新增节点（一级目录 1 个 + 二级分组 4 个；配置云审核叶子见第 2 节）
--    注：图标 history 在前端 ant-design-vue 图标集中不存在，等价替换为 clock-circle
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ma_menu` (`id`, `parent_id`, `level`, `sort`, `type`, `path`, `title`, `icon`, `description`) VALUES
('e5f6a7b8-c9d0-4e12-8f34-000000000101', '0', 1, 5, 1, NULL, '日志与审计', 'audit', '操作日志与内容审核'),
('e5f6a7b8-c9d0-4e12-8f34-000000000102', 'e5f6a7b8-c9d0-4e12-8f34-000000000101', 2, 1, 1, NULL, '操作日志', 'clock-circle', '管理员、用户与系统操作日志'),
('e5f6a7b8-c9d0-4e12-8f34-000000000103', 'e5f6a7b8-c9d0-4e12-8f34-000000000101', 2, 2, 1, NULL, '内容审核', 'check-circle', '配置云内容审核'),
('e5f6a7b8-c9d0-4e12-8f34-000000000104', '43767678-01c5-4b54-bfac-e108b6ceb32a', 2, 1, 1, NULL, '访问控制', 'lock', '管理员、角色、菜单与策略权限'),
('e5f6a7b8-c9d0-4e12-8f34-000000000105', '43767678-01c5-4b54-bfac-e108b6ceb32a', 2, 2, 1, NULL, '基础配置', 'tool', '系统参数、存储、支付与邮件配置');

-- ----------------------------------------------------------------------------
-- 2. 配置云审核叶子：老库缺失时补插；已存在（例如启动程序按旧结构写入的
--    一级/二级位置）则用固定 id 重新挂载到「内容审核」组，path 保持不变
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ma_menu` (`id`, `parent_id`, `level`, `sort`, `type`, `path`, `title`, `icon`, `description`) VALUES
('a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11', 'e5f6a7b8-c9d0-4e12-8f34-000000000103', 3, 1, 2,
 '/SystemManage/CloudAudit/List', '配置云审核', 'audit', '审核配置云上传文件与下载申请');
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000103', `level` = 3, `sort` = 1,
 `type` = 2, `title` = '配置云审核', `icon` = 'audit', `description` = '审核配置云上传文件与下载申请'
WHERE `id` = 'a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11';

-- ----------------------------------------------------------------------------
-- 3. 现有节点重新挂载 / 改名 / 重排序（id 与 path 全部不变，只改元数据）
-- ----------------------------------------------------------------------------
-- 3.1 一级目录：首页1、数据看板2、应用与用户3、业务运营4、日志与审计5、系统设置6、我的管理7
UPDATE `ma_menu` SET `parent_id` = '0', `level` = 1, `sort` = 1, `title` = '首页', `icon` = 'home', `description` = '系统概览与快捷入口' WHERE `id` = '59664367-11eb-489e-867d-af6c66129d03';
UPDATE `ma_menu` SET `level` = 1, `sort` = 2, `title` = '数据看板', `icon` = 'radar-chart', `description` = '可视化数据统计与分析' WHERE `id` = 'e4fa47b7-aa79-4708-9ce1-c7b686db6a50';
UPDATE `ma_menu` SET `parent_id` = '0', `level` = 1, `sort` = 3, `title` = '应用与用户', `icon` = 'info-circle', `description` = '软件、版本、用户与用户治理' WHERE `id` = '30633357-dd12-415e-8631-660e2aa6b9ad';
UPDATE `ma_menu` SET `parent_id` = '0', `level` = 1, `sort` = 4, `title` = '业务运营', `icon` = 'database', `description` = '卡密交易、自动化与业务数据维护' WHERE `id` = 'd6321208-4980-46e3-b3d4-ec057009472c';
UPDATE `ma_menu` SET `parent_id` = '0', `level` = 1, `sort` = 6, `title` = '系统设置', `icon` = 'setting', `description` = '访问控制与基础配置' WHERE `id` = '43767678-01c5-4b54-bfac-e108b6ceb32a';
UPDATE `ma_menu` SET `parent_id` = '0', `level` = 1, `sort` = 7, `title` = '我的管理', `icon` = 'user', `description` = '当前账号的授权、卡密与余额' WHERE `id` = 'da3af6df-cd00-4746-b788-bd2dfeab716f';

-- 3.2 应用与用户：软件管理/版本管理/用户管理为二级页面，封禁管理改名用户治理并从数据与存储迁出
UPDATE `ma_menu` SET `parent_id` = '30633357-dd12-415e-8631-660e2aa6b9ad', `level` = 2, `sort` = 1, `title` = '软件管理', `icon` = '', `description` = '管理软件产品配置' WHERE `id` = 'e50cadbc-8b2b-4c8f-a262-9da95d3371bb';
UPDATE `ma_menu` SET `parent_id` = '30633357-dd12-415e-8631-660e2aa6b9ad', `level` = 2, `sort` = 2, `title` = '版本管理', `icon` = '', `description` = '管理软件版本发布' WHERE `id` = '94beb8ae-a606-4dea-bfa8-57bc734818bf';
UPDATE `ma_menu` SET `parent_id` = '30633357-dd12-415e-8631-660e2aa6b9ad', `level` = 2, `sort` = 3, `title` = '用户管理', `icon` = '', `description` = '管理终端用户账号' WHERE `id` = 'bcb68a35-eb0f-4696-acd8-3c76897e0f0f';
UPDATE `ma_menu` SET `parent_id` = '30633357-dd12-415e-8631-660e2aa6b9ad', `level` = 2, `sort` = 4, `title` = '用户治理', `icon` = 'stop', `description` = '管理用户/设备封禁规则' WHERE `id` = 'a59b674e-8d45-46c2-be6e-ff44d2ee7b86';

-- 3.3 业务运营：三个二级分组及各自叶子
UPDATE `ma_menu` SET `parent_id` = 'd6321208-4980-46e3-b3d4-ec057009472c', `level` = 2, `sort` = 1, `title` = '卡密交易', `icon` = 'credit-card', `description` = '卡密生成、分发与订单管理' WHERE `id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560001';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560001', `level` = 3, `sort` = 1, `title` = '卡密管理', `icon` = 'key', `description` = '生成、查询与核销授权卡密' WHERE `id` = 'e70b3176-a2fa-4fc5-90f3-5abd9e2d13b8';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560001', `level` = 3, `sort` = 2, `title` = '代理卡密', `icon` = 'team', `description` = '代理商卡密生成与分发管理' WHERE `id` = 'd499258d-ea25-47e1-b580-ed98830df37f';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560001', `level` = 3, `sort` = 3, `title` = '支付订单', `icon` = 'pay-circle', `description` = '查看与管理在线支付订单' WHERE `id` = '8dcc2036-3b90-4033-abdb-2d7a5636998e';
UPDATE `ma_menu` SET `parent_id` = 'd6321208-4980-46e3-b3d4-ec057009472c', `level` = 2, `sort` = 2, `title` = '自动化', `icon` = 'thunderbolt', `description` = '自动回复、脚本与事件规则' WHERE `id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560002';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560002', `level` = 3, `sort` = 1, `title` = '回复管理', `icon` = 'message', `description` = '配置关键词自动回复规则' WHERE `id` = 'b89eb2d8-40e4-4698-ab5a-ddaed7846ee1';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560002', `level` = 3, `sort` = 2, `title` = '脚本函数', `icon` = 'code', `description` = '管理自定义JS脚本函数' WHERE `id` = '1d3838df-bc61-42e1-a149-dcc2705e2894';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560002', `level` = 3, `sort` = 3, `title` = '事件管理', `icon` = 'schedule', `description` = '配置点数/时长变动事件规则' WHERE `id` = '5b35fe6a-da5f-46d5-b1ed-076308a38a13';
UPDATE `ma_menu` SET `parent_id` = 'd6321208-4980-46e3-b3d4-ec057009472c', `level` = 2, `sort` = 3, `title` = '数据与存储', `icon` = 'hdd', `description` = '业务数据存储与访问控制' WHERE `id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560003';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560003', `level` = 3, `sort` = 1, `title` = '数据管理', `icon` = 'table', `description` = '管理客户端上报的业务数据' WHERE `id` = 'dbe9effe-0dc8-4378-a64c-5bf904ac6fae';
UPDATE `ma_menu` SET `parent_id` = 'c1a2b3d4-e5f6-7890-abcd-ef1234560003', `level` = 3, `sort` = 2, `title` = '扩展存储', `icon` = 'cloud', `description` = '管理客户端额外存储数据' WHERE `id` = '9b69d1b6-f0a6-48f9-9f25-cc121fda88aa';

-- 3.4 日志与审计：原「操作日志」叶子改名「系统日志」，并修复用户日志/操作日志同为 sort=3 的冲突
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000102', `level` = 3, `sort` = 1, `title` = '管理员日志', `icon` = NULL, `description` = '查看管理员操作记录' WHERE `id` = '9d953050-f354-4e9f-9f15-b91ea6a666f0';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000102', `level` = 3, `sort` = 2, `title` = '用户日志', `icon` = NULL, `description` = '查看用户操作日志' WHERE `id` = '71eedb8d-ae9e-4958-a351-c8dfb4711f21';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000102', `level` = 3, `sort` = 3, `title` = '系统日志', `icon` = NULL, `description` = '查看系统操作日志' WHERE `id` = 'f9a80e4a-d473-40f9-847b-74916815c7b7';

-- 3.5 系统设置：访问控制（4 个 RBAC 叶子）/ 基础配置（原子项「系统管理」改名「系统参数」）
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000104', `level` = 3, `sort` = 1, `title` = '管理员管理', `icon` = NULL, `description` = '管理系统管理员账号' WHERE `id` = 'd7720078-3b65-4f83-b404-c117e5c46b68';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000104', `level` = 3, `sort` = 2, `title` = '角色管理', `icon` = NULL, `description` = '管理角色权限分配' WHERE `id` = 'd58b4547-e20f-4eb9-b7d5-b3195ed5cc18';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000104', `level` = 3, `sort` = 3, `title` = '菜单管理', `icon` = NULL, `description` = '管理系统菜单结构' WHERE `id` = '546ea73a-1d46-41f5-bfa6-e646b3e741ae';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000104', `level` = 3, `sort` = 4, `title` = '策略管理', `icon` = NULL, `description` = '配置授权验证策略' WHERE `id` = '014bf6d7-cff3-4b61-aa3b-f59cc0dd3235';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000105', `level` = 3, `sort` = 1, `title` = '系统参数', `icon` = NULL, `description` = '系统参数配置' WHERE `id` = 'd27462d2-b316-4983-9066-f283fcf17e46';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000105', `level` = 3, `sort` = 2, `title` = '存储类型管理', `icon` = NULL, `description` = '管理扩展存储的分类类型' WHERE `id` = 'ddff63b5-38db-4889-882d-fd9d9c4e583f';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000105', `level` = 3, `sort` = 3, `title` = '支付通道管理', `icon` = NULL, `description` = '配置在线支付通道' WHERE `id` = '1599a39b-38ce-4fca-9819-5fead2e63546';
UPDATE `ma_menu` SET `parent_id` = 'e5f6a7b8-c9d0-4e12-8f34-000000000105', `level` = 3, `sort` = 4, `title` = '邮件通知管理', `icon` = NULL, `description` = '配置邮件通知规则' WHERE `id` = '7ddb181b-3c6a-4a63-b45c-172ee8d7917b';

-- 3.6 我的管理：确认叶子排序（不新增一级分隔，分类元数据只在 ma_menu 中维护）
UPDATE `ma_menu` SET `parent_id` = 'da3af6df-cd00-4746-b788-bd2dfeab716f', `level` = 2, `sort` = 1, `title` = '我的授权', `icon` = NULL, `description` = '查看当前账号的授权列表' WHERE `id` = '922666ba-1ed1-4b6b-9043-30aeead1eebe';
UPDATE `ma_menu` SET `parent_id` = 'da3af6df-cd00-4746-b788-bd2dfeab716f', `level` = 2, `sort` = 2, `title` = '我的卡密', `icon` = NULL, `description` = '查看当前账号的卡密' WHERE `id` = '23a8778f-9424-449a-a68e-54b12e4c30f3';
UPDATE `ma_menu` SET `parent_id` = 'da3af6df-cd00-4746-b788-bd2dfeab716f', `level` = 2, `sort` = 3, `title` = '我的余额', `icon` = NULL, `description` = '查看当前账号余额明细' WHERE `id` = 'cd256048-3f8e-4fb7-ada3-55d538ce7611';

-- ----------------------------------------------------------------------------
-- 4. 角色授权补全（必须执行）
--    meun_ids 是 TEXT 格式的 JSON 字符串数组，下面统一使用：
--      JSON_VALID(...) 防脏数据中断脚本
--      NOT JSON_CONTAINS(..., '"id"') 保证幂等
--      JSON_ARRAY_APPEND(..., '$', 'id') 仅追加，不替换任何旧 id
-- ----------------------------------------------------------------------------
-- 4.1 超级管理员 id=1：无条件补齐全部 6 个新增 id（5 个分组 + 配置云审核叶子），老库已有则跳过
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000101') WHERE `id` = 1 AND JSON_VALID(IFNULL(`meun_ids`, '[]')) AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000101"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000102') WHERE `id` = 1 AND JSON_VALID(IFNULL(`meun_ids`, '[]')) AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000102"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000103') WHERE `id` = 1 AND JSON_VALID(IFNULL(`meun_ids`, '[]')) AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000103"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000104') WHERE `id` = 1 AND JSON_VALID(IFNULL(`meun_ids`, '[]')) AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000104"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000105') WHERE `id` = 1 AND JSON_VALID(IFNULL(`meun_ids`, '[]')) AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000105"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11') WHERE `id` = 1 AND JSON_VALID(IFNULL(`meun_ids`, '[]')) AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11"');

-- 4.2 拥有管理员日志/用户日志/系统日志任一 → 补「日志与审计」一级 + 「操作日志」分组
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000101')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"9d953050-f354-4e9f-9f15-b91ea6a666f0"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"71eedb8d-ae9e-4958-a351-c8dfb4711f21"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"f9a80e4a-d473-40f9-847b-74916815c7b7"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000101"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000102')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"9d953050-f354-4e9f-9f15-b91ea6a666f0"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"71eedb8d-ae9e-4958-a351-c8dfb4711f21"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"f9a80e4a-d473-40f9-847b-74916815c7b7"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000102"');

-- 4.3 拥有配置云审核 → 补「日志与审计」一级 + 「内容审核」分组
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000101')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11"')
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000101"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000103')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11"')
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000103"');

-- 4.4 拥有 4 个 RBAC 叶子任一 → 补「访问控制」分组 + 其祖先「系统设置」一级
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000104')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d7720078-3b65-4f83-b404-c117e5c46b68"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d58b4547-e20f-4eb9-b7d5-b3195ed5cc18"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"546ea73a-1d46-41f5-bfa6-e646b3e741ae"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"014bf6d7-cff3-4b61-aa3b-f59cc0dd3235"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000104"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', '43767678-01c5-4b54-bfac-e108b6ceb32a')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d7720078-3b65-4f83-b404-c117e5c46b68"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d58b4547-e20f-4eb9-b7d5-b3195ed5cc18"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"546ea73a-1d46-41f5-bfa6-e646b3e741ae"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"014bf6d7-cff3-4b61-aa3b-f59cc0dd3235"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"43767678-01c5-4b54-bfac-e108b6ceb32a"');

-- 4.5 拥有 4 个基础配置叶子任一 → 补「基础配置」分组 + 其祖先「系统设置」一级
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000105')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d27462d2-b316-4983-9066-f283fcf17e46"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"ddff63b5-38db-4889-882d-fd9d9c4e583f"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"1599a39b-38ce-4fca-9819-5fead2e63546"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"7ddb181b-3c6a-4a63-b45c-172ee8d7917b"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000105"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', '43767678-01c5-4b54-bfac-e108b6ceb32a')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d27462d2-b316-4983-9066-f283fcf17e46"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"ddff63b5-38db-4889-882d-fd9d9c4e583f"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"1599a39b-38ce-4fca-9819-5fead2e63546"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"7ddb181b-3c6a-4a63-b45c-172ee8d7917b"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"43767678-01c5-4b54-bfac-e108b6ceb32a"');

-- 4.6 额外祖先补齐（getMenuListEx / getMenuList 建树都需要完整祖先链）：
--     旧库早期迁移只提示手动补分组 id，可能仍缺分组/一级目录，这里按叶子反推补齐。
--     分组/目录本身无 path、type=1，追加不会扩大页面级权限。
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'c1a2b3d4-e5f6-7890-abcd-ef1234560001')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e70b3176-a2fa-4fc5-90f3-5abd9e2d13b8"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d499258d-ea25-47e1-b580-ed98830df37f"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"8dcc2036-3b90-4033-abdb-2d7a5636998e"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"c1a2b3d4-e5f6-7890-abcd-ef1234560001"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'c1a2b3d4-e5f6-7890-abcd-ef1234560002')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"b89eb2d8-40e4-4698-ab5a-ddaed7846ee1"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"1d3838df-bc61-42e1-a149-dcc2705e2894"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"5b35fe6a-da5f-46d5-b1ed-076308a38a13"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"c1a2b3d4-e5f6-7890-abcd-ef1234560002"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'c1a2b3d4-e5f6-7890-abcd-ef1234560003')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"dbe9effe-0dc8-4378-a64c-5bf904ac6fae"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"9b69d1b6-f0a6-48f9-9f25-cc121fda88aa"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"c1a2b3d4-e5f6-7890-abcd-ef1234560003"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'd6321208-4980-46e3-b3d4-ec057009472c')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e70b3176-a2fa-4fc5-90f3-5abd9e2d13b8"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d499258d-ea25-47e1-b580-ed98830df37f"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"8dcc2036-3b90-4033-abdb-2d7a5636998e"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"b89eb2d8-40e4-4698-ab5a-ddaed7846ee1"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"1d3838df-bc61-42e1-a149-dcc2705e2894"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"5b35fe6a-da5f-46d5-b1ed-076308a38a13"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"dbe9effe-0dc8-4378-a64c-5bf904ac6fae"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"9b69d1b6-f0a6-48f9-9f25-cc121fda88aa"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"d6321208-4980-46e3-b3d4-ec057009472c"');
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', '30633357-dd12-415e-8631-660e2aa6b9ad')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"e50cadbc-8b2b-4c8f-a262-9da95d3371bb"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"94beb8ae-a606-4dea-bfa8-57bc734818bf"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"bcb68a35-eb0f-4696-acd8-3c76897e0f0f"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"a59b674e-8d45-46c2-be6e-ff44d2ee7b86"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"30633357-dd12-415e-8631-660e2aa6b9ad"');
-- 我的管理叶子同样需要一级目录 id（改动前既有结构缺口，这里一并补齐）
UPDATE `ma_role` SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'da3af6df-cd00-4746-b788-bd2dfeab716f')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"922666ba-1ed1-4b6b-9043-30aeead1eebe"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"23a8778f-9424-449a-a68e-54b12e4c30f3"')
    OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"cd256048-3f8e-4fb7-ada3-55d538ce7611"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"da3af6df-cd00-4746-b788-bd2dfeab716f"');

-- ----------------------------------------------------------------------------
-- 5. 只读校验（执行后人工核对，不修改数据）
-- ----------------------------------------------------------------------------
-- 5.1 层级分布：期望 level1=7、level2=14、level3=20（总计 41 条）
SELECT `level`, COUNT(*) AS menu_count FROM `ma_menu` GROUP BY `level` ORDER BY `level`;

-- 5.2 孤儿节点：期望 0 行（level>1 但父节点不存在）
SELECT m.`id`, m.`title`, m.`level`, m.`parent_id`
FROM `ma_menu` m
LEFT JOIN `ma_menu` p ON m.`parent_id` = p.`id`
WHERE m.`level` > 1 AND p.`id` IS NULL;

-- 5.3 同级 sort 重复：期望 0 行
SELECT `parent_id`, `level`, `sort`, COUNT(*) AS dup_count
FROM `ma_menu`
GROUP BY `parent_id`, `level`, `sort`
HAVING COUNT(*) > 1;

-- 5.4 一级目录顺序：期望 首页1 / 数据看板2 / 应用与用户3 / 业务运营4 / 日志与审计5 / 系统设置6 / 我的管理7
SELECT `sort`, `title`, `id` FROM `ma_menu` WHERE `level` = 1 ORDER BY `sort`;

-- 5.5 新节点是否齐全：期望 6 行
SELECT `id`, `title`, `parent_id`, `level`, `sort` FROM `ma_menu`
WHERE `id` IN ('e5f6a7b8-c9d0-4e12-8f34-000000000101',
               'e5f6a7b8-c9d0-4e12-8f34-000000000102',
               'e5f6a7b8-c9d0-4e12-8f34-000000000103',
               'e5f6a7b8-c9d0-4e12-8f34-000000000104',
               'e5f6a7b8-c9d0-4e12-8f34-000000000105',
               'a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11');

-- 5.6 角色对 5 个新分组的覆盖情况（has_* 全为 1 即为完整，超级管理员必须全为 1）
SELECT r.`id`, r.`name`,
       JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000101"') AS has_audit_root,
       JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000102"') AS has_op_log_group,
       JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000103"') AS has_content_audit_group,
       JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000104"') AS has_access_control_group,
       JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000105"') AS has_base_config_group
FROM `ma_role` r ORDER BY r.`id`;

-- 5.7 仍缺祖先分组的角色：期望 0 行（有日志/审核叶子但无对应分组）
SELECT r.`id`, r.`name`
FROM `ma_role` r
WHERE JSON_VALID(IFNULL(r.`meun_ids`, '[]'))
  AND (
    (JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"9d953050-f354-4e9f-9f15-b91ea6a666f0"')
      OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"71eedb8d-ae9e-4958-a351-c8dfb4711f21"')
      OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"f9a80e4a-d473-40f9-847b-74916815c7b7"'))
    AND NOT JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000102"')
  );

-- 5.8 仍缺业务运营一级祖先的角色：期望 0 行（有业务叶子但无 d6321208 一级目录）
SELECT r.`id`, r.`name`
FROM `ma_role` r
WHERE JSON_VALID(IFNULL(r.`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"e70b3176-a2fa-4fc5-90f3-5abd9e2d13b8"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"d499258d-ea25-47e1-b580-ed98830df37f"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"8dcc2036-3b90-4033-abdb-2d7a5636998e"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"b89eb2d8-40e4-4698-ab5a-ddaed7846ee1"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"1d3838df-bc61-42e1-a149-dcc2705e2894"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"5b35fe6a-da5f-46d5-b1ed-076308a38a13"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"dbe9effe-0dc8-4378-a64c-5bf904ac6fae"')
    OR JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"9b69d1b6-f0a6-48f9-9f25-cc121fda88aa"'))
  AND NOT JSON_CONTAINS(IFNULL(r.`meun_ids`, '[]'), '"d6321208-4980-46e3-b3d4-ec057009472c"');
-- ============================================================================
