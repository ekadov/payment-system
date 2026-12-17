package ru.individuals.api.config;

import org.junit.jupiter.api.Test;
import ru.individuals.api.client.transaction.generated.model.RateSnapshot;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class RateSnapshotSignerTest {

    @Test
    void signatureMatchesIndependentHmacOfCanonicalForm() throws Exception {
        var signer = new RateSnapshotSigner("test-key");
        var snapshot = new RateSnapshot().sourceCode("USD").destinationCode("EUR")
                .rate(new BigDecimal("0.85")).rateId(25L).providerCode("ERA")
                .effectiveAt(OffsetDateTime.parse("2026-01-01T00:00:00Z"));

        String canonical = "USD|EUR|0.85|25|2026-01-01T00:00:00Z|ERA";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-key".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));

        assertThat(signer.sign(snapshot)).isEqualTo(expected);
    }

    @Test
    void sameCurrencySnapshotWithoutRateIdIsSignable() {
        var signer = new RateSnapshotSigner("");
        var snapshot = new RateSnapshot().sourceCode("USD").destinationCode("USD").rate(BigDecimal.ONE);

        assertThat(signer.sign(snapshot)).isNotBlank();
    }
}