# VS 清场重复删船 / Krunch 体素拷贝炸客户端

- 状态：runtime-pending
- owner：Grok / 本会话；构建负责人：本会话
- 基线：实现树 `D:/5-deploy` `integrate-20261014` @`57642273` dirty；对照 VS 2.3.0-beta.10 `ShipObjectClientWorld.removeShip`、`TickableCoroutineDispatcher$tick$1`、`KrunchUnsafeVoxelChunk16Reference.copyVoxel16ChunkUnsafe`
- 文件范围：`mixin/vs/MixinShipObjectClientWorldRemoveSafe.java`、`mixin/vs/MixinTickableCoroutineSafe.java`、`mixin/vs/MixinQueryableShipDataRemoveSafe.java`、`mixins.radaraddon.json`、`RadarMixinPlugin`、`bench/BenchRunner.java`、`arena/TaovAiBridge.java`、经验/交接

## 目标与验收
- 用户想得到的行为：ACM FOX3 mix 换局/暂停后游戏不崩。
- 成功条件：日志不再刷 `ShipUnloadEventClient` NPE；换局后下一局能打完，无新 `hs_err` / `0xe06d7363`。
- 必读：本卡、`工作经验/lessons/vs-krunch-voxel-remove.md`

## 本轮实施任务
- `removeShip`：`getLoadedShips().getById(id)==null` 则整方法 cancel，不构造卸载事件。
- `TickableCoroutineDispatcher$tick$1`：单任务 try/catch，失败仍从队列摘掉。
- 清场冻 80 tick，每 10 tick 删一艘，再等 300 tick 开下一局。
- `forceTeleport` 日志打出 ITE cause。
- 不改协议、不改船坞/网络共享文件。

## 排查与进度
- 事实：`41FA7B91` 后 IAE 消失；`remove(id)` 返回 null 后 `ShipUnloadEventClient(null)` NPE（`hs_err_pid13148` 仍是 Thread-93 `copyVoxel16ChunkUnsafe`）。NPE 本身被 VS catch+printStackTrace，原生崩发生在暂停/开视频选项时。
- 已改：上述文件。
- 下一步：全退再进后重训 FOX3 mix，看换局/暂停是否还崩。

## 交付与复核
- 检查：`reobfJar --offline` + `sealCores` 通过；三包 `92C5BDE9…` 59811929；含 mixin class 与 f/r/p.dat
- 运行验收：未运行；须全退再进后重训 FOX3 mix
