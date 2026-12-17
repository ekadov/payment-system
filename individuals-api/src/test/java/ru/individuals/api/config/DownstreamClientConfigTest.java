package ru.individuals.api.config;

import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import ru.individuals.api.client.currency.generated.api.RatesApi;
import ru.individuals.api.client.transaction.generated.api.TransactionsApi;
import ru.individuals.api.client.transaction.generated.api.WalletsApi;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Контекст поднимается с настоящей конфигуeацией Feign-клиентов (без mock бинов):
 * RatesApi, TransactionsApi и WalletsApi создаются из base-url свойств.
 */
class DownstreamClientConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ObservationRegistry.class, ObservationRegistry::create)
            .withUserConfiguration(TransactionClientConfig.class, CurrencyClientConfig.class)
            .withPropertyValues(
                    "transaction-service.base-url=http://localhost:8084/api/v1",
                    "currency-rate-service.base-url=http://localhost:8083/api/v1");

    @Test
    void registersAllDownstreamClients() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(TransactionsApi.class);
            assertThat(context).hasSingleBean(WalletsApi.class);
            assertThat(context).hasSingleBean(RatesApi.class);
        });
    }

    @Test
    void clientsUseConfiguredBaseUrls() {
        runner.run(context -> {
            assertThat(context.getBean(ru.individuals.api.client.transaction.generated.invoker.ApiClient.class)
                    .getBasePath()).isEqualTo("http://localhost:8084/api/v1");
            assertThat(context.getBean(ru.individuals.api.client.currency.generated.invoker.ApiClient.class)
                    .getBasePath()).isEqualTo("http://localhost:8083/api/v1");
        });
    }
}