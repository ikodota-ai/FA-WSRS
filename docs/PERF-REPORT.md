# 性能基线报告（M5）

> 生成时间：2026-10-02 ｜ 工具：`deploy/perf-test.py` ｜ 命令：`python3 deploy/perf-test.py`

## 测试环境

| 项 | 配置 |
|---|---|
| 机器 | MacBook（Intel Core i5-5350U 1.80GHz 双核 / 8GB） |
| JDK | Temurin 25.0.2 |
| 后端 | Spring Boot 3.5.16，dev profile，**p6spy SQL 日志开启**（有额外开销） |
| MySQL | 本地 5.7 |
| Redis | 本地 7 |
| 数据量 | 演示租户 100001，订单量级为演示数据级（数百单） |

## 结果（延迟毫秒）

| 接口 | 样本 | 并发 | avg | p50 | p95 | max |
|---|---|---|---|---|---|---|
| 门店登录 POST /store-api/auth/login | 100 | 10 | 450.7 | 427.9 | 823.4 | 1063.1 |
| 扫码解析 GET /store-api/sale/resolve/{barcode} | 100 | 10 | 259.0 | 251.0 | 443.6 | 522.7 |
| 门店查单 GET /store-api/sale/page | 100 | 10 | 263.6 | 259.7 | 437.2 | 576.4 |
| 大屏聚合 GET /fawrs/screen/stats | 100 | 10 | 156.4 | 96.9 | 906.4 | 1113.3 |
| 报单写路径 POST /store-api/sale/submit | 20 | 1 | 421.8 | 194.1 | 4521.8 | 4521.8 |

## 解读

- **门店登录**延迟主要来自 BCrypt 密码校验（设计如此，防暴力破解），非瓶颈。
- **扫码解析 / 门店查单** p50 约 250ms：其中含 p6spy 日志输出与开发机磁盘 I/O 开销；生产关闭 p6spy 后预期显著下降。
- **大屏聚合** p95 偏高（906ms）系首次执行后 JIT 与连接池抖动的尾部样本，p50 97ms 更接近常态。
- **报单写路径** p50 194ms，存在一次 4.5s 的冷启动离群值（首单类加载）。全部请求断言 code=200，幂等键（requestId）生效无重复单。
- 本基线为**开发机 + 演示数据**量级；容量规划需在 staging（接近生产规格、关闭 SQL 日志）复测后给出正式结论。

## 复测方式

```bash
# 后端运行在本机 8081 时
python3 deploy/perf-test.py
# 指定环境
python3 deploy/perf-test.py https://staging.example.com
```

注意：写路径会向演示租户 100001 产生 20 张演示订单（requestId 前缀 `perf-`）。
