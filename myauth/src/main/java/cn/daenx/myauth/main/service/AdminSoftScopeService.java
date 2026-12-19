package cn.daenx.myauth.main.service;

import cn.daenx.myauth.main.entity.Admin;
import cn.daenx.myauth.main.entity.Role;
import cn.daenx.myauth.main.exception.AdminSoftScopeException;
import cn.daenx.myauth.main.mapper.RoleMapper;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 管理员级软件范围服务。
 *
 * 数据落在 ma_admin.from_soft_id（逗号分隔的软件 ID）：
 * - NULL    ：历史数据兼容，沿用角色 ma_role.from_soft_id；超管角色仍表示全部软件；
 * - 空串    ：明确分配 0 个软件，不能管理任何软件；
 * - "1,2"   ：明确分配多个软件，最终与角色允许的软件范围取交集，避免扩大角色权限。
 *
 * resolve() 返回 null 表示“全部软件”，空 Set 表示“0 个软件”，非为空表示明确范围。
 */
@Slf4j
@Service
public class AdminSoftScopeService {

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private RoleMapper roleMapper;
    @Resource
    private RedisUtil redisUtil;

    /** 启动时幂等补列；数据库账号无 DDL 权限时回退到 db/admin_soft_scope_migration.sql */
    @PostConstruct
    public void initSchema() {
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.COLUMNS " +
                            "WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'ma_admin' " +
                            "AND LOWER(COLUMN_NAME) = 'from_soft_id'", Integer.class);
            if (count == null || count == 0) {
                jdbcTemplate.execute("ALTER TABLE ma_admin ADD COLUMN from_soft_id VARCHAR(255) NULL DEFAULT NULL " +
                        "COMMENT '管理员可管理的软件ID，逗号分隔；NULL=沿用角色，空串=不管理任何软件' AFTER `role`");
                log.info("已为 ma_admin 增加 from_soft_id 列（管理员级软件范围）");
            }
        } catch (Exception e) {
            log.warn("自动补 ma_admin.from_soft_id 失败（可能无 DDL 权限），" +
                    "请手动执行 resources/db/admin_soft_scope_migration.sql: {}", e.getMessage());
        }
    }

    /**
     * 计算管理员实际可管理的软件 ID。
     *
     * @return null=全部软件；空集合=0 个软件；非空集合=明确范围
     */
    public Set<Integer> resolve(Admin admin) {
        if (admin == null || admin.getRole() == null) {
            return Collections.emptySet();
        }
        Role role = loadRole(admin.getRole());
        boolean superRole = role != null && "0".equals(trimToNull(role.getFromSoftId()));
        String assignedRaw = admin.getFromSoftId();

        // 历史数据（NULL）保持旧语义：超管角色=全部，普通角色=角色范围
        if (assignedRaw == null) {
            if (superRole) {
                return null;
            }
            return role == null ? Collections.emptySet() : parseIds(role.getFromSoftId());
        }

        // 新数据：空串表示明确 0 个；超管角色也按管理员显式分配收敛
        Set<Integer> ids = parseIds(assignedRaw);
        if (ids.isEmpty() || superRole) {
            return ids;
        }
        // 普通角色：管理员分配不能超出角色自身范围
        Set<Integer> roleIds = role == null ? Collections.emptySet() : parseIds(role.getFromSoftId());
        ids.retainAll(roleIds);
        return ids;
    }

    /** resolve() 的安全版本：把 null（全部）转成 null 以外的集合时由调用方自行处理，这里仅用于展示列表 */
    public Set<Integer> resolveOrEmpty(Admin admin) {
        Set<Integer> ids = resolve(admin);
        return ids == null ? Collections.emptySet() : ids;
    }

    /** 校验某软件是否在管理员范围内；null 表示全部，直接放行 */
    public void require(Admin admin, Integer softId) {
        if (softId == null) {
            throw new AdminSoftScopeException("软件ID不能为空");
        }
        Set<Integer> ids = resolve(admin);
        if (ids == null || ids.contains(softId)) {
            return;
        }
        throw new AdminSoftScopeException("你没有权限管理该软件");
    }

    /** 批量校验；全部放行 */
    public void requireAll(Admin admin, Collection<Integer> softIds) {
        if (softIds == null || softIds.isEmpty()) {
            return;
        }
        Set<Integer> ids = resolve(admin);
        if (ids == null) {
            return;
        }
        for (Integer softId : softIds) {
            if (softId == null || !ids.contains(softId)) {
                throw new AdminSoftScopeException("你没有权限管理其中某个软件");
            }
        }
    }

    /**
     * 规范化并校验前端提交的软件 ID 串。
     * 空串/null -> 空串（0 个软件）；非法或不存在 -> 抛异常。
     */
    public String normalizeAndValidate(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return "";
        }
        Set<Integer> ids = new TreeSet<>();
        String[] parts = csv.split("[,，]");
        for (String part : parts) {
            String p = part == null ? "" : part.trim();
            if (p.isEmpty()) {
                continue;
            }
            int id;
            try {
                id = Integer.parseInt(p);
            } catch (NumberFormatException e) {
                throw new AdminSoftScopeException("软件ID非法：" + p);
            }
            if (id <= 0) {
                throw new AdminSoftScopeException("软件ID非法：" + p);
            }
            ids.add(id);
        }
        if (ids.isEmpty()) {
            return "";
        }
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ma_soft WHERE id IN (" + placeholders + ")",
                Integer.class, ids.toArray());
        if (count == null || count.intValue() != ids.size()) {
            throw new AdminSoftScopeException("存在无效的软件ID");
        }
        StringBuilder sb = new StringBuilder();
        for (Integer id : ids) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.toString();
    }

    /** 按版本 ID 查软件 ID；不存在返回 null */
    public Integer softIdOfVersion(Integer versionId) {
        return querySoftId("ma_version", versionId);
    }

    /** 按用户 ID 查软件 ID；不存在返回 null */
    public Integer softIdOfUser(Integer userId) {
        return querySoftId("ma_user", userId);
    }

    /** 按卡密 ID 查软件 ID；不存在返回 null */
    public Integer softIdOfCard(Integer cardId) {
        return querySoftId("ma_card", cardId);
    }

    /** 按策略 ID 查软件 ID；不存在返回 null */
    public Integer softIdOfStrategy(Integer strategyId) {
        return querySoftId("ma_strategy", strategyId);
    }

    /** 按软件 skey 查软件 ID；不存在返回 null */
    public Integer softIdOfSoftSkey(String skey) {
        if (skey == null || skey.trim().isEmpty()) {
            return null;
        }
        try {
            List<Integer> rows = jdbcTemplate.queryForList(
                    "SELECT id FROM ma_soft WHERE skey = ?", Integer.class, skey.trim());
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            log.warn("按 skey 查询软件失败: {}", e.getMessage());
            return null;
        }
    }

    /** 按版本 vkey 查软件 ID；不存在返回 null */
    public Integer softIdOfVersionVkey(String vkey) {
        if (vkey == null || vkey.trim().isEmpty()) {
            return null;
        }
        try {
            List<Integer> rows = jdbcTemplate.queryForList(
                    "SELECT from_soft_id FROM ma_version WHERE vkey = ?", Integer.class, vkey.trim());
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            log.warn("按 vkey 查询版本失败: {}", e.getMessage());
            return null;
        }
    }

    private Integer querySoftId(String table, Integer id) {
        if (id == null) {
            return null;
        }
        // table 仅由本类常量调用，不接收外部输入
        try {
            List<Integer> rows = jdbcTemplate.queryForList(
                    "SELECT from_soft_id FROM " + table + " WHERE id = ?", Integer.class, id);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            log.warn("查询 {} 的软件范围失败: {}", table, e.getMessage());
            return null;
        }
    }

    private Role loadRole(Integer roleId) {
        try {
            Object cached = redisUtil.get("role:" + roleId);
            if (cached instanceof Role) {
                return (Role) cached;
            }
        } catch (Exception ignored) {
            // 缓存异常时回库
        }
        return roleMapper.selectById(roleId);
    }

    private static Set<Integer> parseIds(String csv) {
        Set<Integer> ids = new LinkedHashSet<>();
        if (csv == null) {
            return ids;
        }
        for (String part : csv.split("[,，]")) {
            String p = part == null ? "" : part.trim();
            if (p.isEmpty()) {
                continue;
            }
            try {
                int id = Integer.parseInt(p);
                if (id > 0) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                // 脏数据忽略，避免历史非法值导致整个后台不可用
            }
        }
        return ids;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
