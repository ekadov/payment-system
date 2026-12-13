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
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ProviderSelectionServiceTest {
    private final RateProviderRepository repository = mock(RateProviderRepository.class);
    private final ProviderClientRegistry clients = mock(ProviderClientRegistry.class);
    private final ProviderSelectionService selector = new ProviderSelectionService(repository, clients,
            new ProviderResponseValidator(Clock.systemUTC()), new SimpleMeterRegistry());
    private final List<String> codes = List.of("USD", "EUR");
    private final Instant current = Instant.EPOCH;
    private final Instant next = current.plusSeconds(1);
    private final Map<String, BigDecimal> quotes = Map.of("USD", BigDecimal.ONE, "EUR", BigDecimal.TEN);

    @Test
    void fallsBackOnTransportFailureIncompleteNonPositiveFutureAndOldSnapshots() {
        var first = mock(ProviderClient.class);
        var second = mock(ProviderClient.class);
        when(clients.get("A")).thenReturn(first);
        when(clients.get("B")).thenReturn(second);
        var providers = List.of(provider("A"), provider("B"));
        when(repository.findByActiveTrueOrderByPriority()).thenReturn(providers);
        var valid = new RateSnapshot(next, quotes);
        when(first.fetch()).thenThrow(new IllegalStateException()).thenReturn(
                new RateSnapshot(next, Map.of("USD", BigDecimal.ONE)),
                new RateSnapshot(next, Map.of("USD", BigDecimal.ZERO, "EUR", BigDecimal.ONE)),
                new RateSnapshot(Instant.MAX, quotes), new RateSnapshot(current, quotes), valid);
        when(second.fetch()).thenReturn(valid);
        for (int i = 0; i < 5; i++) {
            assertThat(selector.select(codes, current).provider()).isEqualTo("B");
        }
        assertThat(selector.select(codes, current).provider()).isEqualTo("A");
        verify(second, times(5)).fetch();
    }

    @Test
    void distinguishesMissingProvidersAndInvalidResponses() {
        assertThatThrownBy(() -> selector.select(codes, current)).hasMessage("no_active_provider");
        var providers = List.of(provider("A"));
        when(repository.findByActiveTrueOrderByPriority()).thenReturn(providers);
        when(clients.get("A")).thenReturn(mock(ProviderClient.class));
        assertThatThrownBy(() -> selector.select(codes, current)).hasMessage("no_valid_snapshot");
    }

    private RateProvider provider(String code) {
        var provider = mock(RateProvider.class);
        when(provider.getProviderCode()).thenReturn(code);
        return provider;
    }
}
