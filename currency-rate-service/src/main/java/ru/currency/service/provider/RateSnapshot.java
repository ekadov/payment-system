package ru.currency.service.provider;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * Котировки провайдера. quotedAt - время самой котировки у провайдера (для FRK - дата
 * публикации, приведённая к 00:00 UTC).
 */
public record RateSnapshot(Instant quotedAt, Map<String, BigDecimal> quotes) {
}