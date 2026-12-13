# TURRET-WEAPONS 独立审查

## 审查对象与当前结论

最新结论：**五项源码返修复审通过，PR50 已于 2026-12-13 14:28:43 UTC+8 合线。** 原包发行与实机仍待验；详细复审与合并回执见文末。

首轮结论：**修后合；待修复提交复核，当前尚未放行。**

- 主审：`/root/turret_independent_review`，未参与实现；公共桥子审 `bridge_review`，HMG/RCWS 子审 `hmg_review`，均为本轮新会话。
- [PR50](https://github.com/shuixingyun806201590-collab/radaraddon/pull/50)。实现 `0282fd5bd1ec061c9ad9e91ddc23b8ed670e5e31`；首轮候选 `9cbde1855dd2cdbb6f7dd955442f375d5f6edfae`，tree `7216a9756428a6095aec779c925320cdf9ef0113`。
- 独立 GitHub compare 确认原基线 `863789e6b86a354ce432184222c224ae12f94d29` 为祖先。候选真实双亲是实现提交与整合线 `0becd7f4687aaaa5a8e1953c3172afc05503582a`，未使用本地稀疏合成历史发布。
- 主审独立取回 8 份旧源，逐 blob 核对 HMG/APS/坦克入口/UR77 反例；又取回候选 APS/AI/UR77 关键文件校准独立复测快照。两子审另核桥、注册、HMG/RCWS 关键 blob。Root 的完整 280 文件/86 生产文件逐目录核验见 `tools/ai/turret_weapons_20261213/remote-candidate.json`。
- 用户追加的三武器 AI 虚空 CD 补弹、AI APS 常开免红石是有效需求修订；不按最初“AI 必须真实携弹”假设驳回。

## 已确认问题

以下行号均指首轮候选 `9cbde185`，执行者 root 负责修复，主审负责复审。

1. **阻断：专用服应用 common Mixin 失败。** `MixinContraptionWeapons.java:40–43` 在 common 配置中以 `require=1` 注入 `handleBlockChange`。真实 Create 0.5.1.j `AbstractContraptionEntity.java:766` 将此方法标为 `@OnlyIn(Dist.CLIENT)`；子审检查实际 `fmlloader.jar` 的 `RuntimeDistCleaner`，其专服路径会移除该方法。编译 facades 保留方法，不能覆盖这个运行差异。应将该注入拆入仅 client 配置的 Mixin，补真实上游客户端剥离目标契约回归。主审已亲读两端源码核实。
2. **中：空旧 HMG 座椅清掉新座椅的操作者。** `BreadHmgSeatEntity.java:46–48` 无条件清 operator/trigger。玩家离座后迅速重新坐同枪，新 seat 已合法接管，旧空 seat 晚一 tick 清理会把新 operator 清空。该错误在旧世界路径已存在，本轮移动座椅重写沿用，属于相关遗漏。独立实际生产源反例：`oldRemoved=true currentSeatStillMounted=true operator=null`，主审亲跑后同一断言失败。清理须核对仍由该 seat 控制，不能撤销新座椅。
3. **中/高：同 local 的移动 RCWS 合并远距生物查询。** `RcwsStationBlockEntity.fireGun:529–530` 仍以 `getBlockPos().asLong()` 分组；捕获 BE 已明确保持 local。真实 `RcwsRoundSim.stationBoxes` 以该 key 合并 AABB，真实 `RcwsRoundService.tickDim` 按并集查询生物。两相距约 10 km 的同蓝图枪站会形成宽 `10032`、深 `10002` 的单一查询盒。主审独立取回实际 Round/Sim/Service，并亲跑三完整纯生产类反例验证。分组必须含结构 UUID 与 local，原世界地址语义须保留，不能只用可能冲突的 local/hash。
4. **中：UR77 成功发射后的声光异常被静默丢弃。** `LineChargeLauncherBlock.java:180–181` 的两个空 `catch(RuntimeException ignored)` 违反本项目日志约束，也隐藏真实帧或效果错误。保留已接纳爆破索、已扣弹/CD与 `true` 回执，同时按设备限频记录完整堆栈。
5. **低/中：新绿色模型路径捕获所有 Throwable 且丢堆栈。** `RcwsGroupedModel.loadLegacy:131–132` 应仅捕获预期运行异常并把异常对象交日志；保留原静态模型回退。只需修本轮新增路径，不扩展重写旧资源加载模块。

## 独立执行结果

在独立副本中运行，没有用实现者已有 PASS 文本替代执行，没有覆盖主树生产文件。

| 专项 | 独立结果 | 实际边界 |
| --- | --- | --- |
| 公共桥 | 16287 核心断言 + 18 视线断言；3240 姿态组合；旧 TAOV 2700 组差异 | 完整桥/姿态/库存方法，真实 MC 向量/NBT/形状和原文 Create 数学；生命周期外壳为明确边界 |
| HMG 与模型 | 147 + 64；3 份旧源均编译成功后按预期失败 | 完整武器方法；CBC 接纳/引擎/GUI 外壳为明确边界；不证明原生渲染 |
| APS | 26 场景 / 203 断言；旧 frame 原源失败 | 完整 BE/Engage/lease/供电等；11 个块方法原文抽取；engine 边界明确 |
| 坦克副武器 | 107 数学 + 9 实际入口 + 69 控制器；旧入口源编译后失败 | 真实控制器与弹道/规则，APS/UR77 在此套中只是分派观察器，另套验证实现 |
| UR77 | 141 adapter断言；4 旧源反例编译后失败；原生状态机 69/0 | 真实 SavedData/几何/状态机与 6 个 server 原文方法；地形、世界毁伤和网络外壳为边界 |
| API | 112 完整类 + 10 个 Screen 原文方法编译退出 0 | 真实 MC 1.20.1/Forge/JDK；Create/CBC/TAOV/部分同项目仅声明边界，不代表 Mixin 应用 |

主审另亲自运行了第 2、3 项独立缺陷反例，均确实失败；不是仅 grep 源码。发布前 APS `syncRounds` 旧 POWERED 快照覆盖恢复值的缺口已经在候选修好：主审复跑包含此断言的实际 APS 路径通过，并检查先恢复后重新读取 state 的代码。

## 逐条验收

| 卡第4段 | 首轮判定 | 证据与限制 |
| --- | --- | --- |
| 1 完整链/四朝向/单多炮 | 部分 | 实际 TAOV 两类、Create/CBC链及姿态对照已读；geometry/bridge过。专服 Mixin 阻断必须修，原包胶装配待游戏验收。 |
| 2 HMG操作/GUI/射击 | 部分 | 原生调用、真实库存/回执、三旧源反例过；旧seat交接缺陷须修，实际GUI/画面待验。 |
| 3 唯一身份/人工优先/CD | 部分 | UUID/Level/实例/母船、当前射速/失败不扣弹有实际执行；seat撤权和RCWS分组身份两项须修。 |
| 4 APS/常开与恢复 | 源码与专项完成，实机部分 | 六型号、零真实资源的AI控制、原生10tickCD、失效先恢复、保存标记不授予权限、首个手动点击及旧state反写均过。 |
| 5 存取守恒/同步 | 源码与专项完成，实机部分 | MountedStorage迁移/抛错及静默限量回滚、同BE/NBT/状态同步、Forge持久数据和UR77v1/v2兼容均有执行；真实磁盘世界/多人拆装待验。 |
| 6 三武器AI与green | 部分 | 本车实物、60/100/61tick补弹、原生发射/爆破索、前后格、友军/射界及旧模型几何过；RCWS分组key、日志两项须修。 |
| 7 原路径与他会话 | 源码与相关回归完成，实机部分 | CBC主炮/IFV分支隔离、便携APS排除、世界路径及手动规则保留；候选包含最新机械化/步兵变更。没有扩展修改物理或炮弹寿命。 |
| 8 真实源测试/构建边界 | 完成边界记录 | 多组完整旧源先编译后失败；API过。完整reobf实际尝试在wrapper缺缓存/网络处BLOCKED，seal/jar/deploy/game均NOT_RUN，不能解释为完整编译通过。 |
| 9 独立审查/远端/合线 | 进行中 | 真实基线、双亲、完整树及取样blob已核；五项返修与最终远端源一致性复核完成前不放行。 |

## 运行验收边界

没有运行用户 edited CBC/TAOV/VS 原包，没有启动真实 Mixin/专服/客户端多人，也没有生成发行 jar 或部署。完整构建失败发生在 Gradle 启动之前，因此不能据此判断剩余第三方二进制 ABI 是否兼容。游戏仍需验证单/双炮四朝向、移动点击/坐席/枪口、APS拦截、UR77两格/绳索、耗弹/FE后存取拆装、双方相同协议版本。上述限制始终保留，不因源码修后合而改写为实机已验。

## 修复复审

**2026-12-13 14:25 UTC+8：源码返修复审通过，允许合线；发行构建与原包运行仍待验。**

- 旧会话达到长度上限后，由 GPT `3e5a295bcf60` 接续；本轮未参与原生产实现，另派 `/root/review_hmg_rcws` 与 `/root/review_mixin_ur77` 两个独立子审。审查对象为已推提交 `99244a52c0e053709233e7a26aacaab5f2df0308`，tree `d4d200044b6a806cef3d5314ec8502db7b5b7195`，没有新增生产修改。
- 首审五项全部关闭：common/client Mixin 侧别分离；旧 HMG seat 只清理已无合法占用的枪；RCWS 从 BE、round 到查询缓存使用完整 UUID/local 键且保留旧 long 接口；UR77 在真实接纳后保持单次扣弹/CD并按设备限频记录完整异常；绿色新模型路径只捕获 RuntimeException 并记录堆栈。
- 独立复跑：HMG **175**（含 **28** 条换座竞争）及四个旧源/旧候选反例；RCWS 分组 **34** 及真实旧 Sim 反例；专服目标侧别契约 **17** 及首轮候选反例；UR77 **146** 及四个原始旧源反例。另从 GitHub 取回首轮候选的原文 `fire`，编译成功后由相同 fault 测试准确拒绝其吞日志行为。主审亲读 HMG seat 与 common/client Mixin，并核对源码与测试证据。
- API 既有 **117 个完整生产类 + 10 个 Screen 原文方法** 的编译证据仍匹配最终候选；117 个完整类 SHA-256 全部一致。APS 14 个生产源和 secondary 23 次生产源 hash 比较也一致，因此沿用已完成的独立结果，不重复无变化套件。Create/CBC/TAOV/部分同项目仍有声明边界。
- 远端核验：**325 个交付路径、其中 93 个 src 路径**逐 Git blob 与被审快照完全相同。以当前整合线 `8e4c3bb270fd8c4fe75fa5a67f4a92a24b314728` 的完整 tree `77e5cfd7e7c04f5fca4ec6f7868053c562ad762c` 为底，仅覆盖这 325 个预期路径，GitHub 创建的 tree 精确等于候选 tree，证明其余整合线内容均保留。两份语言文件没有删除任何整合线键，仅改 APS 说明并新增 AI APS 状态键。
- 固定验收九项完整保留。第 1、2、3、6 项源码缺口关闭，第 9 项的独立源码审查与远端完整树核验完成；所有涉及真实引擎、GUI、专服、多人、磁盘存档及 edited CBC/TAOV/VS 的游戏验收边界继续保留。
- `reobfJar` 既有实际尝试仍为 **BLOCKED（Gradle 8.1.1 wrapper 未缓存且下载失败）**；`sealCores`、发行 jar、部署、实际客户端/专服 **NOT_RUN**。源码放行不改变这些状态。

完整复审与原始证据：[HMG / RCWS](../../../tools/ai/turret_weapons_20261213/review-resume/hmg-rcws-review.md)、[Mixin / UR77 / green](../../../tools/ai/turret_weapons_20261213/review-resume/mixin-ur77-review.md)、[远端与整树核验](../../../tools/ai/turret_weapons_20261213/review-resume/candidate-readback.json)。

## 合线回执

[PR50](https://github.com/shuixingyun806201590-collab/radaraddon/pull/50) 已合入 `integrate-sead-dead-20261210`，merge `52969e985bfc41111e619d601ece0f1100a18c0f`。真实双亲是原整合线 `8e4c3bb270fd8c4fe75fa5a67f4a92a24b314728` 与复审记录提交 `b25195d3a860fc08d54f96174a74fb00809b2b03`；合并后 tree `a5999d833e367203387fd0ace3f64f7f78e56a57` 精确等于合前已核验树。`src` 子树保持 `32749ecfbd5a85dbf5e255a9da6cabe056126229`，没有在复审或合线时追加未验证生产改动。[机器可读回执](../../../tools/ai/turret_weapons_20261213/review-resume/merge-receipt.json)。本任务施工范围已释放。
