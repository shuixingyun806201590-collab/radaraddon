# 第七频道战地简报
Codex / hall07 负责，联审交统一组包会话。工作树 C:/Users/3k9s/.codex/worktrees/hall07/radaraddon，integrate-hall07-20261226。基于现装 e6e055beada7，含图例 5436de7721b9、飞行 0963cbbacfac、城市 6910b4069fcb 和科技 88d092e0e0a5。

按 12-26 新方案，范围为战役存档、事件计数、campaign 收发包、传真机和独立报纸。原版模组、战斗数值、战术电台与轮盘不改。归档最近 30 期，保留历史快照。签收按服务器认证、靠近呼叫电台、玩家和期号校验。验收覆盖按日与加急发刊、旧存档、重复领券、翻页回拉、前线数据与词库去重。

## 合线结果

功能 b2760a124，最终联编 96fabd3be0a1 已推登记。合入特殊行动卷宗 595e8ca380fd，快捷栏保留简报和 07-OPS 两个入口。连同现装 BA14C713 共 119/119 项。已通知 guard-50、光电和城市会话，交由 guard-50 统一构建安装。此工作树只做编译验证，未另行替换。新增 campaign 28 的 C2S FieldDispatchRequest 号 5 和 S2C FieldDispatchSnapshot 号 6。旧版客户端和服务端应同步升级，主通道不变。

## 口径与边界

- FieldDispatchData 随主世界 CampaignSavedData 保存日增量和累计，FieldDispatchArchive 最新在前保留 30 期。旧档首次收到创刊号，从启用本版本开始累计。按主世界日界刊发，调时跨多日不凭空补签，回拨不重发。城市解放、失守、特殊行动成功、核爆立即插刊，号外不清日统计。DispatchCopy 每期抽两条军工简讯，排除前六期。历史看板随报存档，只有当前期实时刷新，个人任务只发本人。
- T01 至 T10 读取弹药入场、毁伤回执、战果分配、舰船与载具事件。虚实目标以弹药 UUID 和船号去重。近期 4096 条发射回执在内存中，重启后可能少算仍在飞行中的命中。超低空按击杀时载具底部离地 6 至 32 格判定。损失只计能确认的僚机坠毁、支援机损毁和认领船只沉没。已有玩家情报循环每两秒分摊取样，漂浮后连续搁浅 30 秒记一次。水雷重创阈值为 20% 或致命。T11 至 T14 仅记录可归因的非 AI 核爆，近距以核污染范围估计。
- T15 至 T20 读取攻城、敌方伊尔 76 截击、空投中断、轰炸任务、过期未接行动和科研经费。T18 的断补给采用友军空运被截断。T21 至 T24 读取连续五次点击米露、全员离线静默满 40 分钟回归、连续三夜交战与五期未签收。不存在可直接复用的 offlinePlan、40 分钟进攻系统或 48 小时增减益。心跳使用战役时钟每 48000 tick 只读汇总敌情，停战及暂停有独立显示。没有增兵或变更敌方属性。
- FieldDispatchScreen 使用六种程序化半调插画，资源包可覆盖 textures/gui/dispatch 下的 air.png、land.png、sea.png、nuclear.png、industry.png、front.png。指挥室传真和快捷简报均直接进入，ESC 经父页反向拉镜。已移除厅内 TAOV 读报监听，独立报纸道具保留。服务端检查靠近电台和整笔背包余量，每期每位玩家最多领 20 券。最新一期签收后传真机熄灯，历史未签期仍能翻回签收。

## 验证

两轮离线 Gradle compileJava 成功。合线后 FieldDispatchChecks 连续 90 期、两玩家、六期去重、旧档和 NBT 重读、双端编解码、侦察节拍均通过。另通过 DispatchCombatChecks、HallDeskChecks、HallInboxCheck、HallDeskIntelChecks、HallSituationChecks、XaeroChecks、HallOrderBookCheck、HallFieldOrderCheck、单兵电台 55 项和合同 152 项。工作树同级 desk6/simulation 用模拟玩家和库存执行实际发刊及请求代码，覆盖越距、空间不足、加急插刊、签收重放、日期回拨与失效旧期。desk6/ui/dispatch.png 和 signed.png 为模拟数据及字体的离屏预览。15 帧覆盖五个窗口比例、六类插图和连续点击。

实机验收时请从传真机打开，确认推镜、标题与 ESC 回拉。签收后检查背包增加 20 券、按钮盖章、传真机熄灯，重进不能再领。跨天或完成一次特殊行动后检查新一期、翻页与旧版战况冻结。尚未在游戏客户端或专服验证。
