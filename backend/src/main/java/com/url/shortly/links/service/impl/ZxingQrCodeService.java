package com.url.shortly.links.service.impl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.url.shortly.links.service.QrCodeService;
import com.url.shortly.shared.error.exceptions.QrCodeGenerationException;

/**
 * FR-11: QR generation from the configured absolute short URL.
 *
 * <p>A fixed 256×256 PNG with medium error correction is enough for printing
 * and sharing; the image is generated on demand and never stored.
 */
@Component
public class ZxingQrCodeService implements QrCodeService {

    private static final int SIZE = 256;
    private static final String PNG = "PNG";

    @Override
    public byte[] generatePng(String shortUrl) {
        if (shortUrl == null || shortUrl.isBlank()) {
            throw new QrCodeGenerationException("Short URL is required", null);
        }
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(
                    shortUrl,
                    BarcodeFormat.QR_CODE,
                    SIZE,
                    SIZE,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, PNG, output);
            return output.toByteArray();
        } catch (WriterException | IOException ex) {
            throw new QrCodeGenerationException("Could not generate QR code", ex);
        }
    }
}
