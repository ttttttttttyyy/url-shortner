package com.url.shortly.links.service;

/** FR-11: renders a short URL as a downloadable QR image. */
public interface QrCodeService {

    /** @return PNG bytes for the given absolute short URL */
    byte[] generatePng(String shortUrl);
}
