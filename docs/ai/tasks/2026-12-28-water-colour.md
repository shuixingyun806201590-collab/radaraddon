# 联机海面出现整区块灰色替换

guard-50，integrate-flow-1228，D:/CodexBuilds/flow1228，海猴 1.0.0-alpha。对照真实区块物体材质、地形 L0 水样和水体纹理。使用隔离专服和单槽 TK-017，不修改运行配置或旧地形规则。

追加退出联机时 DhGroundObjectClient.startBuild 空拆箱。核对逐组淘汰、首次提交、等待唤醒与换世界清理，在独立 JVM 构造缺失版本并直接调用真实构建入口。

追加多人飞行采样 1798441207517，64,214 帧。范围限本包观测几何批绘、合成分段、物体包材质判别、真值列排队与地图标签。原服 CSV 与隔离专服同场回放分开报告。

追加 ImmediatelyFast 可选快速上传注入冲突，核验 fast_buffer_upload 真、假及无 ImmediatelyFast，隔离环境区分 MixinExtras 0.4.1 / 0.5.3。

## 取证与结果

- 以 HseBench 本地专服和单客户端联机，Forge 47.3.32、DH 2.4.5b、Embeddium、VS2，960×540，4 区块，固定 V9 外海，坐标 (18824.5,142,-1511.5)，前移 240 格后返回。过程、日志、包和原图在 D:/CodexBuilds/tide1228/。没有连接玩家远程服。
- 旧包在 3 次退出时均报 DhGroundObjectClient.startBuild 的版本空拆箱。组淘汰时移除脏标记、等待和版本，旧版本积压无条目时丢弃，换世界清空，补了同入口回归。DH LOD Builder 的 BlockState 警告和 ImmediatelyFast 的启动冲突单独处理。
- 最初灰块来自客户端物体材质的无面水方块，回退到了未乘生物群系水色的灰色粒子。V9 实际水样 ground=-59、water=62、flags=1。水/陆分类、L0 切换、局部水几何、纹理边缘检查无异常。最初灰色水区块 666/666，改后 0/672。tidefixed01 到 3200 刻 sent=224，overBudget、outOfRange、failed、empty、droppedUnmade 均为 0。
- 残留深蓝块定位在 DH 物体列。对照记录原生 cb2b529f07f0060f 和注入 0a1f3a7007f0060f，同一列的材质、透明度、颜色均不同。DhGroundObjectFaceMaterial / DhGroundObjectMaterials 为 DH 保留直通颜色，DhGroundObjectAirColumns 写水类型 12 和原生透明度，已有同高原生水先保色。DhGroundObjectClient / AirBridge 在整块 256 列全部位于海平面且连续水深至少 16 格时交给连续水面，不再插入孤立方柱。湖泊、浅水与岸线仍更新。tidetint04 的最后视角 699 个含水区块，灰 0，9216 个水样误判陆面 0，2448 个边缘采样异常 0。原版视距交接仍有细亮边、轻微格间色差，不能宣称像素完全一致。
- ee3808f8d9dd 在同视角各取 93 帧。part_draws 28.65 → 29.59，shader_applies 25.08 → 8.73，composite_ground_pass_ms 11.754 → 10.588，truth_pending 峰值 2174 → 55、末值 2174 → 0。builtPalette 主线程 1061 次累计 5.564 ms（最大 0.177）→ 0，后台 897 次。该对照来自隔离软渲染，不表示重现原服 58.63 ms 尖峰或原机帧率。
- MixinDynamicVertexUpload 改为可选 WrapOperation，ImmediatelyFast 启用 fast_buffer_upload 或其配置不可判读时由本模组退让。tideif41、tideif53b、tideno53、tideoff53 均进入测试世界，分别为有 IF 的 MixinExtras 0.4.1 / 0.5.3，以及 0.5.3 无 IF / IF 关闭优化。旧退让前的冲突独立于退出 NPE。

## 最终合线复核

- tiderelease05 以 07d0c363a534 副本加两探针。第 3000 刻 sent=206，overBudget=0，outOfRange=0，failed=0，empty=0，droppedUnmade=0。truthHeights 已发 1492 列。约 94 秒返回起点后，648 含水区块中灰色数 0，8192 水面 texel 的 landAlpha 和 grayTex 均 0，2176 边缘采样无错误。图在 D:/CodexBuilds/tide1228/tiderelease05/tiderelease05-screenshots/。可见近远水交接亮边、局部深浅差和短细暗线。试验不支持宣称整片完全同色或远程服已修复。
