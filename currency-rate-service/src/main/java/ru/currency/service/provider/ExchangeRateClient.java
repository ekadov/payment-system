package ru.currency.service.provider;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import ru.currency.service.generated.provider.ExchangeRateResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;

@Component
class ExchangeRateClient implements ProviderClient {
    private final RestClient http;
    private final String url;

    ExchangeRateClient(RestClient http, @Value("${rates.exchange-url}") String url) {
        this.http = http;
        this.url = url;
    }

    @Override
    public String code() {
        return "ERA";
    }

    @Override
    public RateSnapshot fetch() {
        ExchangeRateResponse body = http.get().uri(url).retrieve().body(ExchangeRateResponse.class);
        if (body == null || body.getRates() == null || !"success".equals(body.getResult())
                || !"USD".equals(body.getBaseCode()) || body.getTimeLastUpdateUnix() == null
                || body.getTimeLastUpdateUnix() <= 0) {
            throw new IllegalArgumentException("Invalid provider response");
        }
        var quotes = new HashMap<>(body.getRates());
        if (!quotes.containsKey("USD")) {
            quotes.put("USD", BigDecimal.ONE);
        } else if (BigDecimal.ONE.compareTo(quotes.get("USD")) != 0) {
            throw new IllegalArgumentException("Invalid base quote");
        }
        return new RateSnapshot(Instant.ofEpochSecond(body.getTimeLastUpdateUnix()), quotes);
    }
}
