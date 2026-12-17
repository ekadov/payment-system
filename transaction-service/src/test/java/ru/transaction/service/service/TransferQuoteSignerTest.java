package ru.transaction.service.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.transaction.service.exception.BadRequestException;
import ru.transaction.service.exception.ForbiddenException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferQuoteSignerTest {

    private final TransferQuoteSigner signer = new TransferQuoteSigner(
            new ObjectMapper().findAndRegisterModules(), "test-key", Duration.ofMinutes(5));
    private final UUID user = UUID.randomUUID();

    @Test
    void signedQuoteRoundTripsWithAllConditions() {
        var quote = quote(Instant.now().plusSeconds(60));

        var verified = signer.verify(signer.sign(quote), user);

        assertThat(verified).isEqualTo(quote);
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = signer.sign(quote(Instant.now().plusSeconds(60)));
        String[] parts = token.split("\\.");
        // Подменяем payload другим валидным base64url без пересчёта подписи.
        String tampered = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"quoteId\":\"00000000-0000-0000-0000-000000000000\"}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "." + parts[1];

        assertThatThrownBy(() -> signer.verify(tampered, user))
                .isInstanceOf(BadRequestException.class).hasMessage("INVALID_QUOTE");
        assertThatThrownBy(() -> signer.verify("not-a-token", user))
                .isInstanceOf(BadRequestException.class).hasMessage("INVALID_QUOTE");
        assertThatThrownBy(() -> signer.verify(null, user))
                .isInstanceOf(BadRequestException.class).hasMessage("INVALID_QUOTE");
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        var other = new TransferQuoteSigner(new ObjectMapper().findAndRegisterModules(),
                "another-key", Duration.ofMinutes(5));
        String token = other.sign(quote(Instant.now().plusSeconds(60)));

        assertThatThrownBy(() -> signer.verify(token, user))
                .isInstanceOf(BadRequestException.class).hasMessage("INVALID_QUOTE");
    }

    @Test
    void expiredQuoteIsRejected() {
        String token = signer.sign(quote(Instant.now().minusSeconds(1)));

        assertThatThrownBy(() -> signer.verify(token, user))
                .isInstanceOf(BadRequestException.class).hasMessage("EXPIRED_QUOTE");
    }

    @Test
    void quoteOfAnotherUserIsForbidden() {
        String token = signer.sign(quote(Instant.now().plusSeconds(60)));

        assertThatThrownBy(() -> signer.verify(token, UUID.randomUUID()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void expiresAtUsesConfiguredTtl() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        assertThat(signer.expiresAt(now)).isEqualTo(now.plus(Duration.ofMinutes(5)));
    }

    private TransferQuote quote(Instant expiresAt) {
        Instant now = Instant.now();
        return new TransferQuote(UUID.randomUUID(), user, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("20.00"), "comment", "USD", "EUR", 25L, new BigDecimal("0.85"), "ERA",
                now, new BigDecimal("0.10"), new BigDecimal("20.10"), new BigDecimal("17.00"), now, expiresAt);
    }
}