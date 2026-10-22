# 导弹转向加能量，AGM 扑空后还能拧回来

- 状态：生产源码及探针已返修；最新探针按用户要求未运行，封存/实机待验
- 适用范围：Forge 1.20.1 旧气动导弹；2026-10-13；不含 kind0–5 的 `step()` 刚体
- 检索词：integrateAero availableG 增能 过靶 AGM 回追 /20 /400
- 来源：[气动任务](../../docs/ai/tasks/2026-10-13-missile-aero-grok.md)，审查见 [2026-10-12 气动审查](../../docs/ai/tasks/2026-10-12-missile-aero-review.md)

## 事实与根因

结构过载是格/秒²，速度是格/tick。旧 `integrateAero` 把过载除以 20 后直接加到速度上，少了一次秒/tick 换算，并且垂直分量把速率拉长。0.5° 两侧还在 1 子步和 4 子步之间切换。低速又被 10% 舵效、12 格/秒² 和 0.12° 托住，所以越慢越能掉头。过靶只看空空，而且用的是内核期望方向，不是真实目标视线。

## 修复与无效尝试

转向改成保持速率的旋转，加速度增量按 /400 再除子步。推力和二次阻力分开积。对地/对海用独立过靶状态，错过就不再对同一目标发回头舵。没有把非空空都标成空空，也没有改 `step()`。初次交付未运行探针；历史执行记录见任务卡，本轮按用户要求不执行。

## 探针口径修复（2026-10-13，静态检查）

AAM恢复输入是弹速对LOS角；AGM相对远离角独立保留。生产拒绝会锁存时，探针不能下一拍重新允许；当前玩家AAM/SAM样本不包含AI红外例外。回头后从正面碰上仍是二次接触，必须记录最近接近到再接触的LOS与连续航向历史，不能用最终角度或端点航向差排除。修复位于 `tools/ai/probe_flight_kernel.py`，新版本未执行，不沿用旧版“8次前向接触”结论；总数门槛恢复为原建议2/12。

## 下次如何验证

1. `python tools/ai/probe_flight_kernel.py --jdk <JDK 17>`，非零退出就是失败。
2. 改了 `FlightKernelWork` 再跑现有 kernel 与 g2/g3/g4 回归。
3. `gradlew reobfJar --offline`，确认 sealCores，三个 Work.class 不在发行 jar。
4. 游戏里用高速空中目标做一次扑空：AGM 不应极限拧回命中；正常打静止/匀速船仍应打中。未进游戏就写未验。

## 定位入口

`flight/FlightKernelWork.java`、`flight/FlightPublisher.java`、`guidance/SurfacePass.java`、`guidance/AamRecover.java`、`MissileFlightProfiles.java`

## 关车悬停（10-22）
现象：跟随视角里关车导弹速度掉到 0~2 km/h，几乎停在空中。根因：`coastSpeedCap` 只按关车速度×阻力^tick 衰减，且限制**总速度**，重力加出的下落速度也被削掉。修法：关车时记录世界高度，上限=√(衰减速度²+2g·下降高度)（g=0.05）。不要再做“只限总速度”的关车限速。运行待验。
