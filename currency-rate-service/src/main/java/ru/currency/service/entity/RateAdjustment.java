package ru.currency.service.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "rate_adjustments")
@Getter
public class RateAdjustment {
    @Id
    private Long id;
    private String sourceCode;
    private String destinationCode;
    private BigDecimal coefficient;
    private Instant validFrom;
    private Instant validTo;
    private boolean active;
}
