package ru.currency.service.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Entity
@Table(name = "currencies")
@Getter
public class Currency {
    @Id
    private Long id;
    private String code;
    private Integer isoCode;
    private String description;
    private boolean active;
    private String symbol;
}
