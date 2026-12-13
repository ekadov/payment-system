package ru.currency.service.controller;

import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.currency.service.generated.api.RatesApi;
import ru.currency.service.generated.dto.*;
import ru.currency.service.service.RateQueryService;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CurrencyRateController implements RatesApi {
    private final RateQueryService queries;

    @Override
    public ResponseEntity<RateResponse> getRate(String from, String to, OffsetDateTime timestamp) {
        return ResponseEntity.ok(queries.getRate(from, to, timestamp));
    }

    @Override
    public ResponseEntity<List<CurrencyResponse>> getCurrencies() {
        return ResponseEntity.ok(queries.currencies());
    }

    @Override
    public ResponseEntity<List<RateProviderResponse>> getRateProviders() {
        return ResponseEntity.ok(queries.providers());
    }

    @Override
    public ResponseEntity<HealthResponse> health() {
        return ResponseEntity.ok(new HealthResponse().status("UP"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ErrorResponse> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode())
                .body(new ErrorResponse().status(ex.getStatusCode().value()).error(ex.getReason()));
    }

    @ExceptionHandler({ConstraintViolationException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> badRequest() {
        return ResponseEntity.badRequest().body(new ErrorResponse().status(400).error("Invalid query parameters"));
    }
}
