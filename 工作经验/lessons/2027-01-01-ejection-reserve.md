# 弹射分离后的救生伞与跳跃键

01-01 · Codex / cannon1230 · integrate-cannon-1230@f4ebe7dd41df，基线 7484861d5000。独立通道 parachute 3 需双端同步。

- 旧版在 EscapeSeat 分离时直接开伞，失败后附加缓降。保留座椅脱离检查与速度处理，清掉乘坐残留的着地标记。只给当次离座的飞行员同步座椅编号，普通胸甲拉伞使用零。过期请求不能回落到消耗胸甲。
- 同步时记录跳跃键是否按住。客户端持续更新按键状态，只允许下落中、窗口有焦点且未开界面时的新按下。服务端按玩家、座椅、维度和可开伞条件复核，先取出资格，再执行可能同步触发上车事件的开伞。挂载失败须移除残伞，符合条件时允许重试。
- 验收用 tools/ai/test_ejection_reserve.py 抽取实际分离、请求和清理代码，在世界与玩家替身上回放。覆盖空胸甲与有耐久、重复和过期请求、失败重试、失效清理。JUnit 检查新按键与封包往返，飞控回归 318 项通过。
- 证据 D:/CodexBuilds/cannon-delivery/reserve-0101，reserve.txt、flight.txt、tests.txt 和 jar-check.txt。Gradle 96 suites {'tests': 404, 'skipped': 0, 'failures': 0, 'errors': 0}。海猴客户端读回 DD67FD23，清单 334/334。未启动游戏，专服由用户同步。
