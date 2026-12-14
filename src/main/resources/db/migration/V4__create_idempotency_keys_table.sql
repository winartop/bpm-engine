-- Idempotency for all POST endpoints. Inserted in the same transaction as the business change,
-- so concurrent requests with the same key serialize on the primary key.

create table idempotency_keys (
    idempotency_key uuid          not null,
    request_path    varchar(255)  not null,
    request_hash    char(64)      not null,   -- SHA-256 hex of the request body
    response_status integer,                  -- null until the response is stored, before commit
    response_body   jsonb,
    created_at      timestamptz   not null default now(),

    constraint pk_idempotency_keys primary key (idempotency_key, request_path),
    constraint ck_idempotency_keys_response_status check (response_status between 200 and 299)
);

-- shortcut: no expiry/cleanup of old keys; add a scheduled delete (created_at < now() - 24h) + index on created_at when needed
