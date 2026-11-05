# 失导防空弹飞满包线 / 雷达同步刷屏（SL-1 + RS-1）

- 日期：2026-11-03；分支 `fix/sam-lost-guidance`（基线 integrate-20261014@5c2eb4d26）
- 状态：离线测试过；**未编译、实机待验**
- 证据：探针 `probe-20261103-145700.jsonl`

## SL-1 舰载红外防空弹（antiairmissiletanshe）
- 现象：玩家舰 1574 发的弹 `target=0`、无 `radaraddon_irs_lock`，仍按推力直飞约 110 tick、约 1500 格，到包线（`radar_env_spent`）才炸，最高 y=652。共 9 发。
- 根因：`MissileBurnout.shouldExpire` 的"无目标尽快自爆"只在**关车后** 8 秒才生效；红外弹推力段比到包线的时间更长，导引头 SEARCH/LOST 期间没有任何出口。
- 改：`IrSeekerFlight` 记连续无制导 tick（TRACK / MEMORY / 双模中制导都算有制导，离轨前、哑弹、自由落体不计）。锁过又丢的超过 20 tick（导引头记忆用完后 1 秒）、从没锁上的超过 40 tick（2 秒），`AntiairmissiletrailProcedure` 就走原来的爆炸过程自毁，记 `[terminal] IR SAM … self-destruct`。包线到期仍是外层上限。
- 只改了这一种弹的 trail；近距空空弹、单兵弹没改。

## RS-1 `[AirborneRadar] sync found no block`
- 现象：同一架飞机上 3 个船坞坐标（z …40/42/43），每个坐标每分钟报 1 次。
- 客户端根因：两个渲染器只记 1 个"上次请求坐标"。3 个陈旧数据源交替出现时，上一次坐标永远不同，所以每帧都会重发。
- 改：`client/display/SyncRequestBackoff` 按坐标分别退避：数据源没回数据时 1.5 s 起翻倍，上限 60 s；只要有数据回来就立刻回到 1.5 s。服务端每个坐标每 5 分钟写一行，带上 player、`loadedShipOwningCell`、`chunkLoaded` 和这段时间的请求数。
- **未知**：客户端为什么还在画一个服务端已经找不到的雷达（幽灵船？船坞已经迁移？）。等新日志里 owner/chunk 两个字段再定，这里不写成定论。

## 验证
`python tools/ai/test_sam_blind_radar_sync.py`（javac 实类退避仿真 + 接线检查 + 4 个变异；`--rev 5c2eb4d26` 必 FAIL）；`test_log_spam_guards` 已同步改到新契约。
