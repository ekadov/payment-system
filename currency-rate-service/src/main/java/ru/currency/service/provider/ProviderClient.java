package ru.currency.service.provider;

public interface ProviderClient {
    String code();

    RateSnapshot fetch();
}
