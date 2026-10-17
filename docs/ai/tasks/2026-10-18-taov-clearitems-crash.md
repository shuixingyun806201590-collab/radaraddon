# TAOV clearItems 延迟 NPE 炸服

- 状态：runtime-pending
- owner：Grok / 本会话；构建负责人：本会话
- 基线：实现树 `D:/5-deploy` `integrate-20261014`；对照 TAOV 0.7.21 `lambda$clearItems$5`、CC 2.25.6 `Executor.tick`
- 文件范围：`mixin/taov/MixinAIManagerClearItems.java`、`mixin/controlcraft/MixinControlCraftExecutorSafeTick.java`、`mixins.radaraddon.json`、经验/交接

## 目标与验收
- 用户想得到的行为：ACM 训练中 AI 自毁/换局后游戏不崩。
- 成功条件：`toMinecraft` 空 AABB 不再进入 EventBus；下一局能继续。
- 必读：本卡、`工作经验/lessons/taov-clearitems-npe.md`

## 本轮实施任务
- 包一层 `clearItems` Runnable；隔离 ControlCraft 延迟 `run()`。
- 不改协议、不改船坞/网络共享文件。

## 排查与进度
- 事实：01:16:25 `Mama, I just killed a ship(no mass)`（3835/3836）；01:16:32 `clearItems$5` → `toMinecraft` NPE 炸服。间隔约 125 tick。
- 已改：上述两个 mixin。
- 下一步：全退再进后重训，确认自毁+7s 不炸服。

## 交付与复核
- 检查：`reobfJar --offline` + `sealCores` 通过；三包 `4DCF76D7…` 59773941
- 运行验收：未运行；须全退再进
