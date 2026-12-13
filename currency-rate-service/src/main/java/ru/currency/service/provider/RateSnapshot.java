package ru.currency.service.provider;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record RateSnapshot(Instant timestamp, Map<String, BigDecimal> quotes) {
}
