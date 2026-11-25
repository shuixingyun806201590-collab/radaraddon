# 台架B · 35be7989e（最终轮）BSL + 整合包旧配置

证据等级：整机台架已验（Xvfb + llvmpipe ~1 fps，帧时只作参考）。
- 编译：reobfJar --offline + sealCores，0 错误，SHA-256 c41a62d3…32e62b53（BENCHKEY，不可部署）。
- 起始配置：bench/pack-jars 自带 radaraddon-dhground.toml（无 configVersion 键，即 0；mesh=true，meshWithShaders="off"）。光影 Oculus 1.8.0 + BSL v8.4.02.2。世界 fbb，RD8。
- 机位：3860.5,95,-767.5，yaw 90，pitch 22；远景同点 y160，pitch 4。
- 流程：进世界 08:29:44 → 40 s → time 6000 → tp 08:30:59 → 3 分钟 status → 截图 → time 12500 黄昏截图 → status-end。

| 项 | 结果 |
|---|---|
| 迁移 | 进世界后 9 s，日志 `config brought up to its new defaults (client): threads 2 -> 0 … meshWithShaders off -> after …`（log-migrate.txt），文件变为 configVersion 5 / "after" |
| 网格 | FAR-MESH on，wanted/come/live 1101/1101/1101；after its composite 339 帧 / 339 depth copies / 0 releases |
| truth（3 min 与结束相同） | taken 10635，waiting 4097，dropped 0，tiles corrected 136，morphs 93（done 86，lost 0） |
| L1（3 min 与结束相同） | on；columns read 10591，found 10591，offered 10591，passes 20（每遍 225 ms，最大 299 ms），stopped full 0，read errors 0 |
| adaptive | cells drawn by a template 0（0.0%），tiles with fine samples 0 of 1374 |
| ERROR | FAR-MESH 0；Oculus/Iris 0（log-oculus-errors 的 2 行是 status 聊天误匹配）；GL debug 0；另有与 FAR-MESH 无关的 21 条 loot_tables 解析 ERROR |

## 观察
1. **true columns 停在 waiting 4097**：3 分钟到结束（约 6 分钟）taken、waiting、L1 各数完全不变，即 truth 管线在 waiting=4097（>4096 门限）处停住、不再消化。原因未查。
2. **adaptive 仍为 0**（BSL 下）：无光影时为 9.8%（../9-adaptive-32d4c5201/a-noshader）。
3. **黄昏**（dusk-far.png）：亮黄带已消失。网格远处海面现在是灰绿/青色，而近处 BSL 海面是橙色，交界是阶梯状硬边，色调仍不一致。
