CREATE TABLE orders (
    id              uuid                     PRIMARY KEY,
    customer_name   varchar(100)             NOT NULL,
    customer_email  varchar(254)             NOT NULL,
    status          varchar(20)              NOT NULL,
    total           numeric(19, 2)           NOT NULL,
    idempotency_key varchar(100),
    request_hash    varchar(64),
    version         bigint                   NOT NULL,
    created_at      timestamp with time zone NOT NULL,
    updated_at      timestamp with time zone NOT NULL,
    CONSTRAINT orders_status_check CHECK (status IN ('PENDING', 'PAID', 'SHIPPED', 'CANCELLED')),
    CONSTRAINT orders_total_check CHECK (total >= 0),
    -- This is what makes order creation idempotent, even for two requests at
    -- the same moment. Orders sent without a key store NULL, and NULLs never
    -- clash with each other.
    CONSTRAINT orders_idempotency_key_unique UNIQUE (idempotency_key)
);

CREATE INDEX orders_status_created_at_idx ON orders (status, created_at);
CREATE INDEX orders_created_at_idx ON orders (created_at);

CREATE TABLE order_items (
    order_id uuid           NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    line_no  integer        NOT NULL,
    product  varchar(200)   NOT NULL,
    quantity integer        NOT NULL,
    price    numeric(10, 2) NOT NULL,
    PRIMARY KEY (order_id, line_no),
    CONSTRAINT order_items_quantity_check CHECK (quantity > 0),
    CONSTRAINT order_items_price_check CHECK (price >= 0)
);
