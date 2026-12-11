# 单插值格道路采样：独立源码审查

审查者：`planner_audit`。本审查者未实现下列两个生产改动；只读实际差异、调用方和独立验证脚本，没有在性能基准进行时另起编译或测试。

基线：`integrate-sead-dead-20261210@d71025fa33b8e36c80d8d76ea799eb35f2c8816a`，本地 HEAD 已还原该版本相关原文。

审查范围及候选 SHA-256：

| 文件 | SHA-256 |
|---|---|
| `src/main/java/com/yourname/radaraddon/worldgen/continent/ContinentNativeColumns.java` | `8aeb459c358acc4dc82645d95cd48017b850ad5345c442d72031bf12aa3b70f8` |
| `src/main/java/com/yourname/radaraddon/campaign/CampaignRoadNoise.java` | `1509b7319fc0b21223de6db56b64d201b6f14fb30fabedbcfc79cab0081fa7ff` |

## 结论

**本轮两个文件范围内，未发现阻断合入的确定语义问题。** 单格工厂和道路接线没有移除已有线程/世界有效性守卫，细网格及未知 spacing 的分流符合预期。性能判断单独以 `render_audit` 的实际道路入口基准为准；本文件的源码审查结论不等于 FPS/TPS 或整包验收。

## 逐项复核

1. **插值格定位及负坐标。** 新工厂固定 `cells = 1`，`span = width`；依旧以 `Math.floorDiv(x, span)` / `Math.floorDiv(z, span)` 定位原点。局部 `lx/lz` 对合法世界坐标落在 `[0, width)`，所以 `fillColumn` 的 X/Z cell 索引都是 0，插值比例由同一局部坐标取得。没有把负坐标的向下取整改成截断除法。第一次查询仍经过 `initializeForFirstCellX` → `advanceCellX(0)`，邻列复用同一插值会话；换格新建对象，未沿用上一格原点或切片。

2. **含水层和高度谓词。** `ContinentNoiseChunk` 的原生构造、噪声设置、RandomState、FluidPicker、Blender、零结构密度与 `getInterpolatedState` 未改变。修改缩小水平构造范围，未把含水层判定换成海平面猜测。`floorHeight` 和 `surfaceHeight` 仍同次向下扫描，保留默认方块、两个原生 opaque 谓词和 `+1` 高度定义。道路层原有“air-but-solid 导致 surface < floor 时 surface 回退最小高度”的兼容分支仍在，河水 surface 修正顺序也保持。

3. **分流与调用方。** `spacing <= 0` 及无 spacing 的两参方法保持旧 `getBaseColumn`；`0 < spacing < 16` 继续原四参构造器和 16 格缓冲。最终候选中，`spacing >= 16` 还必须满足 `terrain == null`、快照无 table、或 `table.flagged(x,z) && table.distance(x,z) < 0` 才进入新的 `sparseColumns`；其余地区明确回到旧两参 `column(x,z)`。这与 d710 的粗网格基线一致，回退路径不是细网格缓存。两个缓存字段独立。原三参构造器仍 batch 模式，原四参构造器仍非 batch 模式，二者都没有开启 `lastCellOnly`。弹药/城镇等既有调用不因此切换到单格策略。实际 `RoadHeights` 会传原 cell 数且已有跨粗细网格的精确列 memo，未改采样点、网格密度、路径排序或道路预算。

4. **线程及世界边界。** 道路入口继续在 `requireCurrent()` 后绑定原快照，在 `ensure()` 校验唯一 owner 线程并建立脱离 Level 的 generator/RandomState，结果返回前再次校验快照。新增 sparse 初始化位于同一守卫内部，没有新增 Live Level/区块读取。共享采样器的可变 Buffer/NoiseChunk 仍来自 ThreadLocal，未跨线程共享。`try` 资源作用域仍会在 owner 错误、采样错误和正常返回时恢复前一 terrain scope。

5. **生命周期和异常。** 单格模式在新 key miss 时先清掉旧 cell，再创建新 Buffer；同格的 floor/surface 连续调用命中同一 Buffer。失败若发生在构造或填充中，原 `RuntimeException | Error` 清退逻辑移除当前 key 并原样抛出，半写切片不会被复用。旧 cell 提前清退只影响后续需要重算，不改变返回数据。原多格缓存仍为每线程最多 64 个 Buffer；新模式每线程最多一个。现有任务结束和 ThreadLocal 清理机制没有扩大生命周期或新增静态强引用。

## 独立验证证据的读取范围

已读 `SingleCellReview.java`、`RoadEntryReview.java` 和 `run_review.py`，核实它们加载真实原版 MC 算法、完整当前/冻结基线生产类，而不是另写一个仿真算法充当对照。脚本冻结原 blob SHA，前后核对生产文件哈希。编译链接中的 Live Level 捕获辅助类是会立即抛错的替身，测试通过反射提供已捕获的不可变输入，因此不能据此声称主线程 capture 或 Forge/Mixin 全链运行已验。

审查覆盖的验证设计包含七种原生噪声设置、裁剪/空高度、负坐标、同格乱序和跨格重建、双线程缓存隔离、air-but-solid、spacing 分流、真实私有区域密度配方、原河水修正，以及错误线程/失效快照拒绝。独立执行者回报 1252 项 sampler 检查及 1151 项道路/区域检查通过；本源码审查没有重复执行它们，也不替代其原始输出。

主代理随后告知实际道路 32 格冷采样基准已完成并有 CPU/分配改善；该数值应引用独立基准输出，不能引用本源码审查作为性能证明。8/2 格仍走旧算法，不主张性能提升。

## 最终作用范围收窄的复核

后续真实地区性能对照中，深内陆三对均改善，但过渡带出现两对更慢、一对更快，未达到稳定非退化条件。因此最终源码加了上述 `sparseColumnAllowed`，把过渡带、边缘及有区域 table 的全部外部回退到基线完整列路径，不将不稳定样本当作成功。

该 gate 在 `requireCurrent()` 后执行，只读任务捕获的不可变 table，不接触 Live Level。回退仍调用旧两参方法，因此其快照绑定、owner 校验、原生完整列、河水修正及最终当前性校验全部保留。短路 gate 不会把旧缓存中的结果冒充新区域结果。

`ZoneDistanceTable.build` 已有可复用的保守证明：只有块中心的真实有符号距离绝对值超过 `FAR + 256格块半对角线` 才设置 flag；真实有符号距离是 1-Lipschitz，故 flagged 内部块每一点都离多边形边界超过 `FAR=512` 格。新增 `<0` 限制排除了 flagged 外部及表外区域，未把返回的 `-2048` 哨兵误解为实际距离 2048 格。与直接检查 `distance <= INNER(64)` 相比，它不需要依靠双线性距离表的近边误差或新增经验 margin。

只读核对真实 MC 1.20.1 `Aquifer.NoiseBasedAquifer` 字节码：含水层中心有 16 格网格及随机偏移，surface 查询偏移包含 -3 chunks（48 格），随后还有 quart 对齐。不能声称所有采样都只在一个 4 格 cell 或 32 格内；但这些局部世界坐标查询与正常插值 footprint 远小于深内陆 flagged 的 512 格余量，不能从该位置跨进外侧 64..240 格的 FINAL 高度混合带。另有 `fluidLevelSpreadNoise` / `lavaNoise` 使用缩放坐标的 SCALAR 调用，故本 gate 仅是经测位置的保守性能作用域，不是任意密度函数都只访问某一世界邻域的通用定理。

**证据版本边界：** 先前 1252/1151 项检查和地区性能数值对应加 gate 前的全域分流候选（RoadNoise SHA `6305c627...`）。最终 gate 未修改 `ContinentNativeColumns` 的采样内核，且保留基线回退路径；本审查已读取最终 SHA `1509b731...`，但没有为这个 scope 改动重跑性能。最终 gate 的专项执行结果应由其实际输出另行补充，不能把旧报告的源哈希替换为新哈希。没有 gate 后的 FPS/TPS 或收益新证明。

## 未覆盖事项

尚无本候选的真实整合包 SEAD 帧时间、TPS、道路全图输出、Forge/C2ME 混入运行结果。它们保持待验。本审查仅确认当前两个生产改动在已读范围内没有确定的语义阻断，不将源码推断扩写为整场低帧数已解决。
