# 大陆默认、原群岛与远景一致性

2026-12-09；[任务与证据](../../docs/ai/tasks/2026-12-09-continent-default-farmesh.md)。模块验证与生产构建/游戏验收必须分开。

## 已证根因

- 选包必须在注册表解析之前决定。`/campaign enable` 只开战役；启动后补注册无法改变已加载的地形图。尊重 saved disabled、旧 TERR-1、safeMode；JVM false 只抑制自动加入。
- **区外返回 input 不等于保留原世界。** 旧 TERR-2 整份覆盖 `minecraft:overworld` noise settings 与六个全局密度，input 本身已被还原为 vanilla。以 vanilla 作“区外不变”对照漏掉了整合包默认主世界为群岛的事实。必须与实际原 settings/资源比较；没有原包时，明确非 vanilla fixture 也只是替代场景，不能冒认用户原群岛已验。
- 私有大陆模板需搬迁完整 density 依赖闭包，不能只搬六个根节点；NormalNoise 参数键参与随机种子，不能随 density 一起改名。实际 1.20.1 验证闭包19项、资源27份且无全局 minecraft 覆盖。
- 两套含洞穴的 final density 直接线性混合，会产生输入两侧都没有的露天薄壳/悬浮岩片。真实 vanilla/AMPLIFIED 反例已记录。只在64～240格局部过渡使用两套独立 native 地表高度构造单调 FINAL；内外端点仍走各自原图。INITIAL 是 aquifer 的邻域辅助采样，应保留廉价混合。它停止索要 native 高度后，完整 FarMesh 冷块仍有609个不同目标列、约2.7秒，不能把辅助预取减少当作整体性能修复。
- 同一 router 仍须适配 final 河床、y 相关 top_slide 与 feature 后河水。只给河谷填颜色或把水面压到 sea level 不够；高位/细河水位须贯通 tile、网络、磁盘、细分、复制与真值覆盖。
- 异步任务只保护最后一个 getter 不够：generator/RandomState 构造、marker预填与整段采样都绑定同一 immutable snapshot；过期结果不入缓存/磁盘/发包。颜色线程借用旧 L0 后须在提交时核对新 L0，变化则从原 packet 重排。

## 已实施边界

运行时只替换实际主世界 generator 的 settings getter，原 private settings 字段不变；真实 generator CODEC直接读原字段，因此存档不写 runtime graph，共享同一holder的其它维度不受该安装影响。保留原海平面、fluid、bounds、surface rule、biome source等；v2不支持的标量组合明确停用大陆，不能为兼容偷偷改全局值。新recipe只为v2 guide和内区提供原算法，不重新设计已有guide VERSION 2。

所有河水/填洞/道路消费使用匹配server/seed的snapshot和局部范围。区外原生对照应留出插值裕量（此次256格），并检查完整native列/气候，不能只比单点高度。尚未真正运行Forge注入或feature放置时如实写待验。

预测缓存包含原settings及有效density/noise资源内容、区域和guide，不能只记pack名字或minecraft:overworld键。无法稳定编码时停用预测磁盘；原实际区块真值缓存不因启用大陆而清空。runtime holder为direct，身份查询须回原holder。类CRC需覆盖私有marker/visitor等nest成员，避免只改内部类仍复用旧预测。

精确采样可在每线程有界16格buffer内按需批量求4×4列顶面，保留原版NoiseChunk/aquifer。只初始化一次，乱序X访问须重建左右切片；异常淘汰整buffer，防CacheOnce旧计数和半成品复用。最终逐列oracle/并发/epoch已验，但冷过渡块仍约1.824秒、复访2.77毫秒；整16格预取只改善约18%且稀疏点约8倍，已否决。不能只量密集tile便默认全量预取，不能把正确性断言数当性能通过。

## 证据与限制

真实模块覆盖原大陆/非vanilla区外、完整Maker/packet、两端native列、过渡反例、存档codec、原资源指纹、worker隔离与水面几何；具体命令、最终结果和测具边界见任务卡。实际Forge/Mixin、reobfJar/sealCores、用户原群岛包、光影/GPU与飞行性能必须另验，不能把fixture或单次worker计时说成实机通过。

已生成区块不会因恢复生成器而自动变回群岛，也不会自动重建为大陆。不能通过删存档/区块掩盖未生效问题。

## 大陆坡层的侧向含水

在海平面 63 的世界中，Y=62 的原整块上方可以是空气。削去部分体积后，仅检查上方水源会留下低于水面的干坡，邻接水流更新可能只填一部分。不要等水自己流平，也不要对所有低地补水。先从原有同高水源四向匹配可削的自然沙岸和土岸，遇建筑、阻断、河床和超出邻域的列保留原块。不能以相邻区块已生成的含水坡当新水源，否则结果依赖区块顺序。

[实测证据和复现](../../docs/ai/tasks/2026-12-24-continent95.md)。面向海猴查车辆碰撞时读取 VS Addition 的登记表，行的三列依次为实心、流体和组合状态。只读 VS 原始解析器可能没有该表。实心盒上界按 1/16 格计且含端点，n/8 的 maxY 应为 2n−1。
