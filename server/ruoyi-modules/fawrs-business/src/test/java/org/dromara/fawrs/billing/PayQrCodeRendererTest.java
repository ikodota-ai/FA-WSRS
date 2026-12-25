package org.dromara.fawrs.billing;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.dromara.fawrs.billing.service.PayQrCodeRenderer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class PayQrCodeRendererTest {

    @Test
    void rendersThreeHundredAndTwentyPixelPngDataUrl() throws Exception {
        String dataUrl = PayQrCodeRenderer.toPngDataUrl("weixin://wxpay/bizpayurl?pr=test");

        assertTrue(dataUrl.startsWith("data:image/png;base64,"));
        byte[] png = Base64.getDecoder().decode(dataUrl.substring("data:image/png;base64,".length()));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(320, image.getWidth());
        assertEquals(320, image.getHeight());
        String content = new QRCodeReader().decode(new BinaryBitmap(
            new HybridBinarizer(new BufferedImageLuminanceSource(image)))).getText();
        assertEquals("weixin://wxpay/bizpayurl?pr=test", content);
    }

    @Test
    void rejectsBlankPaymentLink() {
        assertThrows(IllegalArgumentException.class, () -> PayQrCodeRenderer.toPngDataUrl(" "));
    }
}
