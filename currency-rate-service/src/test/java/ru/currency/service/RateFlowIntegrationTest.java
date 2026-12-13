package ru.currency.service;

import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.currency.service.entity.ConversionRate;
import ru.currency.service.provider.ProviderClient;
import ru.currency.service.provider.ProviderClientRegistry;
import ru.currency.service.provider.RateSnapshot;
import ru.currency.service.scheduler.RateUpdateScheduler;
import ru.currency.service.service.RateHistoryWriter;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest(properties = {"rates.initial-delay=PT1H", "management.tracing.enabled=false"})
@AutoConfigureMockMvc
class RateFlowIntegrationTest {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    RateUpdateScheduler scheduler;
    @Autowired
    LockProvider locks;
    @Autowired
    JdbcTemplate db;
    @Autowired
    MockMvc mvc;
    @Autowired
    MeterRegistry metrics;
    @Autowired
    RateHistoryWriter writer;
    @MockitoBean
    ProviderClientRegistry clients;

    @Test
    void skipsLockedJobPublishesFullSetsAndPreservesHistoryOnFailure() throws Exception {
        var lock = locks.lock(new LockConfiguration(Instant.now(), "updateRates",
                Duration.ofMinutes(1), Duration.ZERO)).orElseThrow();
        try {
            scheduler.run();
            verifyNoInteractions(clients);
            assertThat(metrics.get("rates.update.skipped").counter().count()).isOne();
        } finally {
            lock.unlock();
        }
        db.update("""
                insert into rate_adjustments(source_code, destination_code, coefficient, valid_from, valid_to)
                values ('USD','EUR',1.25,'2026-01-01T00:00:00Z','2026-01-02T00:00:00Z')
                """);
        var first = Instant.parse("2026-01-01T00:00:00Z");
        var second = first.plus(Duration.ofDays(1));
        var quotes = Map.of("USD", BigDecimal.ONE, "EUR", new BigDecimal("0.8"), "GBP", new BigDecimal("0.7"));
        var primary = mock(ProviderClient.class);
        var fallback = mock(ProviderClient.class);
        when(clients.get("ERA")).thenReturn(primary);
        when(clients.get("FRK")).thenReturn(fallback);
        when(primary.fetch()).thenReturn(new RateSnapshot(first, quotes));
        when(fallback.fetch()).thenReturn(new RateSnapshot(second, quotes));

        scheduler.run();
        verifyNoInteractions(fallback);
        assertThat(count("rate_end_time is null")).isEqualTo(6);
        scheduler.run();
        scheduler.run(); // both snapshots are now stale
        assertThat(count("rate_end_time is null")).isEqualTo(6);
        assertThat(count("rate_end_time is not null")).isEqualTo(6);
        assertThat(metrics.get("rates.update.failed").tag("reason", "no_valid_snapshot").counter().count()).isOne();

        String url = "/api/v1/rates?from=USD&to=EUR";
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(0.8))
                .andExpect(jsonPath("$.rateId").isNumber()).andExpect(jsonPath("$.providerCode").value("FRK"));
        mvc.perform(get(url).param("timestamp", second.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(0.8));
        mvc.perform(get(url).param("timestamp", second.minusNanos(1).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(1.0));
        mvc.perform(get("/api/v1/rates?from=EUR&to=USD").param("timestamp", first.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(1.25));
        mvc.perform(get(url).param("timestamp", first.minusSeconds(1).toString()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
        mvc.perform(get("/api/v1/rates?from=USD&to=USD")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/rates?from=X&to=USD")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/currencies")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get("/api/v1/rate-providers")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/v1/health")).andExpect(jsonPath("$.status").value("UP"));

        var third = second.plusSeconds(60);
        assertThatThrownBy(() -> writer.replace(third, List.of(
                new ConversionRate("USD", "EUR", BigDecimal.ONE, third, "ERA"),
                new ConversionRate("USD", "GBP", BigDecimal.ONE, third, "BAD"))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count("rate_end_time is null and provider_code = 'FRK'")).isEqualTo(6);
        assertThat(count("true")).isEqualTo(12);
    }

    private int count(String where) {
        return db.queryForObject("select count(*) from conversion_rates where " + where, Integer.class);
    }
}
