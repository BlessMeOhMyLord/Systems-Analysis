CREATE TABLE users (
    id UUID PRIMARY KEY,
    login VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('CUSTOMER', 'EMPLOYEE'))
);

CREATE TABLE cafes (
    id UUID PRIMARY KEY,
    address VARCHAR(255) NOT NULL
);

CREATE TABLE cafes_cookers (
    cafe_id UUID NOT NULL REFERENCES cafes(id),
    user_id UUID NOT NULL REFERENCES users(id),
    PRIMARY KEY (cafe_id, user_id)
);

CREATE TABLE menu (
    id UUID PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    price NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    is_available BOOLEAN NOT NULL
);

CREATE TABLE orders (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES users(id),
    cafe_id UUID NOT NULL REFERENCES cafes(id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('NEW', 'PREPARING', 'READY', 'COMPLETED', 'CANCELLED')),
    total_amount NUMERIC(10, 2) NOT NULL CHECK (total_amount >= 0),
    cancellation_reason VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL,
    CHECK (
        (status = 'CANCELLED' AND cancellation_reason IS NOT NULL AND btrim(cancellation_reason) <> '')
        OR (status <> 'CANCELLED' AND cancellation_reason IS NULL)
    )
);

CREATE INDEX orders_customer_created_idx ON orders (customer_id, created_at DESC);
CREATE INDEX orders_status_created_idx ON orders (status, created_at DESC);

CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    menu_id UUID NOT NULL REFERENCES menu(id),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(10, 2) NOT NULL CHECK (unit_price >= 0),
    UNIQUE (order_id, menu_id)
);

CREATE TABLE order_outbox (
    event_id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ
);

CREATE INDEX order_outbox_pending_idx ON order_outbox (created_at, event_id) WHERE published_at IS NULL;
