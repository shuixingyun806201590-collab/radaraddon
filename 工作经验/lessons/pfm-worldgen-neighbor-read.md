# PFM 家具生成期读邻区块炸服（No chunk exists）

- 状态：生成期崩已修；第一版 Mixin 启动即崩（10-25 19:07）已改正；双端运行待验
- 适用范围：Paladin's Furniture（pfm）1.2.1 forge 1.20.1 + Canary 0.3.3 + C2ME；专用服区块生成；2026-10-25 核验
- 检索词：`No chunk exists at` `WorldGenRegion.m_8055_` `BasicTableBlock.canConnect` `NaturalSpawner.m_220450_` `spawnOriginalMobs` `chunk out of bound`
- 来源：专服崩溃 10-24 11:25/11:31、10-25 04:08/07:53（build d57c1736）；启动崩 10-25 19:07 客户端

## 事实与根因
四份报告同栈、同区块 `[575,1355]`（玩家 NOVA0369 停在 9057,61,21612）：上线即生成旁边区块 → 必崩循环。
链路：`ChunkStatus.SPAWN` → `NoiseBasedChunkGenerator.spawnOriginalMobs` → `NaturalSpawner.spawnMobsForChunkGeneration` 碰撞检查 → `BlockCollisions` 把 `WorldGenRegion`（SPAWN 阶段半径 0，只含本区块）传给 `getCollisionShape` → PFM `BasicTableBlock.getShape` 现读四邻算拼接 → 区块边上的桌子读到隔壁区块 → Canary 的 `WorldGenRegionMixin` 抛 NPE（原版同处也抛，非 Canary 引起）。
本模组 BlockStateBase 的 Mixin 不在栈上，与本崩无关；桌子由哪个结构放进生成期未查。

## 修复与无效尝试
- `mixin/pfm/MixinPfmWorldGenNeighborRead`：@Pseudo 织进 PFM 1.2.1 全部 19 个调用 `BlockGetter.getBlockState` 的方块类（整包 642 类字节码扫描），只在“getter 是 WorldGenRegion 且该格不在区域内”这种原本必崩的情况下返回空气，其余原样转发。副作用：生成期那次碰撞检查里，边上家具按“未拼接”外形算；落地后正常世界外形不变。
- **第一版启动即崩**：两个 `@Redirect(method="*")` 处理方法写成 `static`，而 1.2.1 的 24 处调用全在实例方法（javap 核过，无静态调用者）→ `InvalidInjectionException: 'static' modifier of handler method does not match target`（FreezerBlock/KitchenCounterBlock），`require=0` 挡不住。处理方法改为实例方法；`test_pfm_mixin_targets.py` 固化调用清单并可对照 jar；开发环境无 PFM，`RadarMixinPlugin` 跳过它，编译/封存发现不了。
- 不改 `WorldGenRegion.getBlockState` 全局语义（Canary 已 @Overwrite，且会掩盖其他模组的真越界 bug）；不 try/catch 吞异常。
- PFM 新版是否修了此问题未证实。

## 下次如何验证
1. **必须在装了 PFM 的真实客户端和专服上启动**：`latest.log` 有 `Mixing pfm.MixinPfmWorldGenNeighborRead … into …FreezerBlock`，无 `Mixin apply failed`；编译/封存不算。
2. 让 NOVA0369 上线（或 tp 到 9200,~,21688），区块 [575,1355] 及周边生成完，server 不崩。
3. 若仍崩，看栈是否换成 PFM 其他方法（如 LevelReader 版 `canSurvive`），补目标而不是吞异常。

## 定位入口
`src/main/java/com/yourname/radaraddon/mixin/pfm/MixinPfmWorldGenNeighborRead.java`；`RadarMixinPlugin` 的 `.pfm.` 分支。
