package org.dromara.fawrs.billing.service;

import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.service.QrcodeQrEncoder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

public final class PayQrCodeRenderer {

    private static final int SIZE = 320;

    private PayQrCodeRenderer() {
    }

    public static String toPngDataUrl(String content) {
        if (StringUtils.isBlank(content)) {
            throw new IllegalArgumentException("支付二维码内容不能为空");
        }
        try {
            var matrix = QrcodeQrEncoder.encode(new QRCodeWriter(), content, SIZE, "M");
            BufferedImage image = MatrixToImageWriter.toBufferedImage(matrix);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("支付二维码生成失败", e);
        }
    }
}
