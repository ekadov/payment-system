package ru.transaction.service.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.transaction.service.exception.BadRequestException;
import ru.transaction.service.exception.ForbiddenException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Подписывает и проверяет quoteToken серверным ключом (HMAC-SHA256).
 * Токен непрозрачен для клиента: payload и подпись передаются в base64url.
 */
@Slf4j
@Component
public class TransferQuoteSigner {

    private static final String DEV_KEY = "dev-only-quote-signing-key";

    private final ObjectMapper mapper;
    private final byte[] key;
    private final Duration ttl;

    public TransferQuoteSigner(ObjectMapper mapper,
                               @Value("${transaction.quote.signing-key:}") String signingKey,
                               @Value("${transaction.quote.ttl:PT5M}") Duration ttl) {
        this.mapper = mapper;
        this.ttl = ttl;
        if (signingKey == null || signingKey.isBlank()) {
            log.warn("transaction.quote.signing-key is not set; using a development key. "
                    + "Set QUOTE_SIGNING_KEY in production.");
            signingKey = DEV_KEY;
        }
        this.key = signingKey.getBytes(StandardCharsets.UTF_8);
    }

    public Instant expiresAt(Instant now) {
        return now.plus(ttl);
    }

    public String sign(TransferQuote quote) {
        try {
            byte[] payload = mapper.writeValueAsBytes(quote);
            return encode(payload) + "." + encode(hmac(payload));
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot sign transfer quote", exception);
        }
    }

    public TransferQuote verify(String token, UUID user) {
        if (token == null || token.isBlank()) {
            throw new BadRequestException("INVALID_QUOTE");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            throw new BadRequestException("INVALID_QUOTE");
        }
        final byte[] payload;
        final byte[] signature;
        try {
            payload = Base64.getUrlDecoder().decode(parts[0]);
            signature = Base64.getUrlDecoder().decode(parts[1]);
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("INVALID_QUOTE");
        }
        if (!MessageDigest.isEqual(hmac(payload), signature)) {
            throw new BadRequestException("INVALID_QUOTE");
        }
        final TransferQuote quote;
        try {
            quote = mapper.readValue(payload, TransferQuote.class);
        } catch (Exception exception) {
            throw new BadRequestException("INVALID_QUOTE");
        }
        if (quote.expiresAt() == null || quote.expiresAt().isBefore(Instant.now())) {
            throw new BadRequestException("EXPIRED_QUOTE");
        }
        if (!quote.user().equals(user)) {
            throw new ForbiddenException("Quote was issued to another user");
        }
        return quote;
    }

    private byte[] hmac(byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(payload);
        } catch (Exception exception) {
            throw new IllegalStateException("HMAC is not available", exception);
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}