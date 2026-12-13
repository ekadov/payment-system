package ru.currency.service.provider;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProviderHttpTest {
    @Test
    void parsesBothFormatsAndNormalizesBaseAndTimestamp() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var http = builder.build();
        server.expect(requestTo("https://test/era")).andRespond(withSuccess("""
                {"result":"success", "base_code":"USD", "time_last_update_unix":1735689600,
                 "rates":{"USD":1,"EUR":0.901234567891234567}}
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://test/frk")).andRespond(withSuccess("""
                {"amount":1, "base":"USD", "date":"2025-01-01", "rates":{"EUR":0.901234567891234567}}
                """, MediaType.APPLICATION_JSON));
        var era = new ExchangeRateClient(http, "https://test/era").fetch();
        var frk = new FrankfurterClient(http, "https://test/frk").fetch();

        SoftAssertions softAssertions = new SoftAssertions();

        softAssertions.assertThat(era).isEqualTo(frk);
        softAssertions.assertThat(era.timestamp()).isEqualTo(Instant.parse("2025-01-01T00:00:00Z"));
        softAssertions.assertThat(era.quotes()).containsEntry("USD", BigDecimal.ONE)
                .containsEntry("EUR", new BigDecimal("0.901234567891234567"));

        softAssertions.assertAll();

        server.verify();
    }

    @Test
    void rejectsWrongBaseEvenOnHttpSuccess() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://test/frk")).andRespond(withSuccess("""
                {"base":"EUR","date":"2025-01-01","rates":{"USD":1}}
                """, MediaType.APPLICATION_JSON));
        var client = new FrankfurterClient(builder.build(), "https://test/frk");
        assertThatThrownBy(client::fetch).isInstanceOf(IllegalArgumentException.class);
    }
}
