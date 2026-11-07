# ALT-1 机载雷达对空高度增益（飞得高看得远，也更容易被看见）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：待审
- 来源：用户需求 11-06（整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 转派）
- 执行：Claude Opus 5.5 / 高（云会话）；允许替代：无
- 准入：能推送 GitHub；本机无 Gradle/MC，只 javac + 替身
- 审查：整合会话（Claude）；不是执行会话；专责验收：无
- 基线：origin/integrate-20261014@1a4e41e1 ｜分支名：feat/radar-alt-bonus
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查 工作经验/tech/INDEX.md，无雷达杂波/高度专卡（TK-007 为操作台架构，不涉及）
- 不许碰：地面/舰载搜索雷达、ECS、僚机、导引头 pitbull 查询的探测结果；Registry ID / NBT / 协议；8000 与天线 detectRange 上限

## 1 目标与玩家可见结果
机载雷达按本机高度对**空中目标**加探测距离：<300 m ×1.0；300 ×1.1；500 ×3.0；800 ×5.0；>800 ×5.0，点间线性。
平常 1200 m 发现的敌机，自己飞 500 m 时约 3600 m 发现。成对取大：max(f(本机高度), f(目标高度))，
低空敌机的机载雷达也能更远看到高空玩家。贴地飞仍然被地杂波/下视/地形遮蔽压住。

## 2 已证事实（文件:行号，基线 1a4e41e1）
- HUD ALT：`client/hmd/AirborneHmdHud.java` ownAlt = 雷达所在船 `getShipPos(ship).y`（不在船上用玩家 Y）− `RadarSeaMask.seaLevel(level, (玩家x, y, 玩家z))`。
- 机载探测走内核：`AirborneRadarBlockEntity.performScan` → `SensorScanOps.fillAirborneDwell` → `queryFrom(ctx)` → `RadarKernelWork.query`；
  STT 跟踪/kernelSees 走 `SensorScanOps.trackingQuery(ctx)`。雷达方程 `snrLin ∝ 1/R⁴`（RadarKernelWork 雷达方程行）。
- 杂波/遮蔽：逐面 `ridgeClarity < minClear` 直接剔除（地形遮蔽）；`lookDownCell` 门限 ×(1+3.2·cellClut)；阴影 ×1.8；CFAR ×(1+cfarK·cfar)；MTI。全是 SNR/门限乘法项。
- 硬上限：`R > q.maxRange` 跳过（RadarKernelWork:95）；q.maxRange = ctx.maxRange = AESA 8000 / 机械 min(8000, 天线 detectRange)（ScanContext forAirborne*）；HUD 最大量程 8000（HudRadarScope:75）；锁定 AESA 4500 / 机械 2700（AirborneRadarBlockEntity:173-174）。
- 内核共享：地面搜索/火控/ECS/僚机/导引头都调同一 RadarKernelWork；只有 forAirborne 是机载观测者。
- AI 机载对空搜索：`ai/acm/AcmRadar.tickVirtual`（无真雷达方块的 ACM 飞机虚拟鼻雷达，距离模型 `AcmRadarModel.detectRange`，MAX_RANGE 3500，干扰烧穿 600）。有真雷达方块的 ACM 飞机走上面的机载内核（自动获得增益）。
- 空中判定：`AirTargetRule.AIR_CLEARANCE = 6`（船底离地/海面 > 6 格）；内核只读快照，不能调 AirTargetCheck（读活世界）。
- 内核封存：`RadarKernelWork` 由 sealCores 封进 r.dat；同包普通类可直接引用。K1 golden 只编 sensor/*.java，故纯函数放 sensor 包。

## 3 设计（定死）
- 新增 `sensor/RadarAltitudeGain`（纯 Java 顶层类）：`altitudeM(y, sea)`、`mul(alt)` 曲线、`pairMul(obs, tgt)` 取大、`snrMul(m)=m⁴`、
  `airByHeight`（同 AIR_CLEARANCE=6）、`kernelSnrMul(obsAlt, tgtY, tgtDy, sea, ground)`（不分配；obsAlt NaN → 1；非空中 → 1）、`boostRange`。
- 新增 `radar/RadarAltitude.shipAltM(Level, BlockPos radarPos, Vec3 fallback)`：HUD ownAlt 原式搬过来，**HUD 与服务端都调它**，最后一步减法在 RadarAltitudeGain.altitudeM。
- `RadarQuery.altObsM`（默认 NaN，copy 带上）；`ScanContext.observerAltM`（默认 NaN，只有 `forAirborne` 写，`withBeam` 带上）；
  `SensorScanOps.queryFrom` / `trackingQuery` 传入。
- 内核：在 skipMul 之后、lookDown/阴影/CFAR/MTI 门限之前 `snrLin *= kernelSnrMul(...)`（仅 altObsM 有限时，`snap.heightAt` 取目标脚下地面；未知列按海面，与图集一致）。
  目标高度 = 外推后的船心 Y − q.seaLevel；船底 = Y − dy/2。
- ACM 虚拟雷达：观测高度 `RadarAltitude.shipAltM(sl, worldPosition, own)`，目标 `altitudeM(p.y, sea)`，`pairMul`；
  `AcmRadarModel.detectRange(..., jammed, altMul)`：基距（原模型，含 MAX_RANGE）×altMul，封顶 `ALT_MAX_RANGE=7000`，再套干扰烧穿 600；
  查询半径 `queryRange(MAX_MUL)` = 7000；扫描预算前先按 MAX_RANGE×altMul 粗筛，保持原 MAX_SCAN 语义；airborne/LOS 判定仍在距离之后。
- 上限裁决：可超过的只有「目标的雷达方程基距」和 ACM 的 MAX_RANGE（虚拟雷达调参值，非物理）；**不可超过** q.maxRange（8000 / 天线 detectRange，物理孔径）、HUD 量程 8000、锁定距离 4500/2700、ACM ALT_MAX_RANGE 7000（< 8000，真雷达仍看得比虚拟雷达远）。
- 存档/网络：无改动。
- 明确不做：地面/舰载/ECS 搜索与火控、僚机（forWingman，友方）、导引头 pitbull、旧版非内核扫描回退（SensorCore 关时无 SNR 模型，不加）；不改锁定距离。

## 4 验收（不许删改；要改先在卡上申请）
- `tools/ai/test_radar_alt_gain.py`（真实 sensor 源码 + 真实 AcmRadarModel，javac）：
  - 曲线 300→1.1、500→3.0、800→5.0、1000→5.0、200→1.0（另 299/400/650）；
  - 真内核扫距：基距 1200 → 本机 500 m ≈3600（±1%），300 m ≈1320，1000 m ≈6000；SNR 倍数 = mul⁴；
  - 成对取大：观测 100 / 目标 500 → ×3；观测 800 / 目标 500 → ×5；altObsM NaN（地面雷达）对 500 m 目标 ×1；
  - 下视杂波格里的低空目标：杂波门限 > 1.5×detectSnr 且下视项确实生效；加增益后门限不变；等效距离仍损失（<0.9）；山脊遮蔽的目标 ×5 增益下仍不可见；
  - 地面/海面目标（海面舰、400 m 高原上的车）×1；高原上空 50 m 的飞机拿到目标项增益；
  - 上限：maxRange 3000/8000 下巨大功率+×5 也不越界；ACM ×5 封 7000、干扰后 600、altMul 1 与旧模型相同；
  - 变异 M1 曲线 / M2 取大 / M3 增益抵消下视杂波 / M4 去空中闸 / M5 越上限 / M6 去机载观测者闸 / M7 HUD 漂移 / M8 ACM 去封顶，全部被抓。
- 回归：旧代码上该测试编译失败（无 RadarAltitudeGain / altObsM）。
- 游戏内检查项（交整合卡清单）：见第 6 段。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见分支 feat/radar-alt-bonus 头（回复整合会话时附）
- [x] 编译：仅 javac + 替身（sensor 全包 + AcmRadarModel 真编译；MC 侧文件只做语法扫描）；**未做 Gradle compileJava**
- [x] 相关测试全跑（结果见第 6 段）
- [x] 回归测试在旧代码上失败（缺类，编译失败）
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件：基于 1a4e41e1，推送时无冲突；合并时再查
- [x] 没有违反相关技术卡的不变量（顶层类；不读未加载块；内核只读快照）

## 6 结果（执行者填）
- 做了：上述全部。改动雷达：玩家机载雷达（AirborneRadarBlockEntity 机械 + AESA，经 ScanContext.forAirborne：TWS/SCR 光栅、STT、kernelSees/lockSpan、/radarsight 机载查询）；
  有真雷达方块的 ACM AI 飞机（同一路径）；ACM 虚拟鼻雷达（AcmRadar/AcmRadarModel）。
  未动：地面/舰载搜索 RadarSetScan、火控 TrackingRadar、ECS、僚机 forWingman、导引头 pitbull、SensorCore 关闭时的旧扫描回退。
- `test_radar_alt_gain`：全过，8/8 变异被抓。
- 现有测试（本分支 vs 基线同跑）：通过 aam_air_only 96/96、airborne_ant、airborne_ant_screen、airborne_iff 12、airborne_radar_scan 26、airborne_self_exclusion、
  console_ant、console_fc、console_radar 357、ecs2_boundary 24、ecs_radar、obfuscate_cores、radar_k1_golden 2254 例（golden 不变）、acm_launch_order、ir_vehicle_capture、ai_rwr_sense。
  失败且与基线**逐条相同**（非本卡）：acm_a1a2(4)、acm_integration(1，IncomingMunitionFilter)、airborne_relock(1)、campaign_threat_hud(1)、arm_pilot_lock、ew09_c10(javac)、radarsight_k2(缺 debug 包)、
  radar_clutter_rays / radar_jam_consistency / radio_r1（浅克隆缺历史提交）。
- test_acm_integration：放宽一处字符串检查（查询半径可为 `AcmRadarModel.queryRange(`），并新增 ALT_MAX_RANGE < 8000 检查；原意（半径来自模型、MAX_RANGE < 机载搜索距离）保留。
- 编译通过：仅 javac 替身；运行已验：无；运行待验（游戏内）：
  1. 本机 500 m、敌机 <300 m：TWS 发现距离约为贴地时 3 倍；HUD ALT 读数与增益档位一致；
  2. 本机贴地 <300 m、敌机 800 m：仍能远距看到敌机（目标项）；
  3. 敌机贴地飞越陆地、本机高空下视：仍明显难发现（下视杂波）；山后完全看不见；
  4. 地面车辆/海面舰：高空也不加距离；
  5. 不超过 HUD 8000 量程；锁定距离不变（AESA 4500 / 机械 2700）；
  6. ACM AI（无雷达方块）对高空玩家的发现距离增大，最远 7000。

## 7 风险与未知
- 内核里增益是 SNR×m⁴，干扰是 SNR÷(1+J)：高空同样提高对噪声干扰的烧穿（ACM 模型的干扰烧穿上限仍压在增益后）。用户未提干扰，按现有模型乘法自然结果；若要高空不帮烧穿，需另卡。
- ×5 = SNR×625：下视杂波门限（约 ×2–6）在中距离会被增益盖过，表现为"高空下视也能看到较近的贴地目标"；杂波逻辑本身未改（门限、阴影、遮蔽照旧）。实测若太强，可调曲线或只对下视格降权（需用户拍板）。
- 内核空中判定按高度（船底离地/海面 > 6），不是 AirTargetCheck（战役种类/TAOV 类型读活世界）；快照未知地形列按海面：未知列上高地的地面目标可能被当空中（只影响目标项与观测者项增益，AAM 空中闸 AIR-GND-1 仍在帧后过滤）。
- 观测者高度取雷达所在船心；与 HUD 同一函数，HUD 取海平面列用玩家 x/z、服务端用雷达原点 x/z（同船，通常同一列海平面）。
- 每次 forAirborne 多一次 getShipManagingPos/getShipPos + 海平面列采样；内核每目标多一次 heightAt（仅机载查询）；不新增分配。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
