# INF-GRENADE 独立源码与验证审查

审查者：`grenade_verification`，未修改生产 Java 或动画资源。日期：2026-12-13（UTC+8）。

## 对象与结论

- 固定源码基线：`0628258acf616c049fb0111a967ec58ce242ba57`。
- 第一版已推候选：`ad2a1b6b3df58e6f7dc42d75b3ce61403cf08601`。
- 已修问题的最终生产源码：[`f86012d1e0d265f72b5c9fe6b2b8c5000a620449`](https://github.com/shuixingyun806201590-collab/radaraddon/commit/f86012d1e0d265f72b5c9fe6b2b8c5000a620449)。
- 结论：**本次生产源码审查通过；完整发行和游戏验收尚未完成。** 已发现的两项候选问题已由执行者修复并复核，未发现仍需阻止源码合入的缺陷。该结论不能写成“完整 Forge 构建通过”“动画实机通过”或“已部署”。

审查对范围内全部 25 个生产文件进行了 GitHub 读回。最终两个修复文件重新读回；远端比较确认其余 23 文件未改。每个文件的 Git blob、内容字节和本地测试 SHA256 一致：[最终读回清单](evidence/final-files-readback.json)。

## 交付与整合线

真实 GitHub 比较证明第一版候选的 merge-base 为任务卡固定基线，ahead 2、behind 0：[固定基线比较](evidence/candidate-baseline-compare.json)。最终源码相对审查时最新整合线 `0becd7f4687aaaa5a8e1953c3172afc05503582a` 为 ahead 2、behind 0；整合线是其直接祖先，没有分叉的生产源码需要三方冲突消解：[最终整合线比较](evidence/final-integration-compare.json)。

此工作目录是稀疏源码快照，不能用其合成历史伪造 `git merge-base` 或 `git merge-tree` 成功。本次采用真实 GitHub 祖先关系和逐文件读回；在这样的线性关系中，合入后的生产树与已验证候选相同。若整合线后续移动，应重新核对。

任务卡第 5 段应记录上述源码 SHA、各层证据及构建阻塞；第 8 段引用本报告。完整构建和实机项目必须保留“阻塞/未验”状态。

## 独立执行的验证

| 层级 | 实际执行与结果 | 范围和限制 |
| --- | --- | --- |
| 状态、库存、班组预约 | `GrenadeStateChecks`：442 断言通过 | 直接执行生产 State/Gate；有限库存、一次初始化、0 弹不补、保存的剩余冷却、重复/过早/过晚释放、取消、时钟回退；32 tick 动作期间保持预约，结束后仍保留 120 tick 班组间隔。不是实际 MC 读档。 |
| 弹道数值 | `GrenadeBallisticsChecks`：19,001 断言，1,178 组可达、772 组不可达，通过 | 生产离散求解器与独立等比级数参考计算比较；原版 float 阻力/重力、速度上限与下降段落点。无碰撞世界。 |
| 生产 AI adapter | 独立复跑最终受控世界结果：28 场景、248 断言、0 失败 | 实际 Attack/Throw/World 与生产状态规则；实际 MC `Vec3/AABB/HitResult/Mth`；世界、实体身份、区块清单、射线服务与最终生成端点是明确的 facade。验证选择/再检查/扣弹控制流，不是运行中的 MC/Forge。 |
| 附着与实际绘制矩阵 | `GrenadeAttachmentChecks`：928 帧、27,040 断言通过，最大绝对误差 0 | 实际生产 `SamNode`/`SamMeshVertices`，真实 MC `PoseStack`/`VertexConsumer`、JOML。两新资源所有骨骼、关键与分数帧、任意混合值、外部变换、非均匀缩放；附着位置/法线对照实际提交的网格顶点。未开 GPU。 |
| 动画时钟与旧版反例 | 独立执行新规则 1,210 断言通过；真实基线 `SoldierPose` 在 `AIM lowering swallowed THROW at 0.0` 明确失败 | 旧版反例确实运行，没有把“新类不存在/编译失败”当作行为反例。资产作者的 8,715 项生成/运动检查另外保留，不重复冒充独立游戏验证。 |
| 真实 API 联合编译 | 最终 79 个完整生产 Java 单元一起编译通过，包括本次全部 Java 改动；单独投掷物组 6 单元通过 | 真实 Java 17、Minecraft 1.20.1 Mojmap、Forge 47.2。外部未改动项目服务用显式 native 签名边界；没有执行这些边界，没有伪造引擎实现。 |
| 完整发行构建 | 已执行 `bash ./gradlew reobfJar --offline`，失败 | 在 wrapper 下载 Gradle 8.1.1 阶段报 `Network is unreachable`；`reobfJar`/`sealCores` 未运行，没有发行 jar。 |
| 客户端、专服、联机、BSL、部署 | 未做 | 当前环境没有原机依赖库、整合包与部署目标。必须在原环境完成。 |

对应证据：[状态](evidence/state-result.json)、[弹道](evidence/ballistics-result.json)、[独立 adapter 复跑](evidence/adapter-independent.json)、[真实附件矩阵](evidence/attachment-result.json)、[独立旧版反例](evidence/animation-counterexample-independent.json)、[79 单元联合 API](evidence/joint-api-result.json)、[完整构建失败](evidence/full-build-result.json)、[构建原日志](evidence/full-build.log)。

真实 API 检查的引擎签名补足有明确边界：基础 Mojmap jar 不是 ForgeGradle patched jar，只向 `Entity` 补入真实 `IForgeEntity` 接口，以及从真实接口/`CapabilityProvider` 和官方 Forge `Entity.java.patch` 核对的 native 方法声明，新增引擎方法体数为 0。详见 [projectile API 证据](evidence/projectile-api-result.json)。这能检查类型、覆盖、方法和泛型接线，不能替代完整 Forge 类加载与运行。

## 逐条验收

以下按任务卡第 4 段原 8 项核对，没有删除或放宽验收。

| 项 | 结论 | 证据与尚缺部分 |
| --- | --- | --- |
| 1 正常投掷、一次扣弹、32 tick 恢复、不开枪 | 部分：生产控制流与规则完成，实机未验 | `SoldierGrenadeAttack.tick` 起手和离手两次 plan，生成成功才 commit；`State` 保证单次扣弹。adapter 的 release/recovery 场景覆盖 0–32 tick。`BrainGoal` 将活动状态并入 `sense.throwing`，已有 `SoldierBrain` 的射击/移动互斥复用；完整 Goal 未在游戏运行。 |
| 2 原武器与烟雾、班组/个人限频 | 部分 | 个人 240 tick、班组 120 tick 场景通过。`Gate.released` 留住 owner 至恢复结束，`BrainGoal.planSmoke` 检查该预约；手雷开始也检查烟雾 pending。既有枪、烟雾和枪榴弹生产文件未改变；其实际战斗回归待游戏验证。 |
| 3 距离、障碍、友军、未加载、离手复查 | 部分 | adapter 距离扫样、低弧/高弧、墙/水、未加载路径和爆炸区、友军落点/扫掠、准备后新墙/友军/流体/区块卸载通过。原版 `AABB.clip` 包含起点漏判已修。8–28 是目标中心候选范围；平地 8 和 8.5 格可因首个实体接触点不足 8 格被安全拒绝，9–28 格半格扫样通过。 |
| 4 死亡、取消、重载、耗尽不补 | 部分 | State 的重载边界/0 库存与 adapter 的失效目标/权限变化/缺 kit/生成失败通过。`SoldierMob` 保存仅库存和相对冷却；读入先恢复父类装备再 provision；动作/目标/预约不存档。实体/区块实际读档待验。既有 `SiegeSoldier.shouldBeSaved=false` 保留，未改变战役单位生命周期。 |
| 5 真实实体、碰撞、引信、owner、无强载 | 部分 | 真实 API 编译、原版 bytecode 与源码路径检查完成。使用一次原版 ThrowableProjectile tick；VS 截短仍允许较近世界/实体碰撞先命中；命中面外停下并继续受重力；60 tick 引信、一次无破坏爆炸。native owner、附加 spawn owner、持久阵营和 CampaignSource 已核对。爆炸/碰撞/VS 船体实机未验。 |
| 6 两 renderer 完整动画、附着、AIM 起手、迟跟踪 | 部分 | 两资源是原骨架上的新轨道；真实附着矩阵和旧版 AIM 反例通过。32/18/6 共用时钟；开始时间和 released 状态追加同步，持物按 released 消失；绝对开始时间使晚跟踪不从 0 播放。最终 GPU 画面、丢包与多人视觉时序未验。 |
| 7 真实生产规则、旧版反例、分层结果 | 完成 | 上表各层均有命令/输入 hash/输出；独立亲跑旧 SoldierPose 行为反例。adapter 明确列 facade；真实 API 编译与全包构建状态严格区分。没有用 grep 充当行为通过。 |
| 8 GitHub、独立审查、最新整合线与游戏项 | 部分 | 真实推送、25 blob 读回、正确基线、最新整合线祖先关系、此独立审查完成。四投手编制实际战斗、多人、专服、光影验收未完成。 |

## 审查中修复的问题

### 高：移动友军的扫掠盒已经包含弹道段起点

场景：友军横穿低弧；该 tick 预测的 swept AABB 已经包住当前弹道点。原版 `AABB.clip(start,end)` 此时没有“进入面”，会返回 empty。第一版仅检查 clip，错误放行；高弧被顶棚阻挡时仍可错误产生计划。

执行者在 `SoldierGrenadeThrow.forecast` 增加 `contains(position) || clip(...)`，普通实体接触点也处理起点位于盒内。反例没有改预期；修前失败、修后通过。审查者检查了原生 AABB fixture，并亲自复跑最终 adapter。证据：[修前失败](../adapter_checks/evidence/pre-swept-containment-fix-adapter.log)、[修后独立复跑](evidence/adapter-independent.log)、[远端两文件修复范围](evidence/final-fix-compare.json)。

### 中：世界坐标检查仍接受 VS 船坞量级的原始位置

第一版使用原版接近 3,000 万的边界，会接受 2.8e7 的船坞量级坐标；同模块既有 `SoldierWhere.inWorld` 以 2.7e7 为边界。执行者改为复用该模块约束，并额外检查有限 y。最后 adapter 中相应边界断言通过；真实 API 编译加入实际 `SoldierWhere`，并重新核对远端 blob。修复不增加玩家船尺寸上限，不尝试把未知船坞坐标当成世界位置。

## 其他必查项

- **存档与无限补给**：默认 `-1` 表示从未配发，0 明确表示耗尽；库存有上限；provision 不重置已初始化状态；取消/生成失败不扣弹，已释放动作取消也不返还。持久键为追加项，未覆盖旧字段。
- **静态生命周期**：动作在 SoldierMob/Goal，预约在现有 SoldierSquad 实例，无新增静态实体/世界索引。SamModels 新轨道使用已有资源缓存与 reload 清理机制。
- **双端**：SoldierMob 的 3 个数据槽追加在原有槽之后；新实体注册为新增 ID。Campaign 握手版本从 18 改为 19，旧 message ID 与注册次序未改。新增 Forge spawn 数据 owner/side/fuse 与客户端读入一致。新服务器不能配旧客户端使用。
- **维度和门户**：`canChangeDimensions=false` 之外，每 tick/构造/读档都设 portal cooldown，因为原版末地折跃门直接检查该冷却。防止物理抛射物经门户触发目标维度/区域加载；真实门户场景仍需游戏回归。
- **碰撞与自碰撞疑问**：独立查看真实 `CollisionGetter`/`EntityGetter`，`noCollision(AABB)` 的实体过滤使用 `CAN_BE_COLLIDED_WITH`；当前 SoldierMob 沿用原版 Entity 的 false。手离身处与自身软碰撞箱小量交叠不会因此把所有投掷拒绝；未凭 facade 的 free-space 返回值下结论。相关 javap 摘录已保留。
- **不吞异常、不做 tick IO**：新生产路径无 `catch Throwable` 或错误吞掉流程；无 tick 文件/网络 IO。候选检查错峰，弧线规划复用现有昂贵搜索预算，实体列表有范围与数量拒绝条件。具体 TPS 成本没有在实机测量。
- **阵营与爆炸**：真实 owner 保留，敌方才写非零 CampaignSource；新 grenade 专属 Detonate 过滤以持久阵营保护同侧，避免 owner 消失后误伤同侧。没有修改所有既有弹药的免伤表。无方块破坏设置不代表爆炸根本不读取方块，因此调用前有爆炸区域已加载检查。

## 收口边界

代码层已达到可合入的状态，不能据此关闭“完整构建、sealCores、部署和游戏验收”项目。原环境须以同一源码提交构建匹配的双端 jar，并验证原任务卡保留的四投手、掩体、队友横穿、保存读取、多人动画、专服和光影场景。当前没有可声称已验收或已部署的发行包。
