package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.dto.CustomerClaimResultView;
import org.dromara.fawrs.qrcode.domain.QrcodeDisplayStatus;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.dto.CustomerPrizeView;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class QrcodeCustomerPrizeService {

    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodePaymentOrderMapper paymentOrderMapper;
    private final QrcodeCodeStatusResolver statusResolver;
    private final QrcodeSkuService skuService;
    private final QrcodeSignService signService;

    public List<CustomerPrizeView> listForCustomer(String tenantId, Long customerId) {
        if (StringUtils.isBlank(tenantId) || customerId == null) {
            return List.of();
        }
        return TenantHelper.dynamic(tenantId, () -> doList(tenantId, customerId));
    }

    public CustomerClaimResultView resultForCustomer(String tenantId, Long customerId, Long codeId) {
        if (StringUtils.isBlank(tenantId) || customerId == null || codeId == null) {
            throw new ServiceException("无权查看该奖品", 403);
        }
        return TenantHelper.dynamic(tenantId, () -> {
            List<QrcodeWeworkBind> binds = bindMapper.selectList(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getTenantId, tenantId)
                .eq(QrcodeWeworkBind::getCodeId, codeId)
                .eq(QrcodeWeworkBind::getCustomerId, customerId));
            if (binds.isEmpty()) {
                throw new ServiceException("无权查看该奖品", 403);
            }
            Set<Long> bindIds = new HashSet<>();
            binds.forEach(bind -> bindIds.add(bind.getId()));
            return doResult(tenantId, codeId, bindIds);
        });
    }

    public CustomerClaimResultView resultForBind(String tenantId, Long codeId, Long bindId) {
        if (StringUtils.isBlank(tenantId) || codeId == null || bindId == null) {
            throw new ServiceException("无权查看该奖品", 403);
        }
        return TenantHelper.dynamic(tenantId, () -> {
            QrcodeWeworkBind bind = bindMapper.selectById(bindId);
            if (bind == null || !tenantId.equals(bind.getTenantId()) || !codeId.equals(bind.getCodeId())) {
                throw new ServiceException("无权查看该奖品", 403);
            }
            return doResult(tenantId, codeId, Set.of(bindId));
        });
    }

    private CustomerClaimResultView doResult(String tenantId, Long codeId, Set<Long> visibleBindIds) {
        QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getTenantId, tenantId)
            .eq(QrcodeUniqueCode::getId, codeId)
            .last("limit 1"));
        if (code == null) {
            throw new ServiceException("溯源码不存在", 404);
        }
        QrcodePaymentOrder order = paymentOrderMapper.selectOne(new LambdaQueryWrapper<QrcodePaymentOrder>()
            .eq(QrcodePaymentOrder::getTenantId, tenantId)
            .eq(QrcodePaymentOrder::getCodeId, codeId)
            .and(code.getCurrentCycleId() != null, wrapper -> wrapper
                .isNull(QrcodePaymentOrder::getCycleId)
                .or().eq(QrcodePaymentOrder::getCycleId, code.getCurrentCycleId()))
            .orderByDesc(QrcodePaymentOrder::getId)
            .last("limit 1"));
        QrcodeCodeStatusResolver.ClaimStatusView status = statusResolver.resolve(code, order);
        boolean winner = code.getClaimBindId() != null && visibleBindIds.contains(code.getClaimBindId());
        boolean paymentOwner = order != null && order.getBindId() != null
            && visibleBindIds.contains(order.getBindId());
        Integer amountFen = winner || paymentOwner ? code.getClaimAmount() : null;
        String packageInfo = null;
        return new CustomerClaimResultView(code.getId(), status.status().name(), status.reason(),
            order == null ? null : order.getStatus(), amountFen, packageInfo);
    }

    private List<CustomerPrizeView> doList(String tenantId, Long customerId) {
        List<QrcodeWeworkBind> binds = bindMapper.selectList(new LambdaQueryWrapper<QrcodeWeworkBind>()
            .eq(QrcodeWeworkBind::getTenantId, tenantId)
            .eq(QrcodeWeworkBind::getCustomerId, customerId));
        if (binds.isEmpty()) {
            return List.of();
        }
        Set<Long> bindIds = new HashSet<>();
        Set<Long> codeIds = new HashSet<>();
        for (QrcodeWeworkBind bind : binds) {
            bindIds.add(bind.getId());
            codeIds.add(bind.getCodeId());
        }
        List<QrcodeUniqueCode> codes = codeMapper.selectList(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getTenantId, tenantId)
            .in(QrcodeUniqueCode::getId, codeIds));
        if (codes.isEmpty()) {
            return List.of();
        }
        List<QrcodePaymentOrder> orders = paymentOrderMapper.selectList(
            new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getTenantId, tenantId)
                .in(QrcodePaymentOrder::getCodeId, codeIds)
                .orderByDesc(QrcodePaymentOrder::getId));
        Map<Long, QrcodePaymentOrder> latestOrder = new HashMap<>();
        Map<Long, QrcodeUniqueCode> codeById = new HashMap<>();
        for (QrcodeUniqueCode code : codes) {
            codeById.put(code.getId(), code);
        }
        for (QrcodePaymentOrder order : orders) {
            QrcodeUniqueCode code = codeById.get(order.getCodeId());
            if (code != null && code.getCurrentCycleId() != null && order.getCycleId() != null
                && !code.getCurrentCycleId().equals(order.getCycleId())) {
                continue;
            }
            latestOrder.putIfAbsent(order.getCodeId(), order);
        }
        codes.sort(Comparator.comparing(QrcodeUniqueCode::getId).reversed());
        List<CustomerPrizeView> result = new ArrayList<>(codes.size());
        for (QrcodeUniqueCode code : codes) {
            QrcodeCodeStatusResolver.ClaimStatusView status = statusResolver.resolve(code, latestOrder.get(code.getId()));
            boolean claimOwner = code.getClaimBindId() != null && bindIds.contains(code.getClaimBindId());
            QrcodeSkuService.SkuSnapshot sku = skuService.displayOf(code);
            String sign = signService.sign(tenantId, code.getUniqueValue(), code.getActivityId());
            String detailUrl = "/fawrs/qrcode/r?c=" + encode(code.getUniqueValue())
                + "&s=" + encode(sign);
            result.add(new CustomerPrizeView(code.getId(), code.getUniqueValue(),
                sku == null ? null : sku.productName(),
                sku == null ? null : sku.colorName(),
                sku == null ? null : sku.sizeName(),
                status.status().name(), statusText(status.status()),
                claimOwner ? code.getClaimAmount() : null,
                claimOwner ? code.getClaimTime() : null,
                code.getReturnTime(), claimOwner, status.claimable(), detailUrl));
        }
        return result;
    }

    private String statusText(QrcodeDisplayStatus status) {
        return switch (status) {
            case WAIT_REPORT -> "等待门店登记销售";
            case RETURNED -> "已退货，暂不可领取";
            case WAIT_CLAIM -> "已上报，可领取";
            case CLAIMING -> "奖励发放处理中";
            case CLAIMED -> "已领取";
            case CLAIMED_RETURNED -> "已领取，该商品已退货";
        };
    }

    private String encode(String value) {
        return URLEncoder.encode(StringUtils.defaultString(value), StandardCharsets.UTF_8);
    }
}
