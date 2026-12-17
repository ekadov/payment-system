package ru.currency.service.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.currency.service.entity.RateAdjustment;

import java.time.Instant;
import java.util.List;

public interface RateAdjustmentRepository extends JpaRepository<RateAdjustment, Long> {
    @Query("""
            select a from RateAdjustment a where a.active = true and a.validFrom <= :at
            and (a.validTo is null or a.validTo > :at)
            """)
    List<RateAdjustment> effectiveAt(Instant at);
}
