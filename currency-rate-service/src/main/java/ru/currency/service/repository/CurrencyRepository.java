package ru.currency.service.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.currency.service.entity.Currency;

import java.util.List;

public interface CurrencyRepository extends JpaRepository<Currency, Long> {
    List<Currency> findByActiveTrueOrderByCode();
}
