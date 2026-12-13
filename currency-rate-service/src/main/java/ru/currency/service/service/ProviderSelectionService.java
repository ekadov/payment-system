package ru.currency.service.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.currency.service.provider.ProviderClientRegistry;
import ru.currency.service.provider.RateSnapshot;
import ru.currency.service.repository.RateProviderRepository;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderSelectionService {
    private final RateProviderRepository providers;
    private final ProviderClientRegistry clients;
    private final ProviderResponseValidator validator;
    private final MeterRegistry metrics;

    record Selection(String provider, RateSnapshot snapshot) {
    }

    Selection select(List<String> codes, Instant current) {
        var active = providers.findByActiveTrueOrderByPriority();
        if (active.isEmpty()) {
            throw new UpdateFailure("no_active_provider");
        }
        for (var provider : active) {
            String code = provider.getProviderCode();
            try {
                log.info("Requesting rates from {}", code);
                RateSnapshot snapshot = clients.get(code).fetch();
                validator.validate(snapshot, codes, current);
                return new Selection(code, snapshot);
            } catch (RuntimeException ex) {
                metrics.counter("rates.provider.failures", "provider", code).increment();
                log.warn("Provider {} rejected: {}", code, ex.getMessage());
            }
        }
        throw new UpdateFailure("no_valid_snapshot");
    }
}
