# 战区随机 VS 停刷

执行：本会话 Codex。基线 integrate-sead-dead-20261210@19311d9。
用户要求先移除战区随机 VS 野怪，再讨论有目标、有限数量的交战流程。

- 删除 CampaignRuntime 每节点周期随机战斗机/舰艇/直升机/轰炸机生成块，不依赖旧存档配置默认值。
- TAOV commonGeneration / bomberGeneration 在玩家位置及最终刷怪位置拦截战区自然生成，沿用其 NOT_AVAILABLE 失败路径；只用反射跨模组调用。
- 战区按 regions 外轮廓判断，已占领据点/基地保护洞不恢复自然生成。
- 保留节点固定防御、遇袭增援、入侵者响应、管理员批准空袭及显式 TAOV 战斗。没有清理或篡改存量单位/玩家船/存档。
- 移除巡逻生成后，旧 patrol 配置/NBT 暂留兼容，不再触发随机生成。

证据：编译依赖 TAOV0.7.2 和海猴实际0.7.21 的 ShipGenerator 字节码均在 common/bomber 开头检查附近数量；实际位置在 spawnVehicleFromUnit 前生成，故仅拦玩家位置不足。失败结果不进入 SUCCESS 后续。
验证：reobfJar/sealCores 成功（2m6s），源码 af15792cc；海猴已退出时备份 C730B05D 并部署 B1DFB107，回读 hash 一致。TAOV 分离源码契约原检查15过2失败：一个需适配本次自然/显式战斗拆分，另一个只因原 touch 分支早已增加花括号；修正断言格式后重跑。实机待验。后续玩法只讨论，不在此任务实现。
