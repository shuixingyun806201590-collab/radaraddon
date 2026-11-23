# 多船同屏掉帧：VS 让船区块画全部 6 个面

- 状态：已修待实机验证｜2026-11-23｜卡：[SHIPFPS-1](../../docs/ai/tasks/2026-11-23-shipfps1-many-ships.md)
- 症状：20 多条大船同屏约 30 帧（用户）；容器 20 船 57.7→87.5 ms/帧（Embeddium）。
- 证据：spark 渲染线程 Java 侧只多约 4 ms，`SodiumWorldRenderer.drawChunkLayer` 多 15 ms；VS 2.3 `mod_compat.sodium.MixinDefaultChunkRenderer.cancelBlockFaceCulling` 对船坞 section 返回 ALL（javap）。
- 修：相机换到船坐标后按 Embeddium 原规则剔面（`ShipFaceCull`，mixin priority 900 抢在 VS 前）。容器 87.5→71.9；倾斜船舱内外截图与原样一致。
- 不变量：船坞 section 的面剔除必须用**船坐标里的相机**；拿不到船就退回 ALL。HEAD 注入里 `setReturnValue` 会取消后续注入，priority 低的先跑。
- Create 在 VS 船上走 Flywheel 逐船实例化（`renderShipTiles`），不是逐个 BER；它的成本在 GPU。
- 无效试法：无。llvmpipe 下 GPU 侧数字只作比例参考。
