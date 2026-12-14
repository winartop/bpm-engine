-- Transactional outbox: the only source of messages for RabbitMQ (published by OutboxRelay).

create table outbox_events (
    id               uuid         primary key,   -- also used as AMQP messageId
    aggregate_id     uuid         not null,
    aggregate_type   varchar(50)  not null,
    event_type       varchar(30)  not null,
    payload          jsonb        not null,
    status           varchar(20)  not null default 'PENDING',
    publish_attempts integer      not null default 0,
    created_at       timestamptz  not null default now(),
    published_at     timestamptz,

    constraint fk_outbox_events_application foreign key (aggregate_id) references applications (id),
    constraint ck_outbox_events_event_type check (event_type in
        ('SCORING_REQUESTED', 'SCORING_RETRY', 'SCORING_FAILED')),
    constraint ck_outbox_events_status check (status in ('PENDING', 'PUBLISHED')),
    constraint ck_outbox_events_publish_attempts check (publish_attempts >= 0),
    constraint ck_outbox_events_published_at check ((status = 'PUBLISHED') = (published_at is not null))
);

-- OutboxRelay: SELECT ... WHERE status = 'PENDING' ORDER BY created_at LIMIT n FOR UPDATE SKIP LOCKED
create index ix_outbox_events_pending on outbox_events (created_at) where status = 'PENDING';
-- Covers the FK
create index ix_outbox_events_aggregate_id on outbox_events (aggregate_id);

comment on table outbox_events is 'Transactional outbox; event_type maps to exchange/routing key in OutboxRelay';
