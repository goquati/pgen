create extension if not exists citext;
create schema if not exists public;

-- Values added in the middle get a fractional sort order: 'cancelled' 1.5, 'paid' 1.25.
create type public.order_status as enum ('pending', 'refunded');
alter type public.order_status add value 'cancelled' before 'refunded';
alter type public.order_status add value 'paid' before 'cancelled';
-- A value added before the first one gets the sort order 0.
create type public.product_type as enum ('b', 'c');
alter type public.product_type add value 'a' before 'b';

-- ==========================================================
-- Composite type
-- ==========================================================
create type public.address as
(
    street      text,
    city        text,
    postal_code text,
    country     text
);

-- ==========================================================
-- Domain types
-- ==========================================================
-- Domain based on uuid
create domain public.user_id as uuid;
create domain public.order_id as uuid;
create domain public.email as text;

-- Domain based on text
create domain public.non_empty_text_domain as text
    check (value is null or length(trim(value)) > 0);

-- ==========================================================
-- Table: users
-- Covers: uuid, text, timestamptz, jsonb, array of text, domain types, unique constraints
-- ==========================================================
create table public.users
(
    id            public.user_id primary key            default gen_random_uuid(),
    username      public.non_empty_text_domain not null,
    email         text,
    name          pg_catalog.name,
    display_name  text,
    roles         text[]                       not null default array ['user'],
    preferences   jsonb                        not null default '{}'::jsonb,
    created_at    timestamptz                  not null default now(),
    last_login_at timestamptz,

    -- Constraints
    constraint users_username_unique unique (username),
    constraint users_email_unique unique (email),
    constraint users_roles_not_empty check (array_length(roles, 1) is not null)
);

-- ==========================================================
-- Table: products
-- Covers: int, text, numeric checks, enum, json, timestamp
-- ==========================================================
create table public.products
(
    id          serial primary key,
    sku         text                         not null,
    name        public.non_empty_text_domain not null,
    type        public.product_type          not null,
    description text,
    price_cents int                          not null,
    status      public.order_status          not null default 'pending',
    extra_data  json,
    created_at  timestamp                    not null default now(),

    -- Constraints
    constraint products_sku_unique unique (sku),
    constraint products_price_positive check (price_cents > 0)
);

-- ==========================================================
-- Table: orders
-- Covers: foreign key, composite type, jsonb, bytea, timestamp/timestamptz, enum, check
-- ==========================================================
create table public.orders
(
    id               public.order_id primary key,
    order_uuid       uuid                not null default gen_random_uuid(),
    user_id          public.user_id      not null,
    product_id       int                 not null,
    status           public.order_status not null default 'pending',
    total_cents      int                 not null,
    notes            text,
    placed_at        timestamptz         not null default now(),
    processed_at     timestamp,
    metadata         jsonb,
    raw_json_payload json,
    receipt_pdf      bytea,
    tags             text[],

    -- Foreign keys
    constraint orders_user_fk
        foreign key (user_id) references users (id) on delete cascade,
    constraint orders_product_fk
        foreign key (product_id) references products (id) on delete restrict,

    -- Constraints
    constraint orders_total_positive check (total_cents >= 0),
    constraint orders_unique_order_uuid unique (order_uuid),
    constraint orders_processed_after_placed check (
        processed_at is null or processed_at >= placed_at
        )
);

-- ==========================================================
-- Table: documents
-- Covers: bytea, uuid domain, text domain, unique+check combos, nullable types
-- ==========================================================
create table public.documents
(
    id           uuid primary key        default gen_random_uuid(), -- domain(uuid)
    owner_id     public.user_id not null references users (id),     -- FK
    title        public.non_empty_text_domain,                      -- domain(text) nullable
    content      bytea,                                             -- bytea, nullable
    content_type text           not null default 'application/octet-stream',
    metadata     jsonb          not null default '{}'::jsonb,
    tags         text[]         not null default '{}',              -- array of text
    created_at   timestamptz    not null default now(),
    updated_at   timestamptz,

    constraint documents_owner_title_unique unique (owner_id, title),
    constraint documents_updated_after_created check (
        updated_at is null or updated_at >= created_at
        )
);

create table public.full_test_table
(
    key                 text primary key,
    user_id_nullable    public.user_id,
    user_id             public.user_id        not null,
    order_id_nullable   public.order_id,
    order_id            public.order_id       not null,
    address_nullable    public.address,
    address             public.address        not null,
    text_nullable       citext,
    text                citext                not null,
    table_nullable      regclass,
    "table"             regclass              not null,
    duration_nullable   interval,
    duration            interval              not null,
    i_range_nullable    int4range,
    i_range             int4range             not null,
    l_range_nullable    int8range,
    l_range             int8range             not null,
    i_mrange_nullable   int4multirange,
    i_mrange            int4multirange        not null,
    l_mrange_nullable   int8multirange,
    l_mrange            int8multirange        not null,
    enum_array_nullable public.order_status[],
    enum_array          public.order_status[] not null
);

create table public.domain_test_table
(
    key               text primary key,
    user_id_nullable  public.user_id,
    user_id           public.user_id  not null,
    order_id_nullable public.order_id,
    order_id          public.order_id not null,
    email_nullable    public.email,
    email             public.email    not null
);

create table public.enum_test_table
(
    key                  text primary key,
    enumeration_nullable public.order_status,
    enumeration          public.order_status not null
);

create table public.sync_test_table
(
    group_id int  not null,
    name     text not null,
    constraint sync_test_table_pk primary key (group_id, name)
);

create table public.citext_test_table
(
    key           text primary key,
    text_nullable citext,
    text          citext not null
);

create table public.regclass_test_table
(
    key            text primary key,
    table_nullable regclass,
    "table"        regclass not null
);

create table public.struct_test_table
(
    key              text primary key,
    address_nullable public.address,
    address          public.address not null
);

create table public.duration_test_table
(
    key               text primary key,
    duration          interval not null,
    duration_nullable interval
);

create table public.ranges_test_table
(
    key              text primary key,
    i_range_nullable int4range,
    i_range          int4range not null,
    l_range_nullable int8range,
    l_range          int8range not null
);


create table public.multi_ranges_test_table
(
    key               text primary key,
    i_mrange_nullable int4multirange,
    i_mrange          int4multirange not null,
    l_mrange_nullable int8multirange,
    l_mrange          int8multirange not null
);

create table public.ips_test_table
(
    key        text primary key,
    i          inet not null,
    i_nullable inet
);

create table public.enum_array_test_table
(
    key           text primary key,
    data          public.order_status[] not null,
    data_nullable public.order_status[]
);

create table public.uuid_array_test_table
(
    key           text primary key,
    data          uuid[] not null,
    data_nullable uuid[]
);

create table public.uuid_domain_array_test_table
(
    key           text primary key,
    data          public.user_id[] not null,
    data_nullable public.user_id[]
);

create table public.text_domain_array_test_table
(
    key           text primary key,
    data          public.email[] not null,
    data_nullable public.email[]
);

create table public.composite_array_test_table
(
    key           text primary key,
    data          public.address[] not null,
    data_nullable public.address[]
);

create table public.generated_test_table
(
    key                    text primary key,
    id_always              bigint not null generated always as identity,
    id_by_default          int    not null generated by default as identity,
    amount                 int    not null,
    amount_double          int    not null generated always as (amount * 2) stored,
    amount_double_nullable int generated always as (amount * 2) stored
);

-- no column can be written: CreateEntity and UpdateEntity are empty
create table public.generated_only_test_table
(
    id bigint primary key generated always as identity
);

-- test for name conflicts:
create table public.event_entity
(
    id   uuid not null
        constraint event_entity_id_pk primary key,
    name text not null
);

create table public.event
(
    id   uuid not null primary key,
    name text not null
);

create table public.constraints
(
    id   uuid not null primary key,
    name text not null
);

create table public.create_entity
(
    id   uuid not null primary key,
    name text not null
);

create table public.update_entity
(
    id   uuid not null primary key,
    name text not null
);

create table public.auto_increment_test_table
(
    key     text primary key,
    id_int  serial    not null,
    id_long bigserial not null
);

-- ==========================================================
-- Tables: ledger_entry, ledger_link
-- Covers: composite foreign keys (two to the same table), whose columns must pair by position: the source columns
-- sort differently by name than by position, and the target's key is declared in another order than its columns.
-- ==========================================================
create table public.ledger_entry
(
    booked_at timestamptz not null,
    entry_id  uuid        not null,
    primary key (entry_id, booked_at)
);

create table public.ledger_link
(
    id                 uuid        not null primary key,
    opened_by_entry_id uuid        not null,
    opened_by_booked   timestamptz not null,
    closed_by_entry_id uuid,
    closed_by_booked   timestamptz,

    constraint ledger_link_opened_by_fk foreign key (opened_by_entry_id, opened_by_booked)
        references public.ledger_entry (entry_id, booked_at),
    constraint ledger_link_closed_by_fk foreign key (closed_by_entry_id, closed_by_booked)
        references public.ledger_entry (entry_id, booked_at)
);

-- ==========================================================
-- Tables: partitioned_event (+ partitions), partitioned_event_ref
-- Covers: a foreign key to a partitioned table, which Postgres copies on the source table once per partition; only
-- the foreign key to the partitioned table itself is generated.
-- ==========================================================
create table public.partitioned_event
(
    id         uuid        not null,
    created_at timestamptz not null,
    primary key (id, created_at)
) partition by range (created_at);

create table public.partitioned_event_2025 partition of public.partitioned_event
    for values from ('2025-01-01') to ('2026-01-01');
create table public.partitioned_event_2026 partition of public.partitioned_event
    for values from ('2026-01-01') to ('2027-01-01');

create table public.partitioned_event_ref
(
    id               uuid        not null primary key,
    event_id         uuid        not null,
    event_created_at timestamptz not null,

    constraint partitioned_event_ref_event_fk foreign key (event_id, event_created_at)
        references public.partitioned_event (id, created_at)
);
