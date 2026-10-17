# VS 清场重复删船 / Krunch 体素拷贝炸客户端

- 状态：runtime-pending
- owner：Grok / 本会话；构建负责人：本会话
- 基线：实现树 `D:/5-deploy` `integrate-20261014`；对照 VS 2.3.0-beta.10 `QueryableShipDataImpl.remove(J)`、`KrunchUnsafeVoxelChunk16Reference.copyVoxel16ChunkUnsafe`
- 文件范围：`mixin/vs/MixinQueryableShipDataRemoveSafe.java`、`mixins.radaraddon.json`、`RadarMixinPlugin`、`bench/BenchRunner.java`、`arena/TaovAiBridge.java`、经验/交接

## 目标与验收
- 用户想得到的行为：ACM FOX3 mix 3v3 换局后游戏不崩。
- 成功条件：日志不再有 `Removing ship id:… couldn't be found`；换局后下一局能打完，无 `0xe06d7363`。
- 必读：本卡、`工作经验/lessons/vs-krunch-voxel-remove.md`

## 本轮实施任务
- `remove(id)` 船已不在表则返回 null，不抛。
- 清场先冻船+丢本轮空空弹，1 秒后再删船，再等 10 秒开下一局。
- `ShipTeleportDataImpl` 改走 `Double` 构造，去掉每船刷的 forceTeleport 失败。
- 不改协议、不改船坞/网络共享文件。

## 排查与进度
- 事实：02:06:44 `BLUE_WIN` 后客户端 `ShipObjectClientWorld.removeShip` IAE（3846/47/48/38）；02:06:57 `Thread-94` 在 `copyVoxel16ChunkUnsafe` 未捕获 C++ 异常。`hs_err_pid56076.log`。
- 已改：上述文件。
- 下一步：全退再进后重训 FOX3 mix，看换局是否还崩。

## 交付与复核
- 检查：`reobfJar --offline` + `sealCores` 通过；三包 `41FA7B91…` 59808761；含 mixin class 与 f/r/p.dat
- 运行验收：未运行；须全退再进后重训 FOX3 mix
