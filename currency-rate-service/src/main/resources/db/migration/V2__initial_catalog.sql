INSERT INTO currencies(code, iso_code, description, symbol)
VALUES ('USD', 840, 'US Dollar', '$'),
       ('EUR', 978, 'Euro', '€'),
       ('GBP', 826, 'Pound Sterling', '£');

INSERT INTO rate_providers(provider_code, provider_name, description, priority)
VALUES ('ERA', 'ExchangeRate-API', 'https://www.exchangerate-api.com', 1),
       ('FRK', 'Frankfurter', 'https://frankfurter.dev', 2);
