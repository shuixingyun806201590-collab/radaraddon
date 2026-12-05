# 20km VS载具 / AI 对抗：实体保活与地形加载分离

GitHub 接手入口：仓库 https://github.com/shuixingyun806201590-collab/radaraddon ，分支 `fix/ai-runtime-perf-20261203`。先读取该分支仓库根目录的 `AGENTS.md`、`AGENTS_HANDOFF.md` 及本任务卡；另建自己的工作分支。下文历史本地路径仅用于原台架定位，不是接手前提；已提交的证据使用仓库内 `docs/ai/evidence/`，未上传的原始 JFR/游戏环境由原会话保管，缺失时明确标注，不能假称已读取。

- 状态：in-progress；owner：原AI性能会话（用户12-05要求直接接手）；构建/实机负责人：原AI性能会话，勿并行开游戏；reviewer：非实现者，待定。
- 基线：fix/ai-runtime-perf-20261203 @ a9a5d912b；来源D:/CodexBuilds/radar-ai-perf-1203；另建隔离worktree，禁止修改原验收树。后续ffb6ff6d6只增加测试诊断/交接。
- 主卡：2026-12-03-ai-runtime-perf-four.md。先读仓库根目录AGENTS.md和AGENTS_HANDOFF.md。用户12-03明确追加：要支持VS实体/AI在20km内进行对局对抗；不能再按8km/10km完成标准交付。

## 固定目标与边界
- 按玩家/对局中心20km范围内可持续参与对抗设计（当前工作假设；若用户随后改变几何定义，记录变化）。AI常态2–4、极端8，主速度200–400m/s；1000m/s可高速脱离。
- 参战VS载具的真实物理、AI决策、必要同步及武器交互要贯通；只扩大渲染距离或保留一个船号不算完成。
- “我方/OURS”指本模组管理的单位，包含敌我双方，不是仅友军阵营。玩家和已纳入对局的VS载具正常参与；非本模组管理的野生船不擅自认领。
- 出生小范围准备，高速停止新增沿途世界区块。船坞机体/物理对象保活与世界地形分开；不能靠假玩家恢复整圈视距票保活，不默认把全服所有船的全局加载半径统一拉到20km。
- 不新增玩家船尺寸上限。按距离/威胁分配决策与同步频率，战斗中必需的碰撞/命中不能因省预算静默跳过。
- 20km是参与对局的能力范围。雷达仍按既定10km基础探测/锁定、高度加成、RCS与电子战/烧穿规则决定能否发现和锁定；不要自动把雷达全局改成20km或向未探测玩家泄露敌机坐标。

## 已确认的门槛与实机证据
- 正式与隔离VS配置均shipLoadDistance=1500、shipUnloadDistance=1600；AiFarKeep.EXPIRE在源码中仍为8000.0。两条都是20km方案必须处理的生命周期门槛，不能只改一个常量便宣称支持。
- 默认范围轮：8机约200m/s取得4个有效高速样本，三类飞行票0、8名假驾驶员视距登记0、biomeNoWait936；随后物理回调/速度停，最大位移2703.86m，未完成持续验收。没有新的OUT_OF_RANGE回池日志，不能直接按回池处理。证据docs/ai/evidence/2026-12-03-ai-flight-default-range。
- 相同a9游戏候选，仅在隔离把VS船体范围改8000/8500并增加只读loaded/static计数后：完整功能验收通过；23个高速样本均8个loaded物理对象、static=0、约200m/s，飞行票及驾驶员视距登记0；18个减速恢复样本，最大位移4507.63m，8船删除且无残体；biomeNoWait7513。证据docs/ai/evidence/2026-12-03-ai-flight-8k-range。
- 对照支持载入范围是持续远距飞行的实际限制；具体卸载条件和保护接口仍需源码核对。隔离配置已恢复1500/1600，正式配置未改。测试隔离TAOV气动力，堆10547MiB；不是自主空战、15GB FPS或20km已通过。

## 实施任务
1. 沿实际VS2.3加载/卸载条件区分ServerShip数据与LoadedServerShip物理对象，确认加载租约/强制保活可用接口，别把cached shipById非空当物理存在。
2. 实现有预算、可释放的参战实体保活，20km范围内不会因离开玩家原视距自动停止物理；处理AiFarKeep现8km超距回收，以及已有战役虚拟化/失去目标/战斗结束路径。边界留必要滞回与高速更新余量，具体值写明依据，不设永久无限保活。
3. 活跃参与者、有效维度/所有权、玩家/野生边界必须清楚；回池、删除、换维、对局结束、关服都释放，失去所有权不能继续占预算。
4. 沿20km目标取得→决策→开火→武器运动/碰撞→服务端伤害→客户端显示检查距离硬门；使用现有雷达/EW可见性，列清需其他模块接续的接口。禁止用客户端看见模型代替服务端可交战。
5. 优先复用VsPhysics和现有网络/战役接口。先登记最小文件范围；独立helper/mixin优先。AiFarKeep/CampaignBodies/VsPhysics重叠改动提交明确补丁，不覆盖原工作树；RadarAddonNetwork等共享协议按根规则协调，不擅自混入旧BVR工作树未提交修改。

## 必须交付与验收
- 给出实际修改、源码分支+hash、生命周期/预算、针对旧失败的反例与新专项结果。已过旧专项无新改动不重跑，集中构建，不每个小改打包。
- 实机覆盖近距、原1.5/1.6km、原8km、20km边界及高速出入；20km内真正loadedBodies/物理回调持续，目标仍可按规则交战，沿途世界飞行票不新增；减速及战斗结束/回收能释放。
- AI常态2–4及极端8分别记录客户端FPS、主线程/物理耗时和同步成本；别把低堆或降精度造成的假收益写成优化。
- 本卡涉及20km端到端支持，允许先按依赖阶段提交，但未通过部分明确待验。不得把4.5km受控测试写成20km支持。原会话串行执行实机，不抢游戏环境，不推送/部署正式包。

## 12-05 实施中
- 第一阶段：AI船坞实体区块独立短租约，计划20km准入/20.5km释放，20tick续期、60tick票TTL；AiFarKeep管理器上限21km。源码尚待专项与实机，不代表20km贯通。
- 已核对实际VS beta.10：ChunkManagement通过ServerChunkCache.updateChunkForced撤销船体票；forceWatchingShips同时影响客户端船体跟踪，故不采用强制远端可见方案。
- 后续仍需预算/性能取证、玩家参战载具及20km调度/武器链；暂不部署。
- 新增AiBodyResidency/AiBodyLease，AiFarKeep续归属时接入，release/维度卸载/心跳过期清票；19项实际helper生命周期检查通过。尚未实机；不将离线票账本当物理保活已通过。
- 继续追到第三道门：CampaignConfig materialize=1800、virtualize=2400；CampaignBodies.schedule按CampaignShell.dropRange虚化，RETURN另有materialize提前回收，shell模式也可能将远机静态化。需按参战身份修改调度，不能仅扩大AiFarKeep。
- 12-05资源快照物理余12542MiB/提交余16758MiB，当前不满足既定10547MiB功能轮或15GB性能轮门槛；尚未开MC。首次编译因树内Gradle768MiB GC thrashing退出；改为本次2GB后暴露裁剪API缺少getActiveChunksSet，已改用既有VsPhysics.activeChunks。最终compileJava通过（56s），19项helper检查通过；未打包/实机/部署，未改游戏/全局配置。
