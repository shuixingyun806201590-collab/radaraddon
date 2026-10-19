# 战役全线审查（2026-10-19）

状态：源码修复 + 离线守卫通过；**游戏待验**（无 MC classpath）。

## 最致命的几条（先看）
1. **逻辑弹哑火**：`CampaignCombat.adopt` 快照前没记出生点；`NavalWarhead.explode → isArmed` 把命中点当出生点，距离 0 < 12 格保险 → 静默不爆。凡是不经 `FleetLaunch.spawn` 生成的弹（ONIKS、未布置节点的 PAC）全中招。修：adopt 前 `rememberLaunchContext`。
2. **一个刷不出的单位卡死全图实体化**：`nextSpawn` 在尝试前就占用，候选顺序固定。修：每单位退避 + 按距离排序 + 每轮最多试 3 个。
3. **ASM HUD 位被掩掉**：解码 `& 0x3F`，ASM 是 bit6。修：按 `CODES` 掩码，频道升 v5。
4. **慢船看不见**：对海也走完整雷达模型，低速被 MTI 压掉 → 不交战。修：水面/地面目标走视线搜索。
5. **单位只打区内**：区与区之间的海面谁都不打。修：1800 格内乘载具玩家也打。

## 原则
- "某步失败怎么办"每条都要有出路：退避、换址、自毁、回滚、超时，不能每秒原地重试同一件事。
- 只看"真正看见"的时间（`trackSeen`），不要拿被打后的 `lastSeen` 当航迹。
- 战役雷达不挂 TRACKING 发射器（会让 6 km 内所有 RWR 报锁）；锁定走按目标船号的照射 + HUD LCK。

## 验证
`tools/ai/test_campaign_threat_hud.py`；运行时看 `/campaign debug` 的火控行、节点放置诊断（按原因计数）。
