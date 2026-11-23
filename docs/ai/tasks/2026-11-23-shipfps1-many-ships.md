# SHIPFPS-1 多艘大型 VS 船同屏掉帧

- 执行：Claude（session_01AcTM7PRsURAnr8n1xqoDeA）｜审查：用户 11-23 免审（token 紧）｜分支 `perf/shipfps-1`（基线 integrate-20261014）
- 用户 11-23：一处 20 多条大型 VS 船，约 30 帧；无光影；船上 Create 机械多。禁止降设置/渲染距离/画质/自动降参。

## 容器台（TK-017；`tools/ai/shipfps/`）
5×4 网格 20 条船（32×9×12 壳，约 1800–2000 方块，钢/石砖/木/玻璃，两层甲板、隔舱），离地 12 格并冻结；相机在一角斜看全场，渲染距离 16。每轮测 40 s 帧时 + spark `--thread * --interval 2`。`build.sh` / `run.sh <none|plain|create> <emb 0|1>`；`-Dshipfps.cull=true` 为替身剔面混入，`-Dshipfps.verify=true` 把船偏航 35°、横滚 12° 后拍 5 张（3 张舱内）。

## 结果（llvmpipe；GPU 侧数字只作参考，结论以渲染线程 CPU 归因为准）
| 场景 | Embeddium | 无 Embeddium |
|---|---|---|
| 无船 | 57.7 ms | 78.3 ms |
| 20 船纯方块 | 87.5 | 90.7 |
| 20 船 + 约 3000 个转动 Create 件（马达/轴/齿轮/大齿轮/飞轮/风扇/齿轮箱） | 91.7 | 104.3 |
| 纯方块 + 本修复 | **71.9** | — |
| Create + 本修复 | **85.6** | — |

- 归因（Embeddium，纯方块）：渲染线程 Java 侧 2.9→7.1 ms/帧（VS 客户端 tick 船数据 JSON 增量 0.74、生物群系/区块查找约 0.6、netty 0.7），其余是 `drawChunkLayer` 绘制（37.6 ms，llvmpipe 光栅）。
- Create：Flywheel 经 VS `InstanceWorld.renderShipTiles` 逐船实例化，约 12 ms 全在 `drawInstances`（光栅），Java 侧约 0.5 ms；**没有**退回逐个 BER（`renderBlockEntities` 0.03 ms）。
- 根因（可修）：VS 2.3 `MixinDefaultChunkRenderer` 对每个船坞 section 返回 `ModelQuadFacing.ALL`，船的 6 个朝向全画，船几何约翻倍；本模组旧 `MixinEmbeddiumShipFaceCulling` 同样（priority 2000，实际在 VS 取消后才轮到）。

## 修复（`0a8f0347`）
`MixinEmbeddiumShipFaceCulling` priority 900（先于 VS）→ `client/embeddium/ShipFaceCull`：相机用 `VsPhysics.pointToLocal(ship, cam, render=true)` 换到船坐标，每帧每个区块列缓存一次，再按 Embeddium 原规则（±3 格余量）求可见面。查不到船 / 开关关 / 异常 → 仍 ALL。开关 `radaraddon-vsr-client.toml` `shipRenderHeal.shipFaceCulling`（默认开）。
- 验证：替身（同逻辑、直接用 VS API）容器 87.5→71.9；倾斜船舱内 3 张与关闭时逐像素相同，舱外 2 张只差移动的史莱姆。真模组类编译通过（`-sourcepath` 单文件），未整包构建。
- 运行待验：真模组路径（`pointToLocal` 渲染变换）、用户整合包真显卡帧数、光影（Oculus 走自己的剔除，未测）。

## 未做 / 下一步
- 本模组部件组（雷达、炮塔座圈、AIRC 等）未上台：依赖闭包拉进整个主类，替身成本高。静态看：多数船载 BER `shouldRenderOffScreen=true`（每帧不做视锥剔除），GeckoLib 舵机/车钟/AESA 每帧重建模型；数量少时开销小，需用户 spark 定量。
- 用户实机先要：`/spark profiler start --thread * --timeout 60` 在掉帧处，报告码给我们按本卡方法读。
- 无效试法：无。
