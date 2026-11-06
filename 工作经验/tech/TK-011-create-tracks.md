# TK-011 用代码铺 Create / 气鸣铁道的轨道、车站和车挡

- 状态：已读源码，离线已用；游戏内未验｜首次：2026-11-03｜耗时：1 轮
- 关键词：`create:track` `railways:track_spruce` `TrackShape` `turn=true` `BezierConnection` `TrackBlockEntity` `TrackPropagator` `track_station` `TargetTrack` `TargetDirection` `railways:buffer` 曲线 坡道 车站绑定
- 牵涉模块：`campaign/rail`、`city/CityStation`、`CampaignRailBlocks`、`tools/ai/mc-render`
- 相关：卡 [RAIL-1](../../docs/ai/tasks/2026-11-03-rail1-station-seams.md)、[CITY-28 港口货运支线](../../docs/ai/tasks/2026-11-05-city28-port-rail.md)
- 依据：反编译整合包同版本的 jar（Create 0.5.1.j、Steam 'n' Rails 1.6.3）。全部是读代码得出的，没进游戏验证。

## 方块状态（`TrackBlock`、`TrackShape`）
- 属性有三个：
  - `shape`：XO 东西直轨、ZO 南北直轨、PD 西北—东南斜轨、ND 东北—西南斜轨、AN/AS/AE/AW 1:1 陡坡、CR_* 交叉、TN/TS/TE/TW 传送门；
  - `turn`：只有它会创建方块实体，曲线就挂在这个方块实体上；
  - `waterlogged`。
- 直轨每格一块 XO/ZO。斜轨是对角线上每一格都放 PD/ND，不是阶梯。
- 只有端点坐标重合才会连上。放下方块不会改邻居，也不会自动生成交叉。
- 不需要底下有支撑，只是不能直接叠在同一种轨道方块上。

## 曲线与坡道（`BezierConnection`、`TrackPlacement`）
- 构造参数：`BezierConnection(两端方块位置, 两端起点, 两端单位轴向（指向曲线内）, 法向 UP, primary, girder=false, 材质)`。
- 起点由 `getCurveStart` 决定：直轨是朝曲线那一面的中心，斜轨是那一角，y 等于方块的 y。
- 两端方块都要 `turn=true`：
  - 一端 `addConnection(bc)`，另一端 `addConnection(bc.secondary())`，两端都要加；
  - 再对两端调用 `tilt.tryApplySmoothing()`；
  - 两端之间的格子不放方块，Create 会自己铺看不见的 `fake_track`。
- 玩家铺轨时的限制，代码也照着守：
  - 两端距离 ≤ 32；
  - 每段只转 45° 或 90°；
  - 坡道两端必须是平的，同在一条线上，水平距离 ≥ `max(h<4 ? 4h : 3h, 6)`；
  - 斜向的坡只能用曲线做。
- 弯道的手柄长度：转角 a 时为 `r·4/3·tan(a/4)`。直线坡道是两端距离的 1/3（`determineHandles`）。
- S 弯（CITY-28，`TrackPlacement` 平行两端那一支）：
  - 两端轴向平行、横向错开 u；必须是平的（带坡是 `ascending_s_curve`）；
  - 两端曲线起点沿行进方向的距离 t ≥ 2u（u ≤ 1 时 ≥ 3），否则 `too_sharp`；
  - 手柄同直线坡道，两端距离的 1/3。

## 不加编译依赖写曲线（CITY-28，`CampaignRailBlocks.curve`）
- 曲线存在两端 `TrackBlockEntity` 的 `Connections` 列表里，每条：`Girder`、`Primary`、`Positions`（[本块 0,0,0；对端 − 本块]）、`Starts`（两端起点减本块）、`Axes`、`Normals`（各两个 `{V:[x,y,z]}`）、`Material`（可选 `Smoothing`）。键是对端位置。
- 一端写 primary，另一端写交换过的 secondary。存档 NBT 里有 `Connections` 才是 Create 的轨道方块实体。
- `validateConnections`（玩家放置、`accept` 时）会删掉对端不是轨道方块实体的连接：两端都放好了再写。
- `load` 只读进来，不进路网：写完两端各 `scheduleTick` 一次，`TrackBlock.tick` 调 `TrackPropagator.onRailAdded`。`fake_track` 由方块实体的 `lazyTick`（100 tick）补。

## 让火车能用
- 任何 flags 的 `setBlock` 都会走 `onPlace`，它排一个 tick，再由那个 tick 调 `TrackPropagator.onRailAdded`。
- `addConnection` 自己也会排 tick 并同步到客户端。
- 这些 tick 只在有实体加载的区块里跑。远处铺的轨道要等区块加载后才进路网，或者手动调 `onRailAdded`。
- 只能在真正的 `ServerLevel` 上做。`Create.RAILWAYS` 是全局的，世界生成阶段不会走 `onPlace`。

## 材质
- `TrackMaterial` 没有 `fromId`，可用的是 `TrackMaterial.ALL`、`deserialize`、`ITrackBlock#getMaterial()`。
- `create:track` 的材质是 `create:andesite`。
- `railways:track_<木种>` 的材质是 `railways:<木种>`。它们就是普通的 Create `TrackBlock`，用 Create 的方块实体、标准轨距。
- 曲线必须带上两端轨道的材质。
- 不加编译依赖：按注册名取方块。取不到时回退 `create:track`（`CityBlocks.fallback` 已经这么做了）。

## 车站与车挡
- **车站**（`create:track_station`）：在方块实体的 NBT 里写 `TargetTrack`（轨道相对车站的位置）和 `TargetDirection`，然后 load。
  - 它每 tick 都会重试，直到轨道进了路网，所以和轨道同一 tick 放没问题。
  - 每个车站的 `Id` 必须不同：存档时用 `saveWithoutMetadata` 留下它自己的 Id 再改。
  - 站名写在 `Migrate{Name, Assembling}` 里，由 `createEdgePoint` 读进去（这一点只读过代码）。
- **来车方向**：XO 上 `TargetDirection=true` 表示火车朝 −X 方向开进站，车身向 +X 方向延伸。
- **车挡**：`railways:buffer` 放在轨道正上方一格，`TargetTrack={0,-1,0}`，`facing` 朝来车方向。只起装饰作用，尽头不放车挡也照样能用。

## 不变量
- 曲线两端都要有连接（primary 和 secondary），两端都是 `turn=true`，轴向必须归一化，起点必须精确在方块网格上。
- 曲线里不能有横向转弯和坡度同时变化而两端法向不同的情况（`slope_turn`）。弯道本身保持平的。
- 轨道下面不能是下界传送门，否则 tick 时会被换成传送门轨道或者被拆掉。
- 车站和车挡不能指向交叉轨（CR_*）。
- 两条平行线中心距至少 4 格：轨道模型大约有 2.75 格宽。

## 离线渲染（`tools/ai/mc-render`）
- XO/ZO 是 JSON 模型，会超出方块边界，大约 2.75 格宽。斜轨、坡轨、枕木、钢轨段是 Forge OBJ，单位是方块，`flip_v`。
- 曲线只由 primary 那一端画：大约每 0.5 格放一根枕木和左右各一段钢轨，钢轨在中心线两侧 ±0.965 处。

## 回归保护
- `python tools/ai/rail_checks.py`：连通、45° 弯道、坡道合规、坡度 1/8、净空、托底、贴公路。
- `python tools/ai/city_checks.py`（`CityStationChecks`）：车站轨道完整、车挡、站台、出口在城边。
- `python tools/ai/city_checks.py`（`CityFreightChecks`）：港口支线从岔口走到车挡、每条曲线合 Create 规则、净空、绑定。
