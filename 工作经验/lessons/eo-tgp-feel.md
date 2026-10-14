# 吊舱手感：限速丢输入、10 Hz 跟踪跳动、视场跟玩家 FOV

- 2026-10-14；任务卡 `docs/ai/tasks/2026-10-14-eo-tgp-feel-grok.md`。源码改动已做，运行待验。
- 症状：吊舱“手感怪”。快速甩鼠标转不到位；锁定移动目标画面一顿一顿；变焦要滚十几格，且 FOV 大的玩家吊舱也很广。
- 已证原因（读代码）：`EoCameraMath.limitGimbal` 120°/s，控制器停手 0.1 s 后把未转完的目标角改回当前机械角（丢输入）；跟踪实体时镜头取服务端 10 Hz 的 `aimPoint`，无插值；`onFov` 用 `玩家FOV × 倍率`，滚轮为连续对数变焦。
- 修法边界：画面平滑只在 fresh TRACKING 用客户端插值实体，MEMORY/ACQUIRING 只缓动到服务端点，避免显示被遮挡目标的实时位置；服务端观测/发射/制导不动。
- 热像：常量灰度涂满物体会像剪纸；用可见光明暗调制温度、天空压到最冷、光晕邻点也做深度判定（防透墙）。
- 验证：`test_eo_tgp_feel.py`（纯函数）、`test_eo_field_client.py`（视场与玩家 FOV 无关），GLSL 由 glslangValidator 通过；游戏实测见任务卡清单。
