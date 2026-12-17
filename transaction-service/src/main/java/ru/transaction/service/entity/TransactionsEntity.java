package ru.transaction.service.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transactions")
@Setter
@Getter
@Accessors(chain = true)
public class TransactionsEntity {

    @Id
    @Column(name = "uid", updatable = false, nullable = false)
    @UuidGenerator
    private UUID uid;

    @Column(name = "created_at", nullable = false, updatable = false)
    @CreationTimestamp
    private Instant createdAt;

    @Column(name = "modified_at")
    @UpdateTimestamp
    private Instant modifiedAt;

    // Ключ шардирования
    @Column(name = "user_uid", nullable = false, updatable = false)
    private UUID userUid;

    @Column(name = "wallet_uid", nullable = false)
    private UUID walletUid;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "type", nullable = false, columnDefinition = "payment_type")
    private PaymentTypeEntity type;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(length = 256)
    private String comment;

    @Column(precision = 15, scale = 2)
    private BigDecimal fee;

    @Column(name = "target_wallet_uid")
    private UUID targetWalletUid;

    @Column(name = "payment_method_id")
    private Long paymentMethodId;

    @Column(name = "failure_reason", length = 256)
    private String failureReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "quote_id", updatable = false)
    private UUID quoteId;

    @Column(name = "rate_id", updatable = false)
    private Long rateId;

    @Column(name = "exchange_rate", precision = 38, scale = 12, updatable = false)
    private BigDecimal exchangeRate;

    @Column(name = "credit_amount", precision = 15, scale = 2, updatable = false)
    private BigDecimal creditAmount;

    @Column(name = "source_code", length = 3, updatable = false)
    private String sourceCode;

    @Column(name = "destination_code", length = 3, updatable = false)
    private String destinationCode;

    @Column(name = "request_hash", length = 64, updatable = false)
    private String requestHash;
}
