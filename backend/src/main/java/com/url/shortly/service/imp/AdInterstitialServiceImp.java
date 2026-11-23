package com.url.shortly.service.imp;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.url.shortly.Entities.Link;
import com.url.shortly.config.AppProperties;
import com.url.shortly.service.AdInterstitialService;

/**
 * FR-14: decides whether an interstitial is due and signs a link-bound token
 * proving the page was served. The token has a distinct {@code ad-continue}
 * audience, so it cannot be confused with API or password tokens.
 */
@Service
public class AdInterstitialServiceImp implements AdInterstitialService {

    static final String AD_CONTINUE_AUDIENCE = "ad-continue";
    private static final int MAX_TOKEN_LENGTH = 2048;

    private final AppProperties properties;
    private final Clock clock;
    private final NimbusJwtEncoder encoder;
    private final JwtDecoder decoder;
    private final SecureRandom secureRandom = new SecureRandom();

    public AdInterstitialServiceImp(AppProperties properties, Clock clock, SecretKey jwtSecretKey) {
        this.properties = properties;
        this.clock = clock;
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));

        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        OAuth2TokenValidator<Jwt> issuer = JwtValidators.createDefaultWithIssuer(
                properties.security().jwt().issuer());
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(
                JwtClaimNames.AUD,
                aud -> aud != null && aud.contains(AD_CONTINUE_AUDIENCE));
        nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuer, audience));
        this.decoder = nimbus;
    }

    @Override
    public boolean requiresInterstitial(Link link) {
        AppProperties.Ads ads = properties.ads();
        if (ads == null || !ads.enabled() || ads.interstitial() == null
                || !ads.interstitial().enabled()) {
            return false;
        }
        return link.isShowAd();
    }

    @Override
    public String issueContinueToken(Link link) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(continueTtl());
        byte[] nonce = new byte[16];
        secureRandom.nextBytes(nonce);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.security().jwt().issuer())
                .audience(List.of(AD_CONTINUE_AUDIENCE))
                .subject(link.getId().toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("code", link.getShortCode())
                .claim("nonce", Base64.getUrlEncoder().withoutPadding().encodeToString(nonce))
                .build();

        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    @Override
    public boolean continueTokenValid(String token, Link link) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            return false;
        }
        try {
            Jwt jwt = decoder.decode(token);
            return link.getId().toString().equals(jwt.getSubject())
                    && link.getShortCode().equals(jwt.getClaimAsString("code"));
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    private Duration continueTtl() {
        AppProperties.Ads.Interstitial interstitial = properties.ads() == null
                ? null : properties.ads().interstitial();
        Duration ttl = interstitial == null ? null : interstitial.continueTokenTtl();
        return ttl == null || ttl.isZero() || ttl.isNegative() ? Duration.ofMinutes(10) : ttl;
    }
}
