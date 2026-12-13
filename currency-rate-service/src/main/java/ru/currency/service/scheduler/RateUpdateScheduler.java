package ru.currency.service.scheduler;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ru.currency.service.service.RateUpdateService;

import java.time.Clock;
import java.time.Duration;

@Slf4j
@Component
@ConditionalOnProperty(name = "rates.scheduling", matchIfMissing = true)
public class RateUpdateScheduler {
    private final LockProvider locks;
    private final RateUpdateService updates;
    private final MeterRegistry metrics;
    private final Clock clock;
    private final Duration lockAtMost;

    public RateUpdateScheduler(LockProvider locks, RateUpdateService updates, MeterRegistry metrics,
                               Clock clock, @Value("${rates.lock-at-most}") Duration lockAtMost) {
        this.locks = locks;
        this.updates = updates;
        this.metrics = metrics;
        this.clock = clock;
        this.lockAtMost = lockAtMost;
    }

    @Scheduled(fixedDelayString = "${rates.interval}", initialDelayString = "${rates.initial-delay:PT0S}")
    public void run() {
        log.info("Starting scheduled rate update");
        var config = new LockConfiguration(clock.instant(), "updateRates", lockAtMost, Duration.ZERO);
        var lock = locks.lock(config);
        if (lock.isEmpty()) {
            metrics.counter("rates.update.skipped").increment();
            log.info("Skipping update while lock is held");
            return;
        }
        try {
            updates.updateRates();
        } finally {
            lock.get().unlock();
        }
    }
}
