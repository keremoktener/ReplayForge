create table scenarios (
    name text primary key,
    config jsonb not null
);
create table runs (
    id uuid primary key,
    created timestamptz not null default now(),
    config jsonb not null,
    complete boolean not null default false,
    steps bigint not null default 0,
    duration bigint not null default 0,
    processed bigint not null default 0,
    retries bigint not null default 0,
    failures bigint not null default 0,
    violations bigint not null default 0
);
create table operations (
    run_id uuid references runs(id),
    seq bigint not null,
    body jsonb not null,
    primary key (run_id,seq)
);
