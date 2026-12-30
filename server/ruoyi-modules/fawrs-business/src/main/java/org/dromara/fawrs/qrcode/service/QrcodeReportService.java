package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.service.SaleReturnAssembler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 活码上报状态流转（PRD §18.3/§18.6，同事务随销售单提交/退货）：
 * 提交销售 → 整单唯一码原子翻「已上报」+ 落 sale_order_qrcode 关联；
 * 取消/作废/退货 → 涉及明细的已上报码回滚「未上报」（已领奖码不动，状态机无回滚边）。
 */
@Service
@RequiredArgsConstructor
public class QrcodeReportService {

    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodeCycleService cycleService;

    /**
     * 提交关联：优先按 SKU 归集 traceCodes，旧客户端回退按条码归集 uniqueValues。
     * 任一码非法即抛错整单回滚（调用方事务内）。
     */
    public void bindAndFlip(StoreLoginUser user, SaleOrder order, List<SaleOrderItem> orderItems,
                            List<SaleSubmitBody.ItemInput> inputs,
                            ClaimOwnerAssignment ownerAssignment) {
        Map<String, List<String>> valuesBySku = new LinkedHashMap<>();
        Map<String, List<String>> valuesByBarcode = new LinkedHashMap<>();
        for (SaleSubmitBody.ItemInput input : inputs) {
            List<String> values = input.getTraceCodes() != null && !input.getTraceCodes().isEmpty()
                ? input.getTraceCodes() : input.getUniqueValues();
            if (values == null || values.isEmpty()) {
                continue;
            }
            if (input.getSkuId() != null) {
                valuesBySku.computeIfAbsent(skuKey(input.getSkuId()), key -> new ArrayList<>()).addAll(values);
            }
            if (StringUtils.isNotBlank(input.getBarcode())) {
                valuesByBarcode.computeIfAbsent(barcodeKey(input.getBarcode()), key -> new ArrayList<>())
                    .addAll(values);
            }
        }
        if (valuesBySku.isEmpty() && valuesByBarcode.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        Map<Long, QrcodeActivity> activityCache = new LinkedHashMap<>();
        for (SaleOrderItem item : orderItems) {
            List<String> values = item.getSkuId() == null ? null : valuesBySku.get(skuKey(item.getSkuId()));
            if (values == null) {
                values = valuesByBarcode.get(barcodeKey(item.getBarcode()));
            }
            if (values == null || values.isEmpty()) {
                continue;
            }
            if (values.size() != item.getQty()) {
                throw new ServiceException("[" + item.getProductName() + "] 活码数量(" + values.size()
                    + ")与销售数量(" + item.getQty() + ")不一致");
            }
            Set<String> distinct = new HashSet<>(values);
            if (distinct.size() != values.size()) {
                throw new ServiceException("[" + item.getProductName() + "] 活码重复提交，请检查");
            }
            for (String value : values) {
                flipToReported(user, order, item, StringUtils.trim(value), now, activityCache,
                    ownerAssignment);
            }
        }
    }

    private String skuKey(Long skuId) {
        return "SKU:" + skuId;
    }

    private String barcodeKey(String barcode) {
        return "BC:" + StringUtils.trim(barcode);
    }

    /**
     * 退货/作废回滚：按退货行从明细关联码中挑「已上报」的前 qty 个翻回「未上报」（FIFO）。
     * 已领奖码不回滚（状态机 2 无回滚边）；行保留作历史。
     */
    @Transactional(rollbackFor = Exception.class)
    public void rollback(String tenantId, String returnOrderNo,
                         List<SaleReturnAssembler.ReturnLine> lines) {
        for (SaleReturnAssembler.ReturnLine line : lines) {
            List<SaleOrderQrcode> links = orderQrcodeMapper.selectList(new LambdaQueryWrapper<SaleOrderQrcode>()
                .eq(SaleOrderQrcode::getItemId, line.item().getId())
                .orderByAsc(SaleOrderQrcode::getId));
            if (links.isEmpty()) {
                continue;
            }
            List<Long> codeIds = links.stream().map(SaleOrderQrcode::getCodeId).toList();
            Long inflight = uniqueCodeMapper.selectCount(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .in(QrcodeUniqueCode::getId, codeIds)
                .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
                .isNotNull(QrcodeUniqueCode::getClaimInflightNo));
            if (inflight != null && inflight > 0) {
                throw new ServiceException("溯源码奖励正在发放处理中，暂不能退货或作废");
            }
            List<QrcodeUniqueCode> reported = uniqueCodeMapper.selectList(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .in(QrcodeUniqueCode::getId, codeIds)
                .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
                .isNull(QrcodeUniqueCode::getClaimInflightNo)
                .orderByAsc(QrcodeUniqueCode::getId)
                .last("limit " + line.qty()));
            int processed = 0;
            LocalDateTime now = LocalDateTime.now();
            for (QrcodeUniqueCode code : reported) {
                int updated = uniqueCodeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
                    .eq(QrcodeUniqueCode::getId, code.getId())
                    .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
                    .isNull(QrcodeUniqueCode::getClaimInflightNo)
                    .set(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_UNREPORTED)
                    .set(QrcodeUniqueCode::getReportOrderNo, null)
                    .set(QrcodeUniqueCode::getReportTime, null)
                    .set(QrcodeUniqueCode::getReturnFlag, "1")
                    .set(QrcodeUniqueCode::getReturnTime, now)
                    .set(QrcodeUniqueCode::getReturnOrderNo, returnOrderNo)
                    .set(QrcodeUniqueCode::getUpdateTime, now));
                if (updated == 0) {
                    QrcodeUniqueCode current = uniqueCodeMapper.selectById(code.getId());
                    if (current != null && QrcodeUniqueCode.STATUS_REPORTED.equals(current.getStatus())
                        && StringUtils.isNotBlank(current.getClaimInflightNo())) {
                        throw new ServiceException("溯源码奖励正在发放处理中，暂不能退货或作废");
                    }
                    throw new ServiceException("溯源码状态已变化，请刷新后重试");
                }
                processed++;
            }

            int remaining = line.qty() - processed;
            if (remaining > 0) {
                List<QrcodeUniqueCode> claimed = uniqueCodeMapper.selectList(new LambdaQueryWrapper<QrcodeUniqueCode>()
                    .in(QrcodeUniqueCode::getId, codeIds)
                    .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_CLAIMED)
                    .eq(QrcodeUniqueCode::getReturnFlag, "0")
                    .orderByAsc(QrcodeUniqueCode::getId)
                    .last("limit " + remaining));
                for (QrcodeUniqueCode code : claimed) {
                    int updated = uniqueCodeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
                        .eq(QrcodeUniqueCode::getId, code.getId())
                        .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_CLAIMED)
                        .eq(QrcodeUniqueCode::getReturnFlag, "0")
                        .set(QrcodeUniqueCode::getReturnFlag, "1")
                        .set(QrcodeUniqueCode::getReturnTime, now)
                        .set(QrcodeUniqueCode::getReturnOrderNo, returnOrderNo)
                        .set(QrcodeUniqueCode::getUpdateTime, now));
                    if (updated == 0) {
                        throw new ServiceException("已领奖溯源码状态已变化，请刷新后重试");
                    }
                }
            }
        }
    }

    private void flipToReported(StoreLoginUser user, SaleOrder order, SaleOrderItem item, String uniqueValue,
                                LocalDateTime now, Map<Long, QrcodeActivity> activityCache,
                                ClaimOwnerAssignment ownerAssignment) {
        QrcodeUniqueCode code = uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue));
        if (code == null) {
            throw new ServiceException("活码不存在：" + uniqueValue);
        }
        if (code.getSkuId() != null) {
            if (!code.getSkuId().equals(item.getSkuId())) {
                throw new ServiceException("活码与商品 SKU 不匹配：" + uniqueValue);
            }
        } else if (!code.getBarcode().equals(item.getBarcode())) {
            throw new ServiceException("活码与商品条码不匹配：" + uniqueValue);
        }
        validateMerchantScope(order, code, activityCache);
        int updated = uniqueCodeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getId, code.getId())
            .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_UNREPORTED)
            .set(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
            .set(QrcodeUniqueCode::getReportOrderNo, order.getOrderNo())
            .set(QrcodeUniqueCode::getReportTime, now)
            .set(QrcodeUniqueCode::getReportMerchantId, order.getMerchantId())
            .set(QrcodeUniqueCode::getReportStoreId, order.getStoreId())
            .set(QrcodeUniqueCode::getReportOperatorType, user.getIdentity())
            .set(QrcodeUniqueCode::getReportOperatorId, "staff".equals(user.getIdentity())
                ? user.getSalespersonId() : user.getUserId())
            .set(QrcodeUniqueCode::getReportOperatorName, user.getDisplayName())
            .set(QrcodeUniqueCode::getClaimSalespersonId, ownerAssignment.salespersonId())
            .set(QrcodeUniqueCode::getClaimOwnerSource, ownerAssignment.source())
            .set(QrcodeUniqueCode::getClaimOwnerAssignedBy, ownerAssignment.assignedBy())
            .set(QrcodeUniqueCode::getClaimOwnerAssignedTime, ownerAssignment.assignedTime())
            .set(QrcodeUniqueCode::getReturnFlag, "0")
            .set(QrcodeUniqueCode::getReturnTime, null)
            .set(QrcodeUniqueCode::getReturnOrderNo, null)
            .set(QrcodeUniqueCode::getUpdateTime, now));
        if (updated == 0) {
            if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                throw new ServiceException(QrcodeScanService.MSG_CLAIMED + "：" + uniqueValue);
            }
            throw new ServiceException("活码已上报过销售，请勿重复报单：" + uniqueValue);
        }
        SaleOrderQrcode link = new SaleOrderQrcode();
        link.setTenantId(user.getTenantId());
        link.setOrderId(order.getId());
        link.setItemId(item.getId());
        link.setCodeId(code.getId());
        link.setUniqueValue(uniqueValue);
        link.setCreateTime(now);
        orderQrcodeMapper.insert(link);

        code.setReportOrderNo(order.getOrderNo());
        code.setReportMerchantId(order.getMerchantId());
        code.setReportStoreId(order.getStoreId());
        code.setReportOperatorType(user.getIdentity());
        code.setReportOperatorId("staff".equals(user.getIdentity())
            ? user.getSalespersonId() : user.getUserId());
        code.setReportOperatorName(user.getDisplayName());
        code.setClaimSalespersonId(ownerAssignment.salespersonId());
        code.setClaimOwnerSource(ownerAssignment.source());
        code.setClaimOwnerAssignedBy(ownerAssignment.assignedBy());
        code.setClaimOwnerAssignedTime(ownerAssignment.assignedTime());
        code.setReportTime(now);
        cycleService.createForReport(code, order, item, link, ownerAssignment, now);
    }

    private void validateMerchantScope(SaleOrder order, QrcodeUniqueCode code,
                                       Map<Long, QrcodeActivity> activityCache) {
        if ("WAREHOUSE".equals(order.getBusinessChannel()) || order.getMerchantId() == null) {
            return;
        }
        QrcodeActivity activity = activityCache.computeIfAbsent(code.getActivityId(), activityMapper::selectById);
        if (activity == null || StringUtils.isBlank(activity.getMerchantScope())) {
            return;
        }
        String merchantId = order.getMerchantId() == null ? null : String.valueOf(order.getMerchantId());
        boolean allowed = Arrays.stream(activity.getMerchantScope().split(","))
            .map(String::trim)
            .map(token -> token.replace("[", "").replace("]", "").replace("\"", "").trim())
            .filter(StringUtils::isNotBlank)
            .anyMatch(token -> token.equals(merchantId));
        if (!allowed) {
            throw new ServiceException("当前商家不在该活动的参与范围内");
        }
    }
}
