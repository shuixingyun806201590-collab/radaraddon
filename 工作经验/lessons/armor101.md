# AI 炮塔配置与实际转速不符

## 证据
GroundTurretMount.resolve 在真实 CBC 分支提前返回，原来只有 TEL 读取 yawSlew。GroundMountServo 原来给水平接口的最大基础指令为 100，后面还有车体补偿。Create 0.5.1.j 的 convertToAngular 和 CBC 5.8.3edited 传动合计每 tick 0.0375°/单位，在 20 TPS 时对应每秒 75°，单改 GroundGunSpec 无法限制这个分支。这个数值无法单独解释半秒完成 180° 的观感。

## 处理与验证
在 GroundTurretMount.layMount 的车体补偿后限制 AI 接口速度，保留共享玩家伺服。N1000 只驱动主炮座，其余三座跟随实际姿态。大型炮塔掉头可能超过 190 tick，注意 GroundGuardReview 是否在持续接近目标时误触超时。重置计时须依据新的最小误差，不能只看是否在转。

运行 `python tools/ai/armor101/run.py` 检查炮塔外壳规模、AI 限速、玩家分流和转向闭环。联机观感与实际机械运动仍需实机。见[任务卡](../../docs/ai/tasks/2026-12-26-armor101.md)。
