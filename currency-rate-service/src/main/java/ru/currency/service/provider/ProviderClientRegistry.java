package ru.currency.service.provider;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ProviderClientRegistry {
    private final Map<String, ProviderClient> clients;

    public ProviderClientRegistry(List<ProviderClient> clients) {
        this.clients = clients.stream().collect(Collectors.toUnmodifiableMap(ProviderClient::code, Function.identity()));
    }

    public ProviderClient get(String code) {
        ProviderClient client = clients.get(code);
        if (client == null) {
            throw new IllegalArgumentException("Unknown provider " + code);
        }
        return client;
    }
}
