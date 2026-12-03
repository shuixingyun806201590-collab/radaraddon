# AI 船体天气/生物群系查询同步等块

检索词：AI 高速不挂票仍加载、VS Addition、getBiomeInWorldSpace、ServerLevel tickChunk、BIOMES create=false、ZAllocationStall。

## 适用范围与证据
- 2026-12-03 隔离八机运动诊断；MC1.20.1 / Forge47.3.32，VS2.3 beta10，vs_addition_continue 0.0.10.4，TAOV0.7.21。
- JFR真实链：ServerLevel.tickChunk → VS Addition getBiomeInWorldSpace → LevelReader.getNoiseBiome → ServerChunkCache.getChunkBlocking。VS Addition字节码将船坞方块中心变换至世界坐标后查询生物群系。
- 原版字节码确认：getNoiseBiome请求BIOMES/create=false；null时调用getUncachedNoiseBiome，不需要返回空方块区块。
- 小证据：[诊断目录](../../docs/ai/evidence/2026-12-03-ai-flight-diagnostic/manifest.json)。该轮堆10547MiB，有内存分配停顿与测试巡航/AI施力混杂；不能认定59秒落后全由本链导致，也不能当作用户15GB性能成绩。

## 修复与边界（a9a5d912b，接入已验，性能待验）
- 在我方已认领AI船体的tickChunk调用外建立限定作用域，finally恢复，保留VS Addition原有坐标转换。
- 仅拦截作用域内未FULL的BIOMES/create=false读取，交回原版生成器回退。已FULL（含编辑过生物群系）、create=true、普通块、结构、其他维度/线程、玩家和野生船均不扩大拦截。
- 不用空区块伪造方块实体，不额外挂票，不以删日志或停止全部AI tick替代修复。
- 新helper17项含嵌套/异常/线程边界通过；旧无保护、误拦required两种回归被抓住。整包reobf/seal通过；隔离8km/8.5km船体范围、10547MiB受控8机得到7513次实际回退，23个200m/s样本飞行票为0，减速及8船删除通过。实际位移4.5km，不能写成15GB性能改善或20km已支持。

## 验收注意
- 高速飞行票归零只覆盖显式请求，仍须按真实堆栈检查其他同步入口。
- 受控巡航不可与原AI气动力控制混用后冒充自主飞控；功能探针需明确控制器边界，真实空战另验。
- 仅物理空闲heap+2GB不保证Windows能启动15GB整合包；本轮原生malloc失败时物理余575MiB、系统提交余923MiB。测试启动同时检查物理与提交余量，保留实际配置，不把低堆结果换算到用户配置。
