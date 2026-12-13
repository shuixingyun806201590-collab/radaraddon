# 战役身份、增援与出弹收据

来源：[实施卡](../../docs/ai/tasks/2026-10-19-regional-campaign.md)。本条是生产状态类测试及源码接缝检查，游戏运行待验。

- 永久身份不能用 VS 船号。存档必须保留损伤、弹药、燃料、诱饵、任务、目的节点、过渡状态及完整库存；重载后分配器须越过已用 contact ID。
- 增援额度在战斗建立时抽一次。轮询、多个玩家进入、重载不能重抽；途中被毁/取消也保留已派数量，并设置下一次出发间隔。
- 延迟发射不能在请求时算已发。记录待发 UUID，原生 BE 出弹前核对同 UUID；逻辑层已接管后清除预留，重载的旧动画不得再次扣弹或造弹。
- 先恢复存档中的逻辑弹，再允许新发射接入静态运行表；否则先到的发射回调会创建空运行表，遮掉存档弹药。
- 击毁账和贡献奖励账分开；旧战役单位、销毁收据不能因表示消失而删除并重新生成。管理员清理不进入击杀奖励。

证据：`tools/ai/campaign-tests/CampaignCoreChecks.java` 实际调用生产状态类，覆盖重载、一次抽签、串行间隔、取消名额、损伤库存、重复击毁、贡献总额和离线待领。没有游戏世界/网络/物理的测试不能证明跨模组提取防护或崩溃恢复已经验收。

## 2026-10-22 实体化来源（契约 `test_campaign_arrival.py`，游戏待验）
- 模板查找只翻 TAOV 五个内置表；本模组 `ai_vehicles/bundled.json`（FOX2/3、il-28 变体、xgetl）是独立表，10-21 日志 `noxes-FOX2 not found`。现先查五表再遍历 `view()`。
- 舰艇出生点不得在任一玩家 `virtualize` 内（原先 1800 内当场实体化）。等名额的虚拟飞机停在"玩家→本单位基地"方向线上，不再绕玩家转圈。
- 大写文件名蓝图被 MC 资源加载拒收（Invalid path），靠 `DsBundledAiSchematics` 从 jar 注入（added=7）；`rseji-AGM.nbt` 内部键是 `rsAGM`。

## TAOV 回收钩子（10-22 日志，`blocksPoolDiscard`）
- 现象：`TAOV pooled hull N` 后约 10 秒 `lost ship 0 while LIVE`；导弹击中战役飞机同刻 pooled、爆炸伤害 0，单位满血回虚拟层。
- 根因①：`virtualize()` 自己 `discardAi` 没进 `TEARDOWN`，被当成 TAOV 回收先 revert（船号 0），随后"船还在"分支又写回 LIVE。
- 根因②：弹头空中击杀/核弹先记伤害账本、立刻 `discardAi`；账本要到 flush 才送达战役，钩子先看到"没挨打"。
- 修：拆船一律进 `TEARDOWN`；钩子先 `ShipDamageEvents.flush`，死于结算时不在钩子里二次 discard（`DISCARDING`，下个调度 tick 补删）。`test_campaign_pool_guard.py`。实机待验。
- 10-22 Tor 炸不死：爆炸伤害按节点中心128格预筛，载具在200~800格外被跳过，方块又受保护；改按部件自身坐标。
- 10-22 地形复原 CampaignScars：place()+武器破坏记首个原状态；reset 全复原，原地补建先填坑。

## 公路测试车队（2026-12-12，实机待验）
- [任务卡](../../docs/ai/tasks/2026-12-12-road-convoy.md)：独立车队存档，TAOV船号之外核对永久UUID slug；旧CampaignBodies模板重建不保存真实缺块，不可直接复用为受损车队回存。
- 该卡车是固定432格无武装结构；结构损伤图用于缺块/轮胎往返，不等同任意VS船的库存/装配体序列化。恢复失败保留原记录并暂停，不能悄悄刷健康模板。
- 生命周期/实际NBT/重复奖励/轮胎门控29项通过；完整游戏中的驾驶、受损轮胎恢复、性能另验。

## 合同页领取（d66d382df1c8）
战役和车队只登记主世界 rewards。公司大厅合同页通过 CLAIM_CAMPAIGN 按发包人领取，刷新只读。旧收据按 UUID+m/r 分别检查，分次领取保留 Taken 差额，不能用原行金额直接汇总。主通道 386，没有新增消息编号。test_strike1_bomb_contract.py --no-preview 检查旧收据、满包分次、连点、研发桥恢复和同步。世界内持久化待实测。
