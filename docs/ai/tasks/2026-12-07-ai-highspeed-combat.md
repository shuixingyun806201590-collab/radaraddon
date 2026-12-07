# AI 战斗机高速空战适配

- Owner / 构建负责人：本会话 Codex；分支 `feat/ai-highspeed-combat-20261207`。
- 基线：当前正式安装版本 `e3f9d7ae8165`，包含既有 AI 优化及其他会话的玩家飞控；保留这些改动。
- 用户目标：常态 2–4 架、极端 8 架；对抗 200–400 m/s 玩家，1000 m/s 可脱离；后续覆盖 20 km 对局。不要重复已通过的检查，不逐次打包。

## 发现与范围

- FighterManeuver 旧指令 44–58 m/s；ACM 出口上限 2.9 格/拍（58 m/s），能量模型极速 60 m/s。单改配置无效。
- ACM 默认关闭；必须同时适配实际默认路径，不能只改 ACM 就宣布完成。
- TAOV 转弯能力依赖实际前向速度与 idealSpeed 比值；不能从静止直接提高 idealSpeed，导致低速转向进一步衰减。
- 本卡占用：`ai/acm` 战斗机速度/能量/拦截相关类、后续默认战斗机执行边界与其专项工具。外部桥接如需调整要保留租约恢复，排除直升机/攻击机/轰炸机。

## 验收清单（全部完成才关闭）

- [ ] 战斗机速度与能量单位统一，消除出口低速上限，有限加速和速度相关转弯包线。
- [ ] 默认旧 AI、ACM 与其他实际启用路径连通；巡航/追击/防御不会意外掉回旧速度。
- [ ] 针对 200/300/400 m/s 目标的加速、交叉拦截、转弯和 1000 m/s 脱离专项验证。
- [ ] 合并后集中构建一次，封存与独立实机验证；区分指令速度和实测速度。
- [ ] 2–4/8 架高速交战与性能验收；20 km 感知/驻留/交战边界有证据。
- [ ] GitHub 交付与必要部署记录。

## 当前状态

进行中：战斗机初始包线为巡航 260、接敌 360、平飞极速 440 m/s，角点 260 m/s、9 g 水平协调转弯上限。仅是待实机标定参数，不保证真实 TAOV 跟随误差或过载。

- ACM：解除 58 m/s 出口限制，防御共用高速档；能量模型从实测零速起步、有限加速，原生旧 5–6 度/拍上限不得突破新包线。account 现在将受限方向实际返回，避免只记转弯能量却原样下发大转角。
- BVR：快目标追击时按剩余接近速度收小偏置角，并平滑展开；否则固定 25 度偏置会使 440 m/s 的径向速度不足 400 m/s。
- 默认 FighterAirPilot 的 drive / cruiseHold 已接同一能量包线，不依赖 ACM 开关；已有空战机型判定排除直升机/攻击机/纯轰炸机，显式 SPEED 指令和低速滑行不重标。旧自动机动 44/48/52/58 对应 220/260/360/440；大于 120 的高速配置按实际 m/s 保留（最大 440）。无新增世界扫描，全用已有目标/机型缓存和自身状态。
- **当前未验**：TAC/V2/王牌源码现已接通（见后续结果）；默认 BVR 全部图节点与低空高速避障、原生加速/转向/4–8 架交战与性能仍待验。20km相关旧改动未全进入正式基线，见本卡末尾合线核查。

## 已执行验证

- `python tools/ai/test_acm_highspeed.py`：53,336 项过。真实纯 Java 大脑+能量模型，理想质点跟随，非原生物理。80→300 m/s 为 8.15 s；初速 200、目标在前方 6 km，从后方进入 1.5 km：目标 200/300/400 m/s 分别 31.2/56.9/164.0 s；交叉目标分别 17.0/37.2/104.5 s；1000 m/s 同向目标 240 s 内成功脱离。
- `python tools/ai/test_acm_highspeed.py --legacy`：875 项过；理想跟随从零速 20 s 达 405.2 m/s；同拍不重复积分，卸载时间不变成免费加速，指令转弯随速度受限。不是默认节点完整作战测试。
- 受影响的原 A1/A2 `defense` 28 项、`brain` 12 项通过；没有重跑旧性能/渲染/低空检查。
- `compileJava --offline` 通过；日志 `build/ai-highspeed-20261207-compile.log`。尚未本轮封存、部署或实机验收。
- 旧 A3/A4 包含大量 40–60 m/s 场景硬编码，不能原样作为新高速包线的验收；本轮未跑，其更新仍待完成。

## 失败尝试，避免重复

- 只按 acos 限制偏置到至少 20 m/s 接近速度：400 m/s 目标场景在 240 s 后仍相距 2707 m。边界附近每拍展开/收回偏置消耗推力，速度卡在约 420 m/s；增加基于速度余量的平滑展开后达到 440 m/s，164 s 进入 1.5 km。
- 原 A1/A2 编译工具未纳入 RadarObservation 新依赖；现纳入真实五个纯雷达契约类，未使用伪造雷达实现。

尚无本次高速空战实机结果，不能据纯数学模型宣称能打赢玩家或 FPS 已改善。

## 原生验收准备（12-07，续）

- 本轮新增 `tools/ai/ai_perf_live/AiNativeFlightProbe.java.txt`，`highspeed-native` 模式。可选 1–8 架真实 NOXES；出生定位后不强制速度、不接管物理力、不注入虚假目标，记录真实速度、TAOV ideal/command speed、驱动 owner、ghost 与静态状态。
- 首轮先测 1 架默认无目标飞行 35 秒。最后十秒全部样本要求水平速度 ≥200 m/s、垂直速度绝对值 <60 m/s、高度 >100 m、LEGACY 驾驶且非静态；测到加速成立再扩到 4/8 架和真实交战。不能用此测试证明命中率或 FPS 改善。
- 测试工具对实际安装的 SRG API 编译通过。`run_probe.py` 支持独立 `--base` 和 `--candidate`，复制前拒绝缺失文件、unknown/dirty 提交号、缺失封存的候选。
- 第一轮 `reobfJar --offline` / sealCores 在 3m7s 完成，但包内提交号 **unknown**，作废，不部署、不作为验收候选。根因：构建未设 `GIT_CONFIG_COUNT=0`，继承桌面 Git 配置导致 `ewIdentity()` 退回 unknown；重建必须先设该变量。没有重跑逻辑测试。
- 失败 staging 留在隔离目录的 `game-stage-incomplete` / `run-stage-incomplete`，只有复制的 mods、没有用户存档；修正工具为候选检查失败时不产生新目录。
- 打包完成后的系统检查：可用物理内存 12646 MiB，但提交余量仅 4512 MiB。按现有原生测试门槛不足，尚未启动游戏，不通过缩减门槛强启。
- 源码已上传 GitHub `feat/ai-highspeed-combat-20261207`：远端 `8379fa50700e` 与本地 `825a8bfea6ed` 的完整 tree 同为 `cf627ab40ec39904c2e6fa9c20f0e8b15ec96002`。Git HTTPS push 超时，使用 GitHub 连接上传并读回分支 SHA。
- 修正 Git 构建环境后，候选 **23ba721fed01 / C0A434A3D172** 已完整封存，`dirty=false`；三个加密核心存在且明文 Work.class 不在包内。封存候选位于 `build/releases/ai-highspeed-23ba721fe/early-warning-0.1.7.0.jar`，SHA256 `c0a434a3d17228ecd40c63953fbc9917fabe32d1e50496c86f6bc4ad87d2ed50`。未覆盖正式游戏。
- 独立 `build/ai-highspeed-native-20261207/game` 已就绪，复制 135 个运行模组及专用种子夹具；正式存档、mods 未动。已调用 1 架原生测试启动命令，但内存门槛拒绝启动：物理可用 10451/所需15360 MiB，提交余量 5414/所需18432 MiB。**没有 Minecraft 测试进程，也没有原生飞行结果。**
- 本轮测试工具远端 `603653a062a6` 与本地 `23ba721fed01` 完整 tree 同为 `740237703ae0c3ddbe25d38da29c819f9a52fc5e`；已读回远端分支核实。

后续在内存满足时直接运行（无需重新复制目录、无需重新打包这份候选）：

```powershell
python tools/ai/ai_perf_live/run_probe.py --run --mode highspeed-native --native-count 1 --heap-mib 10240 --base build/ai-highspeed-native-20261207
```

内存不足时可继续 TAC/V2/王牌控制路径与旧高速场景适配。TAC 已确认还有 `nativeCruise` 的旧 48 m/s 与 planner 的 cruise+25 上限；V2 fighter migration 为 52 m/s，runtime.speedOf 另有 48 m/s 上限；尚未修改，不能把当前候选当作这些模式的高速验收版。

## TAC / V2 接通（12-07，后续源码；不在 C0A434A3 候选内）

- Owner 范围扩展到 `ai/tac/TacPilot,TacPlanner`、`deadlystrike/v2/DsAirframeProfile,DsBrainRuntime,DsLegacyMigration` 及对应工具；保留 V2 资产序列化格式和显式机体速度上限。
- TAC 驾驶器将旧蓝图巡航值转为260 m/s，已有大于120的高速巡航值保留（最多440）；规划器高速档最大440，按速度相关转弯率扩大盘旋/滞后追击半径；实际执行走同一有限加速/转弯能量包线。仍以 PROGRAM 租约接管和释放。
- V2 新战斗机转换档440 m/s；runtime不再统一限48，战斗机巡航min(机体上限,260)，轰炸机/直升机原档保留。V2远距空战接敌可加速到本机上限与440的较小值，等待指令保留220的机动档。高速V2命令也经实测速度执行包线。
- **存量 V2 资产明确写52 m/s时仍限52**：这是资产机体上限，不能由战术模块突破；需通过已有工作台修改机体/重新转换生成新档，未自动重写存档。不能说所有存量自定义机体已经自动提速。
- `test_acm_highspeed.py --tac` 34,982项过：初速200、6km间距，追入1.3km；目标200/300/400同向分别26.9/46.3/162.0s，交叉17.3/24.0/57.3s；1000m/s目标240s成功脱离。仍为理想质点，非原生。
- `test_tac_planner.py --planner-only` 54项过，含Java/JS在随机高低速输入上的决策一致和新增400/1000m/s案例。首次全测59项过，仅旧speed-bound断言仍把高速上限当cruise+25失败；更新该断言后只跑规划层，不重跑已过的旧低速闭环演示。
- `test_ds_v2_model.py` 51项过，含实际V2 runtime输出260、新转换档440、显式200/52上限、32直升机/48轰炸机隔离。
- 本轮集中 compileJava 通过（BUILD SUCCESSFUL，1m7s；日志 build/ai-highspeed-routes-20261207-compile.log），不重新打包；C0A434A3隔离候选继续用于默认AI原生测速。王牌FV-80仍有独立72/92 m/s路径及静态姿态机动，尚未修改，不算完成。
- 本轮开工内存复查提交余量5326 MiB，原生测试条件仍不满足；没有启动游戏。


## FV-80 王牌高速适配（12-07，后续源码）

- 执行/构建：本会话 Codex；本段基线本地5479d4983，远端121a0e822eeb，tree一致7efad8e2e46e。范围`campaign/AcePilot,AceFlightEnvelope`与对应专项；没有改玩家飞控/武器射程/探测权限。
- 原生备用巡航72改260；feud追击从92上限切到共享360–440档，远距采用截获提前量。每架王牌的执行器以VsPhysics实测速度为基准，逐拍限加速/限转弯；释放、船消失、重用ID、卸载时清理状态。
- 原特技用静态姿态脚本，进入时截130、退出截92。高速200–440时直接触发会瞬间丢失速度，因此仅45–130 m/s允许旧特技，入口和执行起点均门控；保留原低速特技轨迹和92退出档。高速来袭弹触发冷却内热焰弹与feud受限脱离指令，不冻结或瞬间重置速度。普通玩家目标仍沿原有默认战斗机/TAOV控制路径，未新增全知20km目标搜索。
- 修正旧时序：本拍start已写ACTIVE但tick返回null时，feud追击不得覆盖新开始的特技；检查`!flying(sid)`。
- `test_acm_highspeed.py --ace`：48,323检查过，实际生产AceFlightEnvelope +共享执行包线理想质点；初速200，从6km追至500m，目标200/300/400同向分别38.0/101.4/182.8s、交叉21.7/70.7/132.1s；1000目标240s脱离。含0–1100速度特技准入、低空脱离方向、无瞬时速度跳变、转弯限制。不是原生/胜率/FPS证据。
- `test_campaign_ace.py`：46项过；原43低速特技/接线检查更新受影响的旧72常量与新执行器接线，另加3条测量单位、起始时序、高速准入检查。ACM/TAC/V2已过测试未重跑。
- 原生启动条件复查：无Java/Minecraft进程，可用物理约9584 MiB，OS FreeVirtualMemory约2685 MiB；不足以启动既定10GB堆原生夹具，未启动。没有替换正式mods，也没有新实机结果。

- `compileJava --offline`已过（1GB编译堆；日志`build/ai-highspeed-ace-20261207-compile-fixed.log`）。首次编译抓到抽取热焰弹函数时误改旧轨迹积分变量，已恢复`m.vel`后针对失败项重编；没有重跑此前通过的纯测试。未运行reobf/未打包。
- 正式运行包复核仍为`e3f9d7ae8165`、dirty=false；本轮未覆盖。下一步集中封存 TAC/V2/ACE 全路径候选；资源允许后验默认原生速度，再做多机FPS与20km实机验收。


## 全控制路径封存与20km合线核查（12-07）

- 全路径候选`72838dff38bc`（本地），对应GitHub源码`6b6615c782a2887a00e93f143171442f02042484`，tree `96c30a89381c21088dc850447401a2b4ffe777c2`。一次集中`reobfJar --offline`+`sealCores`过，3m12s，日志`build/ai-highspeed-allroutes-20261207-package.log`。
- 候选SHA256 `c5d91c67a5a9ba62c51e97f6d328df2bf6deeb528a01f06d33e94d1cbdf8196d`，dirty=false，三核心加密存在、明文Work.class不存在。封存`build/releases/ai-highspeed-allroutes-72838dff3/early-warning-0.1.7.0.jar`与identity.json；不是20km完成版。
- 已更新此前**从未启动**的`build/ai-highspeed-native-20261207/game`候选与manifest；先断言没有probe.log/process.json，旧staging manifest另存，未复制135模组或重建世界。原生测速启动命令不变。正式海猴仍e3f9d7ae8165，未替换。
- 构建后资源：物理余11560 MiB/提交余8393 MiB，仍低于原生夹具15360/18432 MiB门槛。未启动Minecraft，没有新的飞行/FPS结果。
- **明确遗漏**：当前正式基线AiFarKeep.EXPIRE仍8000，高速在saved区域仍加世界票；旧`fix/ai-runtime-perf-20261203`的ad93f398b（高速停止所有世界飞行票）和d0321ec2c（21km管理器/20km船坞租约）未随假驾驶员修复合入。本次不能用旧分支的受控4.5km记录替代当前树验收。
- 已补合ad93f398b的AiFarKeep与对应工具，保持现有高速代理启用条件：高速停止follow/lead/terrain新增及续期，保持逻辑归属以阻止假驾驶员重新挂视距票；旧共享票按60/80tick TTL排空，减速恢复。实际新树`test_ai_terrain_tickets.py`29项过，含saved/unseen区域、高低速转换、共享票不误删及恢复。**这份源码在C5D91C67候选之后，未重复打包。**
- d0321ec2c的AiBodyResidency尚未直接合入：旧实现使用玩家原始坐标，坐VS座位时可能在船坞、导致距离拒绝；预算与campaign虚化路径也未补齐。接续时修world-space玩家中心、生命周期/预算，并核验真实LoadedServerShip与物理回调，不以票账本存在代替保活。
- 已复核当前实际VS beta.10字节码：ChunkManagement解除船体强制块使用ServerChunkCache.m_6692_(ChunkPos,false)，与玩家unwatch分开；当前诊断输出`build/ai-vs-chunkmanagement-20261207.txt`及serverworld-api/bytecode。同样不能单凭这一步证明票能维持全部物理。
- 下一步优先处理船坞真实实体驻留和CampaignConfig materialize1800/virtualize2400的对局虚化门；20km是对局能力范围，雷达探测仍遵守10km基础/高度/RCS/EW，不授予全知目标。


## 20km船坞驻留接入（12-07，晚于C5D91C67）

- Owner：本会话；在当前树带入d0321ec2c的`AiBodyResidency/AiBodyLease`并修正，不整分支覆盖。AiFarKeep管理器范围8000→21000；认领续期接入船坞租约，release同步清理。
- 准入20km、存续释放20.5km、20tick续票、60tick票TTL、心跳40tick失效；只给本模组已管理的AI、正确维度的ServerShip船坞activeChunks挂半径2票。没有给沿途世界地形、所有野生船或客户端远端跟踪挂票，不新增玩家船尺寸上限。
- 距离判断改用现有`CampaignIntel.playerPos`世界坐标，排除假玩家/非有限值/未转换船坞坐标。补`TaovAiBridge.pooled`门控，回池立即释放；失去归属、变维、shell、超距、时间回退、卸载/关服均处理释放。
- 每维度每tick最多刷新8架机体的chunk集合，其他心跳顺延；这是机体刷新次数预算，**不是任意尺寸机体的区块总数硬上限**。不为控制预算截断机体必要区块。尚未续票的排队租约不能提前享用20.5km滞回。
- `test_ai_body_residency.py`29项通过：原19生命周期加座位world/raw坐标差异、回池、未转换/NaN玩家坐标、9架队列的8架刷新预算/下一拍补齐/后续续票及卸载清票。夹具编译真实helper、模拟票账本；不是VS原生物理证据。AiFarKeep地形票工具仅补新helper stub，已过的29项地形行为未重跑。
- 原生仍需验证：1.5/1.6、8、20km边界LoadedServerShip/物理回调持续与释放；旧d032的纯账本结果不能当作此验收已过。
- 战役部分继续：当前默认materialize1800/virtualize2400，live_limit6/fighter_cap2；同场cap允许配到8，不能把为支持20km而扩大实体范围误写成自动增加敌人数量。优先按实际参战单位保留物理，贯通spawn/drop/RETURN/shell与调度告警；不向全图未发现目标授予坐标。

- 本阶段`compileJava --offline`通过，日志`build/ai-body-residency-20261207-compile.log`；未重打包/未替换隔离或正式包。


## 20km战役实体调度（12-07，晚于C5D91C67）

- 执行/构建：本会话；范围`campaign/CampaignEncounter,CampaignBodies,CampaignShell,CampaignHerald,CampaignCitySiege`及对应工具。基于本地aa3674ef2（GitHub447eb78da938），没有改战役配置/NBT、雷达权限或武器参数。
- 参战范围沿用生产`CampaignRuntime.committed`：存活移动单位的ENGAGE/INVESTIGATE/REINFORCE/RAID；新实体化范围至少20km，虚化范围至少20.5km。巡逻/供应/返航等非参战任务仍按已有配置；显式更大的配置保留。不是全图增加生成，也不等于20km自动发现敌人。
- 所有战役`virtualize`入口先保护20.5km内的参战单位，防远距/腾名额流程提前删除；腾名额最远三架候选前也先排除受保护单位，避免它们挡住可回收空闲单位。默认fighter_cap2/live_limit6及可配置到8的规则没有提高。
- 参战单位不再转静态shell；已有shell参战后，有物理名额才交回物理，没有则记waiting_encounter_physics并等待，不移动或发射静态替身武器。物理名额已满时只允许真正会转shell的非参战候选进入，保留原运输超额特例。
- 战役预告/城市围攻诊断使用单位级范围，不再用旧类型级1.8km判断候选卡住。旧kind级范围函数保留给配置基础策略。
- `test_campaign_encounter.py`：656项纯策略检查过，使用真实新策略/种类及从生产提取的committed方法，覆盖各移动/固定类型与8种任务、死亡、1.5/2.4/8/20/20.5km边界、无效距离、较大显式范围；附生产入口接线检查。最小CampaignUnit夹具，**不是完整调度器或原生运行**。
- 相关`test_campaign_shell.py`62项过；capture工具只同步受影响的范围调用字符串，未重跑无关套件。未重跑此前飞控/驻留/地形票已过专项。
- 剩余：原生默认AI速度、真实机体驻留/物理回调、20km目标取得与武器伤害/显示链及2–4/8机FPS；平静返航仍按旧规则释放，远距在途导弹对返航目标的生命周期保护还须在武器链核对，不能把本阶段当完整20km交战验收。

- 本阶段集中`compileJava --offline`通过，1m9s，日志`build/ai-campaign-encounter-20261207-compile.log`；未重新打包或覆盖正式游戏。


## 在途武器生命周期（12-07）

- 本会话占用`CampaignWeaponRetention/Pins`与战役回收/静态转换接线。在20.5km内，真实、存活、移动的战役单位若是活动导弹的target_ship/launch_ship，或逻辑战役弹的target/source contact，保持真实机体；非参战的RETURN等任务也适用。不据此生成原本不存在的机体，不扩展探测、开火权限或玩家可见性。
- 活动弹通过现有ActiveMissileIndex解析（含逻辑实体），排除不存在/死亡/已移除实体；逻辑CampaignShot排除ended。来源只读既有launch_ship戳或CampaignSource，不用弹经过的附近船体猜来源。
- 同一维度/游戏拍普通查询共用一次快照；实际virtualize或enter shell前，缓存否定结果强制刷新，避免同拍后发的导弹漏保活；肯定结果最多保守多留一拍。新拍、时间回退、维度卸载、服务器停止刷新或清理。
- shell.enter改为返回是否真正转换；收到同拍新导弹而拒绝转换时，调度器不再错误live--，避免物理名额账少算。旧壳有活动武器依赖时也等物理名额，不继续当静态攻击替身。
- `test_campaign_weapon_retention.py`33项过：缓存次数、同拍晚发、改目标、发射来源、死亡/移除/失联索引、逻辑弹目标/来源/结束、20.5km边界、维度/回退/卸载/停止、虚拟/死亡/固定单位/FakeLevel/线程排除及生产回收/转换接线。编译真实新helper与最小索引/单位夹具；不是原生导弹运动或伤害证据。
- 已过飞控/驻留/战役范围套件未重复；对应旧检查仅同步签名/接线字符串。准备将免世界票、船坞驻留、战役范围与武器依赖集中封存；不再单独compileJava再重复整包。


### 本轮构建受内存阻塞

- 武器保活源码本地`706d16f82`，GitHub`d3f0531ff23848844680d45dc83273cfb01ec674`，完整tree `cc8124638e5e993c1aea2e90ac73cd193bfa79c3`一致并读回分支核实。
- 集中reobf命令中的compileJava已通过；`reobfJar`子进程失败，Windows os::commit_memory申请68157440 bytes失败，errno1455（页面文件太小）。日志`build/ai-encounter-lifecycle-20261207-package.log`；sealCores未完成，**build/libs当前产物不可交付，不得复制到任何游戏目录**。未循环重试，已结束进程句柄30318退出1。
- 当时BrokenArrow PID7484私有内存约17345MiB，失败后约12118MiB；当前物理余11498MiB/提交余8783MiB，依然不满足原生门槛15360/18432MiB。无Java/Minecraft进程遗留。已向用户询问何时退出BrokenArrow，未关闭其他程序，等待实际资源变化，不把经过时间当作同意或空闲。
- 正式包仍e3f9d7ae8165，未启动隔离夹具仍C5D91C67；此次没有替换，后者不含后续免世界票/20km生命周期。下一步先准备20km原生驻留夹具，游戏退出后重验资源，再从失败构建继续完成封存并更新隔离候选；不重复纯专项。

## 20km原生驻留验收工具（12-07，运行待验）

- 新增独立 `AiResidencyProbe.java.txt` / `residency-check` 模式，可选1–8架真实NOXES；先逐架生成、短暂停放，再用现有 `VsPhysics.cruise` 施加测试力。只对这些机体屏蔽TAOV重复飞控力，真实VS物理、方块实体和假驾驶员继续工作。出生后不传送机体、不直接设置速度；此模式不证明自主空战或FPS收益。
- 观察者固定在(0,320,0)。逐架记录三维位置、距离、水平位移、水平速度、loaded/static、最近一秒真实 `VsCruiseInducer.applyForces` 回调数。所有机体需持续loaded且非静态、高度100–500m；稳定高速样本要求每秒水平位移至少20m、物理回调大于0、机体船坞票存在、世界follow/lead/terrain票与假玩家视距登记为0、存活驾驶员数等于实际机数。
- 不是“有一架飞到就过”：所有机体水平距离均达到20km才结束飞行段；任何机体先超过20.5km则失败。至少20个稳定高速样本、10个全队在8km外的样本。CSV可核对1.5/1.6/8/20km经过过程，不用缓存速度或船体ID代替物理持续证据。
- 飞行完成后才冻结机体、把**观察者**移到范围外，继续归属心跳100tick，检查船坞票按距离门控全部释放；随后release/purge并再等100tick，要求没有残留机体/AI票/驾驶员。工具只报告这一组物理/票生命周期验收，不代替战役调度、目标取得、导弹伤害、渲染或性能测试。
- 专用probe对正式安装SRG API编译通过，输出 `build/ai-residency-native-20261207/probe.jar`；Python入口语法检查通过。只编译测试模组，没有重跑已通过专项或游戏Gradle。现有flight-check仍固定8架并保留旧流程，只扩展共用票观测数组的body计数。
- 本轮资源复核：BrokenArrow PID7484仍运行，物理可用11758MiB、提交余8216MiB；没有重试此前失败的reobf或强启Minecraft。正式/隔离候选未更换，尚无本模式实机结果。

资源释放且新的生命周期候选完成封存后，先更新未运行的highspeed-native夹具测默认自主加速；另为驻留测试建立空白夹具。`$candidateJar`必须指向届时核验后的新封存包，不能使用当前未封存build/libs或旧C5D91C67：

```powershell
python tools/ai/ai_perf_live/run_probe.py --stage --candidate $candidateJar --base build/ai-residency-native-20261207
python tools/ai/ai_perf_live/run_probe.py --run --mode residency-check --native-count 1 --heap-mib 10240 --base build/ai-residency-native-20261207
```

1架完成后再用独立空白base做4/8架，保留各轮probe.log、residency.csv、residency-summary.json及候选/配置指纹；不把已使用世界当空白世界复测。

## 高速编队站位误加速（12-07）

- 在待补A3/A4场景梳理中发现实际生产错误：`AcmFlight.station` 用带2秒速度提前量的瞄准距离触发600m全速追位。400m/s长机下，实际站位误差0也被当成800m落后，僚机要求440m/s；位于站位前方很远也会再次全速冲前。
- 修复只改站位追速条件：用实际站位误差，并要求沿参考航向未超前。提前量仍服务航向预测；已有±8m/s小误差修正保留。无新扫描、无逐帧缓存或网络字段。
- 新增`test_acm_highspeed.py --formation`独立入口：200/260/300/301/360/400m/s到位速度匹配、近距超前/落后、远距超前不加速、远距落后追位、8个站位槽位输入，以及真实station+energy的理想质点跟随。43256个逐拍/场景断言通过；从落后1km、同初速跟随150s后误差0.03–2.35m，到位保持30s误差0。
- 旧HEAD生产源码单独编译反例明确失败：`stationed wingman must match leader at 400.0 m/s; got 440.0`；更早还复现远距超前继续加速。日志`build/ai-highspeed-formation-before-20261207.log`、`build/ai-highspeed-formation-20261207.log`。修复源码编入纯Java专项通过，未重复既有高速专项/Gradle打包。
- 上述不是原生TAOV跟随、八机协同或避碰证据；A3/A4其他旧低速机动场景仍待适配。原生验收仍被资源阻塞：BrokenArrow PID7484存在，最近提交余5778MiB，物理余11004MiB；不重试已知内存失败。正式与隔离游戏未更新。

## 集中封存完成，等待当前对照实测释放（12-07）

- BrokenArrow退出后，实际进程消失、提交余量回升到16356MiB，才继续此前失败的构建。`reobfJar --offline`和三个核心的`sealCores`全部成功，耗时2m49s；日志`build/ai-encounter-lifecycle-20261207-package-retry.log`。没有重跑专项。
- 新候选源码`2f5702007b07`、dirty=false，构建时间`2026-12-07T10:48:38.704120700Z`，SHA256 **0182ea80d925382292b995aa959198e260a1819d9d397d0c42b3f4e4ddfdd7f3**。归档`build/releases/ai-encounter-lifecycle-2f5702007/early-warning-0.1.7.0.jar`及identity.json。按SealJar.SEAL中三个真实路径核验dat存在/明文核心不存在，不能用泛化`*Work.class`误杀普通业务类。
- 本包包含全部高速路径、免世界飞行票、20km船坞驻留/战役门控/武器依赖保活及此次编队站位修复。旧C5D91C67已从**尚未运行**的highspeed-native隔离目录替换，旧manifest另存`manifest-staged-72838dff3.json`；probe更新为含residency-check版本。正式包再次读回仍e3f9d7ae8165，未覆盖。
- 新的`build/ai-residency-native-20261207/game`也已完成135模组和专用空白种子staging，使用同一0182EA80候选；两种实测独立世界，不共享已飞过的存档。
- 构建期间另一个聊天「接替并完成剩余工作」启动了飞控/雷达后台旧包对照，已核实Java PID31496及实际gameDir；该轮退出后又进入候选对照PID11716、`.../weather-1203/runs/20261207-185226-candidate-6fe38/game`。此目录名沿用weather台架，不能误判为AI测试已启动。AI的10240MiB启动命令被“现有Minecraft进程”门控拒绝，未创建AI进程/结果。
- 依用户先完成其他实测再测AI的顺序，继续跟踪该实际进程/聊天完成状态；不强杀、不同时压测、不降低启动余量门槛。当前不是构建失败，剩余是原生加速/驻留/多机交战及FPS验收。

### 恢复实测后的资源核查

- 对照11716和BrokenArrow均已退出，恢复目标后再次确认无Java/Minecraft进程；物理余量约19.3–19.8GiB，但系统提交余量仍约15.6–16.1GiB，低于既定18432MiB门槛。此前实际AI启动门控返回16575/18432MiB，未启动客户端。物理空闲不等于Windows可提交额度。
- 为判断能否合理改用8GiB堆，核对刚结束的候选对照`.../weather-1203/runs/20261207-185226-candidate-6fe38/game/bench-gc.log`（396行、先按workspace.py分组）。该独立测试使用10547MiB堆/分代ZGC，100条带堆大小的GC完成记录中峰值9726MiB；Major完成后最高7798MiB；134条Allocation Stall日志包含启动资源重载阶段Render thread的1019.887ms。不是134次独立卡顿，也不能把并发Major的16.193秒时长说成停顿时长。
- 该证据不代表AI测试的堆峰值，更不证明多AI掉帧根因；但不足以支持“8GiB肯定够用”。因此保持10GiB堆和额外提交余量，不以缩小堆/修改正式配置强行开测。未重复编译、打包、纯专项；候选0182EA80和两份空白隔离夹具不变。
