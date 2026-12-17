package ru.currency.service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ru.currency.service.repository.RateAdjustmentRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class RateAdjustmentResolver {
    private final RateAdjustmentRepository adjustments;

    record Pair(String source, String destination) {
    }

    Map<Pair, BigDecimal> resolve(Instant at) {
        Map<Pair, BigDecimal> result = new HashMap<>();
        for (var adjustment : adjustments.effectiveAt(at)) {
            var pair = new Pair(adjustment.getSourceCode(), adjustment.getDestinationCode());
            var value = adjustment.getCoefficient();
            if (value == null || value.signum() <= 0 || result.putIfAbsent(pair, value) != null) {
                throw new UpdateFailure("calculation_error");
            }
            log.info("Adjustment {} -> {} coefficient={} at {}", pair.source(), pair.destination(), value, at);
        }
        return result;
    }
}
