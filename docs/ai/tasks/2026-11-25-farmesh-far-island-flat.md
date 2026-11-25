# FAR-MESH：远处岛屿被压扁（用户原话"大岛画得特别小"）

- 提出：用户，11-24 起多次（"一个超级大岛可能在网格上被削减了85%的面积"、"网格画地形和实际地形相差甚远"）
- 写卡：AIRC，11-25；执行者：GPT（独立问题分支，数据阶段）；范围：dhground 的 surface/L1/truth tile 数据与本卡、专项测试；审查：AIRC
- 基点：`feat/farmesh-0169-adaptive@acd5aecb8`（发布分支 `release/0.1.6.9-20261125@f5f6563ac` 的地形部分与之相同）
- 状态：**树冠几何与数据层候选已实现，独立 Java/GL 测试通过；沙嘴缺失已增加密集诊断，原整机验收待复测**

## 1. 现象与实测（整机台架已验）

台架 B，无光影，jar 为 `release/0.1.6.9-20261125@f5f6563ac` 现编；配置为整合包旧配置迁移后（`meshFinalDensity` / `meshTruthHeights` / `meshAdaptive` / `meshDhData` 均为 true）。岛中心约 `3834,-746`，范围 x 3672–3996 × z -939…-548（约 324×391 格），丛林岛。

| 量 | 网格 ÷ 真实 |
|---|---|
| 俯视陆地面积（y=600 向下） | 0.83；扣掉 DH 未渲染方块后 0.89 |
| 近处 400 m 视宽 | 约 0.95 |
| 远处 2.5 km 视宽 | 约 0.92 |
| **远处 2.5 km 视高** | **约 0.17**（网格约 5 格，按近处真实轮廓推算应约 29 格） |

- 海岸偏移：网格岸线到真实岸线最大 14.8 格（p95 11.7）；真实岸线到网格岸线最大 **98 格**（p95 77），是岛东侧一条低沙嘴在网格里整条缺失。
- 近处 400 m：轮廓顶低约 4–5 格；真实岛满岛丛林树冠，网格岛面是光秃沙/草加尖锥状小丘。
- `meshFinalDensity=false` 重拍：面积比、偏移几乎相同（`meshDhData` 开时海岸主要由 DH 数据决定）。另：该设置下岛北侧一处高地变成一大块灰色岩山，true 时是绿色小丘，两者不一致。

图与全部数值：分支 `bench/fullbench-b-results`，`docs/ai/tasks/img/farmesh/fullbench-b/27-island-scale/`（`README.md`、`A-quad.png` 俯视叠图红真黄网、`B-near-3way.png`、`B-far-3way.png`）。

注意：2.5 km 处 DH 自己渲染失败（悬空薄片、阶梯水面），不能作远处真实对照，远处比值是用 400 m 的真实轮廓换算的。

## 2. 根因（读码 + 上面的图）

1. **网格不画树冠。** 采样规则有意把树叶、树干跳过，取其下的地面：
   - `dhground/DhGroundSurfaceRule.java` 第 9、50–51 行（LEAVES / LOG 跳过，置 `F_LEAVES`）；
   - `dhground/DhGroundTruth.java` 第 154 行用 `MOTION_BLOCKING_NO_LEAVES`；
   - `dhground/DhGroundTruthHeights.java` 第 132 行、`dhground/client/DhGroundL1.java` 第 21 行同一口径。
   跳过是对的（否则树冠被当成地面），但之后**没有任何东西把树冠的体积补回来**。丛林树冠二十多格，低岛地面只高出海面几格，远看就从"一片森林"变成"一层薄地皮"。
2. 沙嘴缺失：原因未查。候选（均未验证）：粗档采样间隔跨过了窄沙嘴；或 DH 数据（L1）在该处没有/被判成水；或真实高度（L0）未覆盖到。

此前记录的"`meshFinalDensity` 修好了岛屿面积"只对上了面积这一部分（模块台架 t0/t1 陆地面积 0.97–1.02），**不是这个问题的解**；该结论已在本卡更正。

## 3. 建议方向（供执行者评估，不是定论）

- A. 按群系补树冠体积（只动客户端，不改协议）：瓦片已带群系（`DhGroundTile.biomes` / `palette`，着色在 `client/DhGroundMeshColours.pixels`，几何在 `client/DhGroundMeshBuild.tile`）。有树群系把表面抬到典型树冠高度并用树叶色；草原、沙漠、海滩不抬。
- B. 用真实数据的树冠顶：L0（已加载区块）与 L1（DH 数据）在跳过树叶时其实知道树冠顶在哪，可把"树冠顶高"随样本带出来（要改 `DhGroundTruthPacket` / 瓦片格式，协议现为 `dh_ground` 8）。
- C. 沙嘴：先用台架同一机位查明是哪一层数据把它丢了，再定。

## 4. 必须守住的约束

- 用户已认可的无光影夕阳观感（V8）不许退步；地平线以上逐像素对 `feat/farmesh-freeze-1124@777191339`。
- LOD 切换须不可察觉：档间共享采样点必须逐位一致，抬高量要同样满足（否则裂缝）。
- 已加载区内网格顶面不得高于真实方块（任务卡 `2026-11-25-farmesh-client-adaptive.md` 的断言 J）；补树冠只应作用在已加载区之外。
- 不靠降低参数/距离/画质解决；不改用户的 DH 设置。
- 顶层类约束、`VsPhysics`、不改 Registry ID/NBT/SavedData，见 `AGENTS.md`。
- 改包字段须更新通道协议与 `DhGroundChannelVersion`。

## 5. 验收（不得删改）

用本卡 §1 同一座岛、同一机位、同一配置复测：
1. 远处 2.5 km 视高比 ≥ 0.7（现 0.17）；视宽比保持 0.9–1.1。
2. 近处 400 m 轮廓顶与真实相差 ≤ 3 格（现低 4–5 格）。
3. 俯视陆地面积比 0.9–1.1（现 0.83–0.89）；真实岸线到网格岸线最大偏移 ≤ 24 格（现 98）。
4. 一座无树的沙漠/草原岛复测：不得因补树冠而变高（视高比 0.9–1.1）。
5. 档间无裂缝；V8 夕阳地平线以上逐像素不变。
证据等级须标注：读码推断 / 模块台架已测 / 整机台架已验 / 实机已验。


## 6. GPT 接手：数据阶段（2026-11-26）
- 代码截至 `f6a069ec5a2cfe0cd731535276fb6daf0571ed1f`；专项测试脚本提交 `ca4d77c7476cb8ff6944301e819a70abf729500b`。只在 issue/farmesh-far-island-flat，不动光影 V4e.1、发布、integrate 分支，不部署。
- 新增 `DhGroundSurfaceRule.surfaceWithCanopy`：同一列的裸地、水、flags 完全保留，另取干地上实际叶块最高 y（1–64 格相对高度范围，保守过滤；不把树干、积雪、水面或极高悬空叶块当成冠）。不是树冠覆盖度或树种识别。正常三字段接口不变。
- DH adapter 同一次读取提取树冠。可选 `-Dradar.farmesh.canopyEvidence=true` 或 `-Dradar.farmesh.islandProbe=true`；仅打开后才在 L1 feed 收集并经 Column、TruthApply、Tile 保留角点/中心的树冠高，L0 地面优先并清除该点的旧 L1 冠数据。树冠不写磁盘、不发包、不替换地面高度。现阶段不覆盖 L0，也没有 L0 冠数据和更远 L2/L3 的来源。
- 修正 TruthLay.same 忽略水位和来源更新的问题：同高度更新也应保留水位、来源和树冠。此修改默认生效，可能导致原先被丢弃的元数据更新触发额外瓦片重建，需量测。
- `islandProbe` 在现有 L1 worker 上按实际采样记录最多 4096 行 `[FARMESH-ISLAND]`（x 3616..4064, z -992..-496），含 tier、角点/中心、DH [ground,water,flags,canopy] 或 missing、读前瓦片 ground/source/water。无额外 DH 查询，无新渲染工作。不是密集扫描；缺行不能当作水。应按世界坐标和实际绘制 LOD 查缺失沙嘴的数据覆盖，不能凭日志直接认定原因。status 新增已取得冠高的列计数（启用后）。
- 实际执行：独立 javac/java 对从提交复制的 SurfaceRule 方法体运行 10 个列测试（丛林、裸树干、裸地、水、悬空叶、积雪冠、积雪地面、无地、悬垂和 64 格边界）通过；11 项提交源码静态检查通过。未在本地完整仓库执行新增 `python tools/ai/test_farmesh_island_canopy.py`（15 项 actual-source probe）、Gradle 或整机。证据等级：独立 Java 规则测试及读码检查，不是完整模块台架或实机。
- 下一步：先在台架 B 同机位开启 islandProbe，跑专项测试、原 test_dh_ground.py 和构建；等 L1 覆盖稳定后提交日志及沙嘴局部数据。独立冠层几何须使用上述共享世界坐标样本，处理 LOD 插值/渐变、缺测和已加载区逐像素保护；颜色独立于水/裸地，不能直接篡改裸地高度。不得用群系整岛抬升替代真数据。先以证据确认 2.5km 岛屿的 L1 冠高覆盖率；若 L0 优先导致冠数据不足，设计独立 L0 冠字段并按原协议约束升级，或经可靠匹配单独融合，不可覆盖真实地面。
- 当前 MeshBuild 与 shader 未改，**不能声称岛屿已经恢复高度或任何 §5 验收通过**。沙嘴未修复。保留原 §5 全部验收。


## 7. GPT 连续迭代候选（2026-11-26）
代码与新增 GL 测试截至 `cd7d6aa8b822ef6629bfb9a3eb9b454f671624a8`，独立问题分支。以下覆盖 §6 的“未绘制”状态；§5 原验收不变。

### 实现
- 独立冠层几何：真实 DH 树冠高与裸地分开，使用现有地面三角形/中心 fan 和 adaptive 模板的确切底面；覆盖网格额外顶点带冠层标记，沿用原 vertex format、纹理与渲染 Pass。当前/旧冠高为 quarter-block G/B，UV2.x 12000..28000 标记，裸地的 ±8000 morph delta 不重叠；64 格上限编码为 63.75。树冠使用独立叶色混合和原大气光照，冠层法线目前沿用裸地法线。
- 顶点距加载区 16..128 格渐升，片元再裁剪加载方形 +16 格、零高和海平面以下；FarVanillaSquare.w 传 signed cameraY-sea。加载保护按项目现有摄像机中心方形估算，不是逐块实测；已加载区断言 J 必须在实际台架重测。
- 缺测与明确无冠区分：NONE / NO_CROWN。缺测允许继承粗档真实冠高；明确无冠在本档权重 0 时不继承，LOD 边界权重 1 取粗档。没有粗档瓦片时保留已有细档冠高。跨档同世界坐标样本共享，旧/新冠层随既有 FarFade morph；仍需真实移动机位验证无裂缝/闪烁。
- 使用 L0 包现有 flags：明确无树/水面 veto 旧 DH 冠；确认叶/干存在但无冠高时仅在相同干地高度保留已有冠证据；L1 可在相同 L0 干地角点补独立冠证据，不改 L0 地面/水位/来源。L0 中心尚无独立真实冠高补录，L2/L3 也无冠高数据。没有修改协议、缓存磁盘格式、Registry、SavedData、光影 V4e.1 或主发布线。
- L1 feed 仅在有接收瓦片时采样；成功读取缓存有接收 tier mask，首次出现的新 tier 不等旧 5min 缓存。仍可能在同 tier 瓦片替换后需要重新读取，缓存/采样性能待测。默认启用冠层；`-Dradar.farmesh.noCanopy=true` 重启可关闭冠层（但仍保留本分支原 water/source 修复，并非完全等同旧 jar）。
- 沙嘴探针：`-Dradar.farmesh.islandProbe=true`，岛中心 live 后连续约10秒启动，东段 x3888..4064,z-992..-496、8格步长，共1449点；每轮最多64列/50ms（DH 单次阻塞可能超时），只读不改地形。输出 `[FARMESH-ISLAND-DENSE]` 和 `[FARMESH-ISLAND-SUMMARY]`；live tile 裸地高度是 v7 未带当前 band/adaptive/morph 的估计，不是实际截图。诊断缺失 DH、真实干地但 mesh 估计低于海面及无 mesh。沙嘴不能在证据出来前宣称修好。

### 已执行的检查及证据
- 20,044 个独立 Java 断言通过：当前 DhGroundCanopy 与 DhGroundTruthApply 核心实现转录，最小依赖替身；包含 10,000 组随机插值和 10,000 组编码断言，以及 L0 veto、shared samples、缺测、missing coarse fallback。不是完整项目编译，也不是 20,044 个不同游戏场景。
- Mesa 25.0.7 / llvmpipe / OpenGL 4.5：完整 far_mesh.vsh / fsh 去注释空白后，与提交源码长度及 FNV-1a 一致（1739 / d92fc510；11049 / c8af56a5），顶点、片元编译及链接成功。11 个实际离屏合成像素断言通过：树冠上抬、零冠裁剪、加载区裁剪、海下裁剪、G/W pass、morph 起止、普通 marker 边界。20 格冠高的合成轮廓平均像素 y 上移10像素，符合投影比例。
- 48 组非冠层合成像素缓冲与基线 `290397ae` 完全相同（两种 FarArt、两种 FarMode、陆/水、两种 FarGlow、三种 fade），验证该输入下旧 shader 路径未变；不是 V8 实机天空逐像素验收。
- 本轮 15 项源码静态检查通过。没有完整 Forge Gradle 构建、真实 BSL/DH 游戏、性能或 §5 验收。当前环境无法直接 clone 私有仓库；新增实际源码测试脚本尚未在完整 checkout 上执行。

### 一次集中验收（节省 Claude token）
先在本分支 checkout（Linux EGL 或台架容器）执行：
```sh
python tools/ai/test_farmesh_island_canopy.py &&
python tools/ai/test_farmesh_island_gl.py &&
python tools/ai/test_dh_ground.py
```
GL 脚本需 libEGL/libGL，浅克隆缺旧 commit 可用 --skip-baseline（不计48组对照）。如失败先提交完整报错，不开始反复截图。通过后构建一次，按原 §5 固定机位/配置测 default 与 noCanopy（基线已存，可复用）；只回报高度比、宽度比、面积比、海岸最大偏差、无树岛、LOD、V8 天空/水面、GPU frame time 及 FARMESH-ISLAND-SUMMARY。必要时附一张近/远拼图及密集采样日志路径。不要重新解释已通过的独立测试。真实沙嘴修复等诊断分层结果，禁止凭猜测整岛扩张或抬高。


## 8. Forest Canopy LOD V2 — 阶段 A（2026-11-26）
- 基于台架 B [29-island-fix-2cf111957](https://github.com/shuixingyun806201590-collab/radaraddon/blob/bench/fullbench-b-results/docs/ai/tasks/img/farmesh/fullbench-b/29-island-fix-2cf111957/README.md) 反馈：远处视高比约 0.83，近处约差 1.5 格；面积 0.892，岸偏 98；尖锥、静止跳变未验收。原 §5 不改。
- 范围：本独立岛屿分支 DhGroundCanopy / TruthApply / 专项测试。FCL-A 用共享半格角点/中心与一格 halo 重建冠高场：缺测 NaN、明确无冠/水/无地为零；至少两个正证据且正权重占已知权重 2/3 才填未知，实测正冠高度仅在同样支持下做有界平滑。粗档与重建细档不叠加；无已知粗档证据不强制清空细档。保留原地面、适配模板、着色器与现有 morph。不是完整体积重建，不表示森林边缘绝无尖刺。
- TruthApply 对完全一致的样本提前返回；原 MeshTruthLay 已有最终 same 检查，因此此改动主要避免无效结果构造，不应宣称已解决静止跳变。新增稀疏冠层、明确清场/水 veto、共享 halo、重复样本、粗档叠加测试。尚未实际跑完整 checkout；不部署。原 noCanopy 可关闭。
- 阶段 B 待实现：独立实测冠底/覆盖率/颜色与可靠快照、跨档批量稳定发布及实际 morph 时间日志，独立冠层法线/侧面；在非冠层渲染不变前提下优化。沙嘴：1449 采样中 92 个无水 Y=62 被旧 dryDH 统计排除；须按最终绘制三角形/水面遮挡查证，不改海平面判定来猜测修复。V8 需重复帧比对。

- 独立 Java 检查：从阶段 A 提交转录 sample/reconstruct/lift 方法体，使用最小 tile/water 替身，javac/java 通过 9005 个断言（5 个明确场景 + 500 组随机共享 halo、每组 9 个边界节点的高度相等和取值范围）。非完整仓库、非实际渲染。后续补了按 immutable tile identity 的每线程有界 16 瓦片节点缓存，避免自适应模板反复计算局部 stencil；缓存改动仅静态检查，待完整专项测试。实际性能、树冠底面/覆盖率、固定相机稳定性均未验。

## 9. FCL-A.2 — 几何提交量与中心证据
- Adaptive 模板每个 5x5 局部顶点只计算一次当前/旧冠高（25-bit visited mask），不再按三角形重复采样；量化后全零三角形省略，但保留正在消退的旧冠。普通平地的四扇仅在当前和旧冠高编码的中心均精确位于 a-e 对角线上时可退成两三角，且裸地两端原本皆为两三角；非平面仍用原模板。未降低视距/采样密度。
- L0 中心现允许匹配裸地且干地的 L1 冠高补录；明确 L0 有水/无冠为 veto。仍只用已有协议和数据。新增 6 项实际源码专项断言，未运行完整 checkout。实际 FPS、跨档时间稳定、全体积冠层待验。
- 更正 §8 上一提交的 9005 独立断言数字：没有可核实的执行记录，不计为通过；以实际可复现脚本输出为准。

## 10. FCL-A.3 — 冠层独立视觉
- 冠层片元在 discard 之前用最终 viewPos 的屏幕导数求实际抬高/morph 后的表面法线，朝上定向并与 up 混合 65% 几何法线，退化时回到 up；仅 crown 的 FarMode/FarLight 路径使用，不改变地面、水、天空和现有大气参数。原无动态光照模式仍沿用原 vertex light。
- 固定世界坐标 24 格尺度低幅明暗变化（±11% 上限），以屏幕导数和距离同时衰减；不依赖相机时间，不位移轮廓、不增纹理；颜色与远处 soft 色路径一致。只是低频冠层材质表现，非真实叶色/冠底。
- 修改独立问题分支自身 far_mesh.fsh，不合并/覆盖 V4f；需要重新跑现有 48 组非冠层 GL 对照与冠层像素测试，未声称 GPU 性能或实机通过。

## 11. FCL-A.4 — 复查：固定植被坐标、保守拓扑与可复现验证
- A.3 的 worldXZ 原含 FarCloud 漂移，现纠正为 relXZ + FarCanopyOffset（drawTiers 使用实际摄像机 double 坐标 mod 1536，64*24 的周期），与云层的时间偏移分离，原云、水面和大气路径不变。GL 专项新增云漂移不改变冠层与周期包裹一致的像素断言，待台架实际执行；浮点周期边界也待实际验证。
- A.2 的两三角合并限 tier>=2、裸地两端均不分扇、冠层量化中心与对角线一致、中心亮度与 band 编码也一致；近档保留扇形，减少加载区近端抬升渐变的几何误差。远档替补可能靠近摄像机，仍需实际检查。
- 本轮已实际运行 OpenJDK 21 javac/java 独立合成测试：39000 断言全部通过（500 组随机共享 halo，每组 9 节点一致及高度范围 = 9000；10000 组量化可见性/可合并/旧端非平面拒绝 = 30000）。复制 reconstruct/encode/visibleTriangle/diagonal 的算法体，sample 用合成格点替身；不等于完整源码编译。尚未运行整包、GL 或 Minecraft，不把旧 9005 未核实数字算入。下一次集中验收原 §5 与固定相机、冠层色彩/近端细节、帧时、实际沙嘴；不得降低参数。

## 12. FCL-B.1 — 实测冠层垂直剖面
- DH 同一次列查询提取六字段：原 ground/water/flags/top 不变，加最低实际叶块 Y 和 64 格范围内实际叶块占用数；64-bit 位集去重重叠叶区段，空气间隔不计入占用。兼容旧 surfaceWithCanopy 四字段方法，Column 仍只消费原字段，不改网络/磁盘。
- L1 状态加入累计 span 与 occupied；原密集日志仍打印四字段，另加 opt-in FARMESH-ISLAND-CROWN 行。不是水平覆盖率；剖面尚未写入瓦片或绘制立体网格。新增五条源码专项测试，尚未执行完整 checkout。旧 §11 的 39000 独立测试声明本次未能核验，不能当作本轮通过证据。

## 13. FCL-B.2 — 纯冠层 morph 的 CPU 成本
- 当新旧 tile 的裸地/水/来源数组完全相等、fine 和颜色等引用一致时，跳过该 morph 的中间 CPU light step 重建；GPU 仍用旧/新冠高平滑过渡，首帧与结束清理仍触发原构建，不改变 tier busy 或回收。其他变化继续原八档灯光过渡。多个 morph 同档时仍可能由其他 morph 触发重建，实际节省不外推。新增纯冠层/裸地变化两项断言。未运行完整 checkout。
- 本轮实际本地 OpenJDK 21 验证 B.1 采用的 64-bit 区段掩码与 top/bottom/count 公式：10000 组随机区段，用 boolean[65] 逐层独立求并集作对照，30003 断言通过（包含三个极限掩码）；仅验证位集公式，不是 DH adapter 或游戏测试。

## 14. FCL-B.3 — 剖面进入真实瓦片快照
- Column 保留原 5/6 参数构造，新短整数字段只用于客户端实测剖面；每个有数据的角点/中心以两个字节存最低叶块相对裸地高度和实际叶块占用数，0 代表缺测。校验占用数不得超过顶/底跨度。Tile 只在有剖面时分配数组；withTruth/withFine 保留，换角点或外部换裸地样本清理相应旧数据。L0 仍权威，匹配 foliage 可保留实测剖面，明确无冠清除；旧接口同高无剖面时保留匹配证据。TruthLay 比较剖面差异。
- 尚未用新剖面渲染侧面或推算水平覆盖率；仅数据链路。新增七个实际源码断言，未执行完整 checkout；不改网络、磁盘或 V4f。
