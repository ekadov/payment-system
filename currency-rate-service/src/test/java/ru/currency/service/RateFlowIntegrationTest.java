package ru.currency.service;

import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"rates.initial-delay=PT1H", "management.tracing.enabled=false",
        "rates.max-age=PT2H", "rates.max-quote-age=PT72H"})
@AutoConfigureMockMvc
class RateFlowIntegrationTest {
    private static final Instant T0 = Instant.parse("2026-01-01T12:00:00Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(T0);
        }
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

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
    @Autowired
    MutableClock clock;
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
        mvc.perform(get("/api/v1/rates?from=USD&to=EUR")).andExpect(status().isNotFound());

        db.update("""
                insert into rate_adjustments(source_code, destination_code, coefficient, valid_from, valid_to)
                values ('USD','EUR',1.25,'2026-01-01T00:00:00Z','2026-01-01T12:30:00Z')
                """);
        var quotes = Map.of("USD", BigDecimal.ONE, "EUR", new BigDecimal("0.8"), "GBP", new BigDecimal("0.7"));
        // ERA передаёт точное время котировки, FRK - дату публикации (00:00 UTC того же дня).
        var eraQuote = new RateSnapshot(Instant.parse("2026-01-01T08:00:00Z"), quotes);
        var frkQuote = new RateSnapshot(Instant.parse("2026-01-01T00:00:00Z"), quotes);
        var primary = mock(ProviderClient.class);
        var fallback = mock(ProviderClient.class);
        when(clients.get("ERA")).thenReturn(primary);
        when(clients.get("FRK")).thenReturn(fallback);
        when(primary.fetch()).thenReturn(eraQuote)
                .thenThrow(new IllegalStateException("transport"))
                .thenThrow(new IllegalStateException("transport"))
                .thenReturn(eraQuote);
        when(fallback.fetch()).thenReturn(frkQuote).thenThrow(new IllegalStateException("transport"));

        // Первый запуск: основной провайдер, начало интервала - время сервиса, не дата котировки.
        scheduler.run();
        verifyNoInteractions(fallback);
        assertThat(count("rate_end_time is null")).isEqualTo(6);
        assertThat(count("rate_end_time is null and provider_code = 'ERA'")).isEqualTo(6);

        // Резервный источник публикует данные позже основного в тот же день:
        // его дата котировки (00:00) раньше утреннего ERA, но снимок принимается.
        clock.set(T0.plus(Duration.ofHours(1)));
        scheduler.run();
        assertThat(count("rate_end_time is null and provider_code = 'FRK'")).isEqualTo(6);
        assertThat(count("rate_end_time is not null")).isEqualTo(6);

        // Оба провайдера недоступны: история не изменяется.
        clock.set(T0.plus(Duration.ofHours(2)));
        scheduler.run();
        assertThat(count("rate_end_time is null")).isEqualTo(6);
        assertThat(metrics.get("rates.update.failed").tag("reason", "no_valid_snapshot").counter().count()).isOne();

        Instant firstSwitch = T0;
        Instant secondSwitch = T0.plus(Duration.ofHours(1));
        String url = "/api/v1/rates?from=USD&to=EUR";
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(0.8))
                .andExpect(jsonPath("$.rateId").isNumber()).andExpect(jsonPath("$.providerCode").value("FRK"));
        mvc.perform(get(url).param("timestamp", secondSwitch.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(0.8));
        mvc.perform(get(url).param("timestamp", secondSwitch.minusNanos(1).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(1.0));
        mvc.perform(get("/api/v1/rates?from=EUR&to=USD").param("timestamp", firstSwitch.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(1.25));
        mvc.perform(get(url).param("timestamp", firstSwitch.minusSeconds(1).toString()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
        mvc.perform(get("/api/v1/rates?from=USD&to=USD")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/rates?from=X&to=USD")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/currencies")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get("/api/v1/rate-providers")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/v1/health")).andExpect(jsonPath("$.status").value("UP"));

        // Штатный повтор дневной котировки: та же дата котировки ERA, но интервал обновляется.
        Instant thirdSwitch = T0.plus(Duration.ofHours(3));
        clock.set(thirdSwitch);
        scheduler.run();
        assertThat(count("rate_end_time is null and provider_code = 'ERA'")).isEqualTo(6);
        // Коэффициент уже истёк (valid_to 12:30), повтор дневной котировки даёт базовый курс.
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(0.8));

        // Сбой обновления: интервал старше rates.max-age - новый расчёт недоступен (503),
        // исторический запрос по timestamp продолжает работать.
        clock.set(thirdSwitch.plus(Duration.ofHours(3)));
        mvc.perform(get(url)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
        mvc.perform(get(url).param("timestamp", thirdSwitch.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(0.8));

        // Ошибка записи полного набора откатывает закрытие старых интервалов.
        Instant fourth = thirdSwitch.plus(Duration.ofHours(4));
        assertThatThrownBy(() -> writer.replace(fourth, List.of(
                new ConversionRate("USD", "EUR", BigDecimal.ONE, fourth, "ERA"),
                new ConversionRate("USD", "GBP", BigDecimal.ONE, fourth, "BAD"))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count("rate_end_time is null and provider_code = 'ERA'")).isEqualTo(6);
        assertThat(count("true")).isEqualTo(18);
    }

    private int count(String where) {
        return db.queryForObject("select count(*) from conversion_rates where " + where, Integer.class);
    }
}