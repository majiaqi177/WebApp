#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 1 || ! -r "$1" ]]; then
    echo "Usage: sudo bash deploy/install.sh /path/to/stationery-shop-1.0.0.jar" >&2
    exit 2
fi

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
systemctl is-active --quiet mysql
command -v java >/dev/null
if ! id stationery >/dev/null 2>&1; then
    useradd --system --home-dir /opt/stationery --shell /usr/sbin/nologin stationery
fi
install -d -m 755 /opt/stationery
install -d -m 700 /etc/stationery

if [[ ! -f /etc/stationery/shop.env ]]; then
    umask 077
    db_password="$(openssl rand -hex 24)"
    sales_password="$(openssl rand -hex 12)"
    demo_password="$(openssl rand -hex 12)"
    mysql <<SQL
CREATE DATABASE IF NOT EXISTS stationery_shop CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'stationery'@'localhost' IDENTIFIED BY '${db_password}';
ALTER USER 'stationery'@'localhost' IDENTIFIED BY '${db_password}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES ON stationery_shop.* TO 'stationery'@'localhost';
SQL
    cat > /etc/stationery/shop.env <<ENV
SHOP_DB_URL=jdbc:mysql://127.0.0.1:3306/stationery_shop?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true
SHOP_DB_USER=stationery
SHOP_DB_PASSWORD=${db_password}
SHOP_BIND_ADDRESS=127.0.0.1
SHOP_PORT=8080
SHOP_SALES_USERNAME=sales_demo
SHOP_SALES_PASSWORD=${sales_password}
SHOP_DEMO_USERNAME=customer_demo
SHOP_DEMO_PASSWORD=${demo_password}
ENV
fi

install -m 644 -- "$1" /opt/stationery/shop.jar.next
mv -f /opt/stationery/shop.jar.next /opt/stationery/shop.jar
install -m 644 "$script_dir/stationery.service" /etc/systemd/system/stationery.service
systemctl daemon-reload
systemctl enable stationery.service
systemctl restart stationery.service
