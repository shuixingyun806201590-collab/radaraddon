# 区域战役实施

- Owner / 构建负责人：本会话 GPT。
- 源码：`feat/regional-campaign-20261019`，基线 `825d6eec`（SAM + Krunch + 尾烟）。隔离目录 `D:/5-campaign`。
- 用户授权：实现已确认的区域战役、虚拟敌军、逐架增援、节点 PAC2/PAC3；不打包、不部署。
- 不改玩家存档，不覆盖其他工作树。仅执行编译和状态测试，不执行 jar 任务。

## 必交行为

四势力/每势力三节点；公开区域、按侦察过滤单位情报；巡逻/增援持久身份；3000/3600 格实体转换、近距轻量表示；节点 400 格首次永久放置；虚拟雷达与反辐射/反导；只攻击参战载具；贡献奖励、虚拟击毁无打捞；管理员命令与旧事件停止续刷。

增援：持续战斗 30 秒后，50/35/15% 一次抽取 0/1/2 架额度；每战场一架在途，结束在途后等 120 秒；每场最多两架，失败/被击毁不退名额；供应节点预备队扣减；结束战斗冷却 30 分钟。

## 状态

首版源码接线已完成；最终全量源码编译通过，生产类状态检查 41/41 通过。未游戏验证、未打包、未部署；不将接口或局部检查冒充完整功能验收。

## 关键验收

- 存档重载、转换中重启、重复销毁事件不会复活单位或重复奖励。
- 地形未就绪、缺蓝图、阵地占地冲突、具现额度满不算击杀。
- 未探测单位不发送地图位置；失联只保留旧情报。
- 在途增援串行，冷却与额度持久保存。
- 虚拟与方块控制权唯一；400 格边界不刷新阵地/弹药。
- 远程导弹沿途飞行，不按固定命中率开奖。

## 1 实施范围

用户在已确认方案后明确要求实施；此前方案中的“只做架构”由本次实施指令取代，“不打包、不部署”继续保留。
执行：本会话 GPT；独立审查：待项目审查会话认领，未自动派发。隔离工作树不修改 `D:/5` 的其他会话文件。

## 2 接缝与不变量

- 新存档 `radaraddon_campaign`，schema 1。永久单位 UUID + campaign contact；VS 船号只是绑定。未知版本、损坏节点隔离并停用；旧战区记录不转换成新击杀。
- 独立 `radaraddon:campaign` 协议 2，只向所属接收者发地图增量。主网络包编号不新增。客户端退出和世界卸载清理缓存。
- 不复用 `VirtualTargetRegistry`。`CampaignIntel` 给搜索、机载、STT、末段雷达提供散射体；`VsShipCache.get` 仅对独立 campaign ID 返回兼容快照，实体船缓存保持原集合。
- 地形未知不判命中；逻辑弹沿用 FlightCore、MissileTuning、AmmoTerrainProvider 和有界区块租约。实体化不改导弹身份或寿命。
- 单一战役控制器拥有阵地交战权；实际方块负责显示和延迟发射。待发 UUID 预留，实际接管弹药后确认扣弹，旧 BE 待发记录不能再次通过授权。
- 经验：逻辑弹药身份、实体早退、VS 坐标、网络容量；技术卡索引已查，无直接对应的战役技术卡。

## 3 已接入模块

- `CampaignRuntime/Config/Region/Node/Unit/SavedData`：四区域与节点、持久状态、巡逻、补给、返航、恢复、无人在线暂停。
- `CampaignReinforcements`：同节点合并战斗；一次抽签；有限预备队；一架在途；到场/摧毁/取消后间隔；两架上限；战后冷却。
- `CampaignBodies/ShipState`：3000/3600 边界、六艘额度、每秒一艘、占位和接触检查、TAOV 蓝图（10-19 起一律走 TAOV 原生刷出，取消船体快照）、姿态与速度回写、过渡期身份核对。
- `CampaignIntel/Network/client`：公开色块与中立孔洞、已侦察联系、旧情报时间、数据链权限、Xaero 与 `/campaign map`、近距轻量剪影和逻辑导弹模型。
- `CampaignCombat/Shot/Collision`：逻辑飞行、真实弹药、末段接近、反辐射、PAC3 实际拦截飞行、地形等待、一次命中收据。已有逻辑弹运行器也可扫掠命中虚拟单位。
- `CampaignBases/Protection`：400 格首次永久阵地、全占地验证、雷达/发射架分组件状态、停机规避、库存同步、不可交互拆卸/搬运、破坏不掉整套装备。
- `CampaignRewards/Events`：贡献分配、离线待领、持久支付收据、虚拟击毁无残骸/打捞、原生奖励入口去重。
- `/campaign status|inspect [id]|pause|resume|config [key value]|map`；停用旧战区/轰炸机自动续刷，既有事件继续。

## 4 逐项游戏验收（保留，当前均待实机）

- 3000 格外发现/攻击纯虚拟敌军，地图不得泄露未发现目标。
- 导弹飞行中跨具现边界，目标身份、损伤、弹药与奖励连续。
- 虚拟雷达可被反辐射摧毁，PAC3 需要飞到来袭弹附近才可拦截。
- 重复跨 400 格、区块卸载重载，不重复摆阵地、不补满弹药、不复活组件。
- 重启、多人贡献、离线领奖不重复支付；普通卸载/清理不算击杀。
- 每战场一架增援在途，到场可并肩作战；30 秒、120 秒、两架和 30 分钟冷却有效。
- 增援途中死亡、来源失能、玩家撤离和具现额度耗尽均有可检查状态。
- 虚拟击毁不出打捞箱；实体阵地和载具不能被回收、组装、拆卸或抽取装备。
- 不主动攻击普通设施；多模组自动化、原生 TAOV 炮/投弹、多人 VS 船控制须实机联合验收。

## 5 自检与提交

- 源码提交：`4f5069aa255b6b49612592cd63c8ed3f746f9793`；交付分支 `feat/regional-campaign-20261019`。
- 验证入口：`gradlew.bat -I tools/ai/campaign_checks.gradle campaignCoreChecks --offline`，运行真实生产 NBT/调度/奖励类；不启动游戏、不生成 jar。
- 构建日志：`build/campaign-checks.log`。最终输出 `PASS campaign core: 41 checks`、`BUILD SUCCESSFUL in 1m 5s`；最后修改后的生产源码已重新编译。覆盖增援调度/冷却、NBT 身份与完整姿态、损坏记录隔离、离线贡献奖励去重、中立孔洞及放置中断记录。
- `git diff --check`、`python -X utf8 tools/ai/workspace.py check` 通过。
- 新功能在基线没有 campaign 生产类，不能宣称已有旧版本同项回归通过；尚未做旧版本可运行对照。
- 未合并整合线，未执行 merge/deploy；保留专责审查入口。

## 6 已知运行边界

- 水域必须已验证可通行；未加载且未确认的海域不凭空派舰。地形不平或有建筑的节点暂停摆阵地，管理员可查原因。
- 过渡期找不到旧船绑定时暂停该单位，不复制新船补位。完整 VS 故障恢复、外部物理协程和跨模组自动抽取不能用 NBT 测试代替实机验收。
- 轻量表现为低细节剪影，不是完整蓝图逐块渲染；只有六艘完整实体预算内才启用实体开火。
- 现有构建会输出弃用和 Mixin 目标映射警告；不得把源码编译通过写成游戏启动/联机已通过。

## 7 失败尝试记录

- 初次辅助任务文件的相对 source 路径解析到 init 脚本目录，`compileCampaignChecks NO-SOURCE` 后找不到主类；已改为 `project.projectDir` 绝对定位，禁止以 NO-SOURCE 作为通过。
- 校正依赖的真实 API：`CachedShip.id()`、MissileFlightProfiles 所在包、PlayerList 单人保存受保护、VS Ship 接口姿态通过现有兼容层读取。
- 全量源码编译与状态测试通过后仍不推导实际命中率、TPS/FPS 或跨模组兼容结论。

## 审查修复（Opus 10-19）

分支 `fix/review-campaign-20261019`（基于 `integrate-20261014@7c8989dc`）。**仅源码修改：未编译（离线无 MC 类路径，只做了 javac 语法解析）、未跑 campaignCoreChecks、未进游戏**；`workspace.py check` 通过。
- 刷 AI 一律 `TaovAISpawningUtils.spawnVehicleFromUnit`（用户指令“尽量使用 taov 的指令”）；删除 `FullShipIO` 快照/重部署与 `hull` 写入，旧档 `hull` 键加载时忽略；`snapshotAllowed()` 恒 false；占位检查只用 `kind` 尺寸。损伤仍由单位 hp 承载。
- 卡死单位：MATERIALIZING 找不到船、LIVE 船消失超过 200 tick，且 `shipPresence==ABSENT` → 回虚拟（保留位姿，generation+1，释放区块租约）；新增 `/campaign reconcile <id>`。
- `CampaignRuntime.unit`：id≤0 直接 null，船号走 `CampaignSavedData.byShip` 索引（命中校验，shipId 写入处均失效重建）。死亡已结算且无船超过 `prune_delay`（默认 300 s）的单位被清除，contact 记入 `removed`（long 数组）防复活/重复奖励；`impacts` 超 36000 tick 过期；已付奖励行删除（玩家收据防重复）。
- 去掉 3 处强制 `getDataStorage().save()`；每秒 setDirty 改为有移动/战斗/节点变化时，空闲每分钟一次。
- 存档：新档默认停用（`/campaign enable|disable`，权限 2）；未知 schema 原样写回且停用；单条坏节点/单位/奖励行只隔离到 `unread`，不停用全局，且坏节点 id 不再被重建。`/campaign map` 用主世界。
- 情报：`VsShipCache.get`、`RadarContactResolve`、`FireControlTarget`、`MissileGuidanceSystem` 对虚拟单位只返回最近 100 tick 内的观测位置（未探测为空）；地图 `visible` 用观测位置；雷达情报只给本船乘员（固定站 96 格内步行玩家）或数据链。
- AI：节点雷达静默与单位诱饵/规避须先 `canDetectMissile`；交战/开战须玩家载具有已装填非烟雾挂点（`CampaignIntel.armed`），步行不触发；受击 200 tick 内不虚拟化，`engagedNear` 计入 `ActiveMissileIndex`。
- 击杀归属优先弹体发射者/`NavalLoader`，非玩家所有者不计；冷却中开始的战斗在冷却到期后补抽一次增援；客户端未知 `FleetRound` 名不再抛异常。
- `tools/ai/campaign-tests/CampaignCoreChecks.java` 随行为更新（快照、隔离、默认停用、索引、清除），待有 Gradle 环境实跑。

## 用户调整（10-19）

- **单一势力**：全场只有一个敌对势力，共 12 个节点；保留四个地理战区（同色）各 3 节点作选点范围。战区判断改用节点 id/3（`CampaignRuntime.region`），舰船/轰炸机"同时只能一架"改为按战区计（仍是全场最多 4 架）；增援来源为最近的可用节点；地图标签"势力 N"改"战区 N"。仅新建节点为 faction 0，旧档已有节点不改写。未编译整树、未进游戏。
- **节点威胁 HUD**（用户 10-19 定 A 风格，已实现，未进游戏）：屏幕中间偏右，每条 3 秒识别动画（锁定框+扫描线揭示剪影；PAC 升架双发、RDR 天线旋转扫波束、FTR 干扰弹+发射、BMR 投弹、NAV 开炮+垂发、DET 跟踪锁定）+ 进度条，收拢爆环后橙色三角"!"保持 5 秒，下方简写；DET 红色置顶。演示 https://claude.ai/artifact/UQfjPYq5Q4U2axk6zEVwg8 。
  - 服务端 `CampaignThreats`（每 10 tick）：RDR/PAC = 进入存活且未失能节点的雷达（`threat_radar` 默认 7200）/PAC 阵地（`threat_pac` 默认 6500）范围，节点位置本就公开；FTR = 战斗机正对该玩家 ENGAGE/REINFORCE；BMR/NAV = 玩家自己 100 tick 内侦察到且在 3000/5000 格内（不泄露未探测单位）；区域提示进入时发一次，离开 ≥10 秒再进才重发；DET = `CampaignIntel.enemySees` 真探测到，40 tick 内持续刷新。
  - 协议：`radaraddon:campaign` 2→3，新增消息 1 `CampaignThreatPacket`（1 字节位掩码）；主通道不变。
  - 客户端：`CampaignThreatOverlay`（registerAboveAll）→ `CampaignThreatHud`；`ThreatCanvas` 线段四边形+发光+耳切填充，`ThreatPath` 解析演示同款 SVG 路径，`ThreatIcons` 按时间 t 计算动作（与演示 1:1）。
  - 验证：`tools/ai/test_campaign_threat_hud.py`（真实绘制类对渲染替身逐帧 0–3 秒运行 + 接线守卫）通过；帧图光栅化与演示一致。未整树编译、未进游戏。

- **地图（Xaero 世界地图 / `/campaign map`，用户 10-19 定）**：只画敌方控制区（淡红填充 + 边框），控制区以外即中立不画、不标字；12 个节点只画简单菱形（失能变灰），不写名字和部件；玩家在某控制区内且距该节点 ≤ PAC 射程 + 1500 格时才画其 PAC 射程圈（`threat_pac`）。敌方单位：非 OP 战争迷雾，只显示自己雷达情报中的战斗机/轰炸机/舰艇，按小/中/大菱形，3 秒后渐隐、60 秒消失；服务端只下发 `size`（不发 `kind`）。OP（权限 2）额外收到全部机动单位真实位置与类型。HUD 警报保持具体简写。预览 https://claude.ai/artifact/Xsmyb1KLH1ox7g51Rc1u7Q 。未进游戏。

- **节点类型 / 打击节点（用户 10-19 定）**：分支 `feat/campaign-node-types-20261019`。示意图 https://claude.ai/artifact/PNFiRJUFyZzU45DLZ1rmHR 。
  - 每个控制区节点数不固定：建点随机选控制区（单区上限 5）、随机选址、按权重随机类型 `node_pac/node_radar/node_strike`（默认 40/30/30）。`CampaignNode` 新增 `type`/`zone`/`nextRestock`/打击焦点；旧档无 `type` 视作 PAC、无 `zone` 取 id/3。战区判断全部改用 `n.zone`（`region()`/`zoneOf()`）。
  - PAC = 雷达+PAC2+PAC3+指挥+补给；雷达站 = 雷达+指挥+补给（只有 RDR 警报，无 PAC 圈）；打击节点 = 绑定该节点的空袭战区（`StrikeZoneState.campaignNode`，NBT `CN`），无实体部件。
  - 打击节点受击 → `CampaignStrikeLink.damaged` 记凶手并开战，战役从最近的有补给+指挥节点调拦截机；炸毁 → `pay()` 照旧按伤害结算 + 节点转重建计时。战役节点不过期、不走独立拦截、不进独立战区同步（地图按节点图标画）、不占独立 4 区上限；停用战役时静默移除。
  - 每个存活打击节点让同控制区补员周期 12000/(1+`strike_restock`·n) tick（默认 0.5，下限 3000）。
  - 被毁节点 `recovery` 到期后在新位置（可换控制区）以随机类型重建；选不到址 60 秒后再试。
  - 战役开启时：独立随机战区与进行中的独立轰炸机编队收场，拦截机/轰炸机全由战役管理。
  - 地图图标：◆防空 ▲雷达站 ☒打击节点，重建中变灰。`CampaignCoreChecks` 加旧档/类型/补员/权重用例；`test_campaign_threat_hud.py` 加接线守卫。未整树编译、未跑 campaignCoreChecks、未进游戏。

- **反辐射对抗（用户 10-19 要求核对 + 补齐）**：
  - 核对（代码走查，未进游戏）：节点雷达辐射时以 `radar.contact` 登记进 `RadiatingEmitterIndex`（SEARCH，被 PAC 发射照射时为 TRACKING）；玩家 ARM `ArmSeeker` 4000 格/前向锥截获 → `target_ship=contact` → `CampaignCombat` 收编为逻辑弹，`EmitterWatch.ensureArm` 引导（关机后记忆 100 tick，≤50 格末端硬锁）→ 命中雷达包围盒结算伤害（非舰队弹 6×12=72，雷达 150 hp，两发毁）。由 `MunitionRuntime` 托管的 ARM 走其自身战役碰撞，不经下述学习。
  - 原逻辑问题：技能 >0.5 的雷达探测到 1 发 ARM 就关机 8 秒（另一半永不关）；PAC-3 每次节点 tick 可对同一来袭弹重复发射、最多 2 发在飞；拦截只杀目标本身。
  - 新 `CampaignEmcon`：只计本雷达真实探测到（`canDetectMissile`）、3000 格内、正在接近的玩家 ARM，10 秒窗口内来袭数 > 容忍度才关机；容忍度 = PAC-3 拦截能力（同时 1 发）+ 学习余量（初始 2）+ 低技能 1。关机 ≥200 tick（长于 ARM 记忆，使其失锁），按估算最晚到达 +60 tick 再开机，最长 60 秒；开机后 200 tick 内不再关机。学习：雷达被 ARM 命中一次，全势力余量减 1（下限 0，`armTolerance` 存档）。即：未学习 PAC 节点 4 发才关、学会后 2 发就关；雷达站（无 PAC-3）未学习 3 发、学会后 1 发就关。
  - PAC-3 拦截：同时只拦一发（有拦截弹在飞不再发射新拦截），选最先到达者；命中时近炸引信可再杀 12 格内另一发来袭弹（概率 1−距离/12，至多多杀 1 发）。
  - 用例：`CampaignCoreChecks` 加关机阈值/学习/开机时刻/存档/近炸概率；接线守卫已加。未整树编译、未进游戏。实测须看：ARM 飞行速度下 100 tick 记忆对应的距离，若雷达探测到时 ARM 已在记忆距离内，关机也躲不掉（属设计取舍）。

- **巡逻/增援/轰炸机/基地空袭（用户 10-19 定）**：
  - 巡逻：新建巡逻组随机走 `CampaignPatrol` 航线——沿控制区边界（12 顶点向区心收 15%）或本区存活节点之间轮转（本区不足 2 个节点时走边界），到航点 400 格内换下一点，单双号编队反向；舰艇仍绕家盘旋。轰炸机也按航线巡逻。`CampaignUnit.route/leg` 存档。
  - 增援看玩家载具（`CampaignIntel.airborne`：所乘船体底部离海面/地表 >6 格算飞机）：飞机 → 战斗机双机；船/地面 → 轰炸机 + 1 架护航。先抽调同控制区 8000 格内空闲巡逻组（整组转 REINFORCE，不耗预备队），没有再从最近节点预备队出。新档增援额度权重改为 0/1/2 = 25/45/30（旧档保留已存配置）。
  - 轰炸机：发现玩家船 → ENGAGE（真实载具名额优先给攻击中的轰炸机，实体化后交 TAOV 自身攻击航路，不再被接管飞行压住）；发现飞机 → 返航，同时照常开战触发战斗机增援。
  - 基地空袭 `CampaignRaids`：默认关，`/vsphys baseraid on|off|approve|deny|plan <玩家>`（OP3）+ 诊断台开关按钮“基地空袭”。开启后距上次空袭满 48 小时（墙钟）才提案，基地 = 目标玩家主世界重生点（床/重生锚）；提案只发给 OP，必须 approve，24 小时未批准作废（12 小时后再提）。批准后全服公告具体时间（30 分钟后，服务器时区），10 分钟/1 分钟提醒，`/campaign raid` 任何人可查；到点目标离线 → 推迟到其上线后 10 分钟，离线超 24 小时取消。出动 3 轰炸机 + 2 护航，轰炸机进入基地 140 格内每 8 tick 投弹（TNT 级 4 威力，每架 6 枚），**基地区块未加载就不投**；30 分钟未完成自动返航。
  - Bug 修复：舰艇生成只查已加载区块（玩家不在附近几乎刷不出），改用生成器噪声判水（3 个半径 × 16 方向，周边 60 格也须是水）。
  - 协议：主通道 359→360（`PhysDiagActionPacket.Action` 追加 `TOGGLE_BASE_RAID`，`OpsDiag` 包尾追加 `baseRaidEnabled`）。双端须同 jar。
  - 用例：`CampaignCoreChecks` 加航点/判飞/48h/空袭存档/航线存档；接线守卫已加。`test_fleet_catalog.py` 在基线上也失败（与本次无关）。未整树编译、未进游戏。

- **岸舰导弹阵地（用户 10-19）**：新节点类型 `COASTAL`（权重 `node_coastal` 默认 25），部件 雷达 + 2 辆 ASM 发射车（`CampaignKind.ASM`，Bastion 式双联装 P-800 `ONIKS_TWIN` 方块）+ 指挥 + 补给；只建在 2500 格内有开阔海面的地点（`CampaignTerrain.nearSea`，生成器噪声），本区没有海岸则退回 PAC。补给每轮给每车补 1 发（上限 2）。
  - 开火（`CampaignBases.coastal`）：阵地雷达开机且在跟踪、玩家载具有武器、**不在天上**（`CampaignIntel.airborne`）、在 `asm_range`（默认 7000）内 → 每车同时一发、间隔 200 tick；近垂直出筒，作为战役逻辑弹飞行。
  - 制导（`CampaignCombat.antiShipAim`）：雷达有更新就记下目标位置，雷达关机/丢失后惯导飞向最后已知点；离目标 2500 格内弹上雷达自己找船（45°）；巡航段（爬升 40 tick 后、离目标 >1200 格）贴海面 6 格飞行；不因阵地雷达关机而失导。命中按 P-800 战斗部真实爆炸。
  - 警告 `ASM`（第 7 个代码，campaign 协议 3→4）：乘船（水面/地面）进入雷达开机、发射车存活的岸舰阵地射程时弹出；飞机不触发。图标：海岸峭壁发射 → 平滑样条航迹（加速离轨、抛助推器、贴海带浪花、随浪俯仰、越飞越近）→ 导引头波束与锁定框套住你的船 → 跃升俯冲。演示 https://claude.ai/artifact/7YFVtvBMzpMqr6v8T8ZWAN 。
  - 地图：⬡ 岸舰阵地图标；进入其控制区且靠近时画蓝色射程圈（同 PAC 圈规则）。
  - 用例：图标逐帧绘制、协议 v4、开火/制导/选址接线守卫、`CampaignCoreChecks` 加类型/弹量/贴海函数。未整树编译、未进游戏。

- **实测反馈修复（用户 10-19："飞到节点脸上不打我、只有 RWR 响、HUD 没警示、PAC 节点没模型"）**：
  - 根因 1：`CampaignIntel.enemySees` 要求玩家载具 `armed`（走 AI 的 `DsLoadoutScan`，玩家飞机挂架多半识别不到）→ 节点永远"看不见"玩家，不交战不开火，只有雷达辐射（RWR 响）。改为探测只看物理；控制区内防空/岸舰/雷达对任何载具内玩家交战；控制区外机动单位 64 格主动交战仍要求带武器。
  - 根因 2：创造模式玩家一律豁免。保留默认，加 `/campaign config engage_creative 1` 测试开关。
  - 根因 3：节点方块只在 3D 距离 400 格内且地面完全平整、无树时放置，否则静默失败（仅写诊断）。改为水平 1000 格内布置；部件按真实地表重新落位；清掉场地内的自然方块（树/叶/草/雪/土石），7×7 垫下最多 8 格石砖地基；遇到带方块实体或非自然方块（玩家建筑）仍不放、不破坏，诊断写坐标。
  - 新增 `/campaign debug`（OP）：载具号/是否在天上/是否豁免/挂架识别、所在控制区、最近节点类型与放置状态（失败原因）、雷达开关机/是否看得见并跟踪你、部件弹量、战斗与增援、HUD 警告最后发送内容与时间。
  - HUD 没警示：若部署包早于 `bbffbd3e`（威胁 HUD）则必然没有；否则用 debug 看"载具"一行（不在 VS 载具里不会发警告）。

- **实测诊断第二轮（用户截图 `/campaign debug`：载具 无 / 在天上 true / site_obstructed@-7952,73,10511）**：
  - 根因：`playerShip` 只按玩家脚下坐标找船；坐在 VS 飞机座位上时玩家坐标是世界坐标 → 永远 0 → 探测/开火/HUD 警告全部不触发。新 `CampaignPlayerShip`：脚下 → VS `getShipMountedTo` → 世界包围盒（膨胀 1.5）包住玩家的最小船，每 tick 每玩家缓存；`airborne` 改用该船的包围盒。
  - 放置：清场判定改为"无方块实体、非基岩/屏障、非常见建筑方块（木板/羊毛/楼梯/台阶/墙/栅栏/门/活板门/玻璃/混凝土/砖/抛光/平滑/切制/雕纹/灯/铁轨）、原版命名空间"可清；树木树叶任意命名空间可清；蜂巢可清。诊断带方块 ID。

- **不在 VS 载具里的玩家也会被打（用户 10-19）**：`enemySees` 对无载具玩家按"人"处理：空中（鞘翅/飞行）2500 格、地面 900 格内雷达到玩家有视线即发现（照样触发 DET）。节点雷达交战不再要求载具。PAC 对空中的人开火（逻辑弹 `CampaignShot.targetPlayer`，雷达跟踪中段 + 1200 格内视线末段，近炸）；地面上的人由战斗机/轰炸机处理：`CampaignBodies.focusPlayer`/`nativeTargets(players=true)` 把该玩家交给 TAOV 原生 AI，`permits` 允许 target_ship=0 的对人射击，`holdsPilot` 对人也放手给原生攻击航线。HUD 警告对所有人生效（ASM 仍只对水面载具）。岸舰导弹不打人。

- **实测第三轮（用户截图：天上是方块剪影不是 VS 飞机；5 架飞机不打人、原地绕圈；发射架朝山）**：
  - 剪影来自 `CampaignVisuals`（550 格内给虚拟单位画方块低模）。删掉；改为任何虚拟飞机/舰艇进入玩家 `materialize`（默认 1800）内就走 TAOV `/cai spawn` 刷真 VS 载具（原来只有已敌对的才刷），2400 外回收；旧档 3000/3600 默认值自动迁移。
  - 真飞机原来只等节点雷达"交给"它敌人，自己不找；接管飞行没有任务时飞向陈旧的 lastKnown → 原地绕圈。改：真飞机每秒按与虚拟单位相同的规则（控制区内或 64 格带武器 + 物理探测）自行交战；无敌情时走巡逻航线（`CampaignBodies.liveGoal`）。注：轰炸机发现飞机按设计返航，不打飞机。
  - 发射架朝向：原固定朝南。布置时取四个方向中前方 48 格地形最低者（`openFacing`），发射几何按实际朝向（`launcherFacing`）。已放置的老节点保持原朝向，重建后生效。

- **实测第四轮（用户：雷达锁人不锁飞机；近炸不触发；PAC 打完会补吗；不要锁人只锁 VS 实体）**：
  - 根因：玩家坐 TAOV/Create 座椅时座椅实体在船坞坐标，`CampaignPlayerShip` 未查骑乘链 → 载具判 0 → 按"人"处理。改：先查 `p.getVehicle()` 链上实体所在船，再 mounted/包围盒（膨胀 3）；`/campaign debug` 显示识别方式与最近敌机动单位（实体/虚拟、距离、任务、诊断）。
  - PAC 不再对人发射（删 `NBT_TARGET_PLAYER` 分支），只锁 VS 载具和来袭弹；TAOV 战斗机对地面步行玩家的原生攻击保留。
  - 近炸：原来按船中心半径 5 判，大船永远不到 → 对船改为弹道线段到船世界包围盒距离 ≤6 格即在最近点引爆（`segmentToBox`）；人/拦截保持球判。
  - 补弹：非战斗且补给车存活时每个补给周期 PAC-3 +4（上限 12）、PAC-2 +2（上限 4）。

- **第五轮（用户：战斗机别打步行的人；战斗机不打我的飞机；PAC 战斗中也缓慢补弹）**：
  - 不打人：删 `focusPlayer`；`nativeTargets(players)` 对战役单位恒为空；`permits` 只认 VS 载具（focus>0）。
  - 不打飞机根因：① 座椅识别（上一轮已修，需新包）；② `permits(target=0)` 在锁船时为 false → 无 `target_ship` 标记的弹（DsFireGate 红外近距弹以 0 发射、原生火箭）在 `CampaignEvents.joined` 被取消；改为无标记弹跟随当前载具交战放行；③ 增援任务 REINFORCE 要飞到 lastKnown 250 格内才转 ENGAGE，追运动中的飞机永远到不了，且 REINFORCE 时 `permits` 拒绝开火；改为看见玩家即 ENGAGE。
  - 战斗补弹：补给车存活时每 `battle_reload`（默认 45 秒）PAC-3 +1，隔一次 PAC-2 +1；非战斗补给周期照旧。

- **第六轮（用户：岸舰导弹不显示不打；每区至少一 PAC 一岸舰；发射前 5 秒 RWR 就该报锁）**：根因与修复见 [经验](../../../工作经验/lessons/campaign-asm-chain.md)。要点：发射点在发射架碰撞体内（第一步自撞）；中段贴海飞撞海岸；雷达每圈丢航迹；节点种子相关导致区内类型扎堆；`rebalance` 迁移旧档；火控锁定满 5 秒才发射且向目标发 TRACK 照射。运行待验。

- **第七轮（新世界节点不刷，debug：方块未放置 site_water）**：原来部件规划列落在湖/河上就整节点放弃并每 20 tick 重试。改为在 ±20 格内按圈找干地（7×7 地基下无水、场地可清、地基互不重叠），整轮失败 5 秒后再试；诊断保留首个失败原因。运行待验。

## 8 审查结论

待独立审查。以上为实施与自检记录，不冒充独立终审或游戏验收。
