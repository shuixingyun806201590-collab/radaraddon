# TK-015 船上效果跟船：船锚点（规则 1）与远射不同步加载（规则 2）

- 状态：规则已立，光矛是第一个用户（`fix/lance-ship-beam`）；其余效果待迁移｜首次：2026-11-06
- 关键词：光束跟不上 飞机 高速 消失 船坞坐标 渲染变换 renderTransform partialTick 世界坐标包 晚 2 tick 远处打不到 未加载区块 模拟距离 租约
- 牵涉模块：`vs2/ShipAnchor*`、`vs2/WorldShipRayClip.clipShips`、`cannon/lance/LanceShipBeam` `LanceReach`、`munition/terrain/AmmoChunkLeases`
- 相关：[TK-001](TK-001-vs-shipyard-blast.md)（船坞坐标）、[TK-009](TK-009-destruction-wedge.md)（等待有上限）、任务卡 [LANCE-1 §9](../../docs/ai/tasks/2026-11-06-lance1-light-lance.md)

## 规则 1：凡是从 VS 船上方块画出来的东西，都按“shipId + 船坞坐标”传，客户端每帧解析
- 服务端：`ShipAnchor.at(level, 存储坐标点)` → `ShipAnchorPoint`（shipId、船坞 xyz、仿真变换得到的世界兜底点；不在船上时 shipId=0、只有世界点）。
- 包里：`ShipAnchorCodec.write/read` 嵌入，格式为 varlong shipId + 世界 xyz，shipId≠0 时再加船坞 xyz。改这个格式 = 所有嵌它的通道一起升版本。
- 客户端：`ShipAnchor.renderTransform(level, shipId)` 取该船**渲染**变换（`VsPhysics.pointToWorld(..., true)` → `resolveShipTransform` 优先 renderTransform，已按本帧 partialTick 插值），`point.resolve(t)` 得本帧世界位置。船不在本机时用世界兜底点。
- 方向：再传一个“起点 + 1 格方向”的锚点，取两点之差（不要另传世界方向）。
- 声音、粒子：锚点每 tick 解析一次（跟随声挂 supplier）；光柱、辉光等每帧解析。

## 规则 2：伤害够得着，但绝不同步加载区块
- 船：整条射线上已加载的 VS 船都测（`WorldShipRayClip.clipShips`），船加载了，它的船坞数据就已加载，与中间的世界区块无关。测船的上限 = 已加载地形的第一个命中点，没有地形命中就到满射程。
- 地形：只读已加载区块；到第一个未加载区块就停住（`LanceReachKind.UNKNOWN_STOP`），**不当通透**。
- 远处地形：开火/充能期间沿射线对“未加载或已是本武器租的”区块列申请 `AmmoChunkLeases` 异步票（COLLISION，半径 1，每件武器 ≤24 列，每 10 tick 续一次并 `retain`）；停火 3 s 后 `release`。每次开火记一条日志 `[light-lance] … lease(s)`。租到并加载后，下一次射线自然变长。
- 禁止：任何 `getChunk`/`getBlockState` 落到未加载区块（`getChunkNow` 判空在前）。

## 无效试法
- 只把服务端世界点发得更勤（每 tick）：仍晚 1 tick 加网络延迟，10 格/tick 时仍落后 10 格以上。
- 客户端按两包外推：船转弯、加速时会甩出去；而且客户端本来就有该船的渲染变换。

## 回归
- `tools/ai/test_light_lance_ship.py`：船每 tick 平移 10 格并偏航 3°，画出的炮口 == 渲染变换后的船坞炮口（误差 0），旧路径落后 ≥10 格；300 格外、隔着未加载区块的船能打到；未加载地形不当通透；租约上限 24；变异与源码、协议契约检查。

## 待迁移（11-06 盘点，仍发世界坐标，见整合会话分发）
- CIWS / AI CIWS 开火声与炮口火花烟、舰炮开火 FX（`NavalGunFxPacket`）、RCWS 曳光起点与开火 FX、烟幕/干扰弹/舰空导弹/防空发射架开火 FX、目标指示器点线；`BeamPdBeams` 的舱盖、停火声用了原始船坞 BlockPos（另一个 bug）。
