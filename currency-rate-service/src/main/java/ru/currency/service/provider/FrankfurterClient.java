package ru.currency.service.provider;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import ru.currency.service.generated.provider.FrankfurterResponse;

import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.util.HashMap;

@Component
class FrankfurterClient implements ProviderClient {
    private final RestClient http;
    private final String url;

    FrankfurterClient(RestClient http, @Value("${rates.frankfurter-url}") String url) {
        this.http = http;
        this.url = url;
    }

    @Override
    public String code() {
        return "FRK";
    }

    @Override
    public RateSnapshot fetch() {
        FrankfurterResponse body = http.get().uri(url).retrieve().body(FrankfurterResponse.class);
        if (body == null || body.getRates() == null || body.getDate() == null || !"USD".equals(body.getBase())) {
            throw new IllegalArgumentException("Invalid provider response");
        }
        var quotes = new HashMap<>(body.getRates());
        if (!quotes.containsKey("USD")) {
            quotes.put("USD", BigDecimal.ONE);
        } else if (BigDecimal.ONE.compareTo(quotes.get("USD")) != 0) {
            throw new IllegalArgumentException("Invalid base quote");
        }
        return new RateSnapshot(body.getDate().atStartOfDay().toInstant(ZoneOffset.UTC), quotes);
    }
}
