# ease2k-Takeout

[English](README.md) | **简体中文**

> [!NOTE]
> **单店版已进入维护模式。** 本仓库仅处理必要的安全问题和严重缺陷，不再新增功能。
>
> 后续功能开发已转至 **[ease2k-Life](https://github.com/ease2K/ease2k-Life-public)**，支持多商户经营、统一用户登录和从点评商铺页直接点餐。

![Java 21](https://img.shields.io/badge/Java-21-ED8B00) ![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F) ![React](https://img.shields.io/badge/React-087EA4) ![Taro](https://img.shields.io/badge/Taro-4-0066F5) [![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

ease2k-Takeout 是一套可以在浏览器中体验完整点餐流程的外卖系统。顾客用 H5 页面选餐下单，商家在 React 工作台实时接单、更新配送进度，并按日期查看营业额和热销商品。

[更新日志](CHANGELOG.md) · [试跑一笔订单](#试跑一笔订单) · [系统架构](#系统架构) · [订单处理](#订单处理) · [本地启动](#本地启动) · [接口与测试](#接口与测试)

## 试跑一笔订单

[完成本地启动](#本地启动)后，在两个浏览器窗口分别打开商家管理端和 H5 顾客端。全程使用**模拟支付**，不会发生真实扣款。

| 步骤 | 顾客端 | 商家管理端 |
| --- | --- | --- |
| 开店 | 刷新菜单，查看营业状态 | 使用本地管理员账号登录，将店铺切换为营业中 |
| 点餐 | 选择番茄鸡蛋饭，指定份量，添加收货地址后提交订单 | 等待顾客完成支付 |
| 支付 | 点击模拟支付，查看订单是否进入待接单状态 | 收到来单提醒，核对菜品、份量和配送信息 |
| 催单 | 在商家接单前点击催单 | 在通知中心查看催单消息并标记已读 |
| 履约 | 在订单详情中查看配送进度 | 依次接单、开始派送、完成订单 |

还可以再下一笔套餐订单，选择饮品和预约配送时间，试用拒单或取消流程。

## 功能一览

| 场景 | 可用功能 |
| --- | --- |
| 顾客点餐 | H5 访客下单、按分类浏览、口味与套餐饮品选择、购物车、地址簿、立即或预约配送、历史订单与再来一单 |
| 门店管理 | 工作台、营业状态切换、员工权限、分类维护、菜品与套餐上下架 |
| 订单处理 | 按状态查询订单、接单与拒单、取消、派送、完成、来单和催单通知 |
| 经营分析 | 按日期统计营业额、用户增长、订单完成率和销量前十，导出 Excel 报表 |

## 系统架构

```mermaid
flowchart TB
    %% 将通知和缓存用途放入节点，避免长标签遮挡连线
    H5["H5 顾客端<br/>React / Taro"]
    Admin["商家管理端 · React<br/>来单与催单通知"]

    API["Spring Boot<br/>业务接口<br/>定时处理超时订单"]

    DB[("MySQL")]
    R[("Redis<br/>菜单与营业状态")]

    H5 -->|HTTP| API
    Admin <-->|HTTP / WebSocket| API
    API -->|MyBatis| DB
    API -->|缓存| R
    %% 启用 RabbitMQ 后，订单任务通过事务消息表投递。
    DB -.-> Outbox["可选 Outbox 发布器"]
    Outbox -.-> RabbitMQ
    RabbitMQ -.->|超时检查、来单与催单| API
    Outbox -.->|订单事件| Kafka
    Kafka -->|时间线| DB
    Kafka -->|经营统计| R
```

可选的 [RabbitMQ 与 Kafka 本地环境](deploy/mq/README.md) 默认关闭。启用前请初始化消息表。Kafka 分组维护订单进度、今日经营数据和销量前十，原有 MySQL 报表继续用于核对。

后端使用 Java 21 和 Maven 多模块构建。管理端和顾客端分别使用独立的 JWT 签名密钥。MySQL 保存菜单、购物车、订单和通知记录，Redis 缓存分类、菜品、套餐和报表查询结果，并记录店铺营业状态和催单间隔。

| 目录 | 职责 |
| --- | --- |
| [ease2k-admin-web](ease2k-admin-web/) | React、TypeScript、Vite 实现的商家工作台 |
| [ease2k-customer-app](ease2k-customer-app/) | React、TypeScript、Taro 共用一套源码构建 H5 和微信小程序 |
| [ease2k-server](ease2k-server/) | HTTP 接口、业务服务、MyBatis Mapper、WebSocket 与定时任务 |
| [ease2k-common](ease2k-common/) | 鉴权工具、配置属性、异常类型和通用返回结构 |
| [ease2k-pojo](ease2k-pojo/) | 数据实体、请求参数和响应对象 |
| [database](database/) · [scripts](scripts/) | 空库建表、示例菜单、数据库增量脚本 |

## 订单处理

正常履约流程为 **待付款 → 待接单 → 已接单 → 派送中 → 已完成**。顾客可以取消待付款或待接单的订单，商家可以拒绝待接单的订单。

### 提交订单时如何确定金额

[订单服务](ease2k-server/src/main/java/com/ease2k/service/impl/OrderServiceImpl.java)先检查地址是否属于当前用户，再在事务内锁定该用户的购物车条目。这样，重复提交时两个请求无法同时使用同一批条目创建订单。

[计价服务](ease2k-server/src/main/java/com/ease2k/service/OrderPricingService.java)根据当前菜单校验商品、口味和套餐饮品，重新计算金额与打包费。商品价格发生变化时，本次提交会被拦截。订单和明细写入成功后，服务只清理本次结算的购物车条目。

### 支付后如何通知商家

- **支付期限**为下单后 15 分钟。启用 RabbitMQ 时，下单事务记录延迟检查任务，到期只取消仍未支付的订单。支付接口始终检查截止时间，[定时任务](ease2k-server/src/main/java/com/ease2k/task/OrderTask.java)每 30 秒批量取消超时未付款订单，每天凌晨 3 点处理超时配送订单。
- **来单与催单通知**始终写入数据库。启用 RabbitMQ 时，消费者仅对仍已支付且待接单的订单推送。关闭时沿用本地事件。[WebSocket 服务](ease2k-server/src/main/java/com/ease2k/websocket/WebSocketServer.java)在事务提交后推送消息，商家也可以在通知中心查看历史记录。
- **[催单](ease2k-server/src/main/java/com/ease2k/service/OrderReminderService.java)** 仅对已付款且待接单的订单开放。Redis 按订单设置 60 秒有效期，同一订单在此期间不能重复催单。

## 本地启动

准备 JDK 21、Maven、Node.js 22.12+、npm、MySQL 8.0+ 和 Redis。下方示例使用 Bash 或 Zsh，并使用 OpenSSL 生成本地密钥。所有终端均从仓库根目录开始。

### 1. 初始化数据库和管理员

启动本地 MySQL 和 Redis。默认连接地址分别为 `localhost:3306` 和 `localhost:6379`，数据库名为 `ease2k_take_out`。连接配置见 [application-dev.yml](ease2k-server/src/main/resources/application-dev.yml) 和 [application.yml](ease2k-server/src/main/resources/application.yml)。

**首次建库时先决定是否启用管理员。** 直接导入示例数据会禁用 `admin`，没有通用密码。要体验商家接单，先用本地 BCrypt 工具为自选密码生成 60 位哈希，再在同一个 MySQL 会话中执行以下步骤。

```bash
mysql -u root -p
```

```sql
CREATE DATABASE ease2k_take_out CHARACTER SET utf8mb4;
USE ease2k_take_out;
SOURCE database/schema.sql
SET @admin_hash = '替换为本地生成的 BCrypt 哈希';
SOURCE database/seed.sql
```

以上步骤仅用于新建空库。仅体验数据查询时可省略 `SET @admin_hash`。已有数据库请先核对[初始化说明](database/README.md)和[增量脚本](scripts/)，避免重复导入。

### 2. 启动后端

MySQL 用户名默认为 `root`，可通过 `EASE2K_DB_USERNAME` 修改。Redis 开启认证时，另行设置 `REDIS_PASSWORD`。以下密钥只用于本地开发，重新生成后需重新登录。

```bash
export EASE2K_DB_PASSWORD='替换为本地 MySQL 密码'
export EASE2K_ADMIN_SECRET_KEY="$(openssl rand -hex 32)"
export EASE2K_USER_SECRET_KEY="$(openssl rand -hex 32)"
mvn -pl ease2k-server -am clean package
java -jar ease2k-server/target/ease2k-server-1.0-SNAPSHOT.jar --spring.profiles.active=dev
```

后端默认监听 `8080`。启动后可访问 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs) 检查服务是否可用。

### 3. 启动两个前端

分别打开两个终端。开发服务器会将接口请求转发到本机后端，管理端同时代理 WebSocket 连接。

**[商家管理端](http://127.0.0.1:5173/)**

```bash
cd ease2k-admin-web
npm ci
npm run dev
```

**[H5 顾客端](http://127.0.0.1:5174/)**

```bash
cd ease2k-customer-app
npm ci
npm run dev:h5
```

首次启动时，如果 Redis 中没有营业状态，店铺会显示打烊。请先登录管理端开启营业，再刷新顾客端。管理端的生产构建与反向代理配置见[部署说明](ease2k-admin-web/README.md)。

### 4. 顾客端构建与微信联调

在 `ease2k-customer-app/` 下执行以下命令。两个目标分别输出到 `dist/build/h5/` 和 `dist/build/mp-weixin/`，H5 部署路径为 `/h5/`。

```bash
npm run type-check
npm run build:h5
TARO_APP_API_BASE_URL=https://api.example.com npm run build:mp-weixin
```

将示例域名换成已配置为小程序合法请求域名的 HTTPS 后端地址。开发时可运行 `npm run dev:mp-weixin`，未指定地址时开发版连接本机 `127.0.0.1:8080`。在微信开发者工具中导入 `ease2k-customer-app/`，将游客 AppID 换成与后端一致的小程序 AppID。微信密钥只在后端配置。构建时可通过 `TARO_APP_STORE_PHONE` 配置小程序的门店联系电话。

关联账号时，在网页「更多 → 同步小程序」生成配对码，在小程序「更多 → 登录网页版」中输入并确认。

## 接口与测试

- [商家端 OpenAPI](api/admin.openapi.yaml) · [顾客端 OpenAPI](api/user.openapi.yaml)
- 在仓库根目录执行 `mvn test` 运行常规测试，无需连接 MySQL。
- 验证真实 Mapper、购物车结算和报表查询时，按[数据库回归验证说明](database/README.md#回归验证)准备独立的 `p3_test` 库并运行 `DatabaseIT`。

## 许可证

本仓库中 ease2k 有权授权的原创软件及相关技术文档采用 [MITNC-1.0](LICENSE)（MIT + NO CLAUDE License）。第三方代码、依赖、课程模板、他人贡献及素材适用各自原有许可；个人文章、日常、图片、证书及其他保留权利的内容不在本许可范围内。
