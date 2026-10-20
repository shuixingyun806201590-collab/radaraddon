# 弹药原型验收修复

- Owner：GPT；2026-10-12，用户要求“有 bug 你来修复”。
- 基线：G0 三包 SHA256 3C162E84180DC6955BDD54503CE4D9D405BC1EC91895B4E1094384286F7F4C5C；另有未发行 AmmoBaseHeightService 源码。
- 范围：高度任务代次/硬上限/失效，火箭烟寿命预算，近远表示共享客户端 tick 特效与声音生命周期；补实际源码回归。禁止修改飞行公式、伤害、线程数量和默认启用状态。
- 旧 BaseHeightService 的重复采样实现已被其他作者删除；按现存 AmmoBaseHeightService 重新核验，不能照搬旧结论。
- 不代表全弹种、未知地形续飞或 TPS/FPS 压测通过；发布前封存构建、核对来源并备份三包，运行中目标仅暂存。

## 验证与结果
- 备份：`backups/munition-bugfix-20261012-183944`（src 与 tools/ai）。
- 高度任务键加入 generation；换配置、生成器或不支持维度时撤销旧缓存/采样器/排队；作业及结果各硬限128，只有worker可等待结果空间。修复 drain 上限判断先 poll 导致多取一条丢失的顺序。默认仍关闭。
- `AmmoVanillaHeightCapture` 指纹加入生成器身份；同设置更换实例也须重取。旧 BaseHeightService 重复采样问题没有照搬到已删除文件。
- `MunitionDisplay` 按逻辑UUID在客户端tick驱动效果；render/PiP不发粒子，managed实体tick不再发重复效果。只看已加载流体，超时/删除/会话替换/清理停止音效；远距代理不依赖实体注册，未调用旧动力。
- `JdamFallLoopSound` 将逻辑UUID与原生数字ID分开，停止操作核对对象身份；烟预算也区分两类身份。`Newsmoke2Particle` 与火箭调用共用134tick寿命常量。
- 源码回归：terrain/lease 151项，client FX 132项，runtime存档/表示66项；smoke budget、sync policy通过。工具位于 `tools/ai/test_munition_{terrain,client_fx,runtime,sync_policy}.py` 与 `test_missile_smoke_budget.py`。
- 新地形回归对照修复前备份：按预期失败于“old result cannot clear new generation pending key”，证据 `build/munition-fixes-negative-terrain.log`；修复后同断言通过。
- 客户端工具编译实际 Display/Track/Sound/Rocket_trail/Budget 源码，MC/Forge为替身；覆盖虚拟→实体→虚拟、同tick/PiP去重、ID碰撞、入水、缺块、暂停、迟到删除/快照、换会话、旧实体交接、超时、清理。100枚火箭120tick发烟的实际调用预算最多4096；不是游戏粒子引擎读数。
- 游戏地面/海面/舰船、远近联机、断线重连及 TPS/FPS 均待验；原型/G1后续门槛未放行。
- 最后检查补齐声音引擎停止tick时的退出清理：世界退出显式清空原生/逻辑声音表，避免新增source引用留住旧世界。第一轮完整构建通过后补此项，重新跑132项客户端回归及最终封存构建。
- 最终 `reobfJar --offline` 成功（54s，含sealCores）；三份seal资源存在、Work.class与被删除的BaseHeightService.class不在包内。2942份Java源码构建前后hash一致。
- 18:54已覆盖海猴、TAOV2 Sea Power、2.3c；覆盖前无对应游戏进程，三包与暂存包hash一致。大小57,165,111字节，SHA256 `B45ECD0AA16AAF1A709A75B8A8C7F3F8128199BBB20B0763F1FF66AF7D2BF555`。主353/munition1未改包协议。
- 发行证据：`build/releases/20261012-munition-fixes/` 的build.log、source-before-build.json、verification.json、deployment.json及回归日志。旧包备份 `backups/munition-fixes-deploy-20261012-185437`。
- 含此前Grok未发行的基础高度实现及本次修复，依旧默认关闭；专用服路径未知，未同步。联机双方使用同jar并完整退出再进，不需要重新入库。
- `workspace.py check`通过；G0任务卡更新为客户端统一特效入口并压回8KiB内。经验已存 `工作经验/lessons/munition-fx-height.md` 并加入索引。本任务源码占用结束。

## 用户实机 G0 记录（2026-10-12，更新上文游戏待验范围）

海猴内置服，证据为用户截图及 `logs/latest.log` 对应聊天输出；摘录存发行目录 `g0-game-observations.log`。没有逐弹UUID轨迹、并发峰值或FPS采样。
- 19:23:20：用户称约15发普通火箭、无异常；推进705，引爆15，未知/近似/切换/数值失败均0，结束逻辑弹/租约/排队0。物理/碰撞/全链p95=0.089/0.168/4.668ms，全链p99=6.703ms。初步支持接管、命中、结束清理，不证明逐弹无重复。
- 19:28:57：按5枚普通航空炸弹步骤回传截图；引爆5、推进598、数值失败/未知/切换0，结束逻辑弹/租约0。全链p95=0.268ms/p99=10.987ms；用户未另明确确认本轮视觉/声音均正常。
- 19:30:54：用户明确发射15发；引爆15，推进2655，切换17，未知等待1937，近似1835，数值失败0，结束逻辑弹/租约/排队0。全链p95=0.523ms/p99=3.439ms；整服事件区间p95=20.130ms/p99=36.921ms，>50ms为6/1434。
- 源码核对：`collide`非EXACT时每枚每tick累计一次等待并不提交下一飞行状态；1835近似是1937等待的子集，不能相加或当墙钟秒数。等待分支可申请局部碰撞租约。17是表示切换总次数，不证明每弹近→远→近全部完成。
- 结论：基本运行及实际表示切换已有证据，远距连续飞行仍未通过；存档在飞重进、多人、船体/流体完整碰撞和200/500弹压测待验。不可用暂停推进后的低耗时宣称性能达标。无需反复让用户重复同一齐射来替代未实现的地形能力。

## 最新阶段结论

用户在新版15发复测后明确确认G0验收通过，进入G1准备。最新指标及未覆盖专项见[地形后续卡](2026-10-12-munition-terrain-followup.md)；上文“不放行”均为当时记录，专项未测项转后续，不补写为已通过。
