package ru.individuals.api.config;

import feign.Retryer;
import feign.micrometer.MicrometerObservationCapability;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.individuals.api.client.currency.generated.api.RatesApi;
import ru.individuals.api.client.currency.generated.invoker.ApiClient;

@Configuration
public class CurrencyClientConfig {

    @Bean
    public ApiClient currencyApiClient(@Value("${currency-rate-service.base-url}") String baseUrl,
                                       ObservationRegistry observationRegistry) {
        ApiClient apiClient = new ApiClient().setBasePath(baseUrl);

        apiClient.getFeignBuilder()
                .client(new feign.okhttp.OkHttpClient(new okhttp3.OkHttpClient.Builder()
                        .retryOnConnectionFailure(false)
                        .build()))
                .retryer(Retryer.NEVER_RETRY)
                .requestInterceptor(TransactionServiceTokenRelay.interceptor())
                .addCapability(new MicrometerObservationCapability(observationRegistry));
        return apiClient;
    }

    @Bean
    public RatesApi ratesApi(ApiClient currencyApiClient) {
        return currencyApiClient.buildClient(RatesApi.class);
    }
}