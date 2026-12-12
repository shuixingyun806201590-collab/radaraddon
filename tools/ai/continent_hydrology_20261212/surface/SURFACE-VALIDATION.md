# 大陆 v3：地表、早期水体与放置守卫验证

日期：2026-12-12。基线 GitHub `0ff48850d43c8dd5793fec512f799ece2b5016e8`。本目录只负责地表/放置模块，河湖设计和密度配方由同任务其他 owner 验证。

## 实际改动

- v3 停用迟到的补洞/河水 feature；水体在原生 `applyCarvers` 返回后、地物装饰前写入当前未完成区块，并刷新两张生成期高度图。采用统一 guide 的河湖床高和水位，替换天然地面/原 aquifer 液体/冰雪/粉雪，保留未知方块及已完成 FEATURES 区块。
- v3 大陆保护列通过 `CarvingMask` 附加谓词阻止原版 carver；叠加已有 Blender/其他谓词，保留区外与真实 carved bits。原版 LakeFeature 按实际 16×16 水平写入范围保护大陆边界，SpringFeature 按实际原点保护。
- 树的根部、适用村庄/陆地 Jigsaw 每个建筑 piece 的完整 footprint 使用同一 guide 判水；冲突村庄整体在 `Structure.generate RETURN` 返回 INVALID_START，不在写出房屋后挖掉它。地形匹配路径/低桥面及识别出的非村庄船舶、桥梁等不受该建筑过滤。
- 结构入口从生成器绑定的 `ContinentRegionDensity` 取得不可变世界快照并核对 seed/current/v3。实际 Minecraft 给 `Structure.generate` 传入的高度参数是 ChunkAccess，不能把它当 WorldGenLevel。
- feature 门控先要求 `WorldGenRegion`；直接 ServerLevel 的玩家骨粉/树苗行为放行。legacy v2 保留原河水时序和放置行为，补洞只增加天然地面识别与上下盖安全门，树叶、原木、木屋顶不能充当补土依据。
- 三个外部目标 Mixin 使用 JDK 反射桥；没有硬链接本模组实现类型。新增 `MixinContinentSurfaceFeatures`、`MixinContinentStructurePlacement` 由 root 注册到共享配置。

## 已执行的验证

| 检查 | 结果与实际范围 |
|---|---|
| Java 17 + 真实 Minecraft 1.20.1、Forge/Mixin jar 编译 | 通过；生产改动和以下 harness 一起编译。`compile.log` 的 Unsafe 提示只来自无服务器数据的类型边界测试，另有现有 API 弃用提示。 |
| 真实 BlockState/BlockGetter 的叶盖、原木、屋顶、自然岩檐 | 叶冠下空气保持不变，树干和木屋顶列受保护，自然石盖仍可修整，不复制木板填洞。 |
| 原生 CarvingMask | 保护当前列全高；保留先前附加谓词、区外及 carved bits；输入布尔数组后续修改不影响已安装谓词。 |
| 原版小湖/泉水的大陆边界 | 小湖原点在外但 footprint 进入大陆仍被挡；完整区外小湖/泉水保留。 |
| 原生 ProtoChunk 水体 | 连续水源列至少 20 格、砾石底、生成期两张高度图正确、第二次填水幂等；FEATURES 后不修改结构方块；粉雪湖底/中层分别正确替换为砾石/水。 |
| 原生 `Structure.generate` + ProtoChunk 高度实参 | 原生调用先得到完整有效村庄 plan；新的生成器绑定入口拒绝河中建筑；干地、错误 seed、无 overlay 生成器保留；这覆盖曾被 `instanceof WorldGenLevel` 静默跳过的真实调用路径。 |
| ServerLevel 类型边界 | 使用真实 ServerLevel 类型的无构造实例，只验证 WorldGenRegion 类型门在读取任何世界数据之前返回，玩家树 feature 放行。此项不等于运行了完整服务器。 |
| 上述行为合计 | **7,747 个断言通过**，见 `run.log`。大部分断言逐列检查河床与水源连续性。 |
| 实际 Sponge Mixin 0.8.5 转换 | 对 5 个原生目标类的真实字节码成功转换：NoiseBasedChunkGenerator、Structure、TreeFeature、LakeFeature、SpringFeature；检查转换后的 callback 调用存在，`require=1` 生效。Mojmap 模式及按 MCPConfig 对注入目标方法改名的 SRG 模式分别通过，见 `mixin-named.log` / `mixin-srg.log`。 |
| 方法映射 | 官方 Mojmap → 原始混淆方法描述符 → 真实 MCPConfig joined.tsrg 链式核对全部 6 个 selector，见 `mappings.log`。未猜测 SRG 数字。 |

**转换检查没有执行注入后的 handler。** helper 行为由上表真实 Minecraft 类型测试直接执行；Mixin 检查只证明该版本字节码、目标描述符、参数和注入声明能由实际转换器应用。独立转换使用 LaunchWrapper 服务，没有启动 Forge/ModLauncher，日志中相应独立启动提示和 Java 8 服务兼容级别警告保留原样；这些结果不能替代完整 Forge 启动、`reobfJar` 或整合包游戏内验收。

## 重跑

依赖：Java 17、真实 Mojmap Minecraft 1.20.1 runtime classpath、Forge/Mixin jar、ASM 9 与 LaunchWrapper 1.12。脚本不下载、不部署、不修改存档；临时 class 和转换结果在系统临时目录，结束删除。

```bash
python tools/ai/continent_hydrology_20261212/surface/run_checks.py \
  --java-home /path/to/jdk17 \
  --classpath /path/to/minecraft-classpath.txt \
  --forge-jars /path/to/forge-and-mixin-jars \
  --mixin-deps /path/to/asm-and-launchwrapper-jars
```

本轮实际环境为 `/workspace/scratch/6437c2debb1a/weather-vis3-runtime`、`/workspace/scratch/20230d39fc63/validation-runtime` 和 `/workspace/scratch/20230d39fc63/surface-mixin-deps`。依赖二进制、生成的 class、游戏日志目录不提交。

## 边界与未宣称事项

这是新 v3 生成逻辑；没有自动升级已有 v2 世界或回写已生成区块。已存在的土柱/入水房屋没有由本改动就地清除。过滤涵盖原版 TreeFeature/LakeFeature/SpringFeature 和适用结构生成入口，不声称拦截绕开这些入口的任意第三方自定义地物。河湖大小、接缝、水源到雪山连续性、密度无洞以及完整 Forge/游戏内验收由主任务汇总对应证据。
