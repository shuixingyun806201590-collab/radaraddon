# MOTOR-ARTY 摩托化班组共用一轮小口径 HE 支援

- 状态：源码已合线、占用释放；2026-12-13 12:40 UTC+8 登记，2026-12-13 13:02:37 UTC+8 完成。
- 来源：用户直接指定本会话接手：战术电台的小口径 HE，一轮，80m 误差；所有摩托化班组同时只能有一次，仅摩托化班组能呼叫。
- 执行/构建检查：GPT 本会话 b77c4cd2036e；用户指定优先于旧模型分工。radionet 共享入口由独立子会话实现；整体由独立子会话审查。
- 准入：真实 GitHub 基线、独立稀疏工作区、源码推送和可用环境验证；缺少原 Windows 整合包和 edited CBC jar，不冒充完整发行/实机。
- 基线：integrate-sead-dead-20261210@1965b4b4192b3254ad567de08502cccd930126e3；分支 feat/motor-artillery-20261213。
- 构建负责人：本会话完成可用检查；原机发行依 AGENTS_DEV_ENV；源码与验证结果见 §5。
- 范围：campaign/soldier 的显式身份、SiegeGroup 目视回调、摩托化炮击协调/账本；radionet/MiluStrikeOps、MiluStrikeCannon 共享入口；专项测试及本卡。
- 不改：玩家电台付费/轮数/界面、普通步兵编制、步战车、网络协议、注册 ID、其他任务源码和部署目录。

## 1 目标
摩托化班组看到现有索敌逻辑认可的敌人后，使用同一服务器唯一名额呼叫 5 发原生 CBC 小口径 HE。目标固定为呼叫时的观察点，随机散布半径 80m。等待、发射和在飞炮弹都占名额。

## 2 证据及不变量
- MiluStrikeCatalog：KIND_CANNON、AMMO_CBC_HE、roundsPerVolley=5、SCATTER_HUGE=80m；MiluStrikeOps 的 sqrt(U) 为圆盘均匀散布、FIRST_DELAY=600 tick、轮内 8 tick。
- 原玩家任务最后一发创建即 finish，不跟踪炮弹。MiluStrikeCannon 原来忽略 addFreshEntity(false)。AI 必须有独立生命周期，不能复用玩家 JOBS/UUID/扣券。
- MotorSquad.ORDER=13；SiegeInfantry.spawn 知道订单类型，但此前没有服务器显式身份；不得按名字、枪种、当前人数猜权限。
- 已读技术索引、TK-004 与 projectile-shipyard：世界点必须有限并通过世界坐标校验，玩家目标沿用既有世界坐标观察；不能把船坞位置当世界点，不能通过 pin/discard CBC 炮弹修坐标。
- 原生 CBC HE 不保证触发 Forge ExplosionEvent.Detonate；终结按实体 shouldDestroy，UNLOADED_TO_CHUNK 不等于爆炸。

## 3 实现约定
- SoldierSquad.motorized 只由 MotorSquad.ORDER 生成路径写入，默认 false；SiegeGroup.sighted 调服务端协调器，复用原目标可见性和阵营判断，正式班/独立测试班一致。
- 全服账本放 overworld 的独立 SavedData，所有维度共用。待发任务为瞬态，重启取消未发部分；已接受炮弹 UUID/任务标识/维度/最后区块持久化，原生弹入世前加独立标记以恢复追踪。
- 只有实际 addFreshEntity 接受才消耗本轮弹数；失败有限重试，停止未发部分时仍追踪已发炮弹。班组清理/来源消失只取消未发弹。
- 不强制加载地形；发射前检查已有区块路径。原生弹卸载保留名额，重新加载后继续追踪；区块实体已完成读取且 UUID 确实缺失时才清理过时记录。
- 新增存档 radaraddon_motor_artillery（独立 schema 1）和炮弹 radaraddon_motor_artillery_mission UUID 标签；旧存档无该数据时空闲。沿用 CampaignSource 友军来源标签。无协议或注册 ID 变更。

## 4 固定验收
1. 正式/独立测试摩托化允许；普通班、名字伪装、非成员/已清理/死兵拒绝，且不消耗名额。
2. 多班/多城/同 tick/跨维度只能接受一项；在飞未终结时不得释放。
3. 固定小口径 CBC HE、一轮 5 发、80m 圆盘散布、600 tick 等待与 8 tick 间隔，复用电台原入口。
4. addFreshEntity(false)、缺弹种、未加载路径不能假成功；有限重试无空等永久锁；部分已发只停止未发部分。
5. 真实终结释放；卸载/维度切换、重载、保存读取、服务器切档隔离均正确，不删除/pin 原生炮弹、不强制生成地形。
6. 玩家电台旧行为保持；无额外收费/玩家任务串用；普通步兵/现有角色/观测行为回归。
7. 专项执行生产代码，至少一个旧源反例；真实 MC/Forge API 范围编译；完整 reobfJar --offline/sealCores 如受环境阻塞必须写实际结果。
8. 原机待验：两个城市多个摩托班同时交战、独立测试班、玩家友军 AI 目标、最后一弹落地前禁止新呼叫、清班/卸载/重进档、玩家电台同时使用。

## 5 自检
- [x] 9 生产文件已推 `3dc824b11cb7b3ecbb1ced6a590be42ee885885d`，逐一远端 blob 回读与工作树一致；真实父基线仍为卡头 SHA，未推稀疏工作区合成历史。
- [x] 生产代码行为台架 14 场景/8186 断言通过；旧真实 Ops/Cannon 在相同拒绝入世断言处失败；逐字提取真实 spawn 方法动态执行的身份/接线专项 227 断言通过（方法不重写，周边引擎/名册为显式边界）。
- [x] 真 MC1.20.1/Forge47.2/JDK17 API 局部编译：17 个完整生产类 + SiegeInfantry 的 spawn/motorTest/clear 3 个精确方法，exit 0。其余项目/edited CBC 为声明边界；没有宣称全类/整包编译。
- [x] 实际 `bash gradlew reobfJar --offline --no-daemon` exit 1：缺 Gradle8.1.1 分发缓存，下载 `Network is unreachable`。未执行 sealCores、没有新 jar、没有部署或实机结论。
- [x] 无跨存档静态运行引用；独立 SavedData schema1/炮弹 UUID 标签；没有更改既有网络协议或注册 ID。
- [x] 所有改动构造自完整远端 base_tree；合并前整合线仍为真实基线，未覆盖其他会话更新。PR #49 已合入整合线，最终树与已审查/试合并树完全一致，9 个生产 blob 均与已测源一致；回执见下。

## 6 结果
完成显式摩托化权限、既有目视回调、全服单任务、原电台5发/80m/30秒等待/8tick节奏、原生入世回执、已发弹持久账本、失败/取消/卸载/重载/维度交接。玩家付费流程保留。`/campaign siege motorized status` 同时显示全服炮击状态。

验证新发现并修正：入世前异常留下未入世引用、LOADED但HIDDEN不等于无实体、原生传送先加入新实体再离开旧实体的身份覆盖。真实字节码证据与独立复跑见 [完整报告](../../../tools/ai/motor_artillery_20261213/README.md)。构建受阻与原机待验项如上，不把台架/API结果写成游戏已通过。无蓝图变化，无重新入库需求。

## 7 风险与未知
- edited CBC 5.8.3 实际寿命不可在本环境证明，不能以超时视为所有炮弹终结。暂时卸载的炮弹保留名额，需其区块恢复后继续结算。
- 原机 Gradle/edited 依赖和真实运行未在本容器具备；源码/模拟/API 编译不等于整包或游戏验收。
- 基线 AGENTS_HANDOFF 已超过现行预算；本轮仅增加/更新自己的短条目，保留其他会话全部状态，不因压预算删除他人记录。稀疏检出缺少未触及资源，因此不以本地全仓链接检查推断远端缺文件。

## 8 独立审查
通过源码合并审查；当前无剩余阻断或高严重度问题。审查者 `/root/independent_review` 未修改生产源码，独立检查 9 生产文件和真实观察入口，直接核对远端 `3dc824b11cb7b3ecbb1ced6a590be42ee885885d` 的 merge-base 为本卡基线，关键协调器远端/本地 blob 一致。

验证证据先行推送至 `4dceb58ebcb2053cc64ca46a79b1abf1c902dcf8`；审查者直接远端比较为 32 份证据/文档变更、0 份生产源变更，之后给出本结论。

独立复跑：实际生产行为台架 14 场景、8186 断言、0 失败；精确 `SiegeInfantry.spawn` 动态专项 227 断言、0 失败；相同入世拒绝断言在未经改写的旧 Ops/Cannon 上如期失败。行为 12 源与 API 17 源 SHA256 均等于当前候选；真实 spawn 方法哈希也与 API 证据一致。

审查发现并关闭：原生维度传送先新 join 后旧 leave 的账本覆盖/提前解锁；LOADED 但 HIDDEN 不能证明实体缺失；入世前异常或后续取消留下未入世引用。主会话完成修复，审查者核对真实字节码并独立执行对应时序。仅按明确摩托化订单授予权限；普通同人数/同角色/同名字不授予。

验收 §4 第 1–4 项完成源码/台架验证；第 5–6 项代码和控制逻辑通过，真实区块存取、edited CBC 和客户端/服务端回归仍待原机；第 7 项完成可用验证并如实记载整包构建受阻；第 8 项未做，不冒充实机通过。允许源码合并，不能把该结论作为已有发行 jar 或已部署。完整逐条证据、关闭问题和边界见 [独立审查报告](../../../tools/ai/motor_artillery_20261213/review/REVIEW.md)，合并后树回执由主会话补充。

## 9 合并回执
- [PR #49](https://github.com/shuixingyun806201590-collab/radaraddon/pull/49) 已合入 `integrate-sead-dead-20261210`；merge `b82a573fbbe87db30988a856d3dee5a316a11a24`，候选 `2a33e9c0c4bea8b1feb6e34c915d9150357a1ccd`。
- GitHub 预合并树与最终合并树均为 `f81fb95337dee45e1557c917fc2cdda81755500b`。基线未前移，无文字/语义合并差异；远端回读 9 个生产 blob 全部一致。
- 在该预合并树对应的相同生产源上按审查门禁重跑行为台架和精确 spawn：14 场景/8186 断言及 227 断言均通过，旧源反例仍正确失败。最终合并未更改任何文件内容。
- 详细 SHA、父提交、范围和边界见 [merge-receipt.json](../../../tools/ai/motor_artillery_20261213/review/merge-receipt.json)。施工范围已释放；原机完整构建、sealCores、部署与实机验收仍未完成。
