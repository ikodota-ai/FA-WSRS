package org.dromara.fawrs.sales.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 报销售装配（可单测）：同条码合并、数量校验
 */
public class SaleAssembler {

    /**
     * 合并同条码行（数量累加），保持首次出现顺序
     */
    public static List<SaleSubmitBody.ItemInput> mergeItems(List<SaleSubmitBody.ItemInput> items) {
        if (items == null || items.isEmpty()) {
            throw new ServiceException("销售明细不能为空");
        }
        Map<String, SaleSubmitBody.ItemInput> merged = new LinkedHashMap<>();
        for (SaleSubmitBody.ItemInput item : items) {
            if (item == null || StringUtils.isBlank(item.getBarcode())) {
                throw new ServiceException("明细中存在空条码");
            }
            int qty = item.getQty() == null ? 1 : item.getQty();
            if (qty <= 0) {
                throw new ServiceException("条码[" + item.getBarcode() + "]数量必须大于 0");
            }
            String barcode = StringUtils.trim(item.getBarcode());
            merged.compute(barcode, (key, exist) -> {
                if (exist == null) {
                    SaleSubmitBody.ItemInput fresh = new SaleSubmitBody.ItemInput();
                    fresh.setBarcode(barcode);
                    fresh.setQty(qty);
                    // OCR 草稿字段随首行保留（未知条码建档用）
                    fresh.setProductCode(item.getProductCode());
                    fresh.setProductName(item.getProductName());
                    fresh.setColorName(item.getColorName());
                    fresh.setSizeName(item.getSizeName());
                    fresh.setRetailPrice(item.getRetailPrice());
                    fresh.setOcrImage(item.getOcrImage());
                    fresh.setUniqueValues(item.getUniqueValues() == null ? null : new ArrayList<>(item.getUniqueValues()));
                    return fresh;
                }
                exist.setQty(exist.getQty() + qty);
                if (item.getUniqueValues() != null && !item.getUniqueValues().isEmpty()) {
                    if (exist.getUniqueValues() == null) {
                        exist.setUniqueValues(new ArrayList<>());
                    }
                    exist.getUniqueValues().addAll(item.getUniqueValues());
                }
                return exist;
            });
        }
        return new ArrayList<>(merged.values());
    }
}
