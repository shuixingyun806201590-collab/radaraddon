# 天气广播遇到AI假玩家空通道崩溃

症状：召唤TAOV AI后，RegionalWeatherServer.send→Forge isRemotePresent→NetworkHooks.getConnectionData在channel().attr处空指针，集成服退出。

ServerPlayer不等于有真实客户端。TAOV AiBoundFakePlayer继承Forge FakePlayer，可能进入level.players；必须先排除假玩家并检查listener、Connection、Channel及连接状态，再调用isRemotePresent。不能以频道兼容检查代替连接有效性检查。

本次基线9f57f4326278。修复保留真人天气同步，不删除驾驶员，不关闭天气或吞异常。9项生产发送方法专项通过，去掉保护重现原空通道错误；完整实机仍待验。详见docs/ai/tasks/2026-12-06-weather-fake-player-crash.md。
