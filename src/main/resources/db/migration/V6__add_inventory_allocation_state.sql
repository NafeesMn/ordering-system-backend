ALTER TABLE orders
    ADD COLUMN inventory_deducted BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE orders
    ALTER COLUMN inventory_deducted DROP DEFAULT;
