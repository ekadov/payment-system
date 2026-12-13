package ru.currency.service.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.currency.service.provider.RateSnapshot;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ProviderResponseValidator {
    private final Clock clock;

    public void validate(RateSnapshot snapshot, List<String> codes, Instant current) {
        if (snapshot == null || snapshot.timestamp() == null || snapshot.quotes() == null
                || snapshot.timestamp().isAfter(clock.instant())
                || (current != null && !snapshot.timestamp().isAfter(current))) {
            throw new IllegalArgumentException("Missing, future or stale snapshot");
        }
        for (String code : codes) {
            var quote = snapshot.quotes().get(code);
            if (quote == null || quote.signum() <= 0) {
                throw new IllegalArgumentException("Missing or invalid quote for " + code);
            }
        }
    }
}
