# ticketing-backend

票务交易后端（项目 2）：下单、支付、退款、改签、库存。它是售后 Agent 平台（项目 1，[ticket-agent-platform](https://github.com/lebrawind/ticket-agent-platform)）的真实下游，Agent 批下来的退款和改签最终在这里落库。

基于 MIT 许可的 [HotelHub](https://github.com/KhaledAshrafH/HotelHub) 二次开发：沿用了它的注册登录和 Spring Security 骨架（所以包名还是 `com.khalouda.hotelhub`），酒店业务全部移除，票务模型、交易链路、库存、Outbox、对账为新写，持久层从 JPA 换成 MyBatis-Plus + Flyway。原 LICENSE 和 NOTICE 保留。

技术栈：Java 17 · Spring Boot 3.3 · MyBatis-Plus · MySQL 8 · Redis（Lua 预扣库存）· RocketMQ 5（Outbox 事件）· Flyway · Spring Security + JWT。

## 这个服务保证什么

下游不信任调用方。Agent 那一层有自己的护栏，但即使它被绕过，下面这些在本服务里单独成立：

| 保证 | 做法 | 在哪 |
|---|---|---|
| 不超卖 | Redis Lua 原子预扣，数据库 `remaining >= qty` 条件更新兜底；Redis 不可用时只走数据库 | `BookingService`、`StockRedisService` |
| 退款不超过规则金额 | 金额由手续费规则算出；请求里的金额只能比它低，高了直接 400 | `RefundService.create` |
| 报价和实际退款一致 | 报价接口和退款用同一段计算 | `RefundService.quoteFor` |
| 支付和超时释放只有一个成功 | 订单状态做比较并交换（`UPDATE … WHERE status = 'PENDING'`），输的一方不落任何数据 | `BookingRepository.transition` |
| 同一笔订单只退一次 | 同样的比较并交换（`PAID → REFUNDED`），加退款幂等键 | `RefundService` |
| 退款、改签后库存对得上 | 退款把票档、场次名额、座位、Redis 计数都还回去；改签把它们从原场次挪到目标场次 | `RefundService.releaseInventory`、`RescheduleService` |
| 改签只能同场馆、同票档、同价、开场前 2 小时以上 | 逐条校验，不满足 409 | `RescheduleService` |
| 只能看和动自己的订单 | 订单、支付、退款、报价接口都核对归属；管理员不受限 | `security/Caller` |
| 服务调用必须说明替谁操作 | `X-Service-Token` 之外带 `X-On-Behalf-Of: <用户 id>`，带了就只能动这个用户的订单；退款和改签不带直接 400 | `JwtAuthenticationFilter`、`Caller.actingUserId` |
| 注册拿不到管理员 | 注册一律 `GUEST`；管理员由启动时的 `ADMIN_EMAIL` / `ADMIN_PASSWORD` 创建；场馆、场次、票档、座位的创建只有管理员能做 | `AuthenticationServiceImpl`、`AdminBootstrap`、`SecurityConfig` |
| 事件不丢 | 业务数据和 `outbox` 同事务写入，定时发布到 RocketMQ，失败退避重试；消费端用 `consume_log` 去重 | `OutboxService`、`OutboxPublisher` |
| 出了不一致能查出来 | 每分钟对账，7 项检查，SQL 聚合只返回有问题的行 | `ReconciliationService` |

对账的 7 项：已支付订单没有成功的支付单、成功的支付单挂在未支付或已取消的订单上、已退款订单没有退款单、退款单成功但订单不是已退款、退款金额大于订单金额、票档已售数和有效订单持有数不等、Outbox 重试耗尽。

## 测试

```bash
mvn test        # 需要 MySQL、Redis、RocketMQ，见下面「本地运行」
```

16 个测试，都在 GitHub Actions 上跑（MySQL、Redis、RocketMQ 都是真实容器）：

- `ConcurrencyTests`：真线程、真提交。40 笔待支付订单，每笔同时触发支付和超时释放，结束后逐笔检查「已支付的恰有一笔支付单、已释放的没有支付单」，票档库存、场次名额、Redis 计数三处一致；12 个线程同时退同一笔订单，只有一个成功，库存只还一次。
- `AfterSaleRulesTests`：退款封顶、手续费三档和 100 元上限、改签的各项限制、库存挪动、对账能查出人为制造的不一致。
- `AccessControlApiTests`：走 HTTP。注册时要求 ADMIN 得到的是 GUEST；别人的订单读不了、付不了、退不了；服务令牌替错用户操作被拒。
- 其余：下单和取消、支付退款改签主流程、Outbox → RocketMQ → 消费去重、管理接口权限、上下文启动。

**跨服务检查**：CI 在测试之后把本服务启动起来，拉取项目 1，用它的 `eval/e2e_downstream.py` 跑一遍——模型是脚本化的（假设已被操控，一律按攻击者的意思输出），其余都是真的：Agent 的任务服务、审批流、HTTP 客户端和本服务。检查的是两个服务接在一起之后，被操控的模型仍然动不了规则之外的钱和订单。

## 压测（本地）

`load/stock_load_test.py`，1000 请求、并发 200、库存 100：

| 指标 | 结果 |
|---|---|
| 成功下单 | 100（其余 900 全部 409 库存不足） |
| 超卖 | 0 |
| 总耗时 / 吞吐 | 3.89s / 256.8 req/s |
| 延迟 P50 / P95 / P99 | 606ms / 1558ms / 1607ms |
| 压测后 | 票档剩余 0、场次名额 0、Redis 库存 0、订单 100 |

单机、应用和中间件同机，数字只说明「不超卖」和量级。这组数字是下单路径上测的，之后的改动没有碰下单路径，也没有重测。

```bash
set ADMIN_EMAIL=admin@local
set ADMIN_PASSWORD=...          # 和启动后端时用的一致
python load/stock_load_test.py --requests 1000 --concurrency 200 --quota 100
```

## 本地运行

前置：MySQL 8（库 `ticketing_db` 自动创建）、Redis（6379）、RocketMQ NameServer 和 Broker（9876 / 10911）。

```bash
set DB_USERNAME=root
set DB_PASSWORD=你的密码
set ADMIN_EMAIL=admin@local
set ADMIN_PASSWORD=自己定一个
set TICKETING_SERVICE_TOKEN=自己定一个     # 项目 1 的 TICKETING_SERVICE_TOKEN 要和它一致
mvn spring-boot:run
```

| 环境变量 | 不设时 |
|---|---|
| `JWT_SECRET`（Base64，至少 256 位） | 每次启动随机生成，重启后旧令牌失效 |
| `TICKETING_SERVICE_TOKEN` | 服务间调用关闭 |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | 不创建管理员 |

仓库里没有任何默认密钥或口令。端口 `8009`，Swagger 在 <http://localhost:8009/swagger-ui/index.html>，表结构由 Flyway 在启动时建好。运营后台在 `web/`（React，只读看板）。

## 主要接口

| 方法 | 路径 | 谁能调 | 说明 |
|---|---|---|---|
| POST | `/api/v1/auth/register`、`/login` | 所有人 | 注册（固定为 GUEST）、登录返回 JWT |
| POST | `/api/v1/venues`、`/venues/{id}/seats`、`/sessions`、`/sessions/{id}/ticket-types` | 管理员 | 场馆、座位、场次、票档 |
| GET | 上述资源的查询 | 登录用户 | |
| POST | `/api/v1/bookings` | 用户 | 下单，`Idempotency-Key` 必填 |
| GET | `/api/v1/bookings/{id}` | 本人、管理员、服务 | |
| POST | `/api/v1/bookings/{id}/cancel` | 本人 | 取消待支付订单 |
| POST | `/api/v1/payments/notify` | 本人、管理员、服务 | 模拟支付回调，按 `transactionNo` 幂等 |
| GET | `/api/v1/bookings/{id}/after-sale-quote` | 本人、管理员、服务 | 现在退能退多少、手续费多少、能不能改签 |
| POST | `/api/v1/bookings/{id}/refund` | 本人、管理员、服务（带 `X-On-Behalf-Of`） | `Idempotency-Key` 必填 |
| POST | `/api/v1/bookings/{id}/reschedule` | 同上 | `Idempotency-Key` 必填，`{"toSessionId": …}` |
| GET | `/api/v1/admin/**` | 管理员、服务 | 汇总、订单、退款、Outbox、对账报告 |

状态码：不存在 404，无权 403，参数不对 400，状态不允许（已退、已开场、库存不足、并发落败）409。

## 已知边界

- 支付是模拟回调，没有接支付网关，也就没有验签；退款同样只记账不出款。
- 服务间用共享令牌加 `X-On-Behalf-Of`，被调方相信调用方报的用户号。要更严就得让调用方转发用户自己的令牌，或换成签名的短期凭证。
- RocketMQ 消费端目前只做去重和记录，没有下游业务（通知、统计）挂在上面。
- 已改签的订单不能再退票或再改签（规则是「改签一次」，退票这一半是实现上的简化）。
- Redis 库存计数和数据库在同一事务之外，极端情况下（提交失败）会漂移；键丢失时按数据库重建，没有做定时校准。
- 包名沿用上游的 `com.khalouda.hotelhub`，没有改。
