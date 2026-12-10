# FarMesh V2 公共采集、材质、光照与缓存

执行：`/root/v2_capture`，2026-12-10。基线为任务卡中的远端 `46068567`；本地 `6fb51050` 仅为该基线的稀疏差异快照。没有推送本地历史、修改游戏存档、构建或部署游戏包。

## 行为变化

真实采集和 DH 完整列导入现在走同一份有界、不可变数据模型。每段保留完整方块状态字符串、独立 tint 语义及六个方向的天空光/方块光。编码仍保留完整柱内空气间隔，房屋内部、树冠下方和洞穴不会被填成地面。记录上限为每区块 8192 段、每柱 64 段、512 个材质、4096 高度；超限拒绝整个新快照，由调用者保留上一份完整结果。全局段数原为 4096，本次由真实原版世界反例证明不足后扩大，未删除空气或外露面。

光照从面的邻接空气采集，避免直接读取不透明方块内部的零天空光而使墙体变黑。发光方块同时保留自身发光下限。侧面光照改变会拆分竖向段；上下表面的光照取各自真实端点。仅光照变化也属于内容变化，会得到新修订。原版空天空光 section 的上方首层继承规则经过官方 MC 字节码核对并纳入实现，不能简单把省略 section 当成零光。

`Capture.copy` 保留签名与既有真实世界/服务线程/VS 船坞前置检查，只读取 `getChunkNow` 已有区块，并要求 `isLightCorrect()` 与已准备的 `WORLD_SURFACE` 高度图。完整复制区块状态、中心与四邻的可见 light `DataLayer`、一格高度 halo 和群系 tint 后才返回。worker 不保留、读取实时 Level、Chunk 或光照引擎。复制超时整份丢弃。没有光照数据的邻接边缘使用已知高度的有限回退，不主动加载邻块；这部分仍是边缘近似，不能宣称与所有邻块已加载时逐像素一致。

## 公共接口

- `Chunk.material(span)`：可恢复的 `BlockStateParser.serialize(state)` 字符串，包括属性。
- `Chunk.tintKind(span)`：0 无 tint，1 草，2 群系树叶，3 水，4 固定 tint（桦树、云杉）。`color(span)` 对有 tint 的材质存 tint，对无 tint 的材质仅存旧 MapColor 回退。资源包模型/纹理解析由客户端实现。
- `Chunk.light(span, face)`：高四位天空光、低四位方块光；面序 `-X,+X,-Y,+Y,-Z,+Z`。
- `Capture.fromColumns(...)`：256 列按 `x*16+z` 排列；每项是绝对世界 Y、半开区间的 `DhGroundObjectColumnData(bottom,top,state,sky,block)`。支持上下两种输入顺序。空气段及其光值应显式提供。null 列/段表示不完整并拒绝；空列表才表示完整空列。重叠、越界与过多段拒绝，不把未知数据变成删除指令。
- 旧 `Chunk` 构造器、字段访问器及旧 `Snapshot` 测试构造器保留；旧构造器的全亮回退仅供兼容测试/旧调用。实际服务端/DH 采集必须使用完整材质和光照。

方块分类继续区分水、岩浆、浸水楼梯、树叶、树干和普通建筑材质。樱花树叶保持不着群系绿色，桦树/云杉使用固定树叶 tint。只有六邻均不透明的封闭固体内部才允许在超限回退时归一化材质；玻璃和树叶不属于可归一化的不透明内部。

## 数据格式与预算

对象 body 使用 `OBJ2` magic、版本 2，磁盘包版本由 1 升到 2，旧缓存作为 miss。网络通道格式由集成负责人升为 13。

| 项目 | 数值 |
|---|---:|
| 固定头（含 256 列段数） | 285 B |
| 每个材质 | 3 B + 最多 256 B UTF-8 |
| 每段 | 16 B |
| 最大对象 body | 263,965 B |
| 磁盘额外头 | 24 B |

`Codec.encodedSize` 包含 UTF-8 材质，构造时缓存长度后以 O(1) 返回，不在每次调度重复分配 UTF-8。`Chunk.estimatedBytes` 包含新增常驻数组/调色板。发送和内存预算应使用这些方法；旧 `size*8` 算法不再适用。网络每玩家单 tick 容量必须足够容纳最大 body，否则最密集的合法区块会永久饥饿。8192 段上限比 4096 段多最多 64 KiB body、约 72 KiB DTO 段数组；常驻总字节预算仍独立约束，不因此无限扩张。已通知集成/来源负责人。

解码在分配前检查总量、调色板与列段计数，验证 UTF-8、控制字符、材质索引、tint、run kind、范围及尾部字节。磁盘仍有真实异步写入、CRC、世界印记、原子替换、旧 writer 隔离与固定容量；本次只升级版本号，并运行原有行为回归。

## 验证与证据

所有生产公共类均直接对官方 Minecraft 1.20.1 映射 jar 编译。`BlockState`、`PalettedContainer`、`DataLayer`、颜色与 codec/disk 没有替身。需要 Forge/VS 的入口在此台架是明确抛错的编译边界，不冒充真实世界。

| 检查 | 实际结果 | 证据 |
|---|---|---|
| V2 材质/光照/导入/codec/disk | 72 项通过 | [capture-checks.txt](capture-checks.txt) |
| 384 高度矿脉、洞穴、房屋、树冠和确定性光梯度 | 14 项通过 | [capture-lit-terrain.txt](capture-lit-terrain.txt) |
| 原有实际方块材质回归 | 29 项通过；保留断言，超限夹具按新硬上限构造 | [capture-material-regression.txt](capture-material-regression.txt) |
| 原 capture/packet/disk/store/revision 回归 | 195 项通过；只适配 V2 格式字段及编译清单 | [capture-legacy-checks.txt](capture-legacy-checks.txt) |
| 旧版明暗反例 | 真实旧生产类编译成功，随后行为断言失败 | [capture-baseline-counterexample.txt](capture-baseline-counterexample.txt) |
| 同一反例在 V2 | 通过 | [capture-counterexample-current.txt](capture-counterexample-current.txt) |
| 真实 DedicatedServer 快照回放 | 4096 段失败；8192 段保留 5373 段并逐格核对成功 | [capture-real-snapshot-current.txt](capture-real-snapshot-current.txt) |

旧反例四个文件与本地稀疏基线逐字节一致，SHA256 保存在 [capture-baseline-sha256.txt](capture-baseline-sha256.txt)。反例保持相同方块/空气，仅改变上方曝光与邻接灯光；旧采集把两份结果视为相同，V2 正确保留差异。并非用不存在的新 API 的编译错误冒充旧版缺陷。

真实世界补充：来源分支启动官方 DedicatedServer，seed `848291` 的未加载区块 `(128,-128)` 正常异步生成后，旧容量反复无法发布。精确导出 61 个 BlockState、所有高度的状态、群系 tint 与中心/四邻原始天空/方块光层。只改 `MAX_SPANS` 的受控回放中，4096 上限即使归一化六邻不透明内部后仍需 4357 段、单柱最多 29 段，故失败；8192 上限输出 5373 段、54 个有效材质、89,570 B，逐格验证 33,659 个占用格、64,645 个空气/无几何格全部保留，`normalized=0`。这证明修复没有靠删空气或抹外露材质通过。容量反例见 [capture-real-snapshot-previous.txt](capture-real-snapshot-previous.txt)；精确压缩 fixture 已作为可文本传输的 Base64 存入 `tools/ai/farmesh_v2_capture/fixtures/`，解码后仅 12,600 B。

来源负责人随后重跑真实 DedicatedServer 的生成→FULL→采集→发布链路，得到相同 5373 段/54 材质/89,570 B，其中 321 段树木，`lightCorrect=true`、`ticking=false`。4 次 copy 尝试中 3 次超时整份丢弃，成功一次 1.464 ms，冷启动最慢 4.315 ms；deadline 是分段协作检查，不能宣传为每次严格小于 2 ms。释放/取消后各自 ticket 与 active 均为 0。该测试实际 MC 为 1.20.1、生产 producer，订阅入口为夹具；Forge 和战区 Mixin 未加载，也没有客户端画面验证。完整来源链路及测试边界由来源证据记录，不能把离线回放或原版服务端运行记为整合包验收。

当前源码与测试 SHA256 见 [capture-source-sha256.txt](capture-source-sha256.txt)，官方 MC jar 见 [capture-runtime-sha256.txt](capture-runtime-sha256.txt)。编译记录见 [capture-compile.txt](capture-compile.txt)。测试曾因重复使用上一次故意损坏的缓存目录产生误报，已改为每次独立临时子目录；生产缓存实现未因这个测试问题改写。

### 有界性能观察

同一主机、官方 MC palette、确定性人工光梯度，worker `build`：

| 384 高度场景 | spans | body | median | p95 |
|---|---:|---:|---:|---:|
| 1.2% 矿脉、洞穴、房屋、树冠 | 2482 | 40,335 B | 2.602 ms | 13.869 ms |
| 5.5% 矿脉、洞穴、房屋、树冠 | 4981 | 80,319 B | 2.356 ms | 2.723 ms |

`DataLayer.copy` 光存储微基准涵盖中心+四邻、天空+方块两层：

| 数量 | 光层分布 | 分配 | median | p95 |
|---|---|---:|---:|---:|
| 5×26 sections×2 | 每层仅三节非均匀 | 69,329 B | 0.022 ms | 0.037 ms |
| 5×26 sections×2 | 全部非均匀 | 544,048 B | 0.034 ms | 0.087 ms |
| 5×258 sections×2 | 最大高度全部非均匀 | 5,397,488 B | 0.400 ms | 13.827 ms |

最大高度尾延迟包含此主机的分配/GC，并不是每 tick 的承诺。光存储微基准没有包含 LightEngine 查询、高度图/tint 采样，也没有测 Forge ServerLevel 的整份 copy；旧 24 节 palette 复制另测约 0.017 ms median。生成中的完整区块、真实 tick 成本、GC、BSL 画面、实机 TPS/FPS 与 DH/Voxy 对比仍须整包环境验证。

## 重跑

```bash
python tools/ai/farmesh_v2_capture/run_checks.py --runtime /path/to/official-mc-runtime --output /tmp/farmesh-v2-capture
python tools/ai/farmesh_v2_capture/run_baseline_counterexample.py --baseline /path/to/previous-source --runtime /path/to/official-mc-runtime --output /tmp/farmesh-v2-baseline
python tools/ai/farmesh_objects_capture/run_capture_checks.py --runtime /path/to/official-mc-runtime --output /tmp/farmesh-v2-legacy
python tools/ai/farmesh_v2_capture/run_snapshot_replay.py --runtime /path/to/official-mc-runtime --snapshot tools/ai/farmesh_v2_capture/fixtures/vanilla-seed848291-c128-z-128.fsn.gz.b64 --output /tmp/farmesh-v2-real-replay
```

runtime 需提供实际官方映射 jar 及其依赖的 `classpath.txt`。主机使用 `javac -source 17 -target 17`；不把此局部编译记为 Forge `reobfJar`/sealCores/整合包构建通过。
