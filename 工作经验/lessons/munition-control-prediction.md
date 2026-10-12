# 逻辑弹控制与预测边界

检索：滑翔弹定速、FlightGuidance、舵角存档、预测过期、未知高度、封存公式。适用：2026-10-12 G2核心，主353/munition3；纯核心与世界替身已验，滑翔弹实体尚未接入。

## 证据与原因

旧Glide_bomb_trailProcedure在10tick后禁用重力、push，再朝速度2插值；直接复制到六自由度会形成第二个速度写入者，让无动力弹凭空补能。直接删掉而不给目标→舵面接口，又会失去制导。因此先提供注册观测适配与固定子步控制，再迁移实体。

## 已建立的边界

- MunitionGuidanceAdapter仅采样目标，Runtime每4tick错峰刷新；过期/丢失目标回中舵，不维持固定速度。控制公式仍封存在FlightKernelWork，每tick4子步；显示频率不能决定飞行精度。
- 舵角属于MunitionState，先写FlightStepResult，再随碰撞许可提交。切换/重启不能归零，世界等待不能只推进舵面。新受控profile缺舵角存档须隔离；旧无控profile按零兼容。
- 预测复制输入、只读不可变配置；一个共享线程，64键/每键5Hz/1200tick上限。版本/代次/session匹配才可读取；新请求立即使旧结果不可用。render只读，不触发轨迹计算。
- 基础高度只代表近似；NaN/越界是未知。逐路径网格扫掠，不能只测端点，否则会穿过中间高地。未知前缀不能因后段有高度而变成“可靠命中”。
- 仅裸源码测试不足：正式jar已经删除Work.class，必须再用jar运行纯内核测试以验证封存加载和新类型依赖。

## 回归

`tools/ai/test_munition_g2_core.py`：9186项，含预测与实际逐字段一致、200弹确定性、零速无动力、舵限/失控、请求合并/取消、未知地形；10000控制步分配0。
`tools/ai/test_munition_g2_boundary.py`：18项，含只读目标、权限、非零舵角存档、损坏隔离。
前者加 `--jar <绝对jar路径>` 验证封存产物。游戏命中、射程、TPS/FPS及HUD风场落点范围另验；不要把这些数学结果写成实机通过。

失败试法：旧存档测试按对象equals比较新增guidance会误报（观测应重取，不能持久化旧激光）；改为明确断言恢复后inactive，同时仍逐字段验证所有物理状态与非零舵角。

源码：flight/FlightKernelWork、ControlSurfaceProfile、prediction/；munition/runtime/MunitionCodec、GlideBombGuidance、MunitionPredictions。
