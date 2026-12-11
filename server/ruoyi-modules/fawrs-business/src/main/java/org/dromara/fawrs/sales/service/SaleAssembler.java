package org.dromara.fawrs.sales.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 报销售装配：同 SKU 合并，无 SKU 时按条码合并。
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
            if (item == null || (item.getSkuId() == null && StringUtils.isBlank(item.getBarcode()))) {
                throw new ServiceException("明细缺少条码或 SKU");
            }
            int qty = item.getQty() == null ? 1 : item.getQty();
            if (qty <= 0) {
                throw new ServiceException(itemLabel(item) + "数量必须大于 0");
            }
            String barcode = StringUtils.isBlank(item.getBarcode()) ? null : item.getBarcode().trim();
            String key = item.getSkuId() != null ? "SKU:" + item.getSkuId() : "BC:" + barcode;
            merged.compute(key, (mergeKey, exist) -> {
                if (exist == null) {
                    SaleSubmitBody.ItemInput fresh = new SaleSubmitBody.ItemInput();
                    fresh.setBarcode(barcode);
                    fresh.setSkuId(item.getSkuId());
                    fresh.setQty(qty);
                    // OCR 草稿字段随首行保留（未知条码建档用）
                    fresh.setProductCode(item.getProductCode());
                    fresh.setProductName(item.getProductName());
                    fresh.setColorName(item.getColorName());
                    fresh.setSizeName(item.getSizeName());
                    fresh.setRetailPrice(item.getRetailPrice());
                    fresh.setOcrImage(item.getOcrImage());
                    fresh.setTraceCodes(copyList(item.getTraceCodes()));
                    fresh.setUniqueValues(item.getUniqueValues() == null ? null : new ArrayList<>(item.getUniqueValues()));
                    return fresh;
                }
                exist.setQty(exist.getQty() + qty);
                if (exist.getBarcode() == null && barcode != null) {
                    exist.setBarcode(barcode);
                }
                appendValues(item.getTraceCodes(), exist.getTraceCodes(), exist::setTraceCodes);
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

    private static String itemLabel(SaleSubmitBody.ItemInput item) {
        return item.getSkuId() != null ? "SKU[" + item.getSkuId() + "]" : "条码[" + item.getBarcode() + "]";
    }

    private static List<String> copyList(List<String> values) {
        return values == null ? null : new ArrayList<>(values);
    }

    private static void appendValues(List<String> source, List<String> target,
                                     java.util.function.Consumer<List<String>> setter) {
        if (source == null || source.isEmpty()) {
            return;
        }
        if (target == null) {
            target = new ArrayList<>();
            setter.accept(target);
        }
        target.addAll(source);
    }
}
