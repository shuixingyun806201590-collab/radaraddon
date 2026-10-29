# 操作台线挡视野 / 部件像贴图：线走背面 + 纯网格 3D 部件

- 状态：替身与编译通过；游戏待验（PL-008 A3）
- 适用范围：`console/ConsoleCablePath`、`client/console/*Mesh*`；MC 1.20.1 Forge 47.2.0；2026-10-29
- 检索词：操作台 线缆 挡视野 背面走线 接线示意 剪线 部件 3D BEWLR builtin/entity 顶点预算
- 来源：[A3 卡](../../docs/ai/tasks/2026-10-29-pl008-a3-aplus-3d.md)；`tools/ai/test_console_a3.py`；TK-007 §3.10/§18

## 事实与根因
- 剪线命中是服务端用共用纯函数 `ConsoleCableGeometry.points` 求交：改走线必须改纯函数，客户端渲染与服务端命中才一致。
- 只看"不进面板正面棱柱"会选出钻进框架 / 墙体内部的路线：正面看不到，背面也看不到。要第二评分（埋进实心方块的长度）。
- 内角（竖板背面正对另一块竖板正面）时背后穿出点本身就在别人正面：必须允许改从底下穿出。
- 正前方被本台方块挡住的面（核心贴框架那面）不能算正面棱柱，否则贴着它的面板永远"违规"。
- 斜台下沿端口沿法线插 4 px 会穿出方块底：插入深度按方块边界收短。

## 修复与无效尝试
- 走线 = 候选（6 轴序 + 2 台下 × 两端 2 种穿出）评分取最小；正面接线示意（旧悬链）只在手持线缆 / 剪线钳时半透明画，剪线两条都测。
- 部件几何只写一份（纯 `ConsolePartMesh`），面板 BER、物品 BEWLR、测试、预览共用；JSON 方块模型做不出圆柱（只 22.5° 档）。
- 无效：直接按旧占位顶点数当预算——真 3D 近档必然多（1.3×）；改为中 / 远档 ≤ 旧 + 近档缓存回放。

## 下次如何验证
- `python tools/ai/test_console_a3.py`（含 `--mutate`、`--preview DIR` 看图）。
- 游戏：摆模板，正面无线、背后分色、手持工具出示意且能剪。

## 定位入口
`ConsoleCablePath.route/blocked/buried`、`ConsoleCableGeometry.fronts/solids/ghostPoints`、`ConsoleCables.cutRay`、`ConsolePartMesh`、`ConsolePartMeshCache`、`ConsolePartItemRenderer`。
