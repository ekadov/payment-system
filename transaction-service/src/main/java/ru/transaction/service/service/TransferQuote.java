package ru.transaction.service.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Неизменяемые условия межвалютного перевода, выдаваемые на init и проверяемые на confirm.
 * Все поля входят в подпись quoteToken, поэтому клиент не может подменить курс или суммы.
 */
public record TransferQuote(UUID quoteId, UUID user, UUID recipient, UUID source, UUID target,
                            BigDecimal amount, String comment, String from, String to,
                            Long rateId, BigDecimal rate, String providerCode, Instant effectiveAt,
                            BigDecimal fee, BigDecimal debit, BigDecimal credit,
                            Instant createdAt, Instant expiresAt) {
}