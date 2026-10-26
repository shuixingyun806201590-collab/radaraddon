# NG 巨炮整体重置：执行记录

- 执行者：Claude Opus 5.5（执行会话 NG）｜审查：按 [REVIEW](../REVIEW.md)，待指派
- 规划：[plan 卡](2026-10-26-naval-gun-reset-plan.md)（第 7 段为用户拍板）
- 基线：`integrate-20261014@5aea2d02`｜分支 `feat/naval-gun-reset`，每块一个提交
- 文件范围：`cannon/naval/`、`munitions/big_cannon/Naval*`、`CbcSynchedData`、`NavalWarhead`、三个巨炮 CBC mixin、巨炮客户端渲染/特效、`naval_*.json`、火控巨炮专属常量、`tools/ai/test_naval_gun_reset.py`
- 测试：`python tools/ai/test_naval_gun_reset.py`（PASS）；`--old` 读 5aea2d02，必须 FAIL
- 构建：本环境无 `libs/`（gitignore），Gradle 跑不了 → 全部 **编译待验**；游戏内全部 **运行待验**

## 基线测试（5aea2d02，本容器）
`tools/ai/test_*.py` 231 个：156 过、75 不过（无 libs / 无 PIL 资源等环境原因，与巨炮无关）。名单存于会话草稿，最后全量对比只看新增失败。

## N1 反射桥 / 后坐 / 识别 / 同步数据钩子
- `cannon/naval/NavalCbcBridge`（新，顶层）：三个织进 CBC 的 mixin（开火、装填、接面）只 `Class.forName` 这一个类；三处都是失败 5 s 后重试（原先开火/装填只解析一次，失败就永久失效）。
- 后坐：`NavalCannonRecoil` Δv = J / 船质量，J = 300 N·s ×弹重系数×装药速度（格/tick，钳速前）。弹重系数 = CBC `durability_mass`/4，钳 0.5–2。6 t 小船 + 基准弹 + 满药 48 → 2.40 m/s（与旧封顶一致），60 t → 0.24；Δv 封顶 4.0 m/s。扭矩同一冲量 ×0.22（旧 = 质量×Δv×0.22，同口径）。
- `NavalCannonIds.isNavalProjectile` 改 instanceof（全仓原本无调用者，N5 钳速开始用）。
- `munitions/big_cannon/CbcSynchedData`（新）：HE/AP/核基类、实心弹、登陆舱三份 `defineSynchedData` 反射复制合一。先挂 `AbstractBigCannonProjectile`（含 TRACER；旧 HE/AP 挂的是 `AbstractCannonProjectile`，漏了 TRACER），缺的键补齐；旧兜底找 INT 质量键是错的（CBC 质量是 FLOAT），已改。
- 测试：`test_naval_gun_fixes.py` 给 ids 桩补三个弹类型（不删验收项），58 项过。
