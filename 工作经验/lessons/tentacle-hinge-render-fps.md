# 触手激活后掉帧：铰链逐帧逐 quad 重发顶点

- 状态：已验证（容器真游戏 Forge 47.2.0 + Create 0.5.1.j + VS 2.3.0-beta.10，llvmpipe；用户实机帧数待验）｜2026-11-23
- 适用范围：`limb/art/LimbHingeRender`（腿、触手的铰链都走它）；客户端渲染线程
- 检索词：掉帧 激活后 触手 铰链 帧时 CranePartRenderer LimbHingeRender ResourceLocation BufferBuilder
- 来源：`feat/limb-ik2`@317929ff；任务卡 [LIMB-IK2](../../docs/ai/tasks/2026-11-23-limb-ik2-p0.md)；容器场景 P（`tools/ai/limb/realgame`，`LIMB_SCENES=P`）

## 事实与根因
- 场景 P：4 条 22 关节触手。未组装 70 ms/帧，组装后 184 ms/帧（同一镜位、同一轮）。spark（`--thread *`）：渲染线程 62% 在 `CranePartRenderer.render`，其中 70% 在 `LimbHingeRender.draw`。
- 每个铰链约 135 个盒子、~800 quad；88 个铰链每帧约 28 万顶点。旧代码每个 quad `new ResourceLocation` + `atlas.getSprite`，每个顶点 `LimbHingePose.apply` 分配 `double[]`，再走 `vertex(Matrix4f)`/`normal(Matrix3f)` 链式调用。不是网络包（`LimbJointsPacket` 每 tick 每触手一个，体积小）、不是光照体积（`CranePartLighter` 约 1.4%）。

## 修复与无效尝试
- `LimbHingeBaked`：每次资源重载（`LimbHingeArt.generation` + 方块图集 `TextureStitchEvent.Post`）把每个部件的 quad 烘焙成 float 数组（角点、法线、已解析的图集 UV）；绘制时每个部件算一次 `pose × m`、`normal × rot(m)`，走 14 参数单调用顶点（BufferBuilder 对 entity 格式的快路径）。顶点、UV、光照、法线与旧路径相同（旧路径法线本就未归一化，保持一致）。
- 结果：4×22 激活后 184 → 115 ms/帧（激活增量 114 → 45 ms）；铰链 Java CPU 约 64 → 9 ms/帧。余下增量主要是软件 GL 光栅化这些三角形（真显卡上很小）以及 Create 每个结构 `renderFromEntity` 里的 `endBatch()`（Create 自身行为，未改）。1 条触手在容器噪声内（±10 ms）。
- 不采用：降低铰链面数、距离剔除、限帧（用户明确不许以降画质掩盖）；改用 `entityCutout`（会背面剔除，可能改变外观）。GPU 常驻 VBO 方案因每腿光照不同、着色器顶点属性需改，暂不做。

## 下次如何验证
1. 按 `tools/ai/limb/realgame/README.md` 搭台，`LIMB_SCENES=P P_COUNT=4` 跑一轮；看 `limb-test.log` 的 `P frames` 三行。
2. 启动参数加 `-Dlimb.spark=true`（`mods/` 放 spark 1.10.53），`python3 tools/ai/spark_report.py <profile> radaraddon "Render thread"`，`LimbHingeRender.draw` 应远小于 `ContraptionEntityRenderer.render`。
3. 用户实机：同一存档、同一镜位，F3 帧数对比激活前后；光影下 Flywheel 走批处理，CPU 压力更接近容器。

## 定位入口
`limb/art/LimbHingeBaked.java`、`LimbHingeRender#draw`、`LimbHingeArt#generation`。
