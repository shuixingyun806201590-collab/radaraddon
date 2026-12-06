# Seat2眼部查询等区块
2026-12-06实机JFR确认Seat2.baseTick → updateFluidOnEyes → radaraddon$loadedEyeFluid → getChunkBlocking。Create旧保护只认AbstractContraptionEntity，Seat2继承PathfinderMob漏网。

Seat2加顶层LoadedEyeFluidProbe，只影响眼部查询。服务端缺块返回EMPTY，已加载水走原逻辑；普通实体、玩家、弹体、碰撞不扩大豁免。22项生产redirect计数替身检查、reobf/seal通过；实飞收益待验。

CSV速度是相机XZ估算；server_tick_ms是最后完成tick。后续JFR与原484ms帧不重叠，不能宣称解释原帧全部停顿。
[证据/待验](../../docs/ai/tasks/2026-12-06-rain-flight-stall.md)
