package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONUtil;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.QrcodePrintTemplate;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.dto.QrcodeLabelDesign;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
@RequiredArgsConstructor
public class QrcodeLabelImageService {

    private static final double PX_PER_MM = 12.0;
    private static final double POINT_TO_PX = PX_PER_MM * 25.4 / 72.0;
    private static final String FONT_RESOURCE = "/fonts/NotoSansSC-Regular.ttf";

    private final QrcodePrintService printService;
    private final QrcodeSignService signService;
    private volatile Font baseFont;

    public void downloadZip(Long batchId, Long templateId, Long skuId, Long seqStart, Long seqEnd,
                            HttpServletResponse response) throws Exception {
        QrcodePrintTemplate template = printService.resolveTemplate(templateId);
        List<QrcodePrintService.LabelData> labels = printService.loadLabels(
            batchId, skuId, seqStart, seqEnd, template);
        QrcodeLabelDesign design = effectiveDesign(template);

        String filename = URLEncoder.encode("商品标签-" + batchId + ".zip", StandardCharsets.UTF_8);
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + filename);

        QRCodeWriter writer = new QRCodeWriter();
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream(), StandardCharsets.UTF_8)) {
            for (QrcodePrintService.LabelData label : labels) {
                BufferedImage image = render(template, design, label, writer);
                String entryCode = StringUtils.isNotBlank(label.code().getUniqueValue())
                    ? label.code().getUniqueValue() : label.code().getItemCode();
                if (StringUtils.isBlank(entryCode)) {
                    entryCode = "code-" + label.code().getId();
                }
                zip.putNextEntry(new ZipEntry(entryCode + ".png"));
                ImageIO.write(image, "png", zip);
                zip.closeEntry();
            }
            zip.finish();
        }
    }

    private BufferedImage render(QrcodePrintTemplate template, QrcodeLabelDesign design,
                                 QrcodePrintService.LabelData label, QRCodeWriter writer) throws Exception {
        int width = mmToPx(template.getWidthMm());
        int height = mmToPx(template.getHeightMm());
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(new Color(31, 35, 41));

            for (QrcodeLabelDesign.Element element : design.getElements()) {
                int x = mmToPx(element.getX());
                int y = mmToPx(element.getY());
                int w = mmToPx(element.getW());
                int h = mmToPx(element.getH());
                if ("qrcode".equals(element.getType())) {
                    drawQr(graphics, writer, label.code(), x, y, Math.min(w, h));
                } else if (QrcodeLabelDesign.TYPE_ITEM_BARCODE.equals(element.getType())) {
                    QrcodeBarcodeRenderer.draw(graphics, label.code().getItemCode(), x, y, w, h);
                } else {
                    drawText(graphics, template, label, element, x, y, w, h);
                }
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private void drawQr(Graphics2D graphics, QRCodeWriter writer, QrcodeUniqueCode code,
                        int x, int y, int size) throws Exception {
        String content = signService.qrContent(code.getTenantId(), code.getUniqueValue(), code.getActivityId());
        BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, size, size);
        BufferedImage qr = MatrixToImageWriter.toBufferedImage(matrix);
        graphics.drawImage(qr, x, y, size, size, null);
    }

    private void drawText(Graphics2D graphics, QrcodePrintTemplate template,
                          QrcodePrintService.LabelData label, QrcodeLabelDesign.Element element,
                          int x, int y, int w, int h) {
        String value = printService.fieldValue(template, label.fields(), element.getType());
        if (StringUtils.isBlank(value)) {
            return;
        }
        String text = Boolean.TRUE.equals(element.getShowLabel())
            ? QrcodePrintService.FIELD_LABELS.getOrDefault(element.getType(), element.getType()) + "：" + value
            : value;
        float fontSize = element.getFontSizePt().floatValue() * (float) POINT_TO_PX;
        int style = Boolean.TRUE.equals(element.getBold()) ? Font.BOLD : Font.PLAIN;
        Font font = loadBaseFont().deriveFont(style, fontSize);
        graphics.setFont(font);
        graphics.setColor("footer".equals(element.getType()) ? new Color(96, 98, 102) : new Color(31, 35, 41));
        FontMetrics metrics = graphics.getFontMetrics();
        String fitted = ellipsize(text, metrics, w - 4);

        int textWidth = metrics.stringWidth(fitted);
        int textX = x + 2;
        if ("center".equals(element.getAlign())) {
            textX = x + Math.max(2, (w - textWidth) / 2);
        } else if ("right".equals(element.getAlign())) {
            textX = x + Math.max(2, w - textWidth - 2);
        }
        int baseline = y + Math.max(0, (h - metrics.getHeight()) / 2) + metrics.getAscent();
        Shape previousClip = graphics.getClip();
        graphics.clipRect(x, y, w, h);
        graphics.drawString(fitted, textX, baseline);
        graphics.setClip(previousClip);
    }

    private String ellipsize(String text, FontMetrics metrics, int maxWidth) {
        if (metrics.stringWidth(text) <= maxWidth || text.isEmpty()) {
            return text;
        }
        String ellipsis = "…";
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + ellipsis) > maxWidth) {
            end--;
        }
        return end == 0 ? ellipsis : text.substring(0, end) + ellipsis;
    }

    private Font loadBaseFont() {
        Font result = baseFont;
        if (result != null) {
            return result;
        }
        synchronized (this) {
            if (baseFont == null) {
                try (InputStream input = getClass().getResourceAsStream(FONT_RESOURCE)) {
                    baseFont = input == null ? new Font(Font.SANS_SERIF, Font.PLAIN, 12)
                        : Font.createFont(Font.TRUETYPE_FONT, input);
                } catch (Exception exception) {
                    baseFont = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
                }
            }
            return baseFont;
        }
    }

    private int mmToPx(BigDecimal millimeters) {
        return (int) Math.round(millimeters.doubleValue() * PX_PER_MM);
    }

    private QrcodeLabelDesign effectiveDesign(QrcodePrintTemplate template) {
        QrcodeLabelDesign design = QrcodeLabelDesign.parse(template.getDesignJson(),
            template.getWidthMm(), template.getHeightMm());
        if (design != null) {
            return design;
        }
        return legacyDesign(template);
    }

    private QrcodeLabelDesign legacyDesign(QrcodePrintTemplate template) {
        double width = template.getWidthMm().doubleValue();
        double height = template.getHeightMm().doubleValue();
        double margin = template.getMarginMm().doubleValue();
        double qrSize = template.getQrSizeMm().doubleValue();
        boolean qrTop = QrcodePrintTemplate.LAYOUT_QR_TOP.equals(template.getLayout());

        QrcodeLabelDesign design = new QrcodeLabelDesign();
        design.setVersion(QrcodeLabelDesign.VERSION);
        List<QrcodeLabelDesign.Element> elements = new ArrayList<>();

        QrcodeLabelDesign.Element qr = element("qr", "qrcode",
            qrTop ? (width - qrSize) / 2 : margin,
            qrTop ? margin : Math.max(margin, (height - qrSize) / 2),
            qrSize, qrSize, template.getFontSizePt(), false, "left", false);
        elements.add(qr);

        double textX = qrTop ? margin : margin + qrSize + 1.5;
        double textY = qrTop ? margin + qrSize + 1 : margin;
        double textWidth = qrTop ? width - margin * 2 : width - textX - margin;
        double textHeight = height - textY - margin;
        List<String> fields = new ArrayList<>();
        try {
            JSONUtil.parseArray(template.getShowFields()).forEach(value -> fields.add(String.valueOf(value)));
        } catch (Exception ignored) {
            fields.addAll(List.of("productCode", "colorName", "sizeName", "traceCode"));
        }
        if (StringUtils.isNotBlank(template.getFooterText())) {
            fields.add("footer");
        }
        double rowHeight = Math.max(2.5, Math.min(4.5, textHeight / Math.max(1, fields.size())));
        for (int index = 0; index < fields.size(); index++) {
            double y = textY + index * rowHeight;
            if (y + rowHeight > height - margin + 0.01) {
                break;
            }
            elements.add(element("field-" + fields.get(index), fields.get(index), textX, y,
                Math.max(1, textWidth), rowHeight, template.getFontSizePt(), false, "left", true));
        }
        design.setElements(elements);
        return design;
    }

    private QrcodeLabelDesign.Element element(String id, String type, double x, double y, double w, double h,
                                              BigDecimal fontSize, boolean bold, String align, boolean showLabel) {
        QrcodeLabelDesign.Element element = new QrcodeLabelDesign.Element();
        element.setId(id);
        element.setType(type);
        element.setX(BigDecimal.valueOf(x));
        element.setY(BigDecimal.valueOf(y));
        element.setW(BigDecimal.valueOf(w));
        element.setH(BigDecimal.valueOf(h));
        element.setFontSizePt(fontSize);
        element.setBold(bold);
        element.setAlign(align);
        element.setShowLabel(showLabel);
        return element;
    }
}
