-- ============================================================================
-- MyAuth 侧边栏 IA 重构 —— 生产库专用前置补丁（2026-12-17）
--
-- 【适用场景】
--   生产库 myauth1592363624 仍是【旧版 32 节点平铺结构】，与仓库种子
--   doc/myauth.sql（35 节点）不同：6 个一级下直接挂 26 个二级叶子，
--   缺少 3 个业务分组与 1 个系统日志叶子。
--   主脚本 migration_sidebar_ia_2026-12-16.sql 是按 35 节点种子设计的：
--     3.3 节会把 9 个业务叶子 UPDATE 父节点指向 3 个分组；
--     3.4 节会 UPDATE f9a80e4a（系统日志）。
--   若不在生产库先补这 4 个节点，这 9 个业务叶子会变成孤儿节点。
--
-- 【执行顺序 —— 必须严格遵守】
--   1) 本前置补丁 migration_sidebar_ia_prod_prepatch_2026-12-17.sql
--   2) 主脚本   migration_sidebar_ia_2026-12-16.sql
--   本补丁补 4 个节点 + 补一条 f9a80e4a 角色授权；不改 ma_menu 既有节点，
--   其余变更全部由主脚本完成。
--
-- 【为什么还要补角色授权】
--   生产超管的 meun_ids 初始 32 id 含 a7f3c2d1（配置云审核），但不含
--   f9a80e4a（系统日志叶子）。种子库初始就含该 id，主脚本第 4 节的
--   JSON_ARRAY_APPEND 目标里也没有它（它只作为 4.2 节的触发条件出现）。
--   若不补授权，补丁+主脚本跑完后超管只有 40 id，侧边栏
--   「日志与审计 > 操作日志」下会缺「系统日志」页。
--
-- 【执行前必须备份】
--   CREATE TABLE ma_menu_bak_20261217 AS SELECT * FROM ma_menu;
--   CREATE TABLE ma_role_bak_20261217 AS SELECT * FROM ma_role;
--   主脚本会改写 ma_menu 的 parent_id/level/sort/title/icon/description
--   以及 ma_role.meun_ids（JSON 字符串数组），务必先备份这两张表。
--
-- 【执行方式】
--   手动执行脚本，程序启动不会自动执行；请在 MyAuth 连接的 MySQL 库中
--   由DBA手工执行（建议先在测试库演练）。需要 MySQL 5.7+。
--
-- 【幂等性 / 安全性】
--   节点用 INSERT IGNORE + 固定 id，重跑不会产生重复行；
--   不改 ma_menu 既有节点的 id / path / title / parent_id / level / sort；
--   ma_role 仅追加 f9a80e4a 授权（带 NOT JSON_CONTAINS 幂等保护），
--   不改其他 meun_ids；其余角色授权仍由主脚本第 4 节统一补全。
--
-- 【节点数核对】
--   32（生产现状）+ 4（本补丁：3 分组 + 1 叶子）
--     + 5（主脚本 1 节 INSERT IGNORE 的新节点）= 41（目标终态），完全吻合。
--   注：本补丁插入的 f9a80e4a 其父节点 e5f6a7b8-...-102（操作日志组）
--       由主脚本第 1 节创建，因此本补丁执行后、主脚本执行前存在
--       一条临时的"父缺失"状态，属预期中间态，不是错误。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. 补齐生产库缺失的 4 个节点（字段值逐字取自 doc/myauth.sql 与
--    migration_sidebar_ia_2026-12-16.sql 的终态，主脚本的 UPDATE 是幂等重写）
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ma_menu` (`id`, `parent_id`, `level`, `sort`, `type`, `path`, `title`, `icon`, `description`) VALUES
-- 业务运营 > 卡密交易（二级分组；来源：myauth.sql 第 331 行 / 主脚本第 67 行）
('c1a2b3d4-e5f6-7890-abcd-ef1234560001', 'd6321208-4980-46e3-b3d4-ec057009472c', 2, 1, 1, NULL, '卡密交易', 'credit-card', '卡密生成、分发与订单管理'),
-- 业务运营 > 自动化（二级分组；来源：myauth.sql 第 336 行 / 主脚本第 71 行）
('c1a2b3d4-e5f6-7890-abcd-ef1234560002', 'd6321208-4980-46e3-b3d4-ec057009472c', 2, 2, 1, NULL, '自动化', 'thunderbolt', '自动回复、脚本与事件规则'),
-- 业务运营 > 数据与存储（二级分组；来源：myauth.sql 第 341 行 / 主脚本第 75 行）
('c1a2b3d4-e5f6-7890-abcd-ef1234560003', 'd6321208-4980-46e3-b3d4-ec057009472c', 2, 3, 1, NULL, '数据与存储', 'hdd', '业务数据存储与访问控制'),
-- 日志与审计 > 操作日志 > 系统日志（叶子；来源：myauth.sql 第 350 行 / 主脚本第 82 行）
-- path 使用种子中的 /SystemManage/OperationLogManage/List；icon 用主脚本的 NULL。
('f9a80e4a-d473-40f9-847b-74916815c7b7', 'e5f6a7b8-c9d0-4e12-8f34-000000000102', 3, 3, 2, '/SystemManage/OperationLogManage/List', '系统日志', NULL, '查看系统操作日志');

-- ----------------------------------------------------------------------------
-- 2. 角色授权补全（生产库特有缺口，仅追加 f9a80e4a 一个 id）
--    仅作用于已拥有「管理员日志」或「用户日志」叶子的角色，避免给只有
--    「我的管理」的角色 2/3 误加；NOT JSON_CONTAINS 保证重复执行不追加。
-- ----------------------------------------------------------------------------
UPDATE `ma_role`
SET `meun_ids` = JSON_ARRAY_APPEND(IFNULL(`meun_ids`, '[]'), '$', 'f9a80e4a-d473-40f9-847b-74916815c7b7')
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"9d953050-f354-4e9f-9f15-b91ea6a666f0"')
       OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"71eedb8d-ae9e-4958-a351-c8dfb4711f21"')
       OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"f9a80e4a-d473-40f9-847b-74916815c7b7"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"f9a80e4a-d473-40f9-847b-74916815c7b7"');

-- ----------------------------------------------------------------------------
-- 3. 只读校验（本补丁执行后人工核对，不修改任何数据）
-- ----------------------------------------------------------------------------
-- 3.1 期望 4 行，且全部为 OK（MISSING=缺失；MISMATCH=字段与主脚本终态不一致）
SELECT e.`id`                                    AS `id`,
       CASE
         WHEN m.`id` IS NULL THEN 'MISSING'
         WHEN m.`parent_id` <=> e.`parent_id` AND m.`level` <=> e.`level` AND m.`sort` <=> e.`sort`
          AND m.`type` <=> e.`type` AND m.`path` <=> e.`path` AND m.`title` <=> e.`title`
          AND m.`icon` <=> e.`icon` AND m.`description` <=> e.`description` THEN 'OK'
         ELSE 'MISMATCH'
       END                                       AS `check_result`,
       m.`title`                                 AS `actual_title`,
       m.`parent_id`                             AS `actual_parent_id`,
       m.`level`                                 AS `actual_level`,
       m.`sort`                                  AS `actual_sort`,
       m.`type`                                  AS `actual_type`,
       m.`path`                                  AS `actual_path`,
       m.`icon`                                  AS `actual_icon`,
       m.`description`                           AS `actual_description`,
       e.`title`                                 AS `expected_title`,
       e.`parent_id`                             AS `expected_parent_id`,
       e.`level`                                 AS `expected_level`,
       e.`sort`                                  AS `expected_sort`,
       e.`type`                                  AS `expected_type`,
       e.`path`                                  AS `expected_path`,
       e.`icon`                                  AS `expected_icon`,
       e.`description`                           AS `expected_description`
FROM (
  SELECT 'c1a2b3d4-e5f6-7890-abcd-ef1234560001' AS `id`, 'd6321208-4980-46e3-b3d4-ec057009472c' AS `parent_id`,
         2 AS `level`, 1 AS `sort`, 1 AS `type`, NULL AS `path`, '卡密交易' AS `title`, 'credit-card' AS `icon`, '卡密生成、分发与订单管理' AS `description`
  UNION ALL
  SELECT 'c1a2b3d4-e5f6-7890-abcd-ef1234560002', 'd6321208-4980-46e3-b3d4-ec057009472c',
         2, 2, 1, NULL, '自动化', 'thunderbolt', '自动回复、脚本与事件规则'
  UNION ALL
  SELECT 'c1a2b3d4-e5f6-7890-abcd-ef1234560003', 'd6321208-4980-46e3-b3d4-ec057009472c',
         2, 3, 1, NULL, '数据与存储', 'hdd', '业务数据存储与访问控制'
  UNION ALL
  SELECT 'f9a80e4a-d473-40f9-847b-74916815c7b7', 'e5f6a7b8-c9d0-4e12-8f34-000000000102',
         3, 3, 2, '/SystemManage/OperationLogManage/List', '系统日志', NULL, '查看系统操作日志'
) e
LEFT JOIN `ma_menu` m ON m.`id` = e.`id`
ORDER BY e.`id`;

-- 3.2 补齐计数：期望 menu_count = 4，distinct_id_count = 4（两者相等即无重复 id）
SELECT COUNT(*) AS `menu_count`, COUNT(DISTINCT `id`) AS `distinct_id_count`
FROM `ma_menu`
WHERE `id` IN ('c1a2b3d4-e5f6-7890-abcd-ef1234560001',
               'c1a2b3d4-e5f6-7890-abcd-ef1234560002',
               'c1a2b3d4-e5f6-7890-abcd-ef1234560003',
               'f9a80e4a-d473-40f9-847b-74916815c7b7');

-- 3.3 父节点存在性（本补丁阶段预期：3 个分组的父 d6321208 已存在；
--     系统日志的父 e5f6a7b8-...-102 为 NULL，待主脚本第 1 节创建）
SELECT m.`id`, m.`title`, m.`parent_id`, p.`title` AS `parent_title`
FROM `ma_menu` m
LEFT JOIN `ma_menu` p ON m.`parent_id` = p.`id`
WHERE m.`id` IN ('c1a2b3d4-e5f6-7890-abcd-ef1234560001',
                 'c1a2b3d4-e5f6-7890-abcd-ef1234560002',
                 'c1a2b3d4-e5f6-7890-abcd-ef1234560003',
                 'f9a80e4a-d473-40f9-847b-74916815c7b7')
ORDER BY m.`id`;

-- 3.4 授权缺口检查：期望 missing_syslog_grant_role_count = 0
--     （拥有管理员日志/用户日志叶子却缺系统日志叶子的角色数）
SELECT COUNT(*) AS `missing_syslog_grant_role_count`
FROM `ma_role`
WHERE JSON_VALID(IFNULL(`meun_ids`, '[]'))
  AND (JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"9d953050-f354-4e9f-9f15-b91ea6a666f0"')
       OR JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"71eedb8d-ae9e-4958-a351-c8dfb4711f21"'))
  AND NOT JSON_CONTAINS(IFNULL(`meun_ids`, '[]'), '"f9a80e4a-d473-40f9-847b-74916815c7b7"');
-- ============================================================================
