CREATE
EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE currencies
(
    id          bigserial PRIMARY KEY,
    created_at  timestamptz       NOT NULL DEFAULT now(),
    modified_at timestamptz,
    code        varchar(3) UNIQUE NOT NULL CHECK (code ~ '^[A-Z]{3}$'
) ,
    iso_code integer UNIQUE NOT NULL,
    description varchar(64) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    symbol varchar(2)
);

CREATE TABLE rate_providers
(
    provider_code varchar(3) PRIMARY KEY,
    created_at    timestamptz        NOT NULL DEFAULT now(),
    modified_at   timestamptz,
    provider_name varchar(28) UNIQUE NOT NULL,
    description   varchar(255),
    priority      integer            NOT NULL,
    active        boolean            NOT NULL DEFAULT true
);
CREATE UNIQUE INDEX active_provider_priority ON rate_providers (priority) WHERE active;

CREATE TABLE conversion_rates
(
    id               bigserial PRIMARY KEY,
    created_at       timestamptz NOT NULL DEFAULT now(),
    modified_at      timestamptz,
    source_code      varchar(3)  NOT NULL REFERENCES currencies (code),
    destination_code varchar(3)  NOT NULL REFERENCES currencies (code),
    rate_begin_time  timestamptz NOT NULL,
    rate_end_time    timestamptz,
    rate             numeric     NOT NULL CHECK (rate > 0 AND rate < 'Infinity':: numeric
) ,
    provider_code varchar(3) NOT NULL REFERENCES rate_providers,
    CHECK (source_code <> destination_code),
    CHECK (rate_begin_time < rate_end_time),
    EXCLUDE USING gist (source_code WITH =, destination_code WITH =,
        tstzrange(rate_begin_time, rate_end_time, '[)') WITH &&)
);
CREATE UNIQUE INDEX current_rate ON conversion_rates (source_code, destination_code) WHERE rate_end_time IS NULL;
CREATE INDEX historical_rate ON conversion_rates (source_code, destination_code, rate_begin_time, rate_end_time);

CREATE TABLE rate_adjustments
(
    id               bigserial PRIMARY KEY,
    created_at       timestamptz NOT NULL DEFAULT now(),
    modified_at      timestamptz,
    source_code      varchar(3)  NOT NULL REFERENCES currencies (code),
    destination_code varchar(3)  NOT NULL REFERENCES currencies (code),
    coefficient      numeric     NOT NULL CHECK (coefficient > 0 AND coefficient < 'Infinity':: numeric
) ,
    valid_from timestamptz NOT NULL,
    valid_to timestamptz,
    active boolean NOT NULL DEFAULT true,
    CHECK (source_code <> destination_code),
    CHECK (valid_from < valid_to),
    EXCLUDE USING gist (source_code WITH =, destination_code WITH =,
        tstzrange(valid_from, valid_to, '[)') WITH &&)
);

CREATE TABLE shedlock
(
    name       varchar(64) PRIMARY KEY,
    lock_until timestamptz  NOT NULL,
    locked_at  timestamptz  NOT NULL,
    locked_by  varchar(255) NOT NULL
);
