# ECS-UI 防御控制台武器部署图 + IFF-1b 陆基对机 IFF + 近防炮假弹/对机伤害

- 状态：待审
- 来源：用户 11-04（续 [IFF-1](2026-11-04-iff1-intercept-friendly.md)）：陆基近防炮 IFF；`radaraddon:missile_warning` 体验/美术（武器格放物品图标、像船体设计俯视图显示武器位置与射界、拦截优先级）；近防炮开火改 CBC 机炮弹式假渲染（非实体、少量散布、约 3200 发/分）；提高对 VS AI 飞机伤害；用户否掉部署图第一版画法后重画。
- 执行：Claude（IFF-1 会话）；准入：推送 GitHub；本容器无 gradle/MC，不能编译/进游戏
- 审查：非执行会话，按 [REVIEW](../REVIEW.md)
- 基线：`fix/iff-intercept@f3c35dcd`（IFF-1 之上）｜分支：`fix/iff-intercept`
- 部署：本卡不部署
- 不许碰：Registry ID、SavedData、主通道协议；`rememberLaunchContext`

## 1 玩家可见结果
- 武器页：左列武器格带该方块的物品图标（取客户端方块，取不到用同族默认）；右侧部署图：
  - 「舰体」档：沿船体轴线横放的本舰俯视设计图（逐像素光栅、四档甲板高度、外轮廓与上层建筑等高线、阴影），武器为编号圆徽章＋图标；炮外环红段=低空被本舰上层建筑遮挡的方位；白线=炮口朝向；虚线=正在打的目标；方块数字=拦截优先级（威胁值高→低，同值先到先排）。同族挨得太近合并为「×n」。
  - 「射界」档：北向上，点防御层（垂发/近防/武器站）覆盖层数绿底、低空遮挡盲区红扇区、射程/近界圈。
  - 悬停武器格或点徽章高亮该武器并显示射程、弹量、遮挡角度。陆基台显示「陆基阵地」（无船体）。
- 威胁梯行首加 `#n` 拦截优先级。
- 近防炮开火：炮塔本地坐标画发光弹迹（3200 发/分、σ≈0.26° 散布、到目标距离为止），随船变换；去掉旧的暴击粒子（旧粒子按方块坐标生成，在船上落到船坞远坐标）。
- 近防炮命中 TAOV AI 飞机：血条比例 1.2%→3%，机体方块破坏 12→20（`CombatRangeConfig.CIWS_AIR_HP_SHARE/CIWS_AIR_CELL_DAMAGE`）。
- 陆基近防炮 / 陆基 ECS 不再对同 IFF 码的 AI 飞机交战（IFF-1b，码 0 不匹配）。

### 续 2（用户 11-04 追加）
- AI 近防炮也改用同一套假弹渲染（`client/CiwsRounds` 共用；`CiwsTurretAnim` 加假弹状态/目标距离接口；`AiCiwsBlockEntity` 更新标签同步 `TgtD`，不存档）。
- 准则页新选项「近防打未知VS」（默认关）：开启后该台 ECS 管辖的近防炮也打**非 TAOV AI** 的 VS 船体（玩家船、无人机等）。不打：本舰、贴着本舰的船体（4 格内，防打到旋翼/炮塔子船体与靠泊小艇）、同 IFF 码（码 0 不算）、登记/TAOV 盟友、最大尺寸 <1.5 格的碎块。离地 ≥6 格按飞机算命中率。规则在纯类 `aps/CiwsUnknownVsRule`。
  - 存储：控制台可选 NBT 键 `EngageUnknownVs`（只在开启时写，旧档读到为关）。下发：ECS 每拍 `CiwsGunControl.dispatch(..., unknown)`，炮上保持 60 tick 自动失效（控制台不再管这门炮即恢复只打 AI）。
  - 协议：ECS-2 通道 v2 再加：命令 op 12 `SET_UNKNOWN_VS`，帧尾 `vsFlags` 字节（1=打敌舰，2=打未知VS）。v2 尚未发布，不再升号。
  - 风险：未设 IFF 的友方玩家船会被打——界面写「开·非友即打」，开启时聊天栏提示。

## 2 事实
- 帧里武器已有相对控制台坐标/朝向/射程（`EcsShooterState`），缺船体外形 → 新增 `EcsHullPlan`。
- 近防炮无偏航限位（只有俯仰 −85..35），所以「射界」以本舰遮挡为主。
- `CiwsVsTargeting.snapshot` / `EcsAirContacts.hostileAircraft` 的 IFF 判断原在 `ownShipId != 0` 内。

## 3 设计
- `ecs2/EcsHullPlan`（record）：≤48×48 格高度图 + 摆放（角点、底面 oy、船体 X/Z 轴在世界 XZ 的投影）；`gridAt/heightAt` 逆变换。
- `ecs2/EcsHullScan`（服务端）：船坞 AABB 逐列自上而下找首个非空气，只读 `getChunkNow` 已加载区块，先 `isLiveLevel`；网格按船缓存 200 tick、列预算 24k；姿态每帧算；换维清缓存。只在有人开着控制台时调用。
- 协议：ECS-2 自有通道 `Ecs2Network.VERSION` 1→2，帧尾追加船体（cols/rows 字节 + 8 float + 高度字节）；解码校验 ≤48、cell>0、有限值。主通道不动。
- 客户端：`EcsDeployPlan`（画）、`EcsPlanProj`（可旋转投影）、`EcsWeaponIcons`（图标，2 s 缓存）；`MissileWarningScreen` 武器页分栏。
- `aps/CiwsTracerBurst`：纯状态假弹环形缓冲（无 MC 类型），渲染器按渲染时间推进；`CiwsBlockEntity` 更新标签加 `TgtD`（仅同步，不存档）。
- 明确不做：遮挡只算水平低空（炮可高仰角越过）。

## 4 验收（不许删改）
- `test_ecs2_screen.py` 86：真实界面经 AWT 夹具 4 尺寸×5 页不越界；驱逐舰夹具上遮挡（舰尾炮向艏被挡、向艉通畅；高于全部甲板的炮无遮挡）、网格逆变换、高度查询。预览 `docs/ai/assets/ecs/ecs2-weapons-1280.png`、`ecs2-weapons-range-1280.png`（夹具渲染，不是游戏截图，图标为占位）。
- `test_ecs2_net` 编解码 618（含 v2 船体往返、截断、超 48、零行拒绝）；通道对照段需旧提交，浅克隆跑不了（基线同样）。
- `test_ciws_tracers.py` 29（含未知VS规则 9 场景 6 变异体、AI 近防炮接线）：真实 `CiwsTracerBurst` 节奏 3200/分、散布 σ、止于目标、停火排空、暂停无积压、离屏后只出新弹、随炮管；7 变异体全杀；渲染/同步/伤害接线契约。
- `test_iff_intercept.py` 56：含 IFF-1b 对机代码检查与 2 个变异体。
- 回归：ecs2_core/boundary/e0/hud、ecs_screen/engage/inventory/radar、ciws_vs_damage、ai_aircraft_hp、campaign_ciws、own_ship_guard、launch_ctx_once、iff_registry、airborne_iff、ai_friendly_fire、ship_ai、munition_same_launcher 通过。`campaign_aa_damage` 基线即编译失败（无关）。

## 6 结果
编译待验、实机待验。游戏内看：
1. 船上 ECS 武器页：右侧船体俯视图是否与船吻合（若镜像/偏移，记下船朝向和截图）；武器徽章位置、图标是否对。
2. 舰尾近防炮外环红段是否朝向上层建筑；切「射界」看红扇区与绿底。
3. 近防炮开火：弹迹是否从炮口出、随炮塔转、在目标处收束、略有散布；船在航行/转向时弹迹是否跟船。
4. AI 飞机进近防炮 125 格内，约 2 秒内被打下（原约 4 秒）。
5. 陆基：地面搜索雷达设 1234，同码 AI 飞机（IffRegistry 有码）不被打。
6. AI 近防炮开火弹迹同样效果。
7. 准则页「近防打未知VS」开：玩家造的无码 VS 飞机/船进 125 格被近防炮打；设同码的不打；本舰旋翼/子船体不被打。关掉后约 3 秒恢复只打 AI。

## 7 风险
- 船体网格取船坞 AABB，含附属结构；超大船按列预算抽样，细节会粗。
- 甲板高度用船坞 Y，横摇纵倾大时投影略窄（保留投影缩放）。
- `TgtD` 只在开火同步节拍发；船坞远坐标方块实体若不同步（既有问题），客户端弹迹终点退回 200 格。
