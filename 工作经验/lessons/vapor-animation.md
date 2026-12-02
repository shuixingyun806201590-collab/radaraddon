# 凝结云动画低帧感：帧间时间与稳定粒子身份

- 关键词：VAPOR 凝结云 动画卡顿 partialTick 老世界 float swap-remove 翼尖尾迹 UV
- 状态：2026-12-02 源码反例及 Java/顶点记录隔离验证；完整构建、实机与 BSL 显卡帧时未验。详见[任务卡](../../docs/ai/tasks/2026-12-02-vapor-animation.md)。
- 适用：`client/vapor` 默认 `puffs` 及共用的翼尖带/备用雾片、体积模式；与天空 `dhground/client/cloud` 是不同系统。

## 根因与最小修复

1. `double t = longTick + floatPartial` 先在 float 中做加法，最后赋值 double 已无法恢复精度。旧源码真实 Java 反例：2^24 世界 tick、144 帧输入的 1 秒窗口，时钟最大跳 2 tick；不是测得游戏 FPS。显式写 `longTick + (double) partial`，同帧所有消费者复用它。
2. puffs 出生于 `tick - 1 + double f`，清理于 `tick - 1`，绘制于 `now - 1.0`。保留这一 tick 的插值窗口，不能为“更及时”改成 prune(tick) 或提前绘制未出生粒子。VS 船上雾团仍走已有的每帧 render transform。
3. `prune` 用 swap-remove，数组索引不是粒子身份。旋转若来自 `i`，清理另一个粒子会突然转动存活粒子。旋转在 add 时固定并随其他数据搬移；用独立有界序列，不消耗原发射 RNG。clear 一并清理序列和 last。
4. 翼尖带的摆动不能用随新点入队变化的序号 `k`。改成连续的 `now - birthTick`；固定相位偏移保留正常有头、每 tick 采样时的旧整数 tick 相位，停发和头显隐不再改变旧点相位。
5. 可平铺 UV 在 float 转换前减去整数相位。整层雾片统一减整数；一整条翼尖带共享一个整数原点。不能逐顶点单独 fract，否则跨周期端点从 0.99→1.01 变成 0.99→0.01，插值穿过错误纹理区域。
6. 体积模式先 `(now / 20.0 % 1000.0)` 再转 float；原先是转 float 后才取模。保留既有 1000 秒周期，不声称它是噪声的严格周期或已解决其边界跳变。

## 排除误判

- `AERO_TICKS=4` 限制后台气动场任务，不等于动画只画 5 FPS；不要提高昂贵模型/翼面扫描频率来掩盖丢失的 partial tick。
- 历史 BSL“隔一画一”早已在 `560a7af5` 撤销，当前源码只有陈旧注释；按真实代码而不是注释判断节流。
- 用户现场 jar、gameTime 与 GPU 帧时未取得。代码反例解释一种局部低帧动画机制，不能排除真实掉帧或非默认模式形状更新的节奏。

## 验证入口

- `tools/ai/vapor_animation_regression/run.py`：实际 Java 表达式、原样 VaporPuffs/Trail + 外部顶点记录器；出生/清理、60/144 FPS、暂停、swap-remove、船局部帧、RNG 不变。
- 同目录 `uv_probe.py`：真实 PreviewMesh 顶点、共用 UV 原点与连续尾迹、实际体积时间表达式。
- 普通 Python double 不会自动复现 Java 的 long+float 提升规则。基线失败应明确保留，候选零失败也不能冒充完整 Forge 编译/游戏验收。
