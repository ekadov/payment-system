package ru.transaction.service.service;

import org.junit.jupiter.api.Test;
import ru.transaction.service.generated.dto.RateSnapshot;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class RateSnapshotSignerTest {

    private final RateSnapshotSigner signer = new RateSnapshotSigner("test-key");

    @Test
    void signedSnapshotVerifies() {
        var snapshot = snapshot();
        snapshot.signature(signer.sign(snapshot));

        assertThat(signer.verify(snapshot)).isTrue();
    }

    @Test
    void unsignedOrTamperedSnapshotIsRejected() {
        var snapshot = snapshot();
        assertThat(signer.verify(snapshot)).isFalse();
        assertThat(signer.verify(null)).isFalse();

        snapshot.signature(signer.sign(snapshot));
        snapshot.rate(new BigDecimal("100"));
        assertThat(signer.verify(snapshot)).isFalse();

        var other = snapshot();
        other.signature(signer.sign(other));
        other.signature("00".repeat(32));
        assertThat(signer.verify(other)).isFalse();
    }

    @Test
    void anotherKeyDoesNotVerify() {
        var snapshot = snapshot();
        snapshot.signature(new RateSnapshotSigner("another-key").sign(snapshot));

        assertThat(signer.verify(snapshot)).isFalse();
    }

    @Test
    void canonicalFormIsStableAcrossOffsetRepresentations() {
        var utc = snapshot();
        var offset = snapshot().effectiveAt(OffsetDateTime.parse("2026-01-01T02:00:00+02:00"));

        assertThat(signer.sign(utc)).isEqualTo(signer.sign(offset));
    }

    private RateSnapshot snapshot() {
        return new RateSnapshot("USD", "EUR", new BigDecimal("0.85"))
                .rateId(25L).providerCode("ERA")
                .effectiveAt(OffsetDateTime.parse("2026-01-01T00:00:00Z"));
    }
}