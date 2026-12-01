CREATE ROLE foodready_order LOGIN PASSWORD 'order_local';
CREATE ROLE foodready_notification LOGIN PASSWORD 'notification_local';

CREATE DATABASE foodready_orders OWNER foodready_order;
CREATE DATABASE foodready_notifications OWNER foodready_notification;

REVOKE CONNECT ON DATABASE foodready_orders FROM PUBLIC;
REVOKE CONNECT ON DATABASE foodready_notifications FROM PUBLIC;
