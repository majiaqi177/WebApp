# 华工文具店

网络应用架构设计与开发课程实验。项目负责人姓名与学号请在课程交付前补填。

顾客可以注册、搜索商品、维护购物车、模拟付款、查看订单和确认收货。销售人员可以维护商品目录、处理发货、查看销售统计及客户日志。发货时系统生成可查的模拟邮件记录。

## 本地运行

环境为 Java 21、Maven 3.9、MySQL 5.7 或 8.0。在本机 MySQL 中用有管理权限的账号创建项目数据库和应用账号，把示例密码替换为自己的密码。

```sql
CREATE DATABASE stationery_shop CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'stationery'@'localhost' IDENTIFIED BY 'replace-this-password';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES
  ON stationery_shop.* TO 'stationery'@'localhost';
```

```powershell
$env:SHOP_DB_PASSWORD = 'replace-this-password'
$env:SHOP_SALES_USERNAME = 'sales_demo'
$env:SHOP_SALES_PASSWORD = 'replace-with-sales-password'
mvn spring-boot:run
```

打开 `http://127.0.0.1:8080`。首次启动创建表、导入示例商品并按环境变量创建销售账号。顾客可以自行注册，也可设置 `SHOP_DEMO_USERNAME` 和 `SHOP_DEMO_PASSWORD` 创建演示账号。演示账号密码至少 12 个字符，已有账号的密码保留在数据库中。

## 项目结构

| 路径 | 用途 |
| --- | --- |
| `src/main/java/cn/scut/shop` | Spring MVC 控制器、Spring Security、商品目录、购物车、订单事务和销售管理 |
| `src/main/resources/templates` | Thymeleaf 顾客端和销售端页面 |
| `src/main/resources/static/assets` | 商城样式 |
| `schema.sql`、`data.sql` | MySQL 表结构和示例商品 |
| `scripts/smoke.mjs` | 通过 HTTP 验证顾客端、销售端及授权边界 |
| `deploy` | Ubuntu ECS 的安装脚本和 systemd 单元 |

## 功能验证

启动应用后，用 Node.js 22 或更新版本运行以下脚本。脚本会创建合成客户、订单及一件随后移除的测试商品，建议在测试数据库或预览环境中执行。

```powershell
$env:SHOP_TEST_URL = 'http://127.0.0.1:8080'
$env:SHOP_TEST_SALES_USERNAME = 'sales_demo'
$env:SHOP_TEST_SALES_PASSWORD = 'replace-with-sales-password'
node scripts/smoke.mjs
```

## ECS 预览部署

在 Ubuntu 22.04 上安装 Java 21 和 MySQL，构建 JAR 并把 JAR、`deploy/install.sh`、`deploy/stationery.service` 上传到服务器同一目录。

```bash
mvn -B clean package
# 以下命令在上传完成后的服务器上运行
sudo bash install.sh ./stationery-shop-1.0.0.jar
sudo systemctl status stationery.service
curl -f http://127.0.0.1:8080/
```

部署脚本首次生成数据库和演示账号凭据，并将其保存到服务器上仅 root 可读的 `/etc/stationery/shop.env`。在客户端用 SSH 转发访问预览。

```bash
ssh -N -L 18080:127.0.0.1:8080 <登录用户>@<服务器地址>
```

隧道建立后打开 `http://127.0.0.1:18080`。公开上线时需先确定公开访问与备案方案，再配置域名、HTTPS 和反向代理，并在校园网复测。
