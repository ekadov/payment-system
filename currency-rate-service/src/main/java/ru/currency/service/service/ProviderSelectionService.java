package ru.currency.service.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.currency.service.provider.ProviderClientRegistry;
import ru.currency.service.provider.RateSnapshot;
import ru.currency.service.repository.RateProviderRepository;

import java.time.Clock;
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
    private final Clock clock;

    /**
     * switchAt - единый момент переключения интервалов по времени сервиса.
     * Дата котировки провайдера (snapshot.quotedAt) хранится отдельно и не используется
     * как граница интервала, поэтому резервный источник с более ранней датой котировки,
     * опубликовавший данные позже основного в тот же день, не отбрасывается.
     */
    record Selection(String provider, RateSnapshot snapshot, Instant switchAt) {
    }

    Selection select(List<String> codes) {
        var active = providers.findByActiveTrueOrderByPriority();
        if (active.isEmpty()) {
            throw new UpdateFailure("no_active_provider");
        }
        for (var provider : active) {
            String code = provider.getProviderCode();
            try {
                log.info("Requesting rates from {}", code);
                RateSnapshot snapshot = clients.get(code).fetch();
                validator.validate(snapshot, codes);
                return new Selection(code, snapshot, clock.instant());
            } catch (RuntimeException ex) {
                metrics.counter("rates.provider.failures", "provider", code).increment();
                log.warn("Provider {} rejected: {}", code, ex.getMessage());
            }
        }
        throw new UpdateFailure("no_valid_snapshot");
    }
}