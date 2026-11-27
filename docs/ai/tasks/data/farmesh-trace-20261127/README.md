# FAR-MESH 实机材料包（b9e701f43，2026-11-27，无光影）
配套分析：[../../2026-11-27-farmesh-trace-analysis.md](../../2026-11-27-farmesh-trace-analysis.md)。原始 latest.log 与 Spark JSON 含本机路径/玩家名，未入库；这里是脱敏后的原始数值与摘要。

| 文件 | 内容 |
|---|---|
| `T1-report.txt` / `T2-report.txt` | `/radar_farmesh trace stop` 的原始报告（T2 含 7 个慢帧线程栈，6 个停在 DH `MovableGridRingList` 读锁） |
| `T1-frames.csv.gz` / `T2-frames.csv.gz` | 原始逐帧 CSV（16845 / 3579 帧，50 列，纯数值，无坐标） |
| `T1-slow-frames.csv` / `T2-slow-frames.csv` | 全部 >33 ms 帧（583 / 45），已拆成帧内各段并分类 |
| `T1-buckets-5s.csv` / `T2-buckets-5s.csv` | 每 5 秒：fps、中位/P99/最长、慢帧数、GC 次数与毫秒、速度/高度/积压、各阶段均值 |
| `spark-t6FAfQrK0G-server-thread.txt` | Spark 摘要：仅 Server thread；归属表、热点叶子的调用者、tick 分解、≥0.4 % 调用树 |
| `latest-log-digest.txt` | 构建标识、WARN/ERROR 分组计数、进世界后的本模组/DH/服务端告警与 `[cruise]` 行 |

## 列说明（slow-frames）
- `sky_solid` = AFTER_SKY→AFTER_SOLID（含 DH 绘制与其锁等待）；`solid_level` = 之后到 AFTER_LEVEL；`level_gui` = 到 RenderTick END 开始（手部/HUD）；`render_tick_end` = RenderTick END 监听器；`flip_tick` = 到下一帧 RenderTick START（swap + 客户端 tick + 主线程任务，现有数据分不开）。
- `class`：`dh_stage` = sky_solid >50 % 帧时；`gc` = gc_ms >40 %；`frame_tail` = AFTER_LEVEL 之后 >50 %；其余 `other`。阈值法，类别可重叠（见 `gc_n` 列）。
- `speed_est_mps` 为网格环更新估算的水平速度，非物理真值。

## 可直接复核的数字
- T1：>33 ms 583 帧 = frame_tail 247 / dh_stage 93 / gc 174 / other 69；GC 276 次 8372 ms（3.4 %）。
- 稳态（T1 90 s 起）：209 慢帧，160 含 GC，132 扣除 gc_ms 后 <25 ms；sky_solid >20 ms 的 56 帧 solid 合计 5123 ms。
- T2：45 慢帧，36 含 GC；sky_solid >20 ms 16 帧合计 1351 ms / 42 s。
- 对照：11-26 Spark A 渲染线程在同一把 DH 读锁上的 `Unsafe.park` 仅 0.39 %。
