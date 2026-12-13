package ru.currency.service.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.currency.service.generated.dto.CurrencyResponse;
import ru.currency.service.generated.dto.RateProviderResponse;
import ru.currency.service.generated.dto.RateResponse;
import ru.currency.service.repository.ConversionRateRepository;
import ru.currency.service.repository.CurrencyRepository;
import ru.currency.service.repository.RateProviderRepository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RateQueryService {
    private final ConversionRateRepository rates;
    private final CurrencyRepository currencies;
    private final RateProviderRepository providers;
    private final MeterRegistry metrics;

    public RateResponse getRate(String from, String to, OffsetDateTime timestamp) {
        if (from.equals(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currencies must differ");
        }
        var result = timestamp == null
                ? rates.findBySourceCodeAndDestinationCodeAndRateEndTimeIsNull(from, to)
                : rates.effectiveAt(from, to, timestamp.toInstant().truncatedTo(ChronoUnit.MICROS));
        metrics.counter("rates.queries", "kind", timestamp == null ? "current" : "historical",
                "result", result.isPresent() ? "found" : "missing").increment();
        log.info("Rate query {} -> {} at {} found={}", from, to, timestamp, result.isPresent());
        var rate = result.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rate unavailable"));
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
