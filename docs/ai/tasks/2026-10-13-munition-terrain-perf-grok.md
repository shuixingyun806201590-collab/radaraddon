# Grok：弹药区块读取与碰撞热路径优化

> 总交接：[AGM完整任务](2026-10-13-agm-complete-grok.md)。

- 状态：planned；owner：Grok / munition-terrain-perf-20261013；reviewer：GPT。
- 基线：dc8adca67eeff4467c8eaf22b3519a072f8062a9；该提交只改文档，源码沿用7419db6。开工核对实际HEAD。
- 用户要求：检查截图所述区块读取问题并优化，可参考简化区块缓存，也可采用更合适方案。
- 顺序：接[气动/AGM任务](2026-10-13-missile-aero-grok.md)之后独立提交、单独采样；不能将两项收益混算。GPT负责实施后的独立验收，本轮仅交接。

## 给 Grok 的提示词

先读AGENTS.md、最新交接、本卡及[既有远距方案](2026-10-12-munition-terrain-followup.md)。核对真实运行包与prototype接管状态。按P0→P1→P2取证并实施，P3仅分批接入设计/首批验收后推进。截图是用户提供的建议，不是API文档：不假称审过Shaolib源码，不因截图直接加依赖，不认定所有get都生成区块。优先复用已有逻辑弹药和严格碰撞路径；禁止以删碰撞、把缺块当空气、缩伤害或盲删实体票换取性能。完成填写证据和提交，交GPT验收。

## 已核实位置与事实

源码前缀 `src/main/java/com/yourname/radaraddon/`，以下行号对应基线。
1. `WeaponFlightChunkSupport.java`：RADIUS=4（58），BOMB_RADIUS=2（63）；holdAt:415–488含addRegionTicket和RPL排队，onJoin:77跳过逻辑弹。这是显式加载/维持实体tick需求，不只是get查找；不能将注释9×9或票数量直接当实际加载块数。
2. `bread/entity/Agm1tansheEntity.java`：84直接level.getFluidState；93–95是super.tick+trail。AGM2:81–83同样旧实体推进。`munition/runtime/MunitionTypes.java`只有首批kind0–5，没有AGM。原型默认关闭，不能用新逻辑弹测试冒充旧AGM优化。
3. `vs2/WorldShipRayClip.java`：loadedChunk:322–328服务端getChunkNow；clipBlocksDirect:334–352逐格重复查chunk再读state/shape；clipFluid:100–107再次逐格遍历并查chunk/FluidState。现有clipBlocks:230起已按section跳空；ShipRayGrid粗筛须保留。getChunkNow仅查询已加载数据，不能报成已证实同步生成。
4. `munition/terrain/AmmoTerrainProvider.java`：queryFlight/query:38–153先列覆盖再固体/流体射线；139–142还查末端流体。coverage:156–186定期采集最高占据section。`TerrainChunkSnapshot`仅tick+occupiedCeiling，不是逐格空气/液体/碰撞缓存。
5. `munition/runtime/MunitionRuntime.java`：197–199对四段路径逐段queryFlight；不能删子步换速度。commitImpact:279–288按eventRadius遍历区域并请求EVENT；`MunitionTypes.java`炸弹96、火箭24等半径是事件准备，不是本轮可随意改的伤害参数。
6. `RadarSeaMask.java`：computeAt:128先hasChunk，再getHeight、isWater:149的level.getFluidState；存在防护，尚不能证明同步加载。`guidance/AgmSeaSkim.java`多点调用高度/海面；`radar/RadarTerrainLos.java`已用getChunkNow。这里应查重复查询和隐式邻块读取，而非把所有get删除。
7. `AmmoChunkLeases.java`、`AmmoFlightPreparation.java`管理共享有界租约/预取；`MissileChaseChunkSupport.java`跟飞有独立票。`RepresentationAdapter.change`移交时forget旧飞行票。保留这些不同所有者的生命周期。

## P0：先建立能归因的基线

- 定向rg检查上述目录及被调用的trail/shape/水状态/碰撞辅助：getChunk/getChunkAt/getBlockState/getFluidState/getHeight/clip/isInWater、票与RPL、future join/get。区分只读已加载、显式异步准备、隐式可能加载、真实同步等待四类。跟到实际MC/Forge/VS及Mixin，不靠名字判断。
- 新诊断默认关闭/聚合计数，不逐格刷日志。分旧实体/逻辑弹、正常飞行/精确接触/事件、跟飞开关统计：chunk查询、state/fluid/shape访问、射线步数、缓存命中、票新增/续期/释放、缺数据原因。
- Spark CPU火焰图配调用计数和实际loaded/entity-ticking块增量；采样比例不是绝对耗时，更不是调用次数。无真实Profiler证据不说“主要瓶颈已确认”。
- 检查getCollisionShape、fluid.getShape/getHeight等回调是否读邻块：入口getChunkNow不保证整条链cache-only。热路径禁止同步生成/读盘/future等待；未知明确走现有准备/等待。

## P1：最小侵入的确定性优化

- WorldShipRayClip引入顶层、调用期持有的查询上下文：按实际Level+cx+cz缓存最近chunk（含缺失），需要时缓存section；跨列/跨level更换。在同列逐格遍历中不重复getChunkNow。仅服务端线程用，不把活动LevelChunk交后台或长期强引用。
- 先优化查询复用与空section跳过。流体扫描借用section的可靠含液体信息；信息不足仍按原形状检查，不能用“只有空气/没有固体”推出“没有水”。按现有API查证可用的计数/调色板谓词，不能编造方法。
- 若合并固体/流体遍历，必须保留各自最早TOI、固体命中截断、末端浸没、积水/流水/含水方块的原语义；不能首次发现任意液体就跳过更近固体或其他船体。
- AmmoTerrainProvider的覆盖/射线/末端检测可在同一无世界变更的同步查询中复用上下文；四子段仍完整扫描，不越过已知障碍。查询之间/事件后重新验证，避免缓存变化前状态。
- RadarSeaMask在已验证的服务端路径取得一次getChunkNow后复用chunk读高度/FluidState，保留维度/海面回退语义。形状邻域若缺失应显式unknown，不用catch吞错后当空气。
- AGM1命中点流体读取同样核对调用时世界就绪与缺数据策略；已经碰撞的偶发读取不一定比逐tick扫描更值得优化，按P0排序。

## P2：有界简化缓存，仅作粗筛

- P1后仍有体素读取热点才新增/扩展section缓存。可用占据/液体位图，但必须另有有效性/UNKNOWN；至少区分已知空、可能固体、可能液体/混合、未知。空气/水/固体三分类不能代替楼梯/半砖/围栏/含水的真实形状。
- 已知空可跳过；可能碰撞才读取精确BlockState/FluidState/VoxelShape；未知走已有准备/保守等待。最终命中、爆炸/穿透不能由粗缓存授权。不得额外放宽现有APPROXIMATE边界。
- 缓存键区分维度、世界/船坞、section与版本；船体碰撞在船本地坐标检测再转回世界，不用过期世界AABB当体素。时间戳TTL不能单独保证建造/爆炸后正确。
- 构建/修改/爆炸/活塞/流体/加载卸载/读档与模组直接更新均须覆盖失效路径；无法证明覆盖时仅限调用期或走保守重验证，不上长期缓存。缓存缺失/过期不默认空。
- 只从已加载块、受预算的现有异步数据源捕获不可变快照。限制每tick构建量、维度内存、队列、淘汰；记录命中/重建/失效开销，避免为每条射线重扫4096格。
- Shaolib是可选评估：先核对实际版本/源码/API/许可证、纯内存入口与VS适配，证明收益才接入；本卡不要求替换现有Runtime。

## P3 与最终验收

继续读取[迁移边界与验收细则](../munition-terrain-perf-validation.md)：包含旧AGM分批迁移、事件实际需求、禁止加载的替身测试、0/50/200/500性能矩阵、Spark命令、Grok交付与GPT验收。P1/P2不能替代旧实体迁移；没有实机证据不得标性能通过。

当前：P1 查询复用已改，见 `ShipRayQuery` 与 `RadarSeaMask` 服务端路径。P2 未加长期缓存。P3 未迁移 AGM。没有本轮采样、构建或部署。Shaolib 未核验。

## 本轮（2026-10-14）

没有新的 G2 剖面。`queryFlight` 和地形热路径都不改。状态：堵住。未打包。

