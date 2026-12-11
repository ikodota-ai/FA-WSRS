package org.dromara.fawrs.qrcode.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.oned.Code128Writer;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Map;

public final class QrcodeBarcodeRenderer {

    private QrcodeBarcodeRenderer() {
    }

    public static String pngBase64(String value, int width, int height) {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(encode(value, width, height), "PNG", output);
            return Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (Exception exception) {
            throw new ServiceException("生成单件码条码失败：" + value);
        }
    }

    public static void draw(Graphics2D graphics, String value, int x, int y, int width, int height) {
        if (StringUtils.isBlank(value)) {
            return;
        }
        BitMatrix matrix = encode(value, width, height);
        BufferedImage image = MatrixToImageWriter.toBufferedImage(matrix);
        graphics.drawImage(image, x, y, width, height, null);
    }

    private static BitMatrix encode(String value, int width, int height) {
        if (StringUtils.isBlank(value)) {
            throw new ServiceException("单件码为空，无法生成条码");
        }
        if (width <= 0 || height <= 0) {
            throw new ServiceException("单件码条码尺寸不正确");
        }
        try {
            return new Code128Writer().encode(value, BarcodeFormat.CODE_128, width, height,
                Map.of(EncodeHintType.MARGIN, 1));
        } catch (Exception exception) {
            throw new ServiceException("生成单件码条码失败：" + value);
        }
    }
}
