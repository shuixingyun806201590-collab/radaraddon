# PvP 打 VS 船没坑：加绝对破坏半径

- 状态：替身回归已验，游戏待验
- 适用范围：`destruction/` 自有武器破坏服务（release/0.1.2 线）；2026-10-25
- 检索词：绝对破坏半径、absolute、PvP 打船没坑、硬甲叠层、absR
- 来源：[任务卡](../../docs/ai/tasks/2026-10-25-absolute-destruction-radius.md)；`DestructionJob.absolute`、`WeaponDestructionService.commit`

## 事实与根因
- 静态推断（未实机证实）：提交走 CBC 累伤，剂量要到 10×韧性；外圈射线有 `capRay` 上限；打不穿的格子 `holds` 挡住后面；直击核心扣前方装甲。整合包 T12–19 的装甲叠几层，后面就几乎不破。
- 现有核心本来就会让正面一层不论韧性全破（`coreLayerDose` 对前方无遮挡的格子给到破坏线）。所以“有时连坑都没有”更可能是爆心落在船外、整发被保护取消，或者船块区块等待超时后按空气处理，要靠实机日志区分。

## 修复与无效尝试
- `R=clamp(0.22p,1,5.5)`，在核心之前对每个域（世界 + 每艘船的船坞坐标系）把世界距离在 R 内的非流体、非 `destroySpeed<0` 格子标 absolute+bored；提交时绕过 CBC 累伤直接 `destroyBlock`。保护、Forge Detonate 过滤和 stale 检查不变。
- 只读已加载区块，不申请租约，每发最多 2048 格。殉爆、接触、被拒的爆炸都不启用。
- 对照测试的第一版只看“T1000 一格都不破”就失败了（核心正面一层 80 格本来就破），必须改看第二层以后。

## 下次如何验证
1. `python tools/ai/test_weapon_destruction.py`：PASS 含 `absolute` 场景（地形、船坞 2.8e7 旋转船体、阶段中途读档、旧档、未加载区块）。
2. 实机：p10 滑翔弹、p18 重航弹打厚装甲船（停泊、侧翻），坑深至少达到 R；日志 `[weapon-destruction]` 行要带 `absR= abs=`；`/radar_destruction status` 里 `absolute=` 计数增长，最后 `jobs=0`。
3. 保护区、战区、战役部件附近同样打一发，确认不破。

## 定位入口
`DestructionMath.absoluteRadius`、`DestructionJob.absolute/armAbsolute`、`WeaponDestructionService.submit/commit/loadedNow`。
