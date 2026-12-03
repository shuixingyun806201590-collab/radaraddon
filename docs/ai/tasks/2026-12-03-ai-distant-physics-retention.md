# 远距离 AI 船体物理保活与地形加载分离

- 状态：planned；owner：由用户转交的另一会话认领；构建/实机负责人：原AI性能会话，勿并行开游戏；reviewer：非实现者，待定。
- 基线：fix/ai-runtime-perf-20261203 @ a9a5d912b；来源 D:/CodexBuilds/radar-ai-perf-1203；必须另建隔离worktree，勿改原验收树。
- 主卡：2026-12-03-ai-runtime-perf-four.md；先读D:/5/AGENTS.md与AGENTS_HANDOFF.md。主会话继续功能验收，本卡可并行做源码定位/设计/必要实现，不重复旧检查。

## 已知事实与未证实点
- 真实8机受控200m/s，4次有效样本三类飞行票均0，实际假驾驶员8、视距登记0；新生物群系保护实际计数936。
- 后续速度与物理回调均归零，最大位移约2703.86m；持续采样及减速/清理阶段没有通过。没有新的OUT_OF_RANGE回池日志，不能直接按回池处理。
- 隔离VS配置shipLoadDistance=1500、shipUnloadDistance=1600。原会话正在用仅隔离8km/8.5km范围与loadedBodies诊断作比较；默认范围卸载是待确认假设，不把源码推测写成已证根因。
- 小证据 docs/ai/evidence/2026-12-03-ai-flight-default-range；完整JFR/log在build/ai-perf-live/run-flight-default-ship-range-failed。受控测试隔离了TAOV气动力，不是自主空战性能证据。

## 任务
1. 沿实际VS2.3加载/卸载条件查ServerShip数据与LoadedServerShip物理对象的区别，确认停机是unload、static还是控制附件丢失；结合主会话的新比较结果，不重跑相同失败轮。
2. 设计并实现最小的“我方需要实体作战的AI船体保持物理加载”路径，和世界地形区块请求分开；不默认把全服所有船的载入半径统一拉到10km。
3. 保留玩家/野生AI/停放船边界，范围/数量预算、战役虚拟化/回池/删除/换维/关服时释放；不让失去所有权的船永久保活。
4. 优先复用VsPhysics与既有VS生命周期接口；不能靠让假玩家恢复整圈视距票来保活，也不能重新给高速AI沿途世界挂地形票。
5. 先在任务卡登记自己的最小修改范围；可增加独立helper/mixin，涉及AiFarKeep/CampaignBodies/VsPhysics的重叠改动提供明确补丁与提交，不覆盖原工作树。所有实际物理业务走VsPhysics。

## 交付/验收
- 输出源码依据、清楚的状态生命周期和必要修改/专项反例，单独提交，告知用户分支与hash；未实机明确标待验。
- 真实10km级飞行、保持loadedBodies、物理回调不中断且世界飞行票不增，随后回收/虚拟化可释放，才是目标验收。原会话串行执行此项，不擅自抢占游戏环境。
- 不推送/部署正式包，不改变用户全局VS范围以掩盖问题，不声称4次短样本等于持续飞行通过。
