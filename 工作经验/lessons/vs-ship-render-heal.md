# AI 船刷出后一块船坞区块看不见（方块在，F3+A 无效，重进恢复）

- 状态：机制源码已证，实机根因待 probe 定位；补丁替身过，实机待验
- 适用范围：VS 2.3.0-beta.10（core 1.1.0）+ Embeddium 0.3.x；客户端+服务端；核验 2026-10-29
- 检索词：船隐形、缺区块、F3+A 无效、重进恢复、`ship_probe`、`[VSR] resend`、冻结 AABB、activeChunksSet
- 来源：[VSR-1](../../docs/ai/tasks/2026-10-29-vsr1-ship-render-heal.md)

## 事实与根因
- F3+A 按 Embeddium ready 集重建全部渲染段；它无效 ⇒ 问题不在渲染段，而在：客户端无数据 (a)、Embeddium 未就绪（缺 LIGHT 标志）、或 VS 活动表不含该块 (c)。
- (a) 机制（源码）：VS `ChunkManagement` 延后发送船区块，却立刻把观察任务记为已执行；发送落空（玩家不在该维度/holder 空）就永不重发，直到重进。
- (b) 已证但不对症：vs-core 客户端 delta 后把 `shipAABB` 恢复成旧值，客户端船 AABB 冻结在创建时；Embeddium 画船只看 `activeChunksSet`，不受影响。别再用客户端 `localBounds` 圈船的区块。
- (c) 静态排除：`activeChunksSet` 随 delta 同步；`isChunkInShipyard` 是纯坐标。
- 次要：VS #976 船段排在重建队尾（只造成慢，F3+A 能救），官方 2.4.0 修。

## 修复与无效尝试
- 有效（待验）：服务端对新船 1/3/10 s 用原版整块包补发给 VS 观察者；`/radar_client ship_redraw` 经原版命令包触发 `/radar_vsr resend`（只发自己、冷却）；客户端按活动区块标脏/补段/补就绪；重建顺序回移。
- 无效：只标脏；用冻结 AABB 圈区块；关面剔除。

## 下次如何验证
1. 刷 AI 船，缺块时 `/radar_client ship_probe`，记结论行；OP 跑 `/radar_vsr probe` 对照。
2. `/radar_client ship_redraw`，看是否立即恢复、日志 `[VSR] resend ship`。
3. `/radar_vsr auto off` 对照。
4. 离线：`python tools/ai/test_vs_render_heal.py`。

## 定位入口
`client/vsr/*`、`server/vsr/*`、`vsr/*`、`vs2/ShipActiveChunksReader`、`VsPhysics.activeChunks/playersWatchingShipChunk`、`mixin/embeddium/MixinEmbeddiumShipRebuildOrder`。

## 相关：船体外的空船坞区块（RIG-S1，2026-11-06）
客户端只有带船块的船坞区块；实体（如吊机部件）伸到船体外的空区块时，客户端：不 tick 它（上一刻姿态冻结、不认领）、不调它的渲染器（渲染段没建）、那里的光读 0（Flywheel 光照体积 / 自画件发黑）。不靠补发区块解决：吊机改为主人补位、根部件代画、光照体积只落在已加载区块并以回转座光兜底。详见 [RIG-S1](../../docs/ai/tasks/2026-11-06-rig-server-head-adrift.md)、TK-013 不变量 14。

## 相关：船长进新区块后客户端缺块（LIMB-14b，2026-11-19）
用户：往船外搭的方块“放上后看不见”、不能接着搭，重新复制船才好，有时出现。和上面 (a) 同一机制：VS 延后发送、先记完成。VS 活动区块集合含有方块区块四周的空区块，新方块常落进已在集合里的空区块，按“集合里新出现”永远等不到；`server/vsr/ShipChunkGrowthResend` 改看“已加载的活动区块由空变有方块”，1/3/10 s 原版整块包补发（VS 观看者 + 看该船其他区块的玩家；区块已卸载则读回再发）。场景 J：客户端丢掉该区块后 1 s 内补回；68 块外搭全部到客户端。容器内未复现自然丢块，用户整合包待验。
