package org.dromara.fawrs.sales;

import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.dto.MallSaleImportRow;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.service.MallSaleImportValidator;
import org.dromara.fawrs.sales.service.MallSalePayloadHasher;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MallSaleImportValidatorTest {

    @Mock private StoreMapper storeMapper;
    @Mock private SalespersonMapper salespersonMapper;
    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeSignService signService;
    @Mock private SaleOrderMapper saleOrderMapper;

    @Test
    void rejectsMissingOrderAndCode() {
        MallSaleImportValidator validator = validator();
        MallSaleImportRow row = row("", "");

        MallSaleImportValidator.Outcome outcome = validator.validate(
            "100001", "MCH1", List.of(row), LocalDateTime.now());

        assertEquals(2, outcome.issues().size());
        verifyNoInteractions(saleOrderMapper, codeMapper);
    }

    @Test
    void requiresStoreWhenNoSalesperson() {
        when(saleOrderMapper.selectOne(any())).thenReturn(null);
        when(codeMapper.selectOne(any())).thenReturn(code());
        MallSaleImportValidator validator = validator();
        MallSaleImportRow row = row("EXT1", "CODE1");
        row.setStoreCode(" ");

        MallSaleImportValidator.Outcome outcome = validator.validate(
            "100001", "MCH1", List.of(row), LocalDateTime.now());

        assertTrue(outcome.issues().stream().anyMatch(issue -> issue.message().contains("门店编码")));
    }

    @Test
    void sameExternalPayloadIsMarkedDuplicateWithoutCheckingCodes() {
        MallSaleImportRow row = row("EXT1", "CODE1");
        String hash = MallSalePayloadHasher.hash(List.of(row));
        SaleOrder existing = new SaleOrder();
        existing.setExternalPayloadHash(hash);
        when(saleOrderMapper.selectOne(any())).thenReturn(existing);
        MallSaleImportValidator validator = validator();

        MallSaleImportValidator.Outcome outcome = validator.validate(
            "100001", "MCH1", List.of(row), LocalDateTime.now());

        assertEquals(1, outcome.groups().size());
        assertTrue(outcome.groups().get(0).duplicate());
        assertTrue(outcome.issues().isEmpty());
        verifyNoInteractions(codeMapper);
    }

    @Test
    void changedPayloadForExistingOrderIsRejected() {
        SaleOrder existing = new SaleOrder();
        existing.setExternalPayloadHash("different-hash");
        when(saleOrderMapper.selectOne(any())).thenReturn(existing);
        MallSaleImportValidator validator = validator();

        MallSaleImportValidator.Outcome outcome = validator.validate(
            "100001", "MCH1", List.of(row("EXT1", "CODE1")), LocalDateTime.now());

        assertTrue(outcome.groups().isEmpty());
        assertTrue(outcome.issues().stream().anyMatch(issue -> issue.message().contains("内容与已导入订单不一致")));
    }

    @Test
    void oversizedNumericStaffKeyIsARowErrorNotAServerException() {
        when(saleOrderMapper.selectOne(any())).thenReturn(null);
        when(codeMapper.selectOne(any())).thenReturn(code());
        MallSaleImportValidator validator = validator();
        MallSaleImportRow row = row("EXT1", "CODE1");
        row.setSalespersonKey("999999999999999999999999999999");

        MallSaleImportValidator.Outcome outcome = validator.validate(
            "100001", "MCH1", List.of(row), LocalDateTime.now());

        assertTrue(outcome.groups().isEmpty());
        assertTrue(outcome.issues().stream().anyMatch(issue -> issue.message().contains("店员不存在")));
    }

    private MallSaleImportValidator validator() {
        return new MallSaleImportValidator(storeMapper, salespersonMapper, codeMapper, signService, saleOrderMapper);
    }

    private MallSaleImportRow row(String orderNo, String code) {
        MallSaleImportRow row = new MallSaleImportRow();
        row.setRowNumber(2);
        row.setExternalOrderNo(orderNo);
        row.setTraceCode(code);
        row.setStoreCode("S00001");
        row.setSaleTime("2026-12-28 20:00:00");
        return row;
    }

    private QrcodeUniqueCode code() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(1L);
        code.setTenantId("100001");
        code.setUniqueValue("CODE1");
        code.setBarcode("BAR1");
        code.setSkuId(10L);
        code.setActivityId(20L);
        code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
        return code;
    }
}
