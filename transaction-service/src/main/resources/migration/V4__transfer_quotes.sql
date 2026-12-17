SET search_path TO transaction;

ALTER TABLE transactions ADD COLUMN quote_id UUID;
ALTER TABLE transactions ADD COLUMN rate_id BIGINT;
ALTER TABLE transactions ADD COLUMN exchange_rate NUMERIC(38, 12);
ALTER TABLE transactions ADD COLUMN credit_amount NUMERIC(15, 2);
ALTER TABLE transactions ADD COLUMN source_code VARCHAR(3);
ALTER TABLE transactions ADD COLUMN destination_code VARCHAR(3);

-- Один quote можно подтвердить только один раз; deposit/withdrawal (quote_id IS NULL) не участвуют.
CREATE UNIQUE INDEX uk_transactions_user_quote ON transactions (user_uid, quote_id) WHERE quote_id IS NOT NULL;