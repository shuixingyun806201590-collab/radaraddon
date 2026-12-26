# 飞行交战中的地形采样、预取与渲染开销

2026-12-11 · [任务与实机数据](../../docs/ai/tasks/2026-12-11-flight-stalls.md) · [乘员同步等块与回归方法](flight-passenger-chunk-waits.md)

## 导弹地形采样的持续开销

AmmoHeightWorker的9×9网格复用ContinentNativeColumns逐线程64-buffer，保留采样和snapshot失效；真实MC573项/整包324点差分过。微测收益不等于交战流畅；道路/城市稠密度边界见[高度缓存](terrain-height-cache-density.md)。

独立Forge mapped runtime仅Bootstrap不足：必须初始化真实BlockState.initCache，并断言石头solid、水非solid和采样海陆高度非空；否则新旧两侧都会回最小高度，形成假的等价通过。首轮此类成绩已作废。工具tools/ai/flight_stalls_1211/test_ammo_height_cache.py固定旧源码ref，避免提交后把新路径误作基线。

## PAC重复预取（2026-12-11）

CampaignCombat的v是格/tick，已有v×20显式预取；兼容queryFlight仍按1/80秒子步把segment×80再预取，主推进距离因此被扩大4倍，命中确认还可再次追加。改走queryFlightPrepared关闭这次隐式预取，保留ships=null和原碰撞/缺块规则；不能用空ships列表代替，否则会切换碰撞语义。70a934529真实Provider/旧版对照34项、reobf/seal过；单改预取距离的旧实飞并未稳定提高FPS，不能称全部TPS/FPS根因已解决。

## 道路与城镇规划的后台负载

后台road/town规划虽脱离主线程，仍可持续占核并大量分配；同探针暂缓/恢复曾复现FPS17.88→13.89。a224在两个异步任务内绑定合作式工作/休息，主线程未绑定直接返回、scope退出清理，RoadPlanner保持进度并将硬超时20→40min。19项线程/中断/计时检查与构建过；这是生成速度换前台资源，非硬CPU配额，也不能以此代替实飞验收。

## SamMesh 法线与士兵顶点

SamMesh逐面四顶点若法线raw bits完全相同，可仅做一次法线矩阵变换；不同/正负0仍逐顶点，勿丢法线或改变模型LOD。士兵三个SamNode循环也可走完整vertex路径，保留consumer/endVertex扩展、动画和光照。2980真实MC572项属性/normal bits/顺序检查与封存过；降低重复计算不等于已证明FPS提升。
