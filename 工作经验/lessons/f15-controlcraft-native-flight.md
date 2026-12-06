# F15 控制学实飞校准

适用：F15C AC0 原脚本与ControlCraft 2.25.6。证据：[任务卡](../../docs/ai/tasks/2026-12-06-f15-control-input.md)。

1. 脚本身份使用原NBT字符串，归一化CRLF后计算；Windows文本副本hash不同曾误拒绝合法飞机。
2. Lua输出对照不能证明实体舵面方向。原up输入实机压头，负pitch才抬头；第三四轮短脉冲证实forward.y增加。只修适配按键，原蓝图不改。
3. 积分油门让100目标冲到约180；误差比例需求和较快收油后实飞稳定99.1–99.2。不要用直接施力或冻结伪装真实发动机控制。
4. 切模式保留油门，结束先中和拥有端口再交还原控制器。当前仅单人短程通过，专服和长期待验。

源码入口：testflight/craft/CraftController、CraftSessions、CraftMix。
