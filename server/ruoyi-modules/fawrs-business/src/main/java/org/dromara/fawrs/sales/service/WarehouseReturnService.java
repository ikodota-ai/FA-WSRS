package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeScanService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.dto.WarehouseReturnScanBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WarehouseReturnService {

    private final WarehouseAccessService warehouseAccess;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeCodeCycleMapper cycleMapper;
    private final SaleOrderMapper orderMapper;
    private final SaleOrderItemMapper itemMapper;
    private final QrcodeSignService signService;
    private final QrcodeScanLogMapper scanLogMapper;
    private final SaleReturnService saleReturnService;
    private final WarehouseCodeInputParser parser;

    public Map<String, Object> scan(StoreLoginUser user, WarehouseReturnScanBody body,
                                    String ip, String userAgent) {
        warehouseAccess.requireWarehouse(user, body.getWarehouseId());
        WarehouseCodeInputParser.Parsed parsed = null;
        QrcodeUniqueCode code = null;
        try {
            parsed = parser.parse(body.getContent());
            code = findCode(user, parsed);
            if (parsed.sign() != null && !signService.verify(user.getTenantId(), parsed.uniqueValue(),
                code.getActivityId(), parsed.sign())) {
                throw new ServiceException(QrcodeScanService.MSG_INVALID);
            }
            if (code.getCurrentCycleId() == null) {
                throw new ServiceException("该溯源码没有可退的当前销售周期，或已经退货");
            }
            QrcodeCodeCycle cycle = cycleMapper.selectById(code.getCurrentCycleId());
            if (cycle == null || !java.util.Objects.equals(cycle.getTenantId(), user.getTenantId())
                || !java.util.Objects.equals(cycle.getCodeId(), code.getId())
                || QrcodeCodeCycle.STATUS_RETURNED.equals(cycle.getStatus())) {
                throw new ServiceException("该溯源码不属于当前可退销售周期，或已经退货");
            }
            SaleOrder order = orderMapper.selectById(cycle.getOrderId());
            Long actualWarehouseId = order == null ? null
                : order.getWarehouseId() != null ? order.getWarehouseId() : order.getStoreId();
            boolean warehouseSale = order != null
                && SaleSubmitOptions.CHANNEL_WAREHOUSE.equals(order.getBusinessChannel());
            boolean mallShipment = order != null
                && SaleSubmitOptions.CHANNEL_MALL.equals(order.getBusinessChannel())
                && order.getWarehouseId() != null;
            if (order == null || !java.util.Objects.equals(order.getTenantId(), user.getTenantId())
                || (!warehouseSale && !mallShipment)
                || !java.util.Objects.equals(actualWarehouseId, body.getWarehouseId())) {
                throw new ServiceException("只能退本仓发出的销售单");
            }
            SaleOrderItem item = itemMapper.selectById(cycle.getOrderItemId());
            if (item == null || !java.util.Objects.equals(item.getOrderId(), order.getId())) {
                throw new ServiceException("溯源码对应的销售明细不存在");
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("orderId", order.getId());
            result.put("orderNo", order.getOrderNo());
            result.put("orderItemId", item.getId());
            result.put("codeId", code.getId());
            result.put("cycleId", cycle.getId());
            result.put("uniqueValue", code.getUniqueValue());
            result.put("cycleStatus", cycle.getStatus());
            result.put("rewardOutcome", cycle.getRewardOutcome());
            result.put("productName", item.getProductName());
            result.put("colorName", item.getColorName());
            result.put("sizeName", item.getSizeName());
            record(user, code, parsed, QrcodeScanLog.RESULT_NORMAL, null, ip, userAgent);
            return result;
        } catch (ServiceException exception) {
            record(user, code, parsed, QrcodeScanLog.RESULT_ABNORMAL,
                exception.getMessage(), ip, userAgent);
            throw exception;
        }
    }

    public Map<String, Object> submit(StoreLoginUser user, SaleReturnBody body) {
        if (body.getWarehouseId() == null) {
            throw new ServiceException("请选择退货仓库");
        }
        warehouseAccess.requireWarehouse(user, body.getWarehouseId());
        if (body.getOrderId() == null || StringUtils.isBlank(body.getRequestId())
            || StringUtils.isBlank(body.getReason())) {
            throw new ServiceException("退货单号、幂等键和退货原因不能为空");
        }
        List<SaleReturnBody.ItemInput> items = body.getItems();
        if (items == null || items.isEmpty()) {
            throw new ServiceException("请至少扫描一枚退回溯源码");
        }
        for (SaleReturnBody.ItemInput item : items) {
            if (item == null || item.getOrderItemId() == null
                || !Integer.valueOf(1).equals(item.getQty())
                || item.getTraceCodes() == null || item.getTraceCodes().size() != 1
                || StringUtils.isBlank(item.getTraceCodes().get(0))) {
                throw new ServiceException("仓库退货必须按溯源码逐件提交，每件数量为 1");
            }
        }
        body.setType("partial");
        return saleReturnService.submitReturn(user, body);
    }

    private QrcodeUniqueCode findCode(StoreLoginUser user,
                                       WarehouseCodeInputParser.Parsed parsed) {
        QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getTenantId, user.getTenantId())
            .eq(QrcodeUniqueCode::getUniqueValue, parsed.uniqueValue()));
        if (code == null) {
            throw new ServiceException(QrcodeScanService.MSG_INVALID);
        }
        return code;
    }

    private void record(StoreLoginUser user, QrcodeUniqueCode code,
                        WarehouseCodeInputParser.Parsed parsed, String result,
                        String reason, String ip, String userAgent) {
        QrcodeScanLog log = new QrcodeScanLog();
        log.setTenantId(user.getTenantId());
        log.setCodeId(code == null ? null : code.getId());
        log.setCycleId(code == null ? null : code.getCurrentCycleId());
        log.setUniqueValue(parsed == null ? null : parsed.uniqueValue());
        log.setRawValue(StringUtils.substring(parsed == null ? null : parsed.raw(), 0, 500));
        log.setScene(QrcodeScanLog.SCENE_WAREHOUSE_RETURN);
        log.setResult(result);
        log.setReason(reason);
        log.setScannerType(user.getIdentity());
        log.setScannerId(String.valueOf(user.getUserId()));
        log.setIp(StringUtils.substring(ip, 0, 64));
        log.setUserAgent(StringUtils.substring(userAgent, 0, 500));
        log.setCreateTime(LocalDateTime.now());
        scanLogMapper.insert(log);
    }
}
