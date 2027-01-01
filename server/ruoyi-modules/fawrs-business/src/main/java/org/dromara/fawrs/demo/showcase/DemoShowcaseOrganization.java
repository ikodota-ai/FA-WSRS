package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DemoShowcaseOrganization {

    private static final List<String> ROLE_KEYS = List.of("admin", "ops", "finance", "agent", "warehouse");
    static final List<String> STAFF_NAMES = List.of("陈倩", "林悦", "王敏", "赵蕾");

    private final DemoShowcaseDb db;

    public OrgContext ensure() {
        LocalDateTime now = LocalDateTime.now();
        ensureBilling();
        Map<String, Long> roles = ensureRoles();
        long rootDept = ensureRootDepartment();
        Map<String, Long> departments = ensureDepartments(rootDept, now);
        Map<String, Long> employees = ensureEmployees(departments, roles, now);
        syncRoleMenus(roles);

        long merchantOne = ensureMerchant("oudian", "boss@oudian", "欧典鞋服（演示一店）", "李老板", "13800001001", now);
        long merchantTwo = ensureMerchant("ouyaa", "boss@ouyaa", "欧娅鞋服（演示二店）", "周老板", "13800001002", now);
        long storeOne = ensureStore(merchantOne, "oudian01", "欧典一店", "成都", "春熙路演示街区 1 号", now);
        long storeTwo = ensureStore(merchantOne, "oudian02", "欧典二店", "成都", "金融城演示购物中心 2F", now);
        long storeThree = ensureStore(merchantTwo, "ouyaa01", "欧娅一店", "重庆", "解放碑演示步行街 8 号", now);
        long storeFour = ensureStore(merchantTwo, "ouyaa02", "欧娅二店", "重庆", "观音桥演示广场 3F", now);
        long warehouse = ensureStore(null, "demo-wh", "供应商直发仓", "成都", "双流区演示物流园 A 仓", now);
        db.update("update store set org_type = 'WAREHOUSE', merchant_id = null where id = ?", warehouse);

        List<Long> stores = List.of(storeOne, storeTwo, storeThree, storeFour);
        List<Long> merchants = List.of(merchantOne, merchantTwo);
        List<Long> staff = new ArrayList<>();
        for (int i = 0; i < stores.size(); i++) {
            long staffId = ensureStaff(stores.get(i), STAFF_NAMES.get(i), now);
            staff.add(staffId);
            db.update("update store set account_salesperson_id = ? where id = ?", staffId, stores.get(i));
        }

        ensureScopes(employees.get("agent"), employees.get("warehouse"), merchants, stores, warehouse);
        ensureDefaultConfigs(now);
        return new OrgContext(roles, rootDept, departments, employees, merchants, stores, warehouse, staff);
    }

    private void ensureBilling() {
        db.update("insert ignore into tenant_account (tenant_id, balance, version, create_time, update_time) "
            + "values (?, 100000, 0, now(), now())", DemoShowcaseDb.TENANT_ID);
        db.update("insert ignore into tenant_billing_config "
            + "(tenant_id, price_per_item, overdraft_limit, block_on_overdraft, alert_threshold, create_time, update_time) "
            + "values (?, 0.0500, 100000, '0', 500, now(), now())", DemoShowcaseDb.TENANT_ID);
    }

    private Map<String, Long> ensureRoles() {
        Map<String, Long> result = new HashMap<>();
        Map<String, String> names = Map.of(
            "admin", "管理员", "ops", "运营管理", "finance", "财务管理",
            "agent", "代管账号", "warehouse", "仓管");
        for (String key : ROLE_KEYS) {
            int roleIndex = ROLE_KEYS.indexOf(key);
            Long roleId = db.queryLong("select role_id from sys_role where tenant_id = ? and role_key = ? "
                + "and del_flag = '0' order by role_id limit 1", DemoShowcaseDb.TENANT_ID, key);
            if (roleId == null) {
                int sort = roleIndex + 1;
                roleId = 9904240301L + roleIndex;
                db.insertId("sys_role", "role_id", roleId, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID,
                    "role_name", names.get(key), "role_key", key, "role_sort", sort,
                    "data_scope", "1", "menu_check_strictly", 1, "dept_check_strictly", 1,
                    "status", "0", "del_flag", "0", "create_by", 1, "create_time", LocalDateTime.now(),
                    "remark", "演示企业默认角色"));
            }
            result.put(key, roleId);
        }
        return result;
    }

    private long ensureRootDepartment() {
        Long deptId = db.queryLong("select u.dept_id from sys_user u "
            + "join sys_user_role ur on ur.user_id = u.user_id "
            + "join sys_role r on r.role_id = ur.role_id "
            + "where u.tenant_id = ? and r.role_key = 'admin' and u.del_flag = '0' "
            + "and u.dept_id is not null order by u.user_id limit 1", DemoShowcaseDb.TENANT_ID);
        if (deptId == null) {
            deptId = db.queryLong("select dept_id from sys_dept where tenant_id = ? and parent_id = 0 "
                + "order by dept_id limit 1", DemoShowcaseDb.TENANT_ID);
        }
        if (deptId == null) {
            db.insert("sys_dept", null, DemoShowcaseDb.row("tenant_id", DemoShowcaseDb.TENANT_ID,
                "parent_id", 0, "ancestors", "0", "dept_name", "演示企业", "order_num", 0,
                "status", "0", "del_flag", "0", "create_by", 1, "create_time", LocalDateTime.now()));
            deptId = db.queryLong("select dept_id from sys_dept where tenant_id = ? and parent_id = 0 "
                + "order by dept_id desc limit 1", DemoShowcaseDb.TENANT_ID);
        }
        return deptId;
    }

    private Map<String, Long> ensureDepartments(long rootId, LocalDateTime now) {
        Map<String, Long> result = new HashMap<>();
        String[][] departments = {
            {"operations", "运营中心"}, {"finance", "财务部"},
            {"warehouse", "仓储物流部"}, {"agent", "渠道代管部"}
        };
        long fixedId = 9904240201L;
        for (String[] item : departments) {
            Long deptId = db.queryLong("select dept_id from sys_dept where tenant_id = ? and dept_name = ? "
                + "and del_flag = '0' order by dept_id limit 1", DemoShowcaseDb.TENANT_ID, item[1]);
            if (deptId == null) {
                deptId = fixedId++;
            db.insertIgnoreId("sys_dept", "dept_id", deptId, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID, "parent_id", rootId,
                    "ancestors", "0," + rootId, "dept_name", item[1], "order_num", fixedId,
                    "status", "0", "del_flag", "0", "create_by", 1, "create_time", now));
            }
            result.put(item[0], deptId);
        }
        return result;
    }

    private Map<String, Long> ensureEmployees(Map<String, Long> departments, Map<String, Long> roles,
                                             LocalDateTime now) {
        record Employee(String key, String username, String nickname, String department, String role) {
        }
        List<Employee> employees = List.of(
            new Employee("ops", "ops@990424", "运营小助手", "operations", "ops"),
            new Employee("finance", "finance@990424", "财务小管家", "finance", "finance"),
            new Employee("agent", "agent@990424", "渠道代管", "agent", "agent"),
            new Employee("warehouse", "warehouse@990424", "仓管小王", "warehouse", "warehouse")
        );
        Map<String, Long> result = new HashMap<>();
        long fixedUserId = 9904240101L;
        for (Employee employee : employees) {
            Long userId = db.queryLong("select user_id from sys_user where user_name = ? limit 1", employee.username());
            Map<String, Object> values = DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "dept_id", departments.get(employee.department()),
                "nick_name", employee.nickname(), "user_type", "sys_user",
                "password", DemoShowcaseDb.PASSWORD_HASH, "status", "0", "del_flag", "0",
                "update_by", 1, "update_time", now);
            if (userId == null) {
                userId = fixedUserId++;
                values.put("user_name", employee.username());
                values.put("create_by", 1);
                values.put("create_time", now);
                db.insertId("sys_user", "user_id", userId, values);
            } else {
                db.update("update sys_user set tenant_id = ?, dept_id = ?, nick_name = ?, password = ?, "
                    + "status = '0', del_flag = '0', update_time = ? where user_id = ?",
                    DemoShowcaseDb.TENANT_ID, departments.get(employee.department()), employee.nickname(),
                    DemoShowcaseDb.PASSWORD_HASH, now, userId);
            }
            db.update("delete from sys_user_role where user_id = ?", userId);
            db.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roles.get(employee.role()));
            result.put(employee.key(), userId);
        }
        return result;
    }

    private void syncRoleMenus(Map<String, Long> roles) {
        String packageMenus = db.queryForString("select p.menu_ids from sys_tenant_package p "
            + "join sys_tenant t on t.package_id = p.package_id where t.tenant_id = ?", DemoShowcaseDb.TENANT_ID);
        if (packageMenus != null && !packageMenus.isBlank()) {
            List<Long> menuIds = Arrays.stream(packageMenus.split(",")).map(String::trim)
                .filter(s -> !s.isEmpty()).map(Long::valueOf).toList();
            replaceMenus(roles.get("admin"), menuIds);
        }
        replaceMenus(roles.get("ops"), db.queryLongs("select menu_id from sys_menu where "
            + "(menu_id between 9000 and 9019 or menu_id between 900501 and 901999)"));
        replaceMenus(roles.get("finance"), db.queryLongs("select menu_id from sys_menu where menu_id in "
            + "(9000,9001,9005,9008,9009,9016,901601,901604)"));
        replaceMenus(roles.get("agent"), db.queryLongs("select menu_id from sys_menu where menu_id in "
            + "(9000,9001,9003,9004,9005,9006,9019,900601)"));
        replaceMenus(roles.get("warehouse"), db.queryLongs("select menu_id from sys_menu where menu_id in "
            + "(9000,9001,9003,9005,9017,9018,901701,901702,901703,901704,"
            + "901801,901802,901803,901804)"));
    }

    private void replaceMenus(long roleId, List<Long> menuIds) {
        db.update("delete from sys_role_menu where role_id = ?", roleId);
        for (Long menuId : menuIds) {
            db.update("insert ignore into sys_role_menu (role_id, menu_id) values (?, ?)", roleId, menuId);
        }
    }

    private long ensureMerchant(String code, String username, String name, String contact, String phone,
                                LocalDateTime now) {
        Long id = db.queryLong("select id from merchant where tenant_id = ? and code = ? limit 1",
            DemoShowcaseDb.TENANT_ID, code);
        if (id == null) {
            db.insert("merchant", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "code", code, "username", username, "name", name,
                "contact", contact, "phone", phone, "password", DemoShowcaseDb.PASSWORD_HASH,
                "failed_attempts", 0, "status", "0", "create_time", now, "update_time", now));
            id = db.queryLong("select id from merchant where tenant_id = ? and code = ? order by id desc limit 1",
                DemoShowcaseDb.TENANT_ID, code);
        } else {
            db.update("update merchant set username = ?, name = ?, contact = ?, phone = ?, password = ?, "
                + "failed_attempts = 0, locked_until = null, status = '0', update_time = ? where id = ?",
                username, name, contact, phone, DemoShowcaseDb.PASSWORD_HASH, now, id);
        }
        return id;
    }

    private long ensureStore(Long merchantId, String code, String name, String city, String address,
                             LocalDateTime now) {
        Long id = db.queryLong("select id from store where tenant_id = ? and code = ? limit 1",
            DemoShowcaseDb.TENANT_ID, code);
        if (id == null) {
            db.insert("store", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "merchant_id", merchantId, "org_type", "STORE",
                "code", code, "name", name, "contact_name", "店长", "contact_phone", "13800002000",
                "province", city, "city", city, "district", "演示区", "address", address,
                "password", DemoShowcaseDb.PASSWORD_HASH, "failed_attempts", 0, "status", "0",
                "create_time", now, "update_time", now));
            id = db.queryLong("select id from store where tenant_id = ? and code = ? order by id desc limit 1",
                DemoShowcaseDb.TENANT_ID, code);
        } else {
            db.update("update store set merchant_id = ?, org_type = 'STORE', name = ?, city = ?, address = ?, "
                + "password = ?, failed_attempts = 0, locked_until = null, status = '0', update_time = ? where id = ?",
                merchantId, name, city, address, DemoShowcaseDb.PASSWORD_HASH, now, id);
        }
        return id;
    }

    private long ensureStaff(long storeId, String name, LocalDateTime now) {
        Long id = db.queryLong("select id from salesperson where tenant_id = ? and store_id = ? and name = ? "
            + "order by id limit 1", DemoShowcaseDb.TENANT_ID, storeId, name);
        if (id == null) {
            db.insert("salesperson", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "store_id", storeId, "name", name,
                "password", DemoShowcaseDb.PASSWORD_HASH, "is_default", "1", "failed_attempts", 0,
                "status", "0", "create_time", now, "update_time", now));
            id = db.queryLong("select id from salesperson where tenant_id = ? and store_id = ? and name = ? "
                + "order by id desc limit 1", DemoShowcaseDb.TENANT_ID, storeId, name);
        } else {
            db.update("update salesperson set password = ?, failed_attempts = 0, locked_until = null, "
                + "status = '0', update_time = ? where id = ?", DemoShowcaseDb.PASSWORD_HASH, now, id);
        }
        return id;
    }

    private void ensureScopes(Long agentUserId, Long warehouseUserId, List<Long> merchants, List<Long> stores,
                              long warehouseId) {
        if (agentUserId != null) {
            db.update("delete from user_merchant_scope where tenant_id = ? and user_id = ?",
                DemoShowcaseDb.TENANT_ID, agentUserId);
            db.update("delete from user_store_scope where tenant_id = ? and user_id = ?",
                DemoShowcaseDb.TENANT_ID, agentUserId);
            for (Long merchantId : merchants) {
                db.insert("user_merchant_scope", null, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID, "user_id", agentUserId, "merchant_id", merchantId));
            }
            for (Long storeId : stores) {
                db.insert("user_store_scope", null, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID, "user_id", agentUserId, "store_id", storeId));
            }
        }
        if (warehouseUserId != null) {
            db.update("delete from user_store_scope where tenant_id = ? and user_id = ?",
                DemoShowcaseDb.TENANT_ID, warehouseUserId);
            db.insert("user_store_scope", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "user_id", warehouseUserId, "store_id", warehouseId));
        }
    }

    private void ensureDefaultConfigs(LocalDateTime now) {
        db.update("insert ignore into qrcode_risk_config (tenant_id, create_time, update_time) values (?, ?, ?)",
            DemoShowcaseDb.TENANT_ID, now, now);
        db.update("insert into staff_commission_config "
            + "(tenant_id, enabled, rate, settle_days, channels, create_time, update_time) "
            + "values (?, '1', 5.00, 7, 'OFFLINE_WECHAT', ?, ?) "
            + "on duplicate key update update_time = values(update_time)",
            DemoShowcaseDb.TENANT_ID, now, now);
    }

    public record OrgContext(Map<String, Long> roles, long rootDeptId, Map<String, Long> departments,
                             Map<String, Long> employees, List<Long> merchants, List<Long> stores,
                             long warehouse, List<Long> staff) {
    }
}
