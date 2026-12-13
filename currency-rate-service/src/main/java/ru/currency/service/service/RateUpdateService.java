package ru.currency.service.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.currency.service.entity.Currency;
import ru.currency.service.repository.ConversionRateRepository;
import ru.currency.service.repository.CurrencyRepository;

@Slf4j
@Service
@RequiredArgsConstructor
public class RateUpdateService {
    private final CurrencyRepository currencies;
    private final ConversionRateRepository rates;
    private final ProviderSelectionService providers;
    private final CrossRateCalculator calculator;
    private final RateHistoryWriter history;
    private final MeterRegistry metrics;

    public void updateRates() {
        var timer = Timer.start(metrics);
        String provider = "none";
        String failure = "configuration_error";
        try {
            var codes = currencies.findByActiveTrueOrderByCode().stream().map(Currency::getCode).toList();
            var selected = providers.select(codes, rates.latestStart());
            provider = selected.provider();
            failure = "calculation_error";
            var next = calculator.calculate(codes, selected.snapshot(), provider);
            failure = "persistence_error";
            history.replace(selected.snapshot().timestamp(), next);
            metrics.counter("rates.update.pairs", "provider", provider).increment(next.size());
            metrics.counter("rates.update.success", "provider", provider).increment();
            log.info("Published {} pairs from {} effective at {}", next.size(), provider, selected.snapshot().timestamp());
        } catch (RuntimeException ex) {
            String reason = ex instanceof UpdateFailure ? ex.getMessage() : failure;
            metrics.counter("rates.update.failed", "reason", reason).increment();
            if (ex instanceof UpdateFailure) {
                log.warn("Update rejected: {}", reason);
            } else {
                log.error("Update failed: {}", reason, ex);
            }
        } finally {
            timer.stop(metrics.timer("rates.update.duration", "provider", provider));
        }
    }
}
