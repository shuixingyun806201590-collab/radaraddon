# R4：专服气候色描述与客户端原版色表复原

记录日期：2026-12-10。本文只记录 R4 的实现与验证，不是远端候选 C 的正式独立审查结论。A/B 的 `source.md`、capture 报告、原始日志及其历史清单保持原样；当前 R4 文件身份见 [tint-files.txt](tint-files.txt)、[tint-sha256.txt](tint-sha256.txt)，证据身份见 [tint-evidence-sha256.txt](tint-evidence-sha256.txt)。

## 已修复的问题及真实反例

在实际 Minecraft 1.20.1 dedicated server 上，`GrassColor`、`FoliageColor` 的客户端资源色表未初始化。旧版 `Capture.copy` 把普通群系的草色退回 `MapColor.GRASS`、叶色退回默认值；客户端 Materials 只能乘收到的 RGB，无法补回原来的气候色。旧版专服输出经旧版 Codec 和 Materials 解码后，真实客户端 PNG 色表对照在第 0 列立即失败：草方块收到/显示 `7fb238`，原版群系计算应为 `79c05a`。这是保留的预期失败，退出码 1；不存在因新旧协议不兼容而提前拒绝的混淆。[旧专服原始日志](tint-before-server.txt)、[旧客户端反例](tint-before-client-counterexample.txt)、[旧源身份](tint-before-source-sha256.txt)。

修复后，服务端传普通群系的精确 colormap 索引和色类，客户端在材料处理时通过已初始化的原版 `GrassColor.get` / `FoliageColor.get` 还原实际资源包颜色。普通草叶、显式 override、桦叶、云杉叶、swamp 坐标噪声和 dark forest 修饰各自保留原版语义。DH 的真实 biome wrapper 同样走这个描述路径；原本没有实际 biome 的 fallback 仍按明确 RGB 处理。

最终 dedicated 实测中，两个原版色表仍为 0，客户端 `Minecraft` 类确实不存在；真实已存 FULL chunk `(128,-128)` 的 250 个草 span、298 个叶 span 导出成功，其中 270 个使用气候描述，完整数据为 89,570 字节。生产 prepare/store/capture 路径完成后，活跃 ticket 数归零，服务器正常停止并保存全部维度。[当前专服原始日志](tint-current-server.txt)、[当前专服结果](tint-current-server-result.txt)。

## 数据语义与有界行为

没有在 server tick 中读取 PNG、执行文件 I/O 或引用 `net.minecraft.client` 类。新增公共 helper 只使用 common 的 Biome、GrassColor、FoliageColor 公开 API；实际 dedicated classpath 编译和运行均成立。1.20.1 的 Biome 没有公开 downfall getter，因此 cache miss 时用公开 `Biome.NETWORK_CODEC` 取得 immutable climate，并从 `getBaseTemperature()` 取得基础温度。取色公式与实际原版字节码一致，先按 float 范围夹紧温度、降雨，再算 16 位索引。官方实现核对见 [tint-official-api.txt](tint-official-api.txt)。

气候缓存是同步的 `WeakHashMap<Biome,Integer>`，最多 512 项；弱 key 不长期持有旧世界 registry。同一个仍在缓存中的 Biome 不按区块或柱重复序列化。专测检查 1,000 次重复 capture 只增加一次 codec encode，以及 600 个仍强引用的 Biome 下缓存不超过 512 项。缓存淘汰后再次命中该 biome 会重新编码，不能解释为整个进程永久只编码一次。

| tintKind | payload 解释 | 客户端行为 |
| --- | --- | --- |
| 0 NONE | RGB | 非 biome tint 材料原行为 |
| 1 GRASS | 明确 RGB | 草色 override 或已按实际坐标算出的 swamp 色 |
| 2 FOLIAGE | 明确 RGB | 叶色 override |
| 3 WATER | 明确 RGB | 原群系水色 |
| 4 FIXED | 明确 RGB | 桦叶、云杉叶固定色 |
| 5 CLIMATE_GRASS | 16 位原版 colormap 索引 | 当前客户端草色表 |
| 6 CLIMATE_FOLIAGE | 16 位原版 colormap 索引 | 当前客户端叶色表 |
| 7 CLIMATE_DARK_FOREST | 16 位原版 colormap 索引 | 当前草色表，再应用原版 dark forest 修饰 |

显式颜色 `0` 是有效 override，不能当成“未初始化”。swamp 修饰依赖实际采样位置，服务端调用原版 modifier 得到最终 RGB；dark forest 若有 override，则对这个 override 应用 modifier 后传 RGB，若无 override 则传模式 7。客户端无需查询未加载位置的 biome。

客户端用原索引单元的中点反算 `get(t,rain)` 入参，避免浮点误差跨格。模式 5–7 只接受 `0..65535` 且行号不小于列号的有效索引；真实 PNG 的全部 32,896 个有效单元已逐个对照草、叶两张图。新 descriptor 用原 span 的 24 位颜色槽，span 仍为 16 字节；最大 8,192 spans、512 palette entries、263,965 字节上限不变。

同一个 BlockState 可能横跨普通、override 和 dark forest 群系，palette 现在按“状态名 + tintKind”保留多个变体；颜色/气候索引仍在 span 中，不会按每种颜色无限增 palette。普通 grass 最多出现 RGB、climate、dark forest 三个模式，普通 foliage 为 RGB、climate 两个模式。所有变体和已有隐藏内部条目共同计入 512 项上限。513 项时拒绝整个新 capture，沿用 Store 既有完整快照策略；不截断 palette、不挪用错误模式。容量专项直接验证 512 接受、513 拒绝以及旧完整 chunk 未被修改。该专项是受控构造，没有声称重新启动真实世界演示 Store 的失败回退。[palette 原始输出](tint-palette-checks.txt)。

语义版本同步为网络 14、Codec 3、Disk 3、服务端 source stamp `+3`。包编号和数量不变。旧 body 2 明确拒绝、旧 disk 2 视为 miss，旧网络 13 拒绝握手，避免把旧 RGB 当气候索引。CRC 回归恢复的是当前 Disk.VERSION，确实测试内容损坏而不是提前版本失配。[capture 回归](tint-capture-checks.txt)、[协议 14 回归](tint-protocol14-checks.txt)。

## 客户端真实资源验证

客户端测试使用官方 1.20.1 client jar 的原始 `grass.png`、`foliage.png` 和 `grass_block_top.png`，通过实际 `FilePackResources`、`MultiPackResourceManager` 以及原版 `GrassColorReloadListener` / `FoliageColorReloadListener` 的 **prepare 和 apply** 执行。PNG 解码是实际 NativeImage / LWJGL STB；未以人造数组替代色表，也未以人工 RGB 相乘替代资源对照。

早期环境缺 STB 的失败保存在 [tint-resolved-missing-stb.txt](tint-resolved-missing-stb.txt)。补齐的两份 LWJGL STB 3.3.1 jar 来自官方版本清单 URL，大小和 SHA-1 均与原始官方 manifest 核对。后续最终测试使用完整原版 prepare + apply，已不需要 ImageIO 替代方案。[官方依赖记录](tint-stb-official-manifest.json)、[runtime SHA-256](tint-runtime-sha256.txt)。这些依赖和官方 PNG 未复制进项目。

真实 dedicated 输出在客户端逐 span 对照原版 Biome：250 个草、20 个普通叶、278 个固定桦/云杉叶全部相符。另有从 dedicated 原版 registry 导出的 10 种群系在 8 组位置上的 80 个描述，以及 3 个显式黑色 override 的 modifier 情形，共 83 项，覆盖 ordinary、override、两个 swamp 噪声分支、dark forest、水色和固定叶色。

重载使用一个受控资源包覆盖，将两张不同的官方 PNG 交换放到 grass/foliage 资源位置，经真实 resource manager 和 reload listeners 生效。普通草样例由 `91bd59` 变为 `77ab2f`；**相同服务端 payload** 再经生产 Materials 解析，全部草叶与原版重载结果一致，固定色和 override 保持各自语义。真实 grass top PNG 的平均 albedo 也经生产 Materials 的取色入口核对。这验证资源覆盖及重载的色表语义，不等于已执行整个 Forge 图形客户端的 reload 事件链、模型烘焙或场景显示。[客户端最终原始输出](tint-current-client-checks.txt)。

## 最终执行结果与测试边界

| 验证 | 结果 | 证据及边界 |
| --- | --- | --- |
| 旧 dedicated + 旧客户端色表对照 | 预期失败，exit 1 | [反例](tint-before-client-counterexample.txt)，实际旧源 capture/codec/material 路径 |
| 当前 dedicated 输出/归零/存盘退出 | 成功 | [日志](tint-current-server.txt)，真实 vanilla server；Forge/config/VS/subscription 边界为 fixture，未加载 zone mixins |
| 当前客户端取色、PNG 重载及索引复原 | 67,397 断言 | [输出](tint-current-client-checks.txt)，其中大部分是 32,896 单元 × 2 张真实色表枚举；未渲染场景 |
| 同状态多模式 palette、坏索引、512/513 上限 | 795 断言 | [输出](tint-palette-checks.txt)，其中 768 项为 256 列 × 3 检查；实际 dedicated 描述配受控柱排布 |
| DH 3.2 / 3.4 API 与 source 回归 | 各 195 断言 | [3.2](tint-sources-32-checks.txt)、[3.4](tint-sources-34-checks.txt)，真实 DH jar API、受控 accessor 返回值；新增 climate import + codec 保留，含原有 edit 27 项 |
| 旧 capture 兼容回归 | 195 断言 | [输出](tint-legacy-capture-checks.txt)，实际官方 MC 类型/受控场景 |
| 当前 capture/codec/disk | 74 断言 | [输出](tint-capture-checks.txt)，含语义版本及 CRC |
| lit terrain / material / lighting | 14 / 29 / 当前反例成功 | [光照地形](tint-lit-terrain-checks.txt)、[材质](tint-material-regression.txt)、[lighting](tint-lighting-regression.txt) |
| server channel 14 | 1,329,639 断言 | [输出](tint-protocol14-checks.txt)，大部分为扫描坐标枚举，不是百万个独立场景；实际 Netty，Forge channel 为受控边界 |
| renderer 联合 R1 + R4 回归 | 51,550 断言 | [输出](tint-render-checks.txt)，官方 client API 编译与 CPU mesh fixture；不代表 GPU、FPS 或整合包运行 |

原始日志来自 [tint-raw-origins.txt](tint-raw-origins.txt) 标出的执行目录，复制时未修改内容。最终客户端执行直接重放仓库内 current fixture；真实输入保存为 `tools/ai/farmesh_v2_tint/fixtures/{before,current}/captured-biomes.json` 与 `captured-tint.bin.b64`。palette 工具使用的编译 production class 身份独立记录在 [tint-palette-input-sha256.txt](tint-palette-input-sha256.txt)，其工具身份见 [tint-palette-tool-sha256.txt](tint-palette-tool-sha256.txt)。

## 可复现入口

以下从仓库根目录运行，使用已存在且记录身份的 runtime，不下载依赖：

```sh
python tools/ai/farmesh_v2_tint/run_server_export.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --existing-world /workspace/scratch/9486b68cb995/farmesh-v2-live-worldgen-8192/server/world \
  --output /workspace/scratch/9486b68cb995/farmesh-v2-tint-replay-server

python tools/ai/farmesh_v2_tint/run_client_checks.py \
  --runtime /workspace/scratch/9486b68cb995/far-objects-client-runtime \
  --exported tools/ai/farmesh_v2_tint/fixtures/current \
  --stb-dir /workspace/scratch/9486b68cb995/farmesh-v2-tint-dependencies \
  --output /workspace/scratch/9486b68cb995/farmesh-v2-tint-replay-client

python tools/ai/farmesh_v2_tint/run_palette_checks.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --production-classes /workspace/scratch/9486b68cb995/farmesh-v2-tint-capture-regression/classes \
  --biomes tools/ai/farmesh_v2_tint/fixtures/current/captured-biomes.json \
  --output /workspace/scratch/9486b68cb995/farmesh-v2-tint-replay-palette
```

旧反例用 `fixtures/before`，并给客户端 runner 加 `--before-source /workspace/scratch/9486b68cb995/farmesh-v2-tint-before-source`。该目录保存对应 A/B 的原文件且有独立 SHA 清单；server runner 的同名开关替换旧 Capture/Snapshot/Chunk/Codec/DhAccess，client runner 替换旧 Chunk/Codec/Materials。新增 exporter/helper 仅负责统一测试协议及对照，旧 capture/material 没有调用新取色实现。不要用稀疏本地 git HEAD 当这些旧文件的完整远端版本。

## 仍然保留的限制

现有每块 4×4 的 biome 采样网格未改变；本修复确保所采样气候/override 的正确复原，没有声称实现客户端设置的任意 biome blend 半径。模组自定义 BlockColor、完整 Forge/整合包 registry 和资源链、BSL、GPU 阴影及远近视觉连贯性仍需完整客户端验证。

气候缓存减少重复序列化，但 copy deadline 仍为协作式边界，无法抢占单次 codec/初始化调用。初次 current 专服记录最大单次 copy 12.262093 ms，最终运行记录 4.851299 ms；两份数据都保留，不能据此宣称 2 ms 硬上限、性能胜过 DH 或典型玩家负载下的帧率。[初次 current 日志](tint-initial-current-server.txt)、[最终日志](tint-current-server.txt)。

R4 未复写 A/B 历史报告，也未将旧 FULL 生成、edit 灯光实测扩大解释为任意 backlog 的完成屏障；这些原证明边界仍由历史 source 报告记录。未执行完整整合包 Gradle 构建或打包部署，未推送 GitHub。最终候选发布与正式独立复审由根代理继续处理。
