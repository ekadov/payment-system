package ru.currency.service.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ru.currency.service.entity.ConversionRate;

import java.time.Instant;
import java.util.Optional;

public interface ConversionRateRepository extends JpaRepository<ConversionRate, Long> {
    Optional<ConversionRate> findBySourceCodeAndDestinationCodeAndRateEndTimeIsNull(String from, String to);

    @Query("""
            select r from ConversionRate r where r.sourceCode = :source and r.destinationCode = :destination
            and r.rateBeginTime <= :at and (r.rateEndTime is null or r.rateEndTime > :at)
            """)
    Optional<ConversionRate> effectiveAt(String source, String destination, Instant at);

    @Query("select max(r.rateBeginTime) from ConversionRate r where r.rateEndTime is null")
    Instant latestStart();

    @Modifying
    @Query(value = """
            update conversion_rates set rate_end_time = :at, modified_at = now()
            where rate_end_time is null
            """, nativeQuery = true)
    void closeCurrent(Instant at);
}
