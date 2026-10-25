# PFM 家具生成期读邻区块炸服（No chunk exists）

- 状态：代码已修，编译/封存通过，专服运行待验
- 适用范围：Paladin's Furniture（pfm）1.2.1 forge 1.20.1 + Canary 0.3.3 + C2ME；专用服区块生成；2026-10-25 核验
- 检索词：`No chunk exists at` `WorldGenRegion.m_8055_` `BasicTableBlock.canConnect` `NaturalSpawner.m_220450_` `spawnOriginalMobs` `chunk out of bound`
- 来源：`D:/crash-2026-10-24_11.25.24-server.txt`、`11.31.21`、`D:/crash-2026-10-25_04.08.06-server.txt`、`07.53.26`；radaraddon build=d57c17368723

## 事实与根因
四份报告完全同栈、同区块 `[575,1355]`，每次都有离线停在 (9057,61,21612) 的玩家 NOVA0369：上线加载周边 → 生成到 [575,1355] 旁的区块 → 必崩，区块永远生成不完，形成上线即崩循环。
链路：`ChunkStatus.SPAWN` → `NoiseBasedChunkGenerator.spawnOriginalMobs` → `NaturalSpawner.spawnMobsForChunkGeneration` 碰撞检查 → `BlockCollisions` 把 `WorldGenRegion`（SPAWN 阶段半径 0，只含本区块）传给 `getCollisionShape` → PFM `BasicTableBlock.getShape` 现读四邻算拼接 → 区块边上的桌子读到隔壁区块 → Canary 的 `WorldGenRegionMixin` 抛 NPE（原版同处抛 RuntimeException，所以不是 Canary 引起）。
radaraddon 的 `MixinBlockStateWeakFire`/`MixinFlammableCriticalMine` 只出现在 BlockStateBase 的织入列表，不在栈上，与本崩无关。桌子由哪个结构放进生成期未查（不影响修复）。

## 修复与无效尝试
- `mixin/pfm/MixinPfmWorldGenNeighborRead`：@Pseudo 织进 PFM 1.2.1 全部 19 个调用 `BlockGetter.getBlockState` 的方块类（整包 642 类字节码扫描），只在“getter 是 WorldGenRegion 且该格不在区域内”这种原本必崩的情况下返回空气，其余原样转发。副作用：生成期那次碰撞检查里，边上家具按“未拼接”外形算；落地后正常世界外形不变。
- 不改 `WorldGenRegion.getBlockState` 全局语义（Canary 已 @Overwrite，且会掩盖其他模组的真越界 bug）；不 try/catch 吞异常。
- PFM 新版（1.20 有 v1.4.2）是否修了此问题未证实；升级是可选替代，需另测兼容。

## 下次如何验证
1. 专服换上含本 mixin 的 jar（双端同包），启动日志无 `pfm.MixinPfmWorldGenNeighborRead` 应用失败。
2. 让 NOVA0369 上线（或 tp 到 9200,~,21688），区块 [575,1355] 及周边生成完，server 不崩。
3. 若仍崩，看栈是否换成 PFM 其他方法（如 LevelReader 版 `canSurvive`），补目标而不是吞异常。

## 定位入口
`src/main/java/com/yourname/radaraddon/mixin/pfm/MixinPfmWorldGenNeighborRead.java`；`RadarMixinPlugin` 的 `.pfm.` 分支。
