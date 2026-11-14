# GT-1 巨型履带（模块化：玩家摆部件，自动识别连上履带）

- 状态：做完（`feat/track-bigend`，叠在 IB-1 上），未合整合线；编译通过（全源码 javac，新 / 改文件 0 错），运行待验
- 来源：用户 11-12「还需要做一个更大的巨型履带，类似德国煤矿挖掘机」→ 看过第一版（整格装饰）后改为
  「不建议做其他装饰，玩家自己放主动轮、诱导轮、负重轮、悬挂方块，最后自动识别，履带自动连上」；选项：部件全部多方块、
  同一竖直面内随便摆、固定 4 格宽、必须有悬挂才成形、一个物品放下就占满（挖一块整个部件掉回一个物品）、极慢 / 极重 / 承载极大；
  看 3D 后「负重轮太丑」→ 改成每侧一对窄轮（共 4 片：深色轮缘 + 浅色轮盘 + 8 颗螺栓 + 轮毂 / 轮毂盖）
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 一致性测试 + 先给用户看 3D
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT（只新增 4 个方块 / 物品 ID `track_giant_{sprocket,idler,road,suspension}`、3 个方块实体
  `track_giant_{sprocket,road,part}`、方块状态 `facing` + `part`）；已有履带排逐位不变

## 1 部件（都 4 格宽；z 沿履带、y 向上；16 px = 1 格；art/track/giant.py）
| 部件 | 方块 / 方块实体 | 占格（长 × 高 × 宽） | 画法 |
|---|---|---|---|
| 主动轮 | `GiantKineticPartBlock` / `GiantSprocketBlockEntity`（轴线两头各一个，c 0 = 主块） | 3 × 3 × 4 | 履带中线半径 22，两片 18 齿齿圈 + 中间鼓 + 两头轮毂 |
| 诱导轮 | `GiantPartBlock` / `GiantPartBlockEntity` | 3 × 3 × 4 | 同大，两片光轮盘（减重孔）+ 中间鼓 |
| 负重轮 | `GiantKineticPartBlock` / `GiantRoadBlockEntity`（物理车轮） | 2 × 2 × 4 | 每侧一对窄轮，中间让导向齿；履带外表面到部件底 |
| 悬挂 | `GiantPartBlock` / `GiantPartBlockEntity` | 2 × 1 × 4 | 每只负重轮正上方；两头液压缸（静）+ 活塞杆 / 弹簧 / 轴端座（随负重轮上下）+ 顶横梁 |
履带板：宽 62、节距 8、厚 4。放置：点的那格 = 根格（part 0），沿玩家朝向往前、往上、往右铺开；放不下 → 动作栏提示；拆一格整件拆、根格掉一个物品（同 `LandingLensBlock`）。
整块不可见（RenderShape.INVISIBLE），由根格方块实体画（`client/GiantTrackRenderer` 读 `assets/radaraddon/giant_track/*.json`，不放 models/：
1.20 会把 models/ 下所有 json 当方块模型读）。
贴图（用户「贴图还需要添加一点像素阴影」）：网格是四边形 + 逐顶点 uv（`giant.py bake`，1 贴图像素 = 1 模型 px）——轮面（多边形柱端面）各块
**按位置**贴同一张圆图（外圈上亮下暗 + 噪点，叠在同一平面上取同一像素，不闪不出线）；普通方块面 MC 斜面阴影（上 / 左亮、下 / 右暗）+ 噪点；
轮缘 / 胎面噪点。贴图集 `textures/block/giant_track.png` 256 × 128。

## 2 识别（`GiantScan`，主动轮主块每秒看 `GiantParts.EPOCH`，变了重扫，另 10 s 兜底）
沿主动轮的履带方向前后各 64 格、上下 12 格，只看主动轮那 4 格宽最边上一列（只读已加载区块），收同一 4 格宽、同轴向的部件：
主动轮一头、离它最近的诱导轮另一头（`dir` = 诱导轮 → 主动轮）；两头之间只能是负重轮 / 悬挂（夹着别的主动轮 / 诱导轮 = 不成形），
至少一只负重轮，每只负重轮正上方必须有悬挂（同一段、底贴负重轮顶）；高低远近随便。结果 `GiantLayout`（NBT 同步客户端）。

## 3 物理（`WheelKind.TRACK_GIANT`，算履带：两侧转速差转弯、侧向抓地 0.6、变速箱牵引）
- 每只负重轮一个车轮：接地半径 1 格、行程 0.5 m、sag 0.35、阻尼 0.45 / 0.85；挂点 = 部件中心（`anchorShip` 覆盖），条带两侧各 1.9 格。
- 极慢：256 RPM = 1.5 m/s（重型 14.9）；同功率牵引力按顶速反比 → 极大（`TrackGearbox`）；承载按静载自动（弹簧 = 静载 / (sag × 行程)）。
- 极重：VS 方块质量每格 1500 kg（悬挂 1000）。
- 驱动：负重轮转速取主动轮主块（`WheelBlockEntityBase.driveRpm` 钩子），车头 = 朝诱导轮（`wheelFacing` 钩子）；主动轮两头接 Create 轴（互传比 1），
  应力 = 各负重轮应力之和记在主块（`stressNow`）。没成形的负重轮只承重不驱动。
- CBC 炮弹不打碎（`MixinPartialBlockDamageManager` 按注册名前缀 `track_giant_`）。

## 4 环带
`TrackLoop.ofCircles`（诱导轮、负重轮……、主动轮按 z 排好；= geometry.loop），负重轮按物理减震上下（`compNow − 静载`），客户端按负重轮滚动线速度积分行驶距离。

## 5 验证
- `tools/ai/test_track_giant.py`：4 种摆法 × 6 组负重轮高低，`TrackLoop.ofCircles` = `geometry.loop`（环长 + 64 点）；常量；资源 / 语言 / 注册。
- 运行待验：拿物品放下 / 放不下提示 / 拆一块整件掉一个；摆一条（诱导轮 + 4 负重轮 + 4 悬挂 + 主动轮）看履带自动连上、少一个悬挂不连；
  主动轮任一头接轴开走（极慢、很有劲）、两侧差速转向；履带板转动方向、负重轮上下；VS 船上质量。
