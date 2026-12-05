# ease2k-Takeout React 管理端

管理端使用 React、TypeScript 和 Vite。页面包括员工登录、员工管理、工作台、订单、分类、菜品、套餐、数据统计和通知中心。

## 本地开发

使用 `dev` 配置启动 Spring Boot 的 `ease2k-server`，默认端口为 8080。本地 MySQL 库名为 `ease2k_take_out`，数据库密码通过 `EASE2K_DB_PASSWORD` 传入。

使用 Node.js 20.19+ 或 22.12+，然后从仓库根目录执行以下命令。

```bash
cd ease2k-admin-web
npm ci
npm run dev
```

打开 [http://127.0.0.1:5173/](http://127.0.0.1:5173/)。Vite 将 `/api/*` 转发至后端的 `/admin/*`，并将 `/ws/*` 转发给同一服务。管理接口使用后端配置的 `token` 请求头。

## 构建并用 Nginx 提供页面

```bash
cd ease2k-admin-web
npm ci
npm run build
```

在管理端的 Nginx 站点里，将根目录指向构建后的 `ease2k-admin-web/dist`。以下片段使用本机仓库路径和后端端口。

```nginx
root /path/to/ease2k-Takeout/ease2k-admin-web/dist;
index index.html;

location / {
    try_files $uri $uri/ /index.html;
}

location /api/ {
    proxy_pass http://127.0.0.1:8080/admin/;
}

location /ws/ {
    proxy_pass http://127.0.0.1:8080/ws/;
    proxy_http_version 1.1;
    proxy_set_header Host $http_host;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
}
```

订单通知使用 `/ws/orders`，管理端在连接后发送员工令牌。如果 HTTPS 在 Nginx 终止，后端可通过 `EASE2K_WEBSOCKET_ALLOWED_ORIGINS` 允许管理端的 HTTPS 来源，填写浏览器访问的完整协议和域名，例如 `https://admin.example.com`。多个来源用逗号分隔。

开发时可使用 5173 查看即时修改。使用 8081 的 Nginx 入口时，修改源码后需要重新构建。

员工登录、退出、管理和分类管理已通过 Spring Boot 和临时 MySQL 联调。工作台、订单、菜品、套餐、报表和通知页面按课程接口接入，并使用模拟接口验证了主要流程。如果当前运行的后端缺少某个接口，对应页面会显示提示。
