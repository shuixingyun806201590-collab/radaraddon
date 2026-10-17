# AI 无挂载备用弹、假发射与跨世界武备缓存

- 适用：2026-10-18 ACM-R2，基线 e970a3b9；源码分支 feat/acm-r2-joint-20261018。
- 症状/关键词：DsFireGate、无挂架仍投弹、void 挂架返回成功、同船号换世界、附近找弹误绑、执行故障污染选牌。
- 已证根因：tryLittleBomb 在真实挂载失败后从机腹生成弹；其它 AGM/JDAM/ARM/鱼雷/MK62 也有备用生成。发射门信任旧 procedure 的返回而不确认弹体归属；NEXT_FIRE/LOCK/CACHE 仅按船 ID，换 ServerLevel 可继承另一世界事实。
- 行为证据：test_acm_r2_fire_gate 对实际 gate/adapter/context 注入装载与生成边界；原样移植基线 tryLittleBomb/spawnLittleBomb 后，“无挂载不得生成弹”失败。test_acm_r2_loadout 编译完整基线 scanner，同船号另一世界无挂载却继承武备；新码不继承。
- 修正：统一门只用真实挂载；加入事件只收候选，返回时核对实体已进对应 ServerLevel 或逻辑弹运行时。ARM/GPS 只交接本次确认弹体，取消附近搜弹和延迟搜弹；本轮不改寻的规律。缓存按运行世界隔离，退役/卸载/停服清除。
- 无 BE 小炸弹挂架需要沿既有 loaded-only palette reader 扫描，不能只扫已有 BE；有上限的扫描遗漏视为未观测，不凭空补挂载。弹数未知用 -1，不解释成无限。
- 诊断扩展写入同一 DsLearnEpisode/Log 的 auditVersion=1；缺项 UNKNOWN，8条/局、至少20tick间隔、单条2048字符，沿原64KiB文件/异步队列限额。拒发/未知/异常不会自动变成选牌奖惩；观察者真值禁止进入该 actor 事实集合。
- 不可用试法：看到枚举/true 返回就认定发射；附近取一发弹当本次回执；用仿真/字符串守卫代替游戏证据。
- 限制：MC/VS/真实挂架与 palette 边界仍待游戏验收；其它旧生成弹入口、全武器弹药事务与结果关联尚未闭环。不能宣称整个 R2 完成或游戏 AI 已变强。
- 回归：三个 test_acm_r2_*.py；旧学习日志/链接及 ACM 接线测试；完整 reobfJar + sealCores；游戏逐武器投放/拒发/重载/清场后核对。
