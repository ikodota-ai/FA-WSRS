package org.dromara.fawrs.platform.subuser;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.platform.PlatformGuard;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 平台子账号与代理商管理（平台运营）：建人 + 派角色（功能权限）+ 企业数据范围 + 开户配额
 */
@RestController
@RequestMapping("/fawrs/platform/subuser")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:platform:subuser")
public class PlatformSubUserController {

    private final PlatformSubUserService platformSubUserService;

    /**
     * 子账号分页
     */
    @GetMapping("/page")
    public TableDataInfo<Map<String, Object>> page(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String status,
                                                   PageQuery pageQuery) {
        PlatformGuard.requirePlatform();
        return platformSubUserService.page(keyword, status, pageQuery);
    }

    /**
     * 详情（编辑回显）
     */
    @GetMapping("/{userId}")
    public R<Map<String, Object>> detail(@PathVariable Long userId) {
        PlatformGuard.requirePlatform();
        return R.ok(platformSubUserService.detail(userId));
    }

    /**
     * 创建平台子账号
     */
    @PostMapping
    public R<Long> create(@RequestBody Map<String, Object> body) {
        PlatformGuard.requirePlatform();
        Long userId = platformSubUserService.create(
            (String) body.get("userName"), (String) body.get("nickName"), (String) body.get("password"),
            (String) body.get("phonenumber"), (String) body.get("remark"),
            longList(body.get("roleIds")), stringList(body.get("tenantIds")), intValue(body.get("quota")));
        return R.ok("创建成功", userId);
    }

    /**
     * 编辑平台子账号
     */
    @PutMapping("/{userId}")
    public R<Void> edit(@PathVariable Long userId, @RequestBody Map<String, Object> body) {
        PlatformGuard.requirePlatform();
        platformSubUserService.edit(userId,
            (String) body.get("nickName"), (String) body.get("phonenumber"), (String) body.get("remark"),
            longList(body.get("roleIds")), stringList(body.get("tenantIds")), intValue(body.get("quota")));
        return R.ok();
    }

    /**
     * 停用/恢复
     */
    @PutMapping("/{userId}/status/{status}")
    public R<Void> changeStatus(@PathVariable Long userId, @PathVariable String status) {
        PlatformGuard.requirePlatform();
        platformSubUserService.changeStatus(userId, status);
        return R.ok();
    }

    /**
     * 重置密码
     */
    @PutMapping("/{userId}/password")
    public R<Void> resetPassword(@PathVariable Long userId, @RequestBody Map<String, Object> body) {
        PlatformGuard.requirePlatform();
        platformSubUserService.resetPassword(userId, (String) body.get("password"));
        return R.ok();
    }

    /**
     * 删除（级联清范围与配额）
     */
    @DeleteMapping("/{userId}")
    public R<Void> delete(@PathVariable Long userId) {
        PlatformGuard.requirePlatform();
        platformSubUserService.delete(userId);
        return R.ok();
    }

    /**
     * 平台角色选项
     */
    @GetMapping("/role-options")
    public R<List<Map<String, Object>>> roleOptions() {
        PlatformGuard.requirePlatform();
        return R.ok(platformSubUserService.roleOptions());
    }

    /**
     * 企业选项（授权勾选）
     */
    @GetMapping("/tenant-options")
    public R<List<Map<String, Object>>> tenantOptions() {
        PlatformGuard.requirePlatform();
        return R.ok(platformSubUserService.tenantOptions());
    }

    @SuppressWarnings("unchecked")
    private List<Long> longList(Object value) {
        if (value == null) {
            return null;
        }
        return ((List<Object>) value).stream().map(item -> Long.valueOf(item.toString())).toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> stringList(Object value) {
        if (value == null) {
            return null;
        }
        return ((List<Object>) value).stream().map(Object::toString).toList();
    }

    private Integer intValue(Object value) {
        if (value == null || "".equals(value.toString())) {
            return null;
        }
        return Integer.valueOf(value.toString());
    }
}
