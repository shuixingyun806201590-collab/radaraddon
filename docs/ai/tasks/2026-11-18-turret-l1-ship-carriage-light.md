# TURRET-L1 船上炮塔里的耳轴固定炮架偏暗

- 状态：草稿（只记现象和待查，未开工；等整合会话派）
- 来源：TURRET-P2b 第 6 段"看到但没解决"；整合会话 11-18 要求另开小卡，先看能否复用吊机的船上部件光照
- 执行：待定；审查：待定
- 基线：`feat/turret-loader@c20d9b1f`｜分支名：待定
- 部署：本卡不部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)；吊机部件光照 RIG-7 / RIG-S1（`crane/rig/CranePartLighter`）
- 不许碰：未经吊机 owner 同意不改 `crane/rig/CranePartLighter`、`CraneRigLightMath`、`client/FlwLightVolumeMove`

## 1 目标与玩家可见结果
船上的炮塔转起来时，随炮塔转的耳轴固定炮架和旁边的炮塔方块、摇架、炮一样亮。

## 2 已证事实
- 现象：倾斜 VS 船上，炮塔激活后固定炮架（构件占位格画的 `turret_trunnion` 模型）明显偏暗；同一构件里的橡木板、同位置的摇架（方块实体渲染器）和 CBC 炮亮度正常。截图 [turret-2d-ship-trunnion-close.png](evidence/turret-p2b/turret-2d-ship-trunnion-close.png)。地面上的炮塔没有这个现象（[trunnion-7-green-in-turret.png](evidence/turret-p2b/trunnion-7-green-in-turret.png)）。容器真客户端、软件渲染、无光影。
- 炮塔部件已经在用吊机的光照：`turret/TurretContraption` 继承 `crane/rig/CranePartContraption`，`makeLighter()`（`CranePartContraption.java:44-45`）返回 `CranePartLighter`，其中已有 RIG-S1 的"只取已加载区块、整块在外就按底座取光"（`CranePartLighter.java` `getContraptionBounds`）。所以"直接复用吊机那套"这一步**已经是现状**，偏暗不是因为没接。
- 整合会话提到的 `FlwLightVolumeFlat`（LIMB SH-1 的"船上部件光照拉平"）不在本分支上；本分支只有 `client/FlwLightVolumeMove`。
- 更正 P2b 报告里的一句："P1 起占位格一直这样画"没有证据。P2b 之前耳轴是整块（会遮挡的方块），同一张图里的整块橡木板是亮的；P2b 把它改成了非整块（`noOcclusion`）。更可能是**这次改动才让它变暗**——见第 7 段猜测 1。

## 3 设计
未定。先做第 7 段的探查，再定是改取光位置、还是把 `FlwLightVolumeFlat` 带过来。

## 4 验收（开工前补全）
- 倾斜 VS 船上炮塔转 37°：固定炮架与相邻橡木板的截图亮度差在肉眼不可辨范围内；日志打出两者取到的光照值。
- 地面炮塔不退化；吊机部件截图不退化（吊机全套测试）。
- 回归：在本卡基线代码上，船上固定炮架取到的光照值低于相邻整块（复现偏暗）。

## 7 风险与未知（都是猜测，未证）
1. 非整块模型取的是**自己那一格**的光照，整块取的是面外相邻格的光照。占位格那一格在船坞里是真耳轴方块所在的格（`carried=true` 的空模型），如果客户端船坞里这一格的天空光 / 方块光是 0 或很低，非整块就会暗，而整块不受影响。探查：客户端读 `LevelRenderer.getLightColor` 在耳轴格、它上方一格、相邻橡木板外侧一格的值；再看构件光照体里对应格的值。
2. 或者是构件渲染对"元素伸出本格"的模型（立柱伸出 3 px）取光位置不同。
3. 或者只在软件渲染 / Flywheel 某个后端下出现；用户整合包里未必复现，要先在实机截图确认。
- 若是猜测 1，改法候选：占位格的状态换成一个"取光取上方格"的办法（例如给真耳轴方块在 `carried=true` 时不挡光并确认船坞格的光照传播），或者固定炮架在炮塔上也改由方块实体渲染器画（和摇架同一处取光）、占位格用空模型——后者改动面小、不碰吊机文件，但要确认命中判定仍走占位格。
