package ru.individuals.api.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.individuals.api.client.transaction.generated.model.RateSnapshot;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HexFormat;

/**
 * Подписывает снимок курса общим секретом с Transaction Service.
 * Transaction Service принимает снимок в init только с валидной подписью,
 * поэтому курс, подставленный клиентом в обход шлюза, не используется.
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
        BigDecimal rate = snapshot.getRate();
        Long rateId = snapshot.getRateId();
        OffsetDateTime effectiveAt = snapshot.getEffectiveAt();
        String canonical = String.join("|",
                nullToEmpty(snapshot.getSourceCode()),
                nullToEmpty(snapshot.getDestinationCode()),
                rate == null ? "" : rate.toPlainString(),
                rateId == null ? "" : rateId.toString(),
                effectiveAt == null ? "" : effectiveAt.toInstant().toString(),
                nullToEmpty(snapshot.getProviderCode()));
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("HMAC is not available", exception);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}