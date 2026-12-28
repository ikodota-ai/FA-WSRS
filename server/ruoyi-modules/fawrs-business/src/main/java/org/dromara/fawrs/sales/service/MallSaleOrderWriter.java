package org.dromara.fawrs.sales.service;

import cn.hutool.crypto.SecureUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.sales.dto.MallSaleImportRow;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 在同一数据库事务内逐单复用现有销售上报链路。
 */
@Service
@RequiredArgsConstructor
public class MallSaleOrderWriter {

    private final SaleService saleService;

    @Transactional(rollbackFor = Exception.class)
    public void write(String tenantId, Long batchId, String mchId, List<MallSaleImportValidator.OrderGroup> groups,
                      Long operatorId, String operatorName) {
        StoreLoginUser actor = new StoreLoginUser();
        actor.setTenantId(tenantId);
        actor.setUserId(operatorId);
        actor.setUsername(operatorName);
        actor.setNickname(operatorName);
        actor.setDisplayName(operatorName);
        actor.setIdentity(SaleReportContextResolver.IDENTITY_ADMIN);

        for (MallSaleImportValidator.OrderGroup group : groups) {
            if (group.duplicate()) {
                continue;
            }
            SaleSubmitBody body = new SaleSubmitBody();
            body.setRequestId(SecureUtil.sha256(tenantId + "|" + mchId + "|" + group.orderNo()));
            body.setSource("mall");
            body.setStoreId(group.store().getId());
            if (group.salesperson() != null) {
                body.setClaimSalespersonId(group.salesperson().getId());
                body.setSalespersonIds(List.of(group.salesperson().getId()));
            } else {
                body.setSalespersonIds(List.of());
            }
            List<SaleSubmitBody.ItemInput> items = new ArrayList<>();
            for (MallSaleImportRow row : group.rows()) {
                MallSaleCodeParser.ParsedCode parsed = MallSaleCodeParser.parse(row.getTraceCode());
                SaleSubmitBody.ItemInput item = new SaleSubmitBody.ItemInput();
                item.setSkuId(row.getSkuId());
                item.setBarcode(row.getBarcode());
                item.setQty(1);
                item.setTraceCodes(List.of(parsed.value()));
                items.add(item);
            }
            body.setItems(items);
            SaleSubmitOptions options = SaleSubmitOptions.manualMall(batchId, mchId, group.orderNo(),
                group.payloadHash(), group.saleTime());
            saleService.submit(actor, body, options);
        }
    }
}
