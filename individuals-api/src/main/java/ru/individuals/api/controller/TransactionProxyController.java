package ru.individuals.api.controller;

import feign.FeignException;
import io.micrometer.context.ContextSnapshot;
import io.micrometer.context.ContextSnapshotFactory;
import lombok.AllArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.individuals.api.client.currency.generated.api.RatesApi;
import ru.individuals.api.client.transaction.generated.api.TransactionsApi;
import ru.individuals.api.client.transaction.generated.model.RateSnapshot;
import ru.individuals.api.client.transaction.generated.model.TransferConfirmation;
import ru.individuals.api.dto.TransferInitRequest;
import ru.individuals.api.client.transaction.generated.api.WalletsApi;
import ru.individuals.api.client.transaction.generated.model.CreateWalletRequest;
import ru.individuals.api.client.transaction.generated.model.TransactionConfirmResponse;
import ru.individuals.api.client.transaction.generated.model.TransactionInitResponse;
import ru.individuals.api.client.transaction.generated.model.TransactionPageResponse;
import ru.individuals.api.client.transaction.generated.model.TransactionRequest;
import ru.individuals.api.client.transaction.generated.model.TransactionStatus;
import ru.individuals.api.client.transaction.generated.model.TransactionStatusResponse;
import ru.individuals.api.client.transaction.generated.model.TransactionType;
import ru.individuals.api.client.transaction.generated.model.WalletResponse;
import ru.individuals.api.config.TransactionServiceTokenRelay;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.FORBIDDEN;

@RestController
@RequestMapping("/v1")
@AllArgsConstructor
public class TransactionProxyController {

    private static final ContextSnapshotFactory CONTEXT_SNAPSHOT_FACTORY = ContextSnapshotFactory.builder().build();

    private final TransactionsApi transactionsApi;
    private final WalletsApi walletsApi;
    private final RatesApi ratesApi;
    private final ru.individuals.api.config.RateSnapshotSigner snapshotSigner;

    @PostMapping("/wallets")
    public Mono<ResponseEntity<WalletResponse>> createWallet(@AuthenticationPrincipal Jwt jwt,
                                                              @RequestBody CreateWalletRequest request) {
        requireCurrentUser(jwt, request.getUserUid());
        return blocking(jwt, () -> ResponseEntity.status(201).body(walletsApi.createWallet(request)));
    }

    @GetMapping("/wallets/{walletUid}")
    public Mono<WalletResponse> getWallet(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID walletUid) {
        return blocking(jwt, () -> {
            WalletResponse wallet = walletsApi.getWallet(walletUid);
            requireCurrentUser(jwt, wallet.getUserUid());
            return wallet;
        });
    }

    @GetMapping("/wallets/user/{userUid}")
    public Mono<List<WalletResponse>> getUserWallets(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userUid) {
        requireCurrentUser(jwt, userUid);
        return blocking(jwt, () -> walletsApi.getUserWallets(userUid));
    }

    @PostMapping("/transactions/transfer/init")
    public Mono<TransactionInitResponse> initTransfer(@AuthenticationPrincipal Jwt jwt,
                                                       @RequestBody TransferInitRequest request) {
        if (request.getWalletUid() == null || request.getTargetWalletUid() == null || request.getAmount() == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Wallets and amount are required");
        }
        return blocking(jwt, () -> {
            WalletResponse source = walletsApi.getWallet(request.getWalletUid());
            requireCurrentUser(jwt, source.getUserUid());
            String from = source.getCurrencyCode();
            String to = walletsApi.getWalletCurrency(request.getTargetWalletUid()).getCurrencyCode();
            var snapshot = new RateSnapshot().sourceCode(from).destinationCode(to).rate(BigDecimal.ONE);
            if (!from.equals(to)) {
                var rate = ratesApi.getRate(from, to, null);
                if (!from.equals(rate.getSourceCode()) || !to.equals(rate.getDestinationCode())) {
                    throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY, "Unexpected pair");
                }
                snapshot.rateId(rate.getRateId()).rate(rate.getRate()).effectiveAt(rate.getEffectiveAt())
                        .providerCode(rate.getProviderCode());
            }
            snapshot.signature(snapshotSigner.sign(snapshot));
            var internal = new TransactionRequest().userUid(currentUser(jwt)).walletUid(request.getWalletUid())
                    .targetWalletUid(request.getTargetWalletUid()).amount(request.getAmount())
                    .comment(request.getComment()).rateSnapshot(snapshot);
            return transactionsApi.initTransaction(TransactionType.TRANSFER, internal);
        });
    }

    @PostMapping("/transactions/transfer/confirm")
    public Mono<TransactionConfirmResponse> confirmTransfer(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") UUID key, @RequestBody TransferConfirmation request) {
        return blocking(jwt, () -> transactionsApi.confirmTransfer(key, request));
    }

    @PostMapping("/transactions/{type}/init")
    public Mono<TransactionInitResponse> init(@AuthenticationPrincipal Jwt jwt, @PathVariable TransactionType type,
                                               @RequestBody TransactionRequest request) {
        if (type == TransactionType.TRANSFER) {
            throw new ResponseStatusException(BAD_REQUEST, "Use /transactions/transfer");
        }
        requireCurrentUser(jwt, request.getUserUid());
        return blocking(jwt, () -> transactionsApi.initTransaction(type, request));
    }

    @PostMapping("/transactions/{type}/confirm")
    public Mono<TransactionConfirmResponse> confirm(@AuthenticationPrincipal Jwt jwt,
                                                     @PathVariable TransactionType type,
                                                     @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                     @RequestBody TransactionRequest request) {
        if (type == TransactionType.TRANSFER) {
            throw new ResponseStatusException(BAD_REQUEST, "Use /transactions/transfer");
        }
        requireCurrentUser(jwt, request.getUserUid());
        return blocking(jwt, () -> transactionsApi.confirmTransaction(type, idempotencyKey, request));
    }

    @GetMapping("/transactions/{transactionId}/status")
    public Mono<TransactionStatusResponse> status(@AuthenticationPrincipal Jwt jwt,
                                                  @PathVariable UUID transactionId) {
        return blocking(jwt, () -> {
            TransactionStatusResponse response = transactionsApi.getTransactionStatus(transactionId);
            requireCurrentUser(jwt, response.getUserUid());
            return response;
        });
    }

    @GetMapping("/transactions")
    public Mono<TransactionPageResponse> find(@AuthenticationPrincipal Jwt jwt,
                                               @RequestParam(required = false) UUID walletUid,
                                               @RequestParam(required = false) TransactionType type,
                                               @RequestParam(required = false) TransactionStatus status,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime dateFrom,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime dateTo,
                                               @RequestParam(defaultValue = "0") Integer page,
                                               @RequestParam(defaultValue = "20") Integer size) {
        UUID userUid = currentUser(jwt);
        return blocking(jwt, () -> transactionsApi.findTransactions(userUid, walletUid, type, status,
                dateFrom, dateTo, page, size));
    }

    @ExceptionHandler(FeignException.class)
    public ResponseEntity<String> downstreamError(FeignException exception) {
        int status = exception.status() > 0 ? exception.status() : 502;
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(exception.contentUTF8());
    }

    private UUID currentUser(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(FORBIDDEN, "JWT is not an UUID");
        }
    }

    private void requireCurrentUser(Jwt jwt, UUID requestedUserUid) {
        if (!currentUser(jwt).equals(requestedUserUid)) {
            throw new ResponseStatusException(FORBIDDEN, "Operation for another user is forbidden");
        }
    }

    private <T> Mono<T> blocking(Jwt jwt, java.util.concurrent.Callable<T> operation) {
        return Mono.deferContextual(context -> Mono.fromCallable(() -> {
            try (ContextSnapshot.Scope ignored = CONTEXT_SNAPSHOT_FACTORY.setThreadLocalsFrom(context)) {
                return TransactionServiceTokenRelay.callAs(jwt, operation);
            }
        })).subscribeOn(Schedulers.boundedElastic());
    }
}
