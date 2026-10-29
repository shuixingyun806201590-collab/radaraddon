# AI 船刷出后一块船坞区块看不见（方块在，F3+A 能恢复）

- 状态：根因部分已证（源码/字节码 + 官方提交），补丁替身过，实机待验
- 适用范围：客户端；VS 2.3.0-beta.10..12 + Embeddium 0.3.x（Sodium 0.5 系）；VS ≥2.4.0 已官方修复；核验 2026-10-29
- 检索词：船隐形、缺区块、F3+A、rebuild 队尾、INITIAL_BUILD、#976、`[VSR] heal ship`
- 来源：[VSR-1](../../docs/ai/tasks/2026-10-29-vsr1-ship-render-heal.md)

## 事实与根因
- VS #976（官方）：Sodium 下船段优先级最低。beta.10 的 `MixinRenderSectionManager` 用 `addAll` 把船段接到 Embeddium 重建队列**队尾**（jar 字节码核过）；官方修复（Bunting_chj 2025-10，船段前移/按距离排序）只进 2.4.0+。
- Embeddium 的 REBUILD 与 INITIAL_BUILD 共用每帧预算，世界段一直有活时队尾船段排不到；F3+A 重建全部段后才轮到。
- 推测（未实机证）：用户场景的"长期"缺块来自持续世界重建流量（开船、加载地形、海战方块更新）。
- 坑：对排队中的 INITIAL_BUILD 段调普通 `setSectionDirty` 不会提升（`getPromotionUpdateType` 返回 null），单纯定时标脏无效。

## 修复与无效尝试
- 有效：`MixinEmbeddiumShipRebuildOrder`（TAIL、priority 2000 晚于 VS）把船段前移；插件在 VS mixin 含 `getSquaredDistance`（2.4+）时跳过。辅以新船 1/3/10 s 标脏 + 20/40 s 核查（缺段走 Embeddium 自身装载、空网格标脏、排队只记 `pending=`）和 `/radar_client ship_redraw`。
- 无效/不对症：只标脏（见上）；关"方块面剔除"（治某些面透明，不治整块缺）；DH LOD 渐隐（#1300）是距离相关、F3+A 不治的另一问题。
- 不做：important 阻塞重建（主线程等编译）、全局 allChanged。

## 下次如何验证
1. 边开船边刷 8 艘 AI 船，看是否还缺块。
2. 缺块时查 `latest.log`：`[VSR] Embeddium section probe ready`、`[VSR] heal ship … pending=/recreatedChunks=`。
3. `/radar_client ship_redraw` 立即恢复；F3+A 仍可用。
4. `radaraddon-vsr-client.toml` 设 `rebuildOrder=false` 对照。
5. 离线：`python tools/ai/test_vs_render_heal.py`。

## 定位入口
`client/vsr/*`、`client/embeddium/ShipRebuildOrder`、`mixin/embeddium/MixinEmbeddiumShipRebuildOrder`、`RadarMixinPlugin`。
