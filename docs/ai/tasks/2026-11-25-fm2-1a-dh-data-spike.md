# FM2-1a：DH 2.4.5 只读地形数据 spike（首报）

- 执行：客户端卡顿与水色会话 · 审查：AIRC · 分支 `feat/farmesh-client-stutter-water`
- 依据：Modrinth 的 DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar（SHA-256 `e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2`，SHA-512 与 Modrinth 记录一致）；请与用户包 bench/pack-jars 那份核对 SHA。只读公开 API；内部实现用 javap/CFR 反编译**读**，不调用。
- 证据级别：本卡结论全部是“读码/字节码”；延迟与对照数字须整机台架跑 `/radar_farmesh dhprobe`。

## 1 接口（公开 API，`DhApi.Delayed.terrainRepo` : `IDhApiTerrainDataRepo`）
| 方法 | 粒度 |
|---|---|
| `getSingleDataPointAtBlockPos(level, x, y, z[, cache])` | 一点 |
| `getColumnDataAtBlockPos(level, x, z[, cache])` → `DhApiTerrainDataPoint[]` | 一列（全精度 1 格） |
| `getAllTerrainDataAtChunkPos(level, cx, cz[, cache])` → `[16][16][]` | 一区块 |
| `getAllTerrainDataAtRegionPos(level, rx, rz[, cache])` → `[512][512][]` | 一区域 |
| `getAllTerrainDataAtDetailLevelAndPos(level, d, x, z, cache)` → `[2^d][2^d][]` | 2^d 格见方，**仍逐列取全精度** |
| `raycast(...)`、`createSoftCache()`、`overwriteChunkDataAsync(...)`（写，不用） | |
`DhApiTerrainDataPoint`：`detailLevel, blockLightLevel, skyLightLevel, bottomYBlockPos, topYBlockPos`（[bottom, top) 一段）、`blockStateWrapper`（isAir/isSolid/isLiquid/getSerialString/getMaterialId）、`biomeWrapper`（getName）。即：**一列 = 若干垂直段，每段一个方块状态 + 一个群系**，不是高度图。

## 2 实现与线程（反编译 `DhApiTerrainDataRepo`、`FullDataSourceProviderV2`）
- 每列：找 level → 以 detail 6 的 64×64 全精度 section 为单位 `getFullDataProvider().getAsync(section).get()`：在 DH 的文件线程池读它自己的数据库，**调用方阻塞到读完**；不触发生成（缺数据返回失败“no data”）；仅遇到损坏数据时它会删掉该条以便重生成。
- 不给 cache 时每列都重读一次 section；区域/细节级查询也是逐列循环 → **必须用 `createSoftCache()`，按 section 成批取**。
- 结论：**不能在渲染线程调**；放本模组自己的工作线程，限速（它占 DH 的文件线程，与 DH 自己的读写争用）。
- 客户端可读：单人档（DhClientServerLevel）与多人客户端（DhClientLevel，本地库）都有 FullDataProvider；level 用 `worldProxy.getAllLoadedLevelWrappers()` 按维度名匹配（与本模组 `WorldMapDh` 同法）。
- 粗精度：公开 API 只读全精度（detail 0）列；DH 远处只存粗档时，这里取不到或要逐列读大量全精度 section——**DH 远处是否保留 detail 6 全精度数据未知，需台架实测**（找到率随距离）。

## 3 来源、新鲜度、状态、失效
- 来源标记：内部 `FullDataSourceV2.columnGenerationSteps`（每列世界生成步骤，可区分 DH 自己近似生成 vs 真实区块）、`createdUnixDateTime / lastModifiedUnixDateTime`——**都不在公开 API**。公开 API 拿不到“这列是不是真实区块来的”。
- “已构网/已绘制”：**没有**。`IDhApiRenderProxy` 只有深度/颜色纹理、清缓存、近裁剪面。数据可用 ≠ 已构网 ≠ 已绘制，公开 API 只能回答第一项。
- 失效：`DhApiChunkModifiedEvent(level, chunkX, chunkZ)` 在 DH 把**真实区块**的更新存盘后触发（`AbstractDhLevel.onDataSourceSaveAsync`），可用作“这块的 DH 数据变了”；DH 自己生成的新数据走内部 `addDataSourceUpdateListener`（非公开），公开 API 收不到。

## 4 本次产出（编译通过，运行待验）
- `DhGroundDhTerrain`：只读适配器（反射，DH 不是编译依赖；名字全部对 2.4.5-b jar 用独立程序逐一解析通过）；`column(level, x, z, cache)` 返回 `DhGroundDhColumn`：found、顶面（最高非空气段顶）、固体顶（最高固体段顶）、顶是否液体、顶方块串、群系名、段数。**未接入网格**。
- `/radar_farmesh dhprobe [间距=8]`（`DhGroundDhProbe`）：以玩家为中心取最近 16/64/256 列，在自己的线程上读 DH，冷/热缓存各一遍计时；对已加载区块的列在客户端线程读真值（WORLD_SURFACE、OCEAN_FLOOR、顶方块、是否流体）并对照：顶面差/海床差的中位/p95/最大、水面一致率、顶方块一致率；结果进聊天与日志。

## 5 台架请求（交远景主线）
山地、海岸、建筑三处各：`/radar_farmesh dhprobe 8`（近处对照）与 `dhprobe 512`（远处找到率与延迟，无对照）；另在同一处等 DH 生成完与刚生成两种状态各一次。记录日志里 `FM2-1a dhprobe` 行。

## 6 不足（公开 API 之外才有的）
来源/生成步骤、时间戳、粗档数据、构网/绘制状态、DH 自生成数据的更新事件。若要这些，只能写带版本检测的可选反射适配器去读内部类（风险：2.4.5 以外版本失效），先不做，等 AIRC 定。
