-- Named statements of the DB "foo" (tests/migration/base), generated as functions in db/foo/Statements.kt.

-- Parameters of type integer, boolean and bigint (#27).
-- name: findProductsByMinPrice :many
SELECT p.id, p.sku, p.price_cents
FROM products AS p
WHERE p.price_cents >= /*$minPriceCents*/0
  AND (p.description IS NOT NULL OR /*$includeWithoutDescription*/TRUE)
ORDER BY p.price_cents
LIMIT /*$limit*/10;

-- Cardinality :one (a suspend function returning the single row).
-- name: countProductsByMinPrice :one
SELECT count(*) AS product_count
FROM products AS p
WHERE p.price_cents >= /*$minPriceCents*/0;

-- Enum columns in the result (#28).
-- name: findProductStatuses :many
SELECT p.price_cents, p.type, p.status
FROM products AS p
ORDER BY p.price_cents;

-- Result columns keep the order of the SELECT, also with an enum column first.
-- name: findProductStatusesFirst :many
SELECT p.status, p.description, p.price_cents, p.type
FROM products AS p
ORDER BY p.price_cents;
