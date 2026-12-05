package com.url.shortly.links.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.url.shortly.shared.error.exceptions.QrCodeGenerationException;
import com.url.shortly.links.service.impl.ZxingQrCodeService;

/** FR-11: the rendered PNG really encodes the configured short URL. */
class ZxingQrCodeServiceTest {

    private final ZxingQrCodeService service = new ZxingQrCodeService();

    @Test
    @DisplayName("The PNG decodes back to the exact short URL")
    void encodesShortUrl() throws Exception {
        String shortUrl = "https://sho.rt/aB3xK9";

        byte[] png = service.generatePng(shortUrl);

        assertThat(png).startsWith(0x89, 'P', 'N', 'G');
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(256);
        BinaryBitmap bitmap = new BinaryBitmap(
                new HybridBinarizer(new BufferedImageLuminanceSource(image)));
        Result decoded = new QRCodeReader().decode(bitmap);
        assertThat(decoded.getText()).isEqualTo(shortUrl);
    }

    @Test
    @DisplayName("A blank short URL is refused")
    void blankUrlIsRefused() {
        assertThatThrownBy(() -> service.generatePng("  "))
                .isInstanceOf(QrCodeGenerationException.class);
    }
}
