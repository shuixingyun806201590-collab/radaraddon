# TURRET-WEAPONS 返修独立复审：Mixin / UR77 / green

审查者：`/root/review_mixin_ur77`，未参与实现。本轮只读旧生产工作区，在独立副本执行，未改旧树、未写 GitHub。

## 结论

**本范围源码返修通过，没有新的已证阻断。** 首审第 1、4、5 项可关闭；总体合线仍由 root 核对远端生产 blob、一致的最终候选及 HMG/RCWS 独立复审。本结论不代表完整 Gradle 构建或原包游戏运行已验。

审查输入是旧会话最新工作树的完整独立副本，6 个重点文件 SHA-256 见 `mixin-ur77-source-hashes.json`。Root 已独立核验远端目标 `99244a52c0e053709233e7a26aacaab5f2df0308` 的 325 个交付路径（含 93 个 src 生产路径）逐 blob 与该工作树一致；在当前整合线 `8e4c3bb270fd8c4fe75fa5a67f4a92a24b314728` 完整 tree 上仅叠加这些路径，所得 tree 精确等于候选 `d4d200044b6a806cef3d5314ec8502db7b5b7195`。该全树核验由 root 留证，本报告据此绑定已推候选。

## 1. 专服 common Mixin 阻断已修

- `MixinContraptionWeapons.java:20–47` 的 common 生命周期和交互注入保留，`handleBlockChange` 已移除。
- `MixinContraptionWeaponClientState.java:15–17` 保留 `require=1` 的客户端状态回调，`mixins.radaraddon.json:283` 仅将其登记在 `client`；common 列表仍有完整桥。
- 独立执行 `bridge/check_server_targets.py`：**17 个 side/selector 契约检查通过**。固定 Create 原源的 `@OnlyIn(Dist.CLIENT)` 及实际 Forge `RuntimeDistCleaner` 字节码均由脚本检查；不靠编译 facade 猜测目标存在。
- 同一检查对未改写的首审候选 `9cbde1855dd2cdbb6f7dd955442f375d5f6edfae` 精确拒绝唯一错误：common 的 `handleBlockChange require=1` 在 DEDICATED_SERVER 无目标。
- Mixin 外部类到本模组实现仍为反射桥，新增客户端注入未新增静态世界引用。

证据：独立副本 `bridge/server-target-result.json`、`server-target.log`、`server-target-cleaner.txt`。这是源码目标/侧别契约和实际 Forge 清理器核验，不是 native Mixin 应用或专服启动。

## 2. UR77 已接纳发射及异常诊断正确

- `LineChargeLauncherBlock.java:175–189` 先由原生 SavedData 接纳，再提交单次弹仓和 fireTick，然后分别执行声光反馈。声光异常不恢复弹药、不改成功回执、不产生第二个任务。
- 两次反馈均异常时保留原始主异常并附加 suppressed 次异常；同一对象不自 suppress。
- `LineChargeLauncherBlockEntity.java:22–36` 使用每个 BE 的非持久 200 tick 限频，原始 Throwable 作为日志最后参数传入，保留完整堆栈；时间回退可再次记录，没有静态世界表、持久授权或状态机改写。
- 独立复跑 `ur77/run_behavior.py`：**146 断言通过**；4 个原始生产源反例均编译成功后准确失败（NBT、坐标、装配删除、已接纳反馈故障）。
- 另外独立从 GitHub 获取首审候选 `9cbde185` 的 `LineChargeLauncherBlock.java`，blob **`b4336e0a36b501050597ecc65e244c62735a2e27`**，本地验证 Git blob SHA；将其 **原文 fire 方法** 放回同一当前生产类，用完全相同的 fault 测试。编译退出 0，测试退出 1，准确失败于 `accepted feedback failure retains a full exception log`。这直接证明此次日志返修，而不只证明更早的发射修复。

本次追加的旧候选反例证据：`ur77-review-old-source.json`、`review-old-diagnostic-compile.log`、`review-old-diagnostic-behavior.log`、`review-old-diagnostic-result.json`。原文旧 fire 方法 SHA-256 为 `5259ef717d85ab8ed7f7253555e143447fde827444fa89a81761321cca4decc4`。

UR77 146 项包含真实生产类和六段原文 server 方法，但世界、注册身份、网络、Create/TAOV bridge 和声光为明确 facade；未运行实际毁伤、游戏循环或真实磁盘存档。

## 3. green 模型日志修复正确

`RcwsGroupedModel.loadLegacy` 的 `131–134` 行已只捕获 `RuntimeException` 并将异常对象交给 logger。原有 `null` 返回触发静态模型回退；新增路径不再吞 `Error`。文件其余既有 `catch(Throwable)` 不属于本轮新增路径，没有把局部返修扩成旧资源加载重写。此项为源码检查；不声称运行了 Minecraft renderer。

## 4. 未变化 APS / AI 的证据继承

- APS evidence 记录的 **14 个生产文件 SHA-256 全部与当前源码相同**。首审已独立运行的 26 场景 / 203 断言继续有效，不重复运行。
- secondary evidence 的当前路径共 **23 次生产源 hash 比较一致**，既有 107 数学 + 9 入口 + 69 控制器独立结果继续有效，不重复运行。
- 亲读 `BreadApsBlockEntity.syncRoundsAt:297–315`，`displayedRounds` 可能恢复开关后会重新验证 BE 身份并重新获取 state，未再把过期前 POWERED 状态写回。原首审说明的此项已修复，没有遗漏新的未决源码问题。

## 5. 保留边界

原机 edited CBC / TAOV / VS、真实客户端/专服 Mixin 应用、完整 `reobfJar` / `sealCores`、部署、多人拆装及实际原包运行仍未验。本次无需改生产源码，也未放宽或删除验收项。
