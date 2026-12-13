# 攻城车辆生成后 GroundTacTelemetry 空指针

- 2026-12-13，战役服务端。旧版复现，修复版离线回归通过。实际存档复验待做。
- 证据见海猴 crash-2026-12-13_23.07.27-server.txt 第 10–14 行，23:07 的 latest.log 第 8131、8134–8135、8221–8224 行。对应[步坦任务](../../docs/ai/tasks/2026-12-13-urban.md)，修复 4f09c029c。

## 事实与根因

IFV8 车体 86 生成后不久，GroundTacUnit.tick 在 GroundTacTelemetry.sample 读取 GroundTacGun.ammo 时抛出 NullPointerException。旧 GV-5 日志固定显示 T-72，真正车型看同船号的构建完成行。事件监听器清单开头的类名不指示抛错位置。

CampaignGroundTanks.createTac 能创建只负责导航的 GroundTacUnit。包装对象 gun 存在，但其 gunnery 为空，tick 已允许该状态。旧遥测只按 rcws 是否存在选择数据来源，读取 ammo 和 blockReason 时均假定有后端。缺少本地组件的普通单位查询状态也有相同风险。

## 修复与复验

1. GroundTacGun 两个状态读取入口都沿用已有 GroundTacNoGun 缺省值。导航专管车辆标记 driver-only，计数只代表本层。保留遥测和采样节奏。
2. 运行 `python tools/ai/ground_telemetry/check.py`。用 983729719587 的实际源码复现原异常，再测当前源码。真实 tick、适配器、遥测、JSON 和状态指令读数参与测试，游戏环境与外部控制器用替身。四类单位共 28 项。
3. 实机回到同一围城区域，观察首次生成、至少两次周期采样和重新读档。核对同船号记录，确认无该调用栈。无须删除存档、移除载具或关闭遥测。
