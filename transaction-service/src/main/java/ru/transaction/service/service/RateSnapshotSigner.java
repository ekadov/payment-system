package ru.transaction.service.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.transaction.service.generated.dto.RateSnapshot;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;

/**
 * Проверяет происхождение снимка курса: снимок подписывается общим секретом Individuals API,
 * поэтому значение, подставленное клиентом в обход шлюза, не принимается.
 */
@Slf4j
@Component
public class RateSnapshotSigner {

    private static final String DEV_KEY = "dev-only-rate-snapshot-key";

    private final byte[] key;

    public RateSnapshotSigner(@Value("${rate-snapshot.signing-key:}") String signingKey) {
        if (signingKey == null || signingKey.isBlank()) {
            log.warn("rate-snapshot.signing-key is not set; using a development key. "
                    + "Set RATE_SNAPSHOT_KEY in production.");
            signingKey = DEV_KEY;
        }
        this.key = signingKey.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(RateSnapshot snapshot) {
        return HexFormat.of().formatHex(hmac(canonical(snapshot)));
    }

    public boolean verify(RateSnapshot snapshot) {
        if (snapshot == null || snapshot.getSignature() == null) {
            return false;
        }
        byte[] expected = hmac(canonical(snapshot));
        byte[] actual;
        try {
            actual = HexFormat.of().parseHex(snapshot.getSignature());
        } catch (IllegalArgumentException exception) {
            return false;
        }
        return MessageDigest.isEqual(expected, actual);
    }

    static String canonical(RateSnapshot snapshot) {
        BigDecimal rate = snapshot.getRate();
        Long rateId = snapshot.getRateId();
        OffsetDateTime effectiveAt = snapshot.getEffectiveAt();
        return String.join("|",
                nullToEmpty(snapshot.getSourceCode()),
                nullToEmpty(snapshot.getDestinationCode()),
                rate == null ? "" : rate.toPlainString(),
                rateId == null ? "" : rateId.toString(),
                effectiveAt == null ? "" : effectiveAt.toInstant().toString(),
                nullToEmpty(snapshot.getProviderCode()));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private byte[] hmac(String canonical) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException("HMAC is not available", exception);
        }
    }
}