package ru.currency.service.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.currency.service.entity.RateProvider;

import java.util.List;

public interface RateProviderRepository extends JpaRepository<RateProvider, String> {
    List<RateProvider> findByActiveTrueOrderByPriority();
}
