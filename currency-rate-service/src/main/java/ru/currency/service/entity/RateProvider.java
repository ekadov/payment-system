package ru.currency.service.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Entity
@Table(name = "rate_providers")
@Getter
public class RateProvider {
    @Id
    private String providerCode;
    private String providerName;
    private String description;
    private int priority;
    private boolean active;
}
