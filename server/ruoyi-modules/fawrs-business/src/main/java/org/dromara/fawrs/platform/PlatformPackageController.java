package org.dromara.fawrs.platform;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.billing.domain.RechargePackage;
import org.dromara.fawrs.billing.mapper.RechargePackageMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 平台总后台-充值档位（CRUD + 上下架）
 */
@RestController
@RequestMapping("/fawrs/platform/package")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:platform:package")
public class PlatformPackageController {

    private final RechargePackageMapper rechargePackageMapper;

    @GetMapping("/page")
    public TableDataInfo<RechargePackage> page(@RequestParam(required = false) String status, PageQuery pageQuery) {
        PlatformGuard.requirePlatform();
        Page<RechargePackage> page = rechargePackageMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<RechargePackage>()
                .eq(StringUtils.isNotBlank(status), RechargePackage::getStatus, status)
                .orderByAsc(RechargePackage::getSort));
        return TableDataInfo.build(page);
    }

    @PostMapping
    public R<Void> add(@RequestBody RechargePackage body) {
        PlatformGuard.requirePlatform();
        validate(body);
        body.setId(null);
        body.setCreateTime(LocalDateTime.now());
        rechargePackageMapper.insert(body);
        return R.ok();
    }

    @PutMapping
    public R<Void> edit(@RequestBody RechargePackage body) {
        PlatformGuard.requirePlatform();
        if (body.getId() == null) {
            throw new ServiceException("档位 id 不能为空");
        }
        validate(body);
        body.setUpdateTime(LocalDateTime.now());
        rechargePackageMapper.updateById(body);
        return R.ok();
    }

    /**
     * 上架/下架
     */
    @PutMapping("/status/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        PlatformGuard.requirePlatform();
        if (!StringUtils.equalsAny(status, "0", "1")) {
            throw new ServiceException("状态值不正确");
        }
        RechargePackage update = new RechargePackage();
        update.setId(id);
        update.setStatus(status);
        update.setUpdateTime(LocalDateTime.now());
        rechargePackageMapper.updateById(update);
        return R.ok();
    }

    private void validate(RechargePackage body) {
        if (StringUtils.isBlank(body.getName()) || body.getBuyQty() == null || body.getBuyQty() <= 0
            || body.getPrice() == null || body.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ServiceException("档位名称/购买件数/售价必须有效");
        }
        if (body.getGiftQty() == null || body.getGiftQty() < 0) {
            body.setGiftQty(0);
        }
        if (StringUtils.isBlank(body.getStatus())) {
            body.setStatus("0");
        }
    }
}
