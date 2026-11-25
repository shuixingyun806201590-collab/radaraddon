# 台架B · 32d4c5201（自适应，最终候选）编译与冒烟

证据等级：整机台架已验（Xvfb + llvmpipe ~1 fps，帧时只作相对参考，不可外推）；标"读码推断"的除外。
- 编译：reobfJar --offline + sealCores，0 错误，SHA-256 b6ea2324…eaa8b73a（BENCHKEY，不可部署）。
- 环境：整合包 bench/pack-jars e245836，DH 2.4.5-b，Oculus 1.8.0，BSL v8.4.02.2；世界 fbb，RD8。
- 机位：3860.5,95,-767.5，yaw 90，pitch 22（近岸）；同一点 y160，pitch 4（远处）。
- 流程：进世界 40 s → time 6000 → tp → 3 分钟 → status 与截图。脚本见 /root/fullbench/smoke32*.sh（仅台架），命令都核对过落地。

| 目录 | 起始配置 | 光影 | 结果 |
|---|---|---|---|
| a-noshader | 整合包自带 toml（configVersion 0，mesh=true，meshWithShaders=off） | 关 | 迁移到 configVersion 5（after、truth/adaptive 开）；网格画出，wanted/come/live 1101；true columns taken 65652，waiting 0，dropped 0；adaptive 9.8%；L1 on；GL 0 |
| b-bsl | 同上 | BSL | **网格未画**：status「meshWithShaders = off」，wanted 0。迁移没跑，文件仍 configVersion 0 |
| b-bsl-freshconfig | 无文件（代码默认） | BSL | 无效：代码默认 mesh=false，"FAR-MESH off" |
| b-bsl-migrated | a 跑完后的文件（configVersion 5，after） | BSL | **网格画出**：wanted/come/live 1101，draw calls 206，after its composite 298 帧 / 298 depth copies / 0 releases；L1 on；GL 0 |

## 发现
1. **迁移死锁（读码推断 + 台架已验现象）**：`DhGroundConfig.migrate()` 只在 `DhGroundServer.asked()`（客户端首次请求瓦片）里调用。光影开且 meshWithShaders=off 时客户端不请求，迁移永远不跑。
   - 后果：一直开光影的旧配置用户永远看不到网格。只要有一次无光影进世界，迁移就会生效。
2. **BSL 下 true columns 队列满（台架已验）**：b-bsl-migrated 3 分钟时 waiting 32768、dropped 1556；结束时（约 6 分钟）dropped 35570。
   - 同时 adaptive cells 0（0 of 1374 有细采样）。
   - 对照 a（无光影）：waiting 0、dropped 0、adaptive 9.8%。原因未查。
3. **BSL 下网格颜色（台架已验，见 `b-bsl-packconfig-vs-migrated.png`：左为旧配置 DH 方块，右为网格）**：
   - 正午：网格海面带比近处 BSL 海面浅、偏青，交界是阶梯状的硬边。
   - 黄昏：网格远带是饱和亮黄/黄绿，和 BSL 的橙色雾色明显不一致，近岸视角下地平线上也有一条亮黄带（dusk-coast.png）。
   - status 的 light 段在正午是 "sun up 1.00, day 1.00, warm 0.00"；黄昏那一刻没有取 status。
4. 错误：所有运行 FAR-MESH ERROR 0，Oculus/Iris 报错 0（b-bsl-migrated/log-oculus-errors.txt 中的 2 行是 status 聊天里 "failures 0" 的误匹配），GL debug 0。
   - 每次都有 21 条 `Couldn't parse element loot_tables:radaraddon:blocks/*` ERROR 与 warfare_wings Non-quad WARN，与 FAR-MESH 无关。
