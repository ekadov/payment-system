package ru.currency.service.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import ru.currency.service.entity.RateProvider;
import ru.currency.service.provider.ProviderClient;
import ru.currency.service.provider.ProviderClientRegistry;
import ru.currency.service.provider.RateSnapshot;
import ru.currency.service.repository.RateProviderRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ProviderSelectionServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private final RateProviderRepository repository = mock(RateProviderRepository.class);
    private final ProviderClientRegistry clients = mock(ProviderClientRegistry.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ProviderSelectionService selector = new ProviderSelectionService(repository, clients,
            new ProviderResponseValidator(clock, Duration.ofHours(72)), new SimpleMeterRegistry(), clock);
    private final List<String> codes = List.of("USD", "EUR");
    private final Map<String, BigDecimal> quotes = Map.of("USD", BigDecimal.ONE, "EUR", BigDecimal.TEN);

    @Test
    void fallsBackOnTransportFailureIncompleteNonPositiveFutureAndTooOldQuotes() {
        var first = mock(ProviderClient.class);
        var second = mock(ProviderClient.class);
        when(clients.get("A")).thenReturn(first);
        when(clients.get("B")).thenReturn(second);
        var providers = List.of(provider("A"), provider("B"));
        when(repository.findByActiveTrueOrderByPriority()).thenReturn(providers);
        var valid = new RateSnapshot(NOW.minusSeconds(3600), quotes);
        when(first.fetch()).thenThrow(new IllegalStateException()).thenReturn(
                new RateSnapshot(NOW, Map.of("USD", BigDecimal.ONE)),
                new RateSnapshot(NOW, Map.of("USD", BigDecimal.ZERO, "EUR", BigDecimal.ONE)),
                new RateSnapshot(NOW.plusSeconds(1), quotes),
                new RateSnapshot(NOW.minus(Duration.ofHours(73)), quotes), valid);
        when(second.fetch()).thenReturn(valid);

        for (int i = 0; i < 5; i++) {
            assertThat(selector.select(codes).provider()).isEqualTo("B");
        }
        var selection = selector.select(codes);
        assertThat(selection.provider()).isEqualTo("A");
        assertThat(selection.switchAt()).isEqualTo(NOW);
        verify(second, times(5)).fetch();
    }

    @Test
    void sameDayFallbackWithEarlierQuoteDateIsAccepted() {
        // Основной источник уже публиковал курс утром; резервный публикует данные позже
        // в тот же день, но его дата котировки (00:00 UTC) раньше - это не повод отбрасывать снимок.
        var primary = mock(ProviderClient.class);
        var fallback = mock(ProviderClient.class);
        when(clients.get("A")).thenReturn(primary);
        when(clients.get("B")).thenReturn(fallback);
        var providers = List.of(provider("A"), provider("B"));
        when(repository.findByActiveTrueOrderByPriority()).thenReturn(providers);
        when(primary.fetch()).thenThrow(new IllegalStateException());
        when(fallback.fetch()).thenReturn(new RateSnapshot(NOW.truncatedTo(ChronoUnit.DAYS), quotes));

        var selection = selector.select(codes);

        assertThat(selection.provider()).isEqualTo("B");
        assertThat(selection.switchAt()).isEqualTo(NOW);
    }

    @Test
    void distinguishesMissingProvidersAndInvalidResponses() {
        assertThatThrownBy(() -> selector.select(codes)).hasMessage("no_active_provider");
        var providers = List.of(provider("A"));
        when(repository.findByActiveTrueOrderByPriority()).thenReturn(providers);
        when(clients.get("A")).thenReturn(mock(ProviderClient.class));
        assertThatThrownBy(() -> selector.select(codes)).hasMessage("no_valid_snapshot");
    }

    private RateProvider provider(String code) {
        var provider = mock(RateProvider.class);
        when(provider.getProviderCode()).thenReturn(code);
        return provider;
    }
}