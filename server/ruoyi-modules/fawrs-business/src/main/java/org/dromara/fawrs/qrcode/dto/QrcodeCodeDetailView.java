package org.dromara.fawrs.qrcode.dto;

import lombok.Data;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimOwnerLog;
import org.dromara.fawrs.qrcode.domain.QrcodeLocationRecord;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.sales.domain.SaleOrder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
public class QrcodeCodeDetailView {

    private QrcodeCodeView code;
    private Map<String, Object> product;
    private SaleOrder saleOrder;
    private Map<String, Object> merchant;
    private Map<String, Object> store;
    private List<QrcodeScanLog> scanLogs = new ArrayList<>();
    private List<QrcodeWeworkBind> bindings = new ArrayList<>();
    private List<QrcodeClaimLog> claimLogs = new ArrayList<>();
    private List<QrcodeClaimOwnerLog> claimOwnerLogs = new ArrayList<>();
    private List<QrcodeLocationRecord> locationRecords = new ArrayList<>();
    private List<QrcodePaymentView> paymentOrders = new ArrayList<>();
    private List<QrcodeTimelineEvent> timeline = new ArrayList<>();
}
