# VS 清场重复删船 / Krunch 体素拷贝炸客户端

- 状态：runtime-pending
- owner：Grok / 本会话；构建负责人：本会话
- 基线：实现树 `D:/5-deploy` `integrate-20261014` @`53e3d536`；对照 VS 2.3.0-beta.10 `QueryableShipDataImpl.remove(J)`、`KrunchUnsafeVoxelChunk16Reference.copyVoxel16ChunkUnsafe`
- 文件范围：`vs2/KrunchVoxelLifetime.java`、`mixin/vs/MixinKrunchCopyVoxelChunkSafe.java`、`mixin/vs/MixinKrunchVoxelChunkCloseSafe.java`、`mixins.radaraddon.json`、`RadarMixinPlugin`、经验/交接

## 目标与验收
- 用户想得到的行为：ACM FOX3 mix 3v3 换局后游戏不崩。
- 成功条件：日志不再有 `Removing ship id:… couldn't be found`；换局后下一局能打完，无 `0xe06d7363`。
- 必读：本卡（根因未证实，暂不写定论）

## 本轮实施任务
- 从 `53e3d536` 打包部署审查修，不改协议、不改船坞/网络共享文件。

## 排查与进度
- 事实：02:06:44 `BLUE_WIN` 后客户端 `ShipObjectClientWorld.removeShip` IAE；02:06:57 `Thread-94` 在 `copyVoxel16ChunkUnsafe` 未捕获 C++ 异常。`hs_err_pid56076` / `hs_err_pid13148`。
- Opus 复核：客户端 IAE/NPE 只是噪声；服务端第二次删不会重复删物理体；“重复删船 → Krunch 崩”未证实。
- 事实：03:12 `hs_err_pid63504` 仍是 Thread-94 `copyVoxel16ChunkUnsafe`，异常改成 `0xc0000005` memcpy。崩前 FOX3 打中 3877/3878 后 TAOV 力涨到 1.25e17 N，FarCoord 丢假玩家，TAOV no-mass 删船。
- 2026-10-18 03:35：探针证实力封顶过松（1e13 仍 pass）+ GameTick 混入未注册。已按质量封顶并挂混入。埋点保留。须全退再进后重训。
- 2026-10-18 04:00 `hs_err_pid36568`：力帽已生效（5033 pass、0 条 ≥1e12、无 TAOV excessive）。`cleanup-start` 04:00:01 → `delete-ship` 3919–3922 04:00:04–07 → Thread-93 `copyVoxel16ChunkUnsafe` AV。前 5 局清场未崩，第 6 局崩，竞态。已加体素地址废止/在飞等待。埋点 `runId=voxel-guard`。运行待验。
- 2026-10-18 04:50：12 局 mix 后用户停训，内存已涨。`FREED` 60s 把复用地址当成废址，`skip-copy` 每拍 `createEmptyVoxelChunk16Native`。已改构造认领 + 关闭窗口 + 0 地址空壳，探针默认关。

## 交付与复核
- 检查：`D:/5-deploy` `reobfJar --offline` + `sealCores` SUCCESS，指纹 `c1cd4be4`；海猴 `early-warning-1.0.0.jar` 59824525 SHA256 `0EDCD8A9…`；含 f/r/p.dat，无 Work.class。旧包 `.bak-20261018-F19B7314`
- 运行验收：未运行。须全退再进后 resume/重训，跨过换局；`debug-a1aecd.log` 不应再刷 skip-bake
