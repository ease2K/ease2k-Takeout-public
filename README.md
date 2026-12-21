# ease2k-Takeout

**English** | [简体中文](README.zh-CN.md)

> [!NOTE]
> This single-store edition receives only essential security fixes and critical bug fixes. New features ship in [ease2k-Life](https://github.com/ease2K/ease2k-Life-public), which supports multiple merchants, shared accounts and ordering from shop pages.

![Java 21](https://img.shields.io/badge/Java-21-ED8B00) ![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F) ![React](https://img.shields.io/badge/React-087EA4) ![Taro](https://img.shields.io/badge/Taro-4-0066F5) [![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

Customers order from a mobile web app or WeChat Mini Program. Merchants manage the menu, receive orders in real time, dispatch deliveries and review sales in a React console.

[Changelog](CHANGELOG.md) · [Try an order](#try-an-order) · [Architecture](#architecture) · [Order processing](#order-processing) · [Local setup](#local-setup) · [APIs and tests](#apis-and-tests)

## Try an order

After [local setup](#local-setup), open the merchant console and the customer app in separate windows. **Simulated payments never charge real money.**

| Step | Customer | Merchant |
| --- | --- | --- |
| Open | Refresh the menu to check availability. | Sign in as a local administrator and open the store. |
| Order | Choose tomato and egg rice, select a portion, add an address and submit. | Wait for payment. |
| Pay | Simulate payment and check that the order awaits acceptance. | Review the incoming alert, items, portions and delivery details. |
| Remind | Send a reminder before acceptance. | Open the notification center and mark it as read. |
| Deliver | Track progress in order details. | Accept, dispatch and complete the order. |

Try a combo with a drink and scheduled delivery to explore rejection and cancellation.

### Features

- Customers can browse categories, customize items, manage a cart and address book, schedule delivery and reorder from history. The web app supports guest checkout.
- Managers control store status, staff permissions, categories and availability of dishes and combos.
- Staff filter orders by status and handle acceptance, rejection, cancellation, delivery and notifications.
- Reports cover revenue, user growth, completion rates and the ten best sellers by date, with Excel export.

## Architecture

```mermaid
flowchart TB
    H5["Customer web app<br/>React / Taro"]
    Admin["Merchant console · React<br/>Orders and reminders"]

    API["Spring Boot<br/>HTTP API<br/>Order timeout jobs"]

    DB[("MySQL")]
    R[("Redis<br/>Menu and store status")]

    H5 -->|HTTP| API
    Admin <-->|HTTP / WebSocket| API
    API -->|MyBatis| DB
    API -->|Cache| R
    DB -.-> Outbox["Optional outbox publisher"]
    Outbox -.-> RabbitMQ
    RabbitMQ -.->|Timeouts and notifications| API
    Outbox -.->|Order events| Kafka
    Kafka -->|Timeline| DB
    Kafka -->|Sales metrics| R
```

The Java 21 backend uses a multi-module Maven build and separate JWT signing keys for merchants and customers. MySQL stores menus, carts, orders and notifications. Redis caches menus and reports and tracks opening status and reminder cooldowns.

[Local RabbitMQ and Kafka](deploy/mq/README.md) are disabled by default. Initialize the messaging tables before enabling them. Kafka consumer groups maintain order timelines, daily figures and best sellers. MySQL reports remain available for comparison.

| Directory | Purpose |
| --- | --- |
| [ease2k-admin-web](ease2k-admin-web/) | Merchant console built with React, TypeScript and Vite |
| [ease2k-customer-app](ease2k-customer-app/) | Shared web and mini program code using React, TypeScript and Taro |
| [ease2k-server](ease2k-server/) | HTTP, services, MyBatis mappers, WebSocket and scheduled jobs |
| [ease2k-common](ease2k-common/) | Authentication, settings, exceptions and response types |
| [ease2k-pojo](ease2k-pojo/) | Entities, requests and responses |
| [database](database/) · [scripts](scripts/) | Schema, sample menu and migrations |

## Order processing

**Awaiting payment → Awaiting acceptance → Accepted → Out for delivery → Completed**

Customers can cancel before acceptance. Merchants can reject orders awaiting acceptance.

### Checkout and pricing

The [order service](ease2k-server/src/main/java/com/ease2k/service/impl/OrderServiceImpl.java) verifies address ownership and locks the customer’s cart rows inside a transaction. Concurrent submissions cannot check out the same rows twice.

The [pricing service](ease2k-server/src/main/java/com/ease2k/service/OrderPricingService.java) validates items, options and drinks against the current menu and recalculates totals and packaging fees. A price change blocks submission. Only checked-out rows are removed after the order and line items are saved.

### Payment and notifications

- **Payment expires after 15 minutes.** With RabbitMQ, checkout records a delayed check in the same transaction. It cancels only unpaid orders. The payment endpoint always checks the deadline. [Scheduled jobs](ease2k-server/src/main/java/com/ease2k/task/OrderTask.java) cancel overdue unpaid orders every 30 seconds and handle overdue deliveries at 03:00 daily.
- **Order and reminder notifications** persist in MySQL. RabbitMQ consumers push only for paid orders still awaiting acceptance. Local events handle delivery when messaging is disabled. [WebSocket](ease2k-server/src/main/java/com/ease2k/websocket/WebSocketServer.java) pushes after commit. Merchants can also read past alerts in the notification center.
- **[Reminders](ease2k-server/src/main/java/com/ease2k/service/OrderReminderService.java)** require a paid order awaiting acceptance. Redis enforces a 60-second cooldown per order.

## Local setup

Install JDK 21, Maven, Node.js 22.12+, npm, MySQL 8.0+, Redis and OpenSSL. Run each Bash or Zsh terminal from the repository root.

### 1. Initialize the database and administrator

Start MySQL on `localhost:3306` and Redis on `localhost:6379`. Check [development settings](ease2k-server/src/main/resources/application-dev.yml) and [shared settings](ease2k-server/src/main/resources/application.yml).

**Use a new empty database only.** Seeding without a hash disables `admin`. To try the merchant console, generate a 60-character BCrypt hash locally for your chosen password and replace the placeholder. Run the SQL in a single session. Omit `SET @admin_hash` for read-only exploration. For existing data, review the [database guide](database/README.md) and [migrations](scripts/) first.

```bash
mysql -u root -p
```

```sql
CREATE DATABASE ease2k_take_out CHARACTER SET utf8mb4;
USE ease2k_take_out;
SOURCE database/schema.sql
SET @admin_hash = 'YOUR_LOCAL_BCRYPT_HASH';
SOURCE database/seed.sql
```

### 2. Start the backend

The MySQL user defaults to `root`. Override it with `EASE2K_DB_USERNAME`. Set `REDIS_PASSWORD` if required. Replace the database password below. Regenerating local signing keys requires users to sign in again.

```bash
export EASE2K_DB_PASSWORD='YOUR_LOCAL_MYSQL_PASSWORD'
export EASE2K_ADMIN_SECRET_KEY="$(openssl rand -hex 32)"
export EASE2K_USER_SECRET_KEY="$(openssl rand -hex 32)"
mvn -pl ease2k-server -am clean package
java -jar ease2k-server/target/ease2k-server-1.0-SNAPSHOT.jar --spring.profiles.active=dev
```

Check [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs) on port 8080.

### 3. Start both frontends

Use separate terminals. Both dev servers proxy API requests and the console also proxies WebSocket connections.

[Merchant console](http://127.0.0.1:5173/)

```bash
cd ease2k-admin-web
npm ci
npm run dev
```

[Customer app](http://127.0.0.1:5174/)

```bash
cd ease2k-customer-app
npm ci
npm run dev:h5
```

The store appears closed until Redis has an opening status. Open it in the console and refresh the customer app. See [console deployment](ease2k-admin-web/README.md) for builds and reverse proxy settings.

### 4. Build the customer app

Run these commands in `ease2k-customer-app/`. Replace the example URL with an approved HTTPS backend domain for your mini program.

```bash
npm run type-check
npm run build:h5
TARO_APP_API_BASE_URL=https://api.example.com npm run build:mp-weixin
```

Serve `dist/build/h5/` at `/h5/` with fallback to `index.html`. Mini program output goes to `dist/build/mp-weixin/`. Run `npm run dev:mp-weixin` for development. It defaults to `127.0.0.1:8080`.

Import `ease2k-customer-app/` in WeChat DevTools. Replace the guest AppID with the one configured on the backend. Keep the WeChat secret on the server. Set `TARO_APP_STORE_PHONE` at build time for the store phone number.

To pair accounts, generate a code under More → Sync mini program on the web. Enter it under More → Sign in to web in the mini program and confirm.

## APIs and tests

[Merchant OpenAPI](api/admin.openapi.yaml) · [Customer OpenAPI](api/user.openapi.yaml)

Run `mvn test` from the root without MySQL. For real mappers, checkout and reporting, prepare an isolated `p3_test` database using the [regression guide](database/README.md#回归验证) and run `DatabaseIT`.

## License

Original software and technical documentation that ease2k has the right to license are covered by [MITNC-1.0](LICENSE) (MIT + NO CLAUDE License). Third-party code, dependencies, course templates, contributions and assets retain their respective licenses. Personal writing, journal entries, images, certificates and other reserved content are excluded.
