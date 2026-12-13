# ease2k-Takeout

ease2k-Takeout 是一个基于「苍穹外卖」课程项目扩展的外卖点餐系统，包含 React 商家管理端和 H5 顾客端。顾客可以浏览菜单、下单和查看配送状态，商家可以处理订单、维护菜单和查看经营报表。订单流程使用模拟支付。

## 主要功能

| 模块 | 功能 |
| --- | --- |
| 顾客点餐 | 浏览菜品和套餐，选择口味与套餐饮品，管理购物车和收货地址，选择立即或预约配送，查询订单和催单 |
| 商家管理 | 工作台、营业状态切换、员工管理、分类和菜单维护，以及订单接单、拒单、派送和完成 |
| 订单通知 | 通过 WebSocket 接收来单和催单提醒，在通知中心查看历史消息并标记已读 |
| 经营报表 | 按日期查询营业额、新增与累计用户数、订单数和完成率，查看菜品和套餐的销量 Top 10，导出 Excel |

H5 顾客端支持游客下单。

## 技术栈

| 层级 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot、Maven、MyBatis、MySQL、Redis |
| 管理端 | React、TypeScript、Vite |
| 顾客端 | uni-app、Vue 3、TypeScript |
| 业务集成 | JWT 登录鉴权、WebSocket 订单通知、Apache POI 报表导出 |

后端使用 Maven 多模块结构。Redis 用于缓存菜单和统计结果，以及限制同一订单的催单频率。定时任务处理超时未支付订单。

## 仓库结构

```text
├── ease2k-admin-web/       React 商家管理端
├── ease2k-customer-app/    uni-app 顾客端源码
├── ease2k-server/          Spring Boot 接口、业务逻辑、数据访问与定时任务
├── ease2k-common/          公共配置、工具类和异常处理
├── ease2k-pojo/            实体类、DTO 和 VO
├── api/                    OpenAPI 接口参考
├── database/               空库建表、示例数据和集成测试说明
└── scripts/                数据库增量脚本
```

## 本地运行

需要 JDK 21、Maven、Node.js 22.12 或更高版本、MySQL 和 Redis。

### 1. 准备数据库和配置

本地开发默认使用 MySQL `localhost:3306` 下的 `ease2k_take_out` 数据库，以及 Redis `localhost:6379`。数据库和 Redis 配置见 [application-dev.yml](ease2k-server/src/main/resources/application-dev.yml) 和 [application.yml](ease2k-server/src/main/resources/application.yml)。

首次运行请按[空库初始化说明](database/README.md)建表并导入示例菜单。已有数据库只按需应用[增量脚本](scripts/)。

| 环境变量 | 用途 |
| --- | --- |
| `EASE2K_DB_USERNAME` | 本地 MySQL 用户名，默认 `root` |
| `EASE2K_DB_PASSWORD` | 本地 MySQL 密码 |
| `REDIS_PASSWORD` | Redis 启用密码认证时填写 |
| `EASE2K_ADMIN_SECRET_KEY`、`EASE2K_USER_SECRET_KEY` | 分别配置管理端和顾客端的 JWT 签名密钥 |
| `EASE2K_WECHAT_APPID`、`EASE2K_WECHAT_SECRET` | 接入自有微信小程序时填写 |

### 2. 启动后端

下载或克隆本仓库后，在仓库根目录构建并启动后端，默认端口为 `8080`。

```bash
export EASE2K_DB_PASSWORD='你的 MySQL 密码'
export EASE2K_ADMIN_SECRET_KEY="$(openssl rand -hex 32)"
export EASE2K_USER_SECRET_KEY="$(openssl rand -hex 32)"
mvn -pl ease2k-server -am clean package
java -jar ease2k-server/target/ease2k-server-1.0-SNAPSHOT.jar --spring.profiles.active=dev
```

### 3. 启动前端

在两个终端中分别从仓库根目录启动管理端和 H5 顾客端。

**商家管理端**

```bash
cd ease2k-admin-web
npm ci
npm run dev
```

访问 [http://127.0.0.1:5173/](http://127.0.0.1:5173/)。生产构建与反向代理配置见[管理端 README](ease2k-admin-web/README.md)。

**H5 顾客端**

```bash
cd ease2k-customer-app
npm ci
npm run dev:h5
```

访问 [http://127.0.0.1:5174/](http://127.0.0.1:5174/)。两个前端的开发服务器都会把相关 API 请求转发到本地后端。

## 接口文档

- [管理端 OpenAPI](api/admin.openapi.yaml)
- [顾客端 OpenAPI](api/user.openapi.yaml)
- 后端启动后可查看 Springdoc 生成的 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。
