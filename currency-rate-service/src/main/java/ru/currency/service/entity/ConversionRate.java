package ru.currency.service.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "conversion_rates")
@Getter
@NoArgsConstructor
public class ConversionRate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String sourceCode;
    private String destinationCode;
    private BigDecimal rate;
    private Instant rateBeginTime;
    private Instant rateEndTime;
    private String providerCode;

    public ConversionRate(String sourceCode, String destinationCode, BigDecimal rate,
                          Instant rateBeginTime, String providerCode) {
        this.sourceCode = sourceCode;
        this.destinationCode = destinationCode;
        this.rate = rate;
        this.rateBeginTime = rateBeginTime;
        this.providerCode = providerCode;
    }
}
