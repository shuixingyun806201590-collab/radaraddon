# GPS 返回火控后只剩地图：检查绘制状态

- 状态：历史修复经验，本轮未复测。
- 检索词：GPS FCR 只剩地图 scissor depth blend。
- 来源：[机载FCR-世界图-性能与GUI §4](../机载FCR-世界图-性能与GUI.md)。

## 复现特征与原因
添加 PG 航点后开 GPS、退出再开 FCR，其他控件被裁掉；挖方块才恢复。历史原因是航点循环多次 enableScissor，外层只 disable 一次，GL 状态跨帧残留。
不能只因“界面没显示”就断言 Screen 未关闭。先对照无航点/多航点，再检查裁剪和绘制状态恢复。

## 修复模式与回归
scissor push/pop 用 try/finally 配对；恢复 depth/blend/shaderColor/cull。不要在共用恢复函数里随意 disable 调用者拥有的 scissor。
入口：`WsoStrikePainter.drawPackage`、`WorldMapApi.restoreGuiAfterBlit`、`WorldMapEngine.mapOpen`。
验证无航点/多航点、连续进退地图与火控、缩放、关闭界面、光影开关；纯渲染修复通常不需协议升级，按实际字段变化判断。
