# L/F 固定激光点独立源码审查

## 结论与身份

**源码及下述离线行为门槛通过；在此次已审查范围内未发现尚未修复的确定阻断。** 这不是完整模组构建、运行画面、联机或发行 JAR 的验收结论。

- 审查人：独立代理 `laser_path_review`，没有编辑本轮生产代码。
- 日期：2026-12-13，Asia/Shanghai。
- 基线：`integrate-20261014@542704c8f2c2e371b9024c88a94515d6b89077cc`。
- 生产候选：[74f9fdef9768253bfda287ae63a39346d25c092e](https://github.com/shuixingyun806201590-collab/radaraddon/commit/74f9fdef9768253bfda287ae63a39346d25c092e)。其 Git tree 为 `9a5bfeed168b3b2a8a5592262f7a9980d1d02eab`。
- 固定合同：任务卡第 10 节 C1–C8。最终结论只对应上面的候选和记录在本目录的受测源码。

通过 GitHub `fetch_file` 按不可变候选提交独立取回全部 **17 个完整生产文件**，逐字节比较本地文件，并重新计算内容 SHA-256 和 Git blob SHA-1。17/17 均与远端返回 blob 及生产清单一致；不是仅比较文件名或相信实现者报告。详见 [remote-identity.json](remote-identity.json)。所有独立执行留下的源码散列再次核对一致，详见 [executed-source-identity.json](executed-source-identity.json)。17 个变更文件中，12 个有完整类执行，3 个有精确方法执行，2 个仅做源码审查；不把方法探针升级为完整类编译。

## 独立执行证据

原有作者探针在候选源码上重新执行；原探针与断言没有放宽。另写一个联合探针，让真实运行时与真实桥接直接互调，补上两个分别使用对方替身的单独测试之间的边界。

| 门槛 | 独立结果 | 执行边界及证据 |
| --- | --- | --- |
| 翼侧 L/F 输入与状态 | 61 通过，0 失败 | 19 个完整客户端生产支持类，真实 JOML；Minecraft/Forge/VS 为记录式边界。[记录](client/output.log) |
| 前轮翼侧运镜与输入 | 87 通过，0 失败 | 原 420 ms 运镜、T/I、鼠标和跟随回归，未改断言。[同一记录](client/output.log) |
| 原兼容行为 | 64 通过，0 失败 | 普通 F/G、ACK、会话与生命周期回归。[同一记录](client/output.log) |
| 物理吊舱桥接与退役会话 | 65 通过，0 失败 | 10 个完整生产类，真实 MC Vec3/BlockPos/Direction/Mth；物理运行时、设备与世界为替身。[记录](link/output.log) |
| 包编解码 | 55 通过，0 失败 | 6 个完整生产类，真实 MC 1.20.1 FriendlyByteBuf、NBT、Netty；Forge 分发为声明。[记录](packets/output.log) |
| 完整吊舱客户端关键路径 | 18 通过，0 失败 | 6 个原样方法和连续 L/F/G 段，加 19 个完整支持类；**没有编译整个 LaserPodClientController**。[记录](native_methods/output.log) |
| 原站点运行时 | 51 通过 | 完整 EoStationRuntime、实际跟踪/源/值类型；世界、射线、设备和传输为边界。[记录](server_runtime/output.log) |
| 固定点运行时 | 93 通过 | 与上一项相同的完整生产运行时，实际 source/track 生命周期。[同一记录](server_runtime/output.log) |
| 实体/僚机机械范围 | 336 通过 | 两个原样可达性方法、完整 EoGimbalMath；4 个 FACING × 4 种姿态及角度边界。[记录](reachability/reachability-output.log) |
| 运行时和桥接联合 | 23 通过 | **25 个完整生产类**同时编译；EoStationRuntime、EoFlightLaserLink、EoRackDevice、EoRackStations、EoStations 实际互调。[记录](runtime-link-output.log)、[探针](RuntimeLinkProbe.java) |

联合探针检查首次 `begin/send` 不递归失控，`send → eoFireReady → canFire → actual.tick` 的调用链，两种设备 tick 顺序，真实源发布与 rack 不发布，G/L 当场撤源及撤销发射上下文，下一 tick 第一次查询发射许可时先执行物理限位，EXIT 后真实点保持超过 100 tick，以及重开后恢复同一实体任务。实体光学几何、世界、可见性结果、武器生成和网络仍是明确替身，不能推导游戏画面或世界射线正确。

旧源码负对照也独立复跑：本地已记录的基线快照 `022e8e4dab68e4bb437829af0a09cdeba01f1b89` 编译成功，6 个断言中预期失败 2 个，分别为 flight subview 权限模式及短按 L 没有发出 LASER；不是用编译失败充当功能失败。[记录](baseline_client/output.log)。作者首次真实桥接运行的旧 nonce 缺陷记录仍保留在 `../client_and_link/pre_nonce_fix/`，本审查没有覆盖其 23 项 / 1 失败负证据。

## C1–C8 源码结论

| 合同 | 审查结果与依据 |
| --- | --- |
| C1 实际输入和控制权限 | `EoKeyLatch` 接受绑定的 L；两种子视图通过 `EoClientSession.beginSubview` 分开权限。`EoStations.sameFlightCraft/flightDesignatorAvailable` 检查当前座椅非零机体 ID、相同维度、实际已加载 BE 对象、同机、使用权限及占用状态；bridge 不能借就近另一架飞机、替换硬件或另一用户的任务。普通 I 没有 flight lease。 |
| C2 F 时固定世界点 | `captureLaserPoint` 取本次服务端当前光轴的新鲜中心观测，要求同 tick、有限坐标和 5 km 范围。`holdLaserPoint` 复制成独立坐标，发布时强制 WORLD_POINT；不沿用 ENTITY/SHIP 跟踪锚点。无有效观测的 F 不排队等待未来某点。普通非激光 TRACK 路径仍保留，并通过原 51 项运行时及兼容门槛。 |
| C3 持续、关闭和失效 | 独立 `laserHold` 不经过普通 OpticalTrack 60 tick 记忆。AIM 不能改 pin；T/I 的 EXIT 清除 rack lease 和镜像，保留真实吊舱已固定任务。G 清 pin 和当前源，保持 L 开启以重新自由照射；L 关闭请求。未知/遮挡撤掉有效光斑并保留同一点，恢复时只能回原点。运行时及设备移除/登出路径清源。 |
| C4 每 tick 机械角度与 5 km | `tick` 在常规交错测量之前检查固定点的实际物理范围；转动光学端点后再检查。越界 `stopLaser` 同时撤请求、pin、光斑和 launch，没等 2 tick 采样或 5 tick TTL。BE 使用实体 FACING 和 VS 物理变换、155/-12/150 限位；僚机使用自己的反旋转及 89.5 上限。zoom 不参与机械范围。 |
| C5 原真实源和发射合同 | `EoFlightLaserLink` 保存原 source UUID 及 BE 引用，并沿用真实 code/group；`canFire` 检查 exact source、操作者、机体、station、当前点和机械/距离。源消失不会自动换一个同码设备。rack `eoCanIlluminate` 仍为 false，`eoPublishObservation` 仍为空；原满弹、弹药与光学模式发射路径保留。联合测试验证了缓存 context 不能绕过新 tick 的真实源失效。 |
| C6 ACK 和可见状态 | `laserEnabled`、`laserHold` 和实际 `laser` 分开同步。翼侧与 native 完整吊舱路径都先处理 L 再处理 F，并用命令 ACK 屏障挡住 G/L 后的旧固定点。native 已确认 pin 时清掉手动重捕获行为，不把固定点误当可拖拽移动 track。RackSeekerTile 与完整 EoTgpHud 分别提供开启、固定和等待/照射状态；完整 HUD 仅源码审查。 |
| C7 协议与证据边界 | optical 通道版本为 10，两端以 VERSION::equals 匹配；追加新子视图模式及请求/固定点字段，现有主通道未改。实际 FriendlyByteBuf 测试每次消费恰好全部编码字节、拒绝非有限 pin，保留原目标种类及字段。没有声称测试过真实 Forge 握手。 |
| C8 前轮回归和独立身份 | 保留原运镜和单一飞控鼠标入口；61 + 87 + 64 的客户端执行、原运行时、ACK/nonce 以及 17 个远端完整文件核对均通过。旧 BEGIN 在 adapter 退出/销毁后由有界 EoRackSessionHistory 继续拒绝；失效清理顺序也执行了独立复测。 |

## 操作语义与未覆盖项目

native 完整视图关闭时沿用既有公开设备释放规则：设备可以由随后获准的 native 操作者接手。新 `begin` 先取消前一个操作者的活动激光任务，再更新 taskOwner，不继承旧点或发射许可。flight bridge 则不能接管外人的活动任务，也不能关掉后来打开的 native 会话（包括同用户 native 会话）。这是保留原设备控制模型，不是新增永久预约。

本次没有完整 Gradle/reobfJar 结果、发行产物或 seal，也没有 Minecraft/VS/Create 真正运行、GL/FBO/BSL、动态遮挡、用户输入体感或多人验证。物理 BE 与僚机 adapter 只执行其精确可达性方法；完整 native 控制器只执行列明的方法/代码段；EoNetwork 握手与 EoTgpHud 绘制只做源码审查。测试中的世界可见性替身不能证明实际区块/地形射线表现。合入源码后仍应在客户端和服务端同为协议 10 的环境完成任务卡列出的实机项目。

仅生产源码的 `git diff --check -- src/main/java` 通过。任务卡编写中的文档尾部空行曾被全仓 diff-check 提示；不属于生产缺陷，本审查未编辑实现者文档。
