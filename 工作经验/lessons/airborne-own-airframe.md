# 机载雷达高速锁到自己 / AESA 看不到锁不上

- 状态：源码 + 真实内核替身已验；游戏内运行待验（2026-10-25）
- 适用范围：sensor/ 内核、radar/ScanContext、AirborneRadarBlockEntity；ControlCraft 伺服/铰接/滑块、Clockwork 物理轴承飞机；服务端
- 检索词：串台 邻机 CrewBusClient shipContaining 画面别名 自锁 锁到自己 本机排除 ownShipId 附属船 襟翼 companion 高速 看不到 锁不上 750m 处理增益 multiPrf 盲速 ingest 同tick
- 来源：[任务卡](../../docs/ai/tasks/2026-10-25-airborne-radar-selflock-aesa.md)；提交 d362dfe8 及其后续

## 事实与根因
- 本机排除只比雷达所在 VS 船 id。飞机的襟翼/舵面/伺服件是 ControlCraft 附属船（另一 id）。低速时离雷达 <16 m 被 `minRange` 顺带挡掉；高速时缓存位姿滞后一 tick 以上（快照按当前 tick 打戳，内核不外推）加铰接拉伸，越过 16 m，回波极强，单目标时客户端不滤近距直接黄框 → F 锁自己。
- 看不到：内核按“50 m 船 2 km 过门限”标定，AESA 口径固定 9（不走 stampRf），战斗机只有约 750 m；3 s 一帧；X 波段 PRF 8000 超 375 m 就 SNR×0.48，盲速 120 m/s 整数倍；`SensorPlatform.ingest` 每 tick 只做一次，同 tick 第二部雷达复用第一部原点附近的船体与地形。
- “锁不上”主要是目标进不了搜索结果；已上的锁本身只看超距/干扰/诱饵。

## 修复与无效尝试
- `OwnAirframe` 连接图（只读已加载区块已有 BE，40 tick 重建）+ `RadarQuery.ownIds`/`isOwn`；所有机载入口用 `ScanContext.isOwn`，锁定/候选/跟踪拒绝本机件。快照体按缓存采样 tick 打戳。
- `AirborneRf` 处理增益（AESA 900 + 多 PRF，机械 PD 200）；刷新 10/20 tick；TWS 黄框 8/4；锁定距离 4500/2700（保持 ×1.15）；ingest 按覆盖范围去重、地形按桶缓存自己的网格。
- 不采用：加距离阈值（掩盖根因、挡掉近距真目标）。附属船的连接器方法名来自 BlueprintControlCraft 反射，ControlCraft 改名会失效（退回只排主船）。

## 下次如何验证
1. `python tools/ai/test_airborne_self_exclusion.py`：22 项，打印旧/新探测距离。
2. 游戏：带襟翼伺服的战机 >250 m/s 平飞，开 AESA TWS，PPI/HUD 不出现本机件，F 不锁自己。
3. 对向战斗机 5 km 左右出现、4.5 km 内可锁；机械碟约 3 km。
4. 两部雷达同 tick 扫描（不同位置）都能出点。

## 近距串台（同一任务卡第 3 节）
- 客户端全局单份状态（`CrewBusClient` 等）的包不能 `sendToNearbyPlayers`，要按机组发；客户端再按席位过滤。
- 世界坐标→船：不要用“外扩盒离盒心最近”；同蓝图两机船坞相对坐标一样，猜错船会正好命中邻机同一方块。
- 画面别名（alias）只接同一架飞机。

## 定位入口
`radar/OwnAirframe`、`sensor/AirframeGraph`、`sensor/AirborneRf`、`sensor/RadarKernelWork#query`、`radar/ScanContext#forAirborneAesa`、`radar/SensorPlatform#ingest`、`AirborneRadarBlockEntity#lock/updateTracking`
