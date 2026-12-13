# TURRET-WEAPONS 独立审查

## 审查对象与当前结论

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

待执行者提交具体修复后补充。
