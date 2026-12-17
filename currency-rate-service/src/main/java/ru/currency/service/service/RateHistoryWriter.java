package ru.currency.service.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.currency.service.entity.ConversionRate;
import ru.currency.service.repository.ConversionRateRepository;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RateHistoryWriter {
    private final ConversionRateRepository rates;

    @Transactional
    public void replace(Instant switchAt, List<ConversionRate> next) {
        rates.closeCurrent(switchAt);
        rates.saveAllAndFlush(next);
    }
}
