package ru.currency.service.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.currency.service.generated.dto.CurrencyResponse;
import ru.currency.service.generated.dto.RateProviderResponse;
import ru.currency.service.generated.dto.RateResponse;
import ru.currency.service.repository.ConversionRateRepository;
import ru.currency.service.repository.CurrencyRepository;
import ru.currency.service.repository.RateProviderRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Slf4j
@Service
public class RateQueryService {
    private final ConversionRateRepository rates;
    private final CurrencyRepository currencies;
    private final RateProviderRepository providers;
    private final MeterRegistry metrics;
    private final Clock clock;
    private final Duration maxAge;

    public RateQueryService(ConversionRateRepository rates, CurrencyRepository currencies,
                            RateProviderRepository providers, MeterRegistry metrics, Clock clock,
                            @Value("${rates.max-age}") Duration maxAge) {
        this.rates = rates;
        this.currencies = currencies;
        this.providers = providers;
        this.metrics = metrics;
        this.clock = clock;
        this.maxAge = maxAge;
    }

    public RateResponse getRate(String from, String to, OffsetDateTime timestamp) {
        if (from.equals(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currencies must differ");
        }
        var result = timestamp == null
                ? rates.findBySourceCodeAndDestinationCodeAndRateEndTimeIsNull(from, to)
                : rates.effectiveAt(from, to, timestamp.toInstant().truncatedTo(ChronoUnit.MICROS));
        String outcome = result.isPresent() ? "found" : "missing";
        // Для нового расчёта (без timestamp) курс не должен быть старше допустимого возраста.
        if (timestamp == null && result.isPresent()
                && result.get().getRateBeginTime().isBefore(clock.instant().minus(maxAge))) {
            outcome = "stale";
        }
        metrics.counter("rates.queries", "kind", timestamp == null ? "current" : "historical",
                "result", outcome).increment();
        log.info("Rate query {} -> {} at {} result={}", from, to, timestamp, outcome);
        var rate = result.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rate unavailable"));
        if ("stale".equals(outcome)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Rate is outdated");
        }
        var start = rate.getRateBeginTime().atOffset(ZoneOffset.UTC);
        return new RateResponse().rateId(rate.getId()).rate(rate.getRate()).providerCode(rate.getProviderCode())
                .sourceCode(from).destinationCode(to).effectiveAt(start).rateTimestamp(start);
    }

    public List<CurrencyResponse> currencies() {
        return currencies.findAll().stream().map(c -> new CurrencyResponse().code(c.getCode())
                .isoCode(c.getIsoCode()).description(c.getDescription()).symbol(c.getSymbol())
                .active(c.isActive())).toList();
    }

    public List<RateProviderResponse> providers() {
        return providers.findAll().stream().map(p -> new RateProviderResponse().providerCode(p.getProviderCode())
                .providerName(p.getProviderName()).description(p.getDescription()).priority(p.getPriority())
                .active(p.isActive())).toList();
    }
}