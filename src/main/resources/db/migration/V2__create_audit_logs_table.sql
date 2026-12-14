-- Append-only history of every status transition and notable non-transition event (retry, escalation, SLA breach).

create table application_audit_logs (
    id              uuid         primary key,
    application_id  uuid         not null,
    previous_status varchar(20),                -- null only for the initial SUBMITTED entry
    new_status      varchar(20)  not null,
    triggered_by    varchar(20)  not null,
    correlation_id  varchar(64)  not null,
    remarks         text,
    created_at      timestamptz  not null default now(),

    constraint fk_audit_logs_application foreign key (application_id) references applications (id),
    constraint ck_audit_logs_previous_status check (previous_status in
        ('SUBMITTED', 'SCORING', 'MANUAL_REVIEW', 'APPROVED', 'REJECTED', 'FAILED_DLQ')),
    constraint ck_audit_logs_new_status check (new_status in
        ('SUBMITTED', 'SCORING', 'MANUAL_REVIEW', 'APPROVED', 'REJECTED', 'FAILED_DLQ')),
    constraint ck_audit_logs_triggered_by check (triggered_by in
        ('API_GATEWAY', 'BPM_ENGINE', 'SCORING_WORKER', 'CREDIT_ANALYST', 'SLA_WATCHDOG', 'MANUAL_RECOVERY'))
);

-- Covers the FK and GET /applications/{id} (audit logs in chronological order)
create index ix_audit_logs_application_created_at on application_audit_logs (application_id, created_at);

comment on table application_audit_logs is 'Append-only audit trail; previous_status = new_status for events without a transition';
