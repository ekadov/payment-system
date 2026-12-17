package ru.currency.service.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.currency.service.provider.RateSnapshot;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Component
public class ProviderResponseValidator {
    private final Clock clock;
    private final Duration maxQuoteAge;

    public ProviderResponseValidator(Clock clock, @Value("${rates.max-quote-age}") Duration maxQuoteAge) {
        this.clock = clock;
        this.maxQuoteAge = maxQuoteAge;
    }

    /**
     * Проверяет снимок до расчёта пар: полнота набора, положительные значения,
     * котировка не из будущего и не старше допустимого возраста. Момент переключения
     * интервалов назначается сервисом и не зависит от даты котировки провайдера.
     */
    public void validate(RateSnapshot snapshot, List<String> codes) {
        if (snapshot == null || snapshot.quotedAt() == null || snapshot.quotes() == null) {
            throw new IllegalArgumentException("Missing snapshot or quote time");
        }
        var now = clock.instant();
        if (snapshot.quotedAt().isAfter(now)) {
            throw new IllegalArgumentException("Future quote time");
        }
        if (snapshot.quotedAt().isBefore(now.minus(maxQuoteAge))) {
            throw new IllegalArgumentException("Provider quote is too old");
        }
        for (String code : codes) {
            var quote = snapshot.quotes().get(code);
            if (quote == null || quote.signum() <= 0) {
                throw new IllegalArgumentException("Missing or invalid quote for " + code);
            }
        }
    }
}