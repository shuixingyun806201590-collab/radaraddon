# 默认大陆与 FarMesh：独立审查记录

日期：2026-12-09。范围：默认选包、现有 TERR-2 存档算法保持、远景高度与水位、异步世界快照、真实地形优先、关联道路/弹药采样。

## 结论

本轮独立检查通过，已完成新增 fine 水位之后的干净模块编译、真实 Minecraft 生成器对照、窄河连通反例和细分几何抽取差分。审查期间定位的过期磁盘写入竞态、颜色 worker 借用旧 L0 后覆盖新 L0 的时序问题已修正。没有因此改变 TERR-2 的大陆生成算法或已有 guide 格式。

本报告中的“真实 Minecraft”指官方 1.20.1 服务端类、噪声生成器、RandomState、注册表和高度列。这里没有启动完整 Forge 游戏，没有进行 GPU 截图验收，也没有完成整模组 Gradle/reobf 构建。

## 基线与复现边界

开发依据为远端 [f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8](https://github.com/shuixingyun806201590-collab/radaraddon/tree/f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8)。本机是从该提交导入相关原文件的稀疏工作树，`cf96c5e` 是其未改源码的**本地快照**，不是远端 GitHub 提交。本机反例与几何差分命令使用它；完整仓库复现应把该参数换成远端 `f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8`。

发布会话记录的后续基线为 `6edb6ecbb9e861c46e3aa90dcd8b3e3f0305c56a`；本报告实际执行的是本轮共享工作树中的相关源码，未声称执行过另一会话的无关改动。

最终核查以下生成算法文件未改：`ContinentGuide`、`ContinentGuideBuilder`、`ContinentShaping`、`ContinentField`、`ContinentRiverWaterFeature`。guide 仍为 VERSION 2。未带入另一个 TERR-2 分支中未提升 VERSION 却改变 shaping/builder 的第三轮算法。

## 可执行结果

断言数是工具的检查次数，不代表相同数量的独立游戏存档或游戏场景。

| 检查 | 结果 | 实际覆盖与日志 |
|---|---:|---|
| 原基线的同一组回归反例 | 4 PASS / 5 FAIL，符合预期 | 原实现丢失磁盘水位、把高位河判干地、把明确干盆地当海水；见 `independent-baseline.txt` |
| 最终纯生产类回归 | 9 个主用例全过 | 水位/干掩码与 fine 同时编码、重开磁盘、不同 stamp 拒绝旧预测、负坐标真值与共享边；见 `independent-pure-final.txt` |
| 水几何 | 170 次检查全过 | 湿面面积、顶点朝向、干中心、仅中心湿、相邻边、L0/L1、无水 mask、非法 codec 标记；同上 |
| 保留真值与过期磁盘写入 | 12 次检查全过 | L0 > L1 > L2，同源 incoming 优先；在 `put`/`load` 间翻转 epoch 的反例；过期 pending 不落盘；同上 |
| 窄河 | 167 次检查全过 | 宽 8 的河沿 z=4 穿过 tx=-1/0，共享边中点真实顶点和查询均湿，16 个 cell 连通；fine 水位磁盘往返、仅水变化的 L0 干点抑制旧 fine；同上 |
| 客户端重排的生产原语 | 9 次检查全过 | 实际 `DhGroundMeshTruthLay.same` 与 `retain`：借用 L0 A 后到来 L0 B、等值副本、新同源包优先；同上 |
| 细分几何抽取差分 | 30,208 次检查全过 | 原 git 类与当前类分别编译后隔离加载；1,024 个 split/mask/fan/subFans 组合顶点顺序逐项相同，24 个随机 tile 的地面采样相差小于 1e-9；见 `independent-fine-differential.txt` |
| 实际 Minecraft API/桥接方法 | 9 次检查全过 | 真 `DataPackConfig`、实际 adapter 和 Mixin handler 的调用，默认/禁用/TERR-1/冲突/safeMode/false；见 `independent-real-final.txt` |
| 真实 guide 的 surface 边界 | 12 次检查全过 | 无 guide、严格半宽边界、取整、最低水块 63、heightmap +1、保持更高原地形；同上 |
| 实际生成器、快照与道路/弹药列 | 2,719 次检查全过 | 272 个河柱的床面与原装 `getBaseHeight-1` 完全相等；264 个高位河、80 个岸线；42 个 y>255 山地，最高 294；48 个脱离 live level 的生产列及道路合并/单独列吻合；同上 |
| 初始真实 guide 构建 | 4 项全过 | 构建时间、内存、文件 roundtrip、两次构建字节完全相同；见 `independent-guide-build.txt` |

真实山地点示例：seed 12345，`x=-23137,z=13654`，原装 OCEAN_FLOOR_WG 的最高实心块 y=293。guide 构建得到 26,367 个河点、16 段河，1095×911 的 32 格网格，约 24.7 MB；本机 8 核约 3.68 秒。这些数值属于该测试环境，不是客户端 FPS 或整服性能承诺。

## 独立审查要点

默认选包发生在资源包解析之前。官方 1.20.1 字节码显示 `WorldLoader.PackConfig.createResourceManager` 无论 initMode 值如何，均先调用 `MinecraftServer.configurePackRepository(PackRepository, DataPackConfig, boolean, FeatureFlagSet)`，再调用 `openAllSelected`。真字节码记录在 `independent-mc-api.txt`；[Forge 1.20.1 官方补丁](https://github.com/MinecraftForge/MinecraftForge/blob/1.20.1/patches/minecraft/net/minecraft/server/MinecraftServer.java.patch) 使用对应 SRG 名 `m_246048_`。生产 Mixin 的官方描述符与该方法一致。HEAD 修改输入配置不会依赖尚未 reload 的 available pack 集合，也不会原地修改 `DataPackConfig.DEFAULT`。

已保存的 TERR-1、明确 disabled、safeMode、false 抑制自动开启的边界有实际方法检查。false 不移除已选 terrain 包，避免下次生成区块时意外改算法。未知 guide 版本、seed/多边形不匹配或构建失败会停止初始化；不能读取的文件仍按原规则在内存确定性重建且不覆盖原文件。

快照绑定包含生成器/RandomState 构造与整列采样。在原始全局 terrain getters 被清空后，真实 Ammo/道路列仍与原装生成器相符；换世界后旧 Ammo 列返回 UNKNOWN，旧道路列拒绝继续采样，旧世界的 stop 不会清除新快照。重新读取同一 guide 会得到不同实例 id，但持久预测指纹保持相同；关闭 terrain 后指纹不同。真实已生成区块的 L0 缓存与预测缓存继续分开。

磁盘竞态反例把 `BooleanSupplier` 的前两次检查设为 true，第三次设为 false；原候选代码会对 `Collections.emptyMap()` 执行 put。最终代码在 load 后重新检查，过期任务退出且不抛该异常。

颜色提交路径保留原 packet 与 worker 借用的 HAVE 对象。提交时若 HAVE 的地面/水/来源/fine 内容已变，就从原 packet 重新着色；不能把已合入旧 L0 的结果当成新 L0。源码核查确认唯一 COLOURED producer 与 consumer 的九字段格式一致，重排前移除旧 token，pixel 计算仍只在颜色线程执行。这个队列流程经过源码审查与其生产原语测试，未执行完整 OpenGL 类。

细分共享 helper 的验证直接执行原仓库的类，没有复制一个“参考采样算法”。新 fine 只携带已有边中点的水位；没有新增密度采样或改变 split 判定。窄河测试同时检查输出顶点覆盖与 surface/colour 查询，避免只证明数组里有水却实际画不连续。

## 工具与命令

完整源码位于 `tools/ai/continent_farmesh_review/`。本机命令如下；完整仓库把两处 `cf96c5e` 换成上面的远端基线提交。

```sh
python3 tools/ai/continent_farmesh_review/run_review.py --source-target --against-ref cf96c5e
python3 tools/ai/continent_farmesh_review/run_review.py --source-target
python3 tools/ai/continent_farmesh_review/run_fine_surface_review.py --base-ref cf96c5e --source-target
python3 tools/ai/continent_farmesh_review/run_real_review.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --source-target
```

本机 JDK 为 21，裁剪镜像没有 `ct.sym`，所以显式使用 `-source 17 -target 17`。这证明源语言/字节码目标可编译，不等于验证了完整 Java 17 平台 API 兼容性。日志中的并行 JVM `hsperfdata` 锁提示不影响测试返回值；没有删掉该原始提示。

真实运行时来自 [Mojang 1.20.1 服务端](https://piston-data.mojang.com/v1/objects/84194a2f286ef7c14ed7ce0090dba59902951553/server.jar)（SHA1 `84194a2f286ef7c14ed7ce0090dba59902951553`）与 [官方 mappings](https://piston-data.mojang.com/v1/objects/0b4dba049482496c507b2387a73a913230ebbd76/server.txt)（SHA1 `0b4dba049482496c507b2387a73a913230ebbd76`），下载后校验；提取了原包中的 29 个依赖，用 Fabric 官方 Maven 的 TinyRemapper 0.10.3 映射。Mixin API 编译使用 Fabric 发布的 Sponge Mixin 0.8.5 核心包。没有把这些二进制加入项目提交。

道路模块的唯一编译边界是未调用的 VS2 live-level guard，fixture 如被调用就抛 AssertionError；真正 Minecraft/生成器/Guide/道路列均为生产类。几何差分仅给未测试的 `meshAdaptive()` 配置开关一个固定边界。Forge 下载的常规主源和官方镜像均返回 403，且本机没有 Windows 整包外部 mod libs；因此不得把这些模块结果写成“完整 Forge 启动、Mixin 注入、实际存档/区块 feature 或 GPU 游戏验收已通过”。
