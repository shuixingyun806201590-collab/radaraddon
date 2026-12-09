# 局部大陆：私有资源闭包与原生入口核查

Getter 的双名称还以 Forge 官方 [MCPConfig 1.20.1 joined.tsrg](https://github.com/MinecraftForge/MCPConfig/blob/master/versions/release/1.20.1/joined.tsrg#L105607-L105772) 核验：文件 blob `4434b02cbbed8dd360b320d20b1298045cd4deaa`，`dhn` 类的 `g ()Lhe;` 对应 `m_224341_`（105772 行）；与官方 `server-1.20.1.txt` 的 `NoiseBasedChunkGenerator.generatorSettings() -> g` 对照，Mixin 使用 `generatorSettings()Lnet/minecraft/core/Holder;` / `m_224341_()Lnet/minecraft/core/Holder;`。这项是映射核查，非 Forge 注入实机证明。

发布基线：`0d2afa2a`（本地稀疏快照含已确认的两处兼容修复）。本报告只覆盖资源迁移、生成器 getter 候选入口和私有大陆图一致性；不把这些结果当作用户群岛包或完整 Forge 验收。

## 资源结果

TERR-2 包不再提供 `data/minecraft/` 下的世界生成文件。原来的 `noise_settings/overworld` 与六个全局密度覆盖全部删除。

- 内部模板：`radaraddon:continent_v2/overworld`。
- 私有 density-function 闭包：19 项，全部位于 `radaraddon:continent_v2/...`。包括六个被塑形的字段，也包括 factor、depth、sloped_cheese、jaggedness、ridges_folded、洞穴依赖和 shift/y，避免私有模板引用到整合包的同名共享密度。
- 只重命名 density-function 引用；NormalNoise 参数资源键、类型键、方块/群系/表面规则引用保持不变。`RandomState` 根据 noise 资源键绑定种子，不能重命名这些 noise 键。
- 原有六份 configured/placed feature 与 biome-modifier 文件内容未变；TERR-1 legacy 包未动。

`tools/ai/terr2/ContinentPackGen.java` 已改为从真实 1.20.1 注册表生成并追踪完整依赖。成功写完私有模板后，只删除该工具曾经拥有的七份全局文件。最终 27 份资源均可复生成，`data/minecraft` 文件数为 0。

迁移前已用旧工具重建发布版七份 JSON，逐文件结构比较结果为 `LEGACY_RESOURCE_MATCH checked=7 different=0`；大陆算法未借迁移重新设计。

## 真实入口结论

核查对象为已映射的 Mojang 官方 1.20.1 server 字节码。

| 路径 | 实际行为 | 对候选 getter override 的含义 |
|---|---|---|
| `ChunkMap` 构造器 | offset 212 调 `NoiseBasedChunkGenerator.generatorSettings()`，offset 235 用返回值构建 `RandomState` | 初始化前安装 runtime holder 后，主世界原生 state 使用组合 router |
| `NoiseChunk` 构造器 | offset 358 从 `RandomState.router()` 取得密度图 | 没有再从原 settings 读取 router 绕过组合 |
| `createNoiseChunk` / `iterateNoiseColumn` | 直接读取原 settings 以取得高度/cell、aquifer/ore 标志与默认方块；密度图来自传入的 state | 组合对象必须保留全部原标量；在此条件下原生生成与 getBaseColumn/getBaseHeight 不漏用 overlay |
| `buildSurface`、`doCreateBiomes` | 原字段提供 surfaceRule/useLegacyRandomSource/spawnTarget，biome source 不变；climate router 取 state | 保留原基础环境设置，气候坐标可局部组合 |
| 构造器 `globalFluidPicker` | 捕获原 settings，按原 sea/defaultFluid 构造 | 不能只在 runtime holder 中另改海平面或流体，否则路径会不一致 |
| CODEC `lambda$static$1` | 直接 `getfield settings`，不调用 getter | 原字段不动时，保存仍使用原 settings 引用，不会把 runtime overlay inline 写入 level.dat |

官方 Forge 1.20.1 两个启动 patch 均先调用 `handleServerAboutToStart(this)`，再调用 `loadLevel`（SRG `m_130006_`）；官方 `MinecraftServer.loadLevel` 随后调用 `createLevels`，构造 ServerLevel/ChunkMap。该时序允许启动事件先安装运行时 override。

来源：[DedicatedServer patch](https://github.com/MinecraftForge/MinecraftForge/blob/1.20.1/patches/minecraft/net/minecraft/server/dedicated/DedicatedServer.java.patch)、[IntegratedServer patch](https://github.com/MinecraftForge/MinecraftForge/blob/1.20.1/patches/minecraft/net/minecraft/client/server/IntegratedServer.java.patch)。这属于真实 API/字节码与官方 patch 审查，不是已经执行 Forge Mixin 注入。

## 可复跑验证

在仓库根目录运行：

```bash
python tools/ai/terr2/check_private_pack.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime
```

该脚本清洁编译当前生产地形类、旧 v2 台架和私有资源校验器，使用真实官方 MC 类及原装依赖；临时重新生成资源并与工作树结构比较，然后运行 `ContinentPrivatePackCheck`。

结果：

```text
PRIVATE_RESOURCES reproducible=27 global_minecraft_files=0
PRIVATE_PACK PASS checks=2626 density_closure=19 native_columns=19 router_parts=15
```

实际日志见 [private-pack-check.txt](private-pack-check.txt)。19 个采样列包含已存 seed-12345 guide 的河道、地标山、区外；15 路密度在多个 y 上按 double 位模式相同，两种原生高度图及整个 384 格 NoiseColumn 方块序列相同。私有图解析时 density lookup **只含私有键**，因此残留共享密度依赖会解析失败，而不会被 vanilla lookup 掩盖。

独立台架有一处明确的注册边界：vanilla Bootstrap 冻结了 density-type registry，测试临时打开这一 registry，注册真正的 `ContinentField` codec，再调用真实 `freeze()` 绑定 holder。最初直接注册因 frozen 被拒，第一次仅恢复 frozen 标志仍留下 unbound holder；最终改为注册后调用真实 freeze。没有改生产代码规避错误，也没有替换 Minecraft codec、噪声或生成器实现。旧 `ContinentBench` 仍使用既有的真实 holder 重绑方法作为 v2 对照。

宿主 runtime image 无 `ct.sym`，编译使用 `-source 17 -target 17`，不声称覆盖 Java 17 全平台 API。未运行完整 Forge/ModLauncher、Windows reobfJar/sealCores、用户实际群岛资源、实机新区块或 GPU 对照。过渡带形态与完整 runtime overlay 验证由本次任务其他证据记录。
