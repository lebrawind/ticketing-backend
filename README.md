# ticketing-backend

票务/预约交易后端（项目2）：基于 MIT 许可的 [HotelHub](https://github.com/KhaledAshrafH/HotelHub) 二次开发，已裁剪为票务核心并迁移到 MyBatis-Plus + Flyway。作为项目1 售后 Agent 的真实下游服务。

## 技术栈

Java 17 · Spring Boot 3.3.4 · MyBatis-Plus 3.5.9 · MySQL 8 · Redis（Lua 库存预扣）· RocketMQ 5.3.1（Outbox 事件）· Flyway · Spring Security + JWT · SpringDoc OpenAPI

## 核心能力

- **票务模型**：`venue`（场馆）→ `ticketing_session`（场次）→ `ticket_type`（票档）→ `seat`（座位）/ `seat_inventory`（座位库存）
- **下单**：`Idempotency-Key` 幂等 + `@Version` 乐观锁 + Redis Lua 原子预扣票档库存，Redis 不可用时降级为 DB 校验
- **支付**：模拟支付回调，按 `transaction_no` 幂等
- **退款**：按场次开场时间查 `refund_rule` 计算阶梯手续费，退款单幂等键唯一
- **改签**：改签单幂等 + 场次名额转移
- **Outbox + RocketMQ**：下单/支付/退款/改签/取消写入 `outbox`，定时发布到 `ticketing-events`，消费者用 `consume_log` 幂等
- **超时释放**：定时扫描过期 `PENDING` 订单，取消并回补票档/场次/座位库存
- **审计/状态**：Booking 状态 `PENDING → PAID → USED / CANCELLED / REFUNDED / RESCHEDULED`

## 本地运行

前置：MySQL 8（库 `ticketing_db`，自动创建）、Redis（默认 6379）、RocketMQ NameServer/Broker（默认 9876/10911）。

```bash
# 设置环境变量（不要提交密码）
set DB_USERNAME=root
set DB_PASSWORD=你的密码

mvn spring-boot:run
```

- 服务端口：`8009`
- Swagger：<http://localhost:8009/swagger-ui/index.html>
- Flyway 启动时自动执行 `src/main/resources/db/migration/`

## 主要接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/auth/register` | 注册（role 默认 GUEST） |
| POST | `/api/v1/auth/login` | 登录，返回 JWT |
| POST/GET | `/api/v1/venues` | 场馆 |
| POST/GET | `/api/v1/sessions`、`/api/v1/sessions/{id}/ticket-types` | 场次/票档 |
| POST/GET | `/api/v1/venues/{venueId}/seats`、`/api/v1/sessions/{sessionId}/seats` | 座位/座位库存 |
| POST/GET | `/api/v1/bookings`（`Idempotency-Key` 必填） | 下单/查询 |
| POST | `/api/v1/bookings/{id}/cancel` | 取消待支付订单 |
| POST | `/api/v1/payments/notify` | 模拟支付回调 |
| POST | `/api/v1/bookings/{id}/refund`（`Idempotency-Key`） | 退款 |
| POST | `/api/v1/bookings/{id}/reschedule`（`Idempotency-Key`） | 改签 |

## 测试

需要本地 MySQL / Redis / RocketMQ 运行：

```bash
set DB_PASSWORD=你的密码
mvn test
```

当前 4 个测试：上下文启动、票务下单/取消垂直切片、支付/退款/改签/手续费/Outbox、Outbox → RocketMQ → 消费幂等端到端。

## 已知边界

- 支付与退款为本地模拟，未接真实支付网关；
- 退款/改签接口当前走用户 JWT，项目1 服务间调用鉴权（Service Token）待补；
- 未做压测/高并发实证（Redis Lua 与乐观锁已就位，压测脚本下一步）；
- 前端运营后台待做；
- 原 HotelHub 的 MIT LICENSE 与 `NOTICE` 保留，基于其认证/安全基础设施二次开发。
