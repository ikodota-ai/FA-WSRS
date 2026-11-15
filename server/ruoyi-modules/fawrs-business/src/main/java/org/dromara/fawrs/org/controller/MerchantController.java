package org.dromara.fawrs.org.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.service.MerchantService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 商家管理（批发商后台）
 */
@RestController
@RequestMapping("/fawrs/org/merchant")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:merchant:list")
public class MerchantController {

    private final MerchantService merchantService;

    @GetMapping("/list")
    public TableDataInfo<Merchant> list(@RequestParam(required = false) String keyword,
                                        @RequestParam(required = false) String status,
                                        PageQuery pageQuery) {
        return merchantService.pageList(keyword, status, pageQuery);
    }

    @GetMapping("/{id}")
    public R<Merchant> getInfo(@PathVariable Long id) {
        return R.ok(merchantService.getById(id));
    }

    @PostMapping
    public R<String> add(@RequestBody Map<String, String> body) {
        Merchant merchant = new Merchant();
        merchant.setCode(body.get("code"));
        merchant.setUsername(body.get("username"));
        merchant.setName(body.get("name"));
        merchant.setContact(body.get("contact"));
        merchant.setPhone(body.get("phone"));
        merchant.setRemark(body.get("remark"));
        return R.ok("创建成功", merchantService.add(merchant, body.get("password")));
    }

    @PutMapping
    public R<Void> edit(@RequestBody Merchant merchant) {
        merchantService.edit(merchant);
        return R.ok();
    }

    @PutMapping("/status/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        merchantService.changeStatus(id, status);
        return R.ok();
    }

    @PutMapping("/reset-password/{id}")
    public R<Void> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> body) {
        merchantService.resetPassword(id, body.get("password"));
        return R.ok();
    }
}
