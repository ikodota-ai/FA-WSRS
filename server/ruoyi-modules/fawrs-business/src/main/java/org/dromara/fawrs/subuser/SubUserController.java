package org.dromara.fawrs.subuser;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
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
 * 子账号管理（企业业务）：建人 + 派角色（功能权限）+ 商家/门店数据范围
 */
@RestController
@RequestMapping("/fawrs/subuser")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:subuser:list")
public class SubUserController {

    private final SubUserService subUserService;

    /**
     * 子账号分页
     */
    @GetMapping("/page")
    public TableDataInfo<Map<String, Object>> page(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String status,
                                                   PageQuery pageQuery) {
        return subUserService.page(keyword, status, pageQuery);
    }

    /**
     * 详情（编辑回显）
     */
    @GetMapping("/{userId}")
    public R<Map<String, Object>> detail(@PathVariable Long userId) {
        return R.ok(subUserService.detail(userId));
    }

    /**
     * 创建子账号
     */
    @PostMapping
    public R<Long> create(@RequestBody Map<String, Object> body) {
        Long userId = subUserService.create(
            (String) body.get("userName"), (String) body.get("nickName"), (String) body.get("password"),
            (String) body.get("phonenumber"), (String) body.get("remark"),
            longList(body.get("roleIds")), longList(body.get("merchantIds")), longList(body.get("storeIds")));
        return R.ok("创建成功", userId);
    }

    /**
     * 编辑子账号
     */
    @PutMapping("/{userId}")
    public R<Void> edit(@PathVariable Long userId, @RequestBody Map<String, Object> body) {
        subUserService.edit(userId,
            (String) body.get("nickName"), (String) body.get("phonenumber"), (String) body.get("remark"),
            longList(body.get("roleIds")), longList(body.get("merchantIds")), longList(body.get("storeIds")));
        return R.ok();
    }

    /**
     * 停用/恢复
     */
    @PutMapping("/{userId}/status/{status}")
    public R<Void> changeStatus(@PathVariable Long userId, @PathVariable String status) {
        subUserService.changeStatus(userId, status);
        return R.ok();
    }

    /**
     * 重置密码
     */
    @PutMapping("/{userId}/password")
    public R<Void> resetPassword(@PathVariable Long userId, @RequestBody Map<String, Object> body) {
        subUserService.resetPassword(userId, (String) body.get("password"));
        return R.ok();
    }

    /**
     * 删除（级联清数据范围）
     */
    @DeleteMapping("/{userId}")
    public R<Void> delete(@PathVariable Long userId) {
        subUserService.delete(userId);
        return R.ok();
    }

    /**
     * 本企业角色选项
     */
    @GetMapping("/role-options")
    public R<List<Map<String, Object>>> roleOptions() {
        return R.ok(subUserService.roleOptions());
    }

    /**
     * 数据范围勾选树（商家→门店）
     */
    @GetMapping("/scope-tree")
    public R<List<Map<String, Object>>> scopeTree() {
        return R.ok(subUserService.scopeTree());
    }

    @SuppressWarnings("unchecked")
    private List<Long> longList(Object value) {
        if (value == null) {
            return null;
        }
        return ((List<Object>) value).stream().map(item -> Long.valueOf(item.toString())).toList();
    }
}
