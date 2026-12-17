package ru.currency.service.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.currency.service.entity.ConversionRate;
import ru.currency.service.provider.RateSnapshot;
import ru.currency.service.service.RateAdjustmentResolver.Pair;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

@Component
public class CrossRateCalculator {
    private final RateAdjustmentResolver adjustments;
    private final int scale;
    private final RoundingMode rounding;

    public CrossRateCalculator(RateAdjustmentResolver adjustments, @Value("${rates.scale}") int scale,
                               @Value("${rates.rounding}") RoundingMode rounding) {
        this.adjustments = adjustments;
        this.scale = scale;
        this.rounding = rounding;
    }

    List<ConversionRate> calculate(List<String> codes, RateSnapshot snapshot, String provider, Instant switchAt) {
        var coefficients = adjustments.resolve(switchAt);
        var quotes = snapshot.quotes();
        var pairs = new HashSet<Pair>();
        var rates = new ArrayList<ConversionRate>();
        for (String source : codes) {
            for (String destination : codes) {
                if (source.equals(destination)) {
                    continue;
                }
                var pair = new Pair(source, destination);
                var rate = quotes.get(destination).multiply(coefficients.getOrDefault(pair, BigDecimal.ONE))
                        .divide(quotes.get(source), scale, rounding);
                if (rate.signum() <= 0 || !pairs.add(pair)) {
                    throw new UpdateFailure("calculation_error");
                }
                rates.add(new ConversionRate(source, destination, rate, switchAt, provider));
            }
        }
        if (rates.isEmpty() || rates.size() != codes.size() * (codes.size() - 1)) {
            throw new UpdateFailure("calculation_error");
        }
        return rates;
    }
}
