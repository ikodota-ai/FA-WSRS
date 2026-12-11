package org.dromara.fawrs.qrcode.service;

import cn.idev.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 活码交付（PRD 18.5）：批次 QR 码 PNG 打包 zip 下载（供印刷）+ 码值 Excel 导出
 */
@Service
@RequiredArgsConstructor
public class QrcodeExportService {

    private static final int QR_SIZE = 300;

    private final QrcodeBatchMapper batchMapper;
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final QrcodeSignService signService;

    /**
     * 批次 QR 码 PNG 打包 zip（条目名=唯一值.png，内容=领奖 H5 URL 含防伪 sign）
     */
    public void downloadQrZip(Long batchId, HttpServletResponse response) throws Exception {
        QrcodeBatch batch = requireBatch(batchId);
        List<QrcodeUniqueCode> codes = codesOf(batchId);
        if (codes.isEmpty()) {
            throw new ServiceException("批次无唯一码");
        }
        List<QrcodeUniqueCode> traceCodes = codes.stream()
            .filter(code -> StringUtils.isNotBlank(code.getUniqueValue())).toList();
        if (traceCodes.isEmpty()) {
            throw new ServiceException("该批次未生成溯源码，不能下载溯源二维码");
        }
        String filename = URLEncoder.encode("活码QR-" + batch.getBatchName() + ".zip", StandardCharsets.UTF_8);
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + filename);
        QRCodeWriter writer = new QRCodeWriter();
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())) {
            for (QrcodeUniqueCode code : traceCodes) {
                String content = signService.qrContent(code.getTenantId(), code.getUniqueValue(), code.getActivityId());
                BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                MatrixToImageWriter.writeToStream(matrix, "PNG", png);
                zip.putNextEntry(new ZipEntry(code.getUniqueValue() + ".png"));
                zip.write(png.toByteArray());
                zip.closeEntry();
            }
            zip.finish();
        }
    }

    /**
     * 码值 Excel 导出（唯一值/条码/顺序号/批次号名称）
     */
    public void exportCodes(Long batchId, HttpServletResponse response) {
        QrcodeBatch batch = requireBatch(batchId);
        List<QrcodeCodeExportRow> rows = codesOf(batchId).stream().map(code -> {
            QrcodeCodeExportRow row = new QrcodeCodeExportRow();
            row.setUniqueValue(code.getUniqueValue());
            row.setItemCode(code.getItemCode());
            row.setBarcode(code.getBarcode());
            row.setSeqNum(code.getSeqNum());
            row.setItemSeqNum(code.getItemSeqNum());
            row.setBatchName(batch.getBatchName());
            return row;
        }).toList();
        ExcelUtil.exportExcel(rows, "码值-" + batch.getBatchName(), QrcodeCodeExportRow.class, response);
    }

    public QrcodeBatch requireBatch(Long batchId) {
        QrcodeBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            throw new ServiceException("批次不存在", 404);
        }
        return batch;
    }

    private List<QrcodeUniqueCode> codesOf(Long batchId) {
        return uniqueCodeMapper.selectList(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getBatchId, batchId)
            .orderByAsc(QrcodeUniqueCode::getBarcode)
            .orderByAsc(QrcodeUniqueCode::getSeqNum)
            .orderByAsc(QrcodeUniqueCode::getItemSeqNum));
    }

    /**
     * 码值导出行
     */
    @Data
    public static class QrcodeCodeExportRow {
        @ExcelProperty("溯源码")
        private String uniqueValue;
        @ExcelProperty("单件码")
        private String itemCode;
        @ExcelProperty("商品条码")
        private String barcode;
        @ExcelProperty("溯源序号")
        private Long seqNum;
        @ExcelProperty("单件序号")
        private Long itemSeqNum;
        @ExcelProperty("批次号名称")
        private String batchName;
    }
}
