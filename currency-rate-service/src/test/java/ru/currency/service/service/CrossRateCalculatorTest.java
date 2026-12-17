package ru.currency.service.service;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import ru.currency.service.entity.ConversionRate;
import ru.currency.service.provider.RateSnapshot;
import ru.currency.service.service.RateAdjustmentResolver.Pair;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CrossRateCalculatorTest {
    private static final Instant SWITCH_AT = Instant.parse("2026-01-01T12:00:00Z");
    private final RateAdjustmentResolver resolver = mock(RateAdjustmentResolver.class);
    private final CrossRateCalculator calculator = new CrossRateCalculator(resolver, 2, RoundingMode.HALF_UP);
    // Дата котировки провайдера раньше момента переключения: границы интервалов задаёт сервис.
    private final RateSnapshot snapshot = new RateSnapshot(Instant.EPOCH,
            Map.of("USD", BigDecimal.ONE, "EUR", new BigDecimal("3"), "GBP", new BigDecimal("2")));

    @Test
    void roundsOnceAndAdjustsOnlyOneDirection() {
        when(resolver.resolve(SWITCH_AT)).thenReturn(Map.of(new Pair("EUR", "USD"), BigDecimal.valueOf(2)));
        var rates = calculator.calculate(List.of("USD", "EUR", "GBP"), snapshot, "ERA", SWITCH_AT);
        assertThat(rates).hasSize(6).extracting(ConversionRate::getSourceCode, ConversionRate::getDestinationCode)
                .doesNotHaveDuplicates();
        assertThat(rates).extracting(ConversionRate::getRate).containsExactly(
                new BigDecimal("3.00"), new BigDecimal("2.00"), new BigDecimal("0.67"),
                new BigDecimal("0.67"), new BigDecimal("0.50"), new BigDecimal("1.50"));
        assertThat(rates).allSatisfy(rate -> assertThat(rate.getRateBeginTime()).isEqualTo(SWITCH_AT));
    }

    @Test
    void rejectsZeroAfterRoundingAndEmptyOrDuplicateSets() {
        when(resolver.resolve(SWITCH_AT)).thenReturn(Map.of(new Pair("USD", "EUR"), new BigDecimal("0.001")));

        SoftAssertions softAssertions = new SoftAssertions();

        softAssertions.assertThatThrownBy(() -> calculator.calculate(List.of("USD", "EUR"), snapshot, "ERA", SWITCH_AT))
                .isInstanceOf(UpdateFailure.class);
        softAssertions.assertThatThrownBy(() -> calculator.calculate(List.of("USD"), snapshot, "ERA", SWITCH_AT))
                .isInstanceOf(UpdateFailure.class);
        softAssertions.assertThatThrownBy(() -> calculator.calculate(List.of("USD", "GBP", "USD"), snapshot, "ERA", SWITCH_AT))
                .isInstanceOf(UpdateFailure.class);

        softAssertions.assertAll();
    }
}