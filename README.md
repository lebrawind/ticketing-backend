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

**服务间调用**：项目1 通过 `X-Service-Token`（默认 `local-service-token`，可用环境变量 `TICKETING_SERVICE_TOKEN` 覆盖）调用订单查询/退款/改签接口。已与项目1 完成真实端到端联调：项目1 提交退款 → 查订单 + RAG 规则 → 审批 → 项目2 退款成功（booking=REFUNDED，refund=SUCCESS，outbox=REFUND_SUCCEEDED 已消费）。

## 测试

需要本地 MySQL / Redis / RocketMQ 运行：

```bash
set DB_PASSWORD=你的密码
mvn test
```

当前 4 个测试：上下文启动、票务下单/取消垂直切片、支付/退款/改签/手续费/Outbox、Outbox → RocketMQ → 消费幂等端到端。

## 压测（本地）

`load/stock_load_test.py`，1000 请求 / 并发 200 / 库存 100：

| 指标 | 结果 |
|---|---|
| 成功下单 | 100（其余 900 全部 409 库存不足） |
| 超卖 | **0** |
| 总耗时 / 吞吐 | 3.89s / 256.8 req/s |
| 延迟 P50 / P95 / P99 | 605.6ms / 1557.9ms / 1607.0ms |
| 压测后库存 | ticket.remaining=0、session.availableQuota=0、Redis stock=0、DB booking=100 |

复跑：

```bash
python load/stock_load_test.py --requests 1000 --concurrency 200 --quota 100
```

## 已知边界

- 支付与退款为本地模拟，未接真实支付网关；
- 服务间调用使用共享 Service Token（本地默认值），生产应换成短期凭证/mTLS；
- 未做压测/高并发实证（Redis Lua 与乐观锁已就位，压测脚本下一步）；
- 前端运营后台待做；
- 原 HotelHub 的 MIT LICENSE 与 `NOTICE` 保留，基于其认证/安全基础设施二次开发。
