# VS 大船接触后互卡：2.3 碰撞 LOD 兼容修补

- 执行/构建：本会话 GPT；基线 `feat/gps-rebuild-20261026@8f19823c`，分支 `fix/vs-collision-lod-20261026`。
- 状态：代码/真实 native 探针/构建通过，本机海猴已部署；原存档游戏内待验。用户确认“两艘船黏在一起，其他世界正常运行”。
- 范围：VS 2.3 碰撞 LOD、PhysicsVoxelGovernor、诊断台3处文案、专项测试与可回滚配置。保留已部署 GPS/回放；不改船坐标、碰撞开关、速度、静态锁、存档、协议和 Registry ID。

## 1 事实与来源

- 运行 VS `valkyrienskies-120-2.3.0-beta.10.jar`；`config/valkyrienskies/vs_core_server.json` 当前 lodDetail=4096、subSteps=16、iterations=4、maxDePenetrationSpeed=5、物理每游戏拍2次。
- 上游 [#605](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/issues/605)：大型船包围盒接近后互卡；维护者 2026-04 称 2.4 应已修复，可提高 LOD 或设0禁用 LOD。2.4 的说法不能直接当本机2.3实测。
- 本机2.3字节码：`core.impl.shadow.Aq.a(PhysicsConfig)` 将 getLodDetail 原样传给 KrunchPhysicsWorldSettings.setMaxVoxelShapeCollisionPoints。schema 表示越高越精细、开销越大。
- 自研 PhysicsVoxelGovernor.bumpLod 的 `min(16,max(cur+2,base+4))` 会把4096降为16，且把提高细节当减负，方向错误。当前 autoLod=false、soft=false，因此这是已证隐患，不能认定为本次根因。
- 当前日志主错误为 TAOV `shipObjectWorld is null`；缺少本次碰撞时的物理证据，不作为该问题根因。

## 2 验收边界

1. 使用生产类测试自动优化不能降低用户已配碰撞精度，也不能把0恢复成正数；旧代码反例必须失败。
2. 使用已安装版本的真实 Krunch 原生库做无 Minecraft 的碰撞探针；明确0是否仍产生碰撞、是否改善互卡及计算代价。
3. 配置补丁只改有证据支持的字段，备份、原子替换、可回滚；不照搬上游28线程/40子步配置。
4. reobfJar + sealCores 成功、包身份/CRC通过；仅安全退出后替换实际本机目标。
5. 原存档两艘大型船碰撞、倒车分离、普通停靠、控制学约束与多人专服场景仍需游戏内验证；探针不等于实机验收。

## 3 结果

### 已证原因与修补

- 同一安装版 Krunch 中，合成的大体素船在接触前冻结，继续施加外力仍不动；只提高 `maxVoxelShapeCollisionPoints` 即恢复。可确定是**该版本预算相关失效**，没有声称查明闭源 C++ 内部根因，亦未证明用户两艘船只有此原因。
- 本机兼容配置已将 `physics.lodDetail` 从4096改为65536，其他参数不变。65536覆盖本次案例，不是任意大小船的保证；超过这个预算仍可能复发。没有借助取消碰撞、强推位置、清速度、拆船或换VS版本。
- 取消 PhysicsVoxelGovernor 所有 LOD 自动写入，保留负载观测/基线，旧 `autoLod` 配置键和开关网络编号仍可读。诊断台改称“体素观测”，删除把提高LOD当减负的错误建议。当前用户未开自动LOD，不能把这个隐患说成当前故障根因。
- `tools/ai/vs_collision_config.py`：仅接受安装版VS2.3.0-beta.10；不降低已有更高预算；保存逐字节备份、校验和，原子替换。回滚时若配置已另改则拒绝覆盖。必须退出游戏/服务端后运行。

### 测试与证据

- `python tools/ai/test_vs_collision_lod.py`：31个实际生产类断言通过；同一测试跑基线旧类，4096→16反例明确失败。Minecraft/遥测为替身，这不是物理测试。
- `python tools/ai/test_vs_collision_config.py`：8项通过，覆盖单字段修改、原样回滚、幂等、更高预算、版本拒绝、非法JSON、后改保护、损坏备份、替换失败与旧内容校验（部分为子用例）。
- `tools/ai/test_vs23_native_collision.py`：真实VS2.3 DLL，17例全部符合预期，**包含应复现的低预算缺陷，不是17组都能碰撞**。安装依赖哈希/全部原始日志见[证据目录](../reviews/vs-collision-20261026/README.md)。交付路径又复跑第15例，冻结后恢复通过。
- 16×16×64实心：4096/8192卡、16384正常；32×16×128实心：16384卡、65536正常；32×16×128空壳15°：4096/8192卡、16384/65536正常；64×32×128空壳15°：16384卡、65536正常。
- 已冻空壳第201拍仅改4096→65536并加外向力，不改pose/速度/碰撞/静态标记，恢复且最终中心距离59.243；低预算对照始终50.019且速度0。
- **禁止照搬新版的0建议**：本机2.3，0使2³体素互相穿过、8×8×64在首拍冻结。保留显式0的生产类测试仅证明优化器不擅改用户设置，不代表推荐0。
- 独立只读复核确认 native 调用顺序与生产核心字节码一致，`getPoseVel` 直接读JNI并非Java缓存；生产修改未发现阻塞项。

### 性能与尚未验收

- 串行未预热单次测试，每例400物理拍（10秒模拟），不含创建/烘焙：32×16×128实心65536约4.81秒；该尺寸空壳约0.75秒；64×32×128空壳约1.57秒。**不能换算为游戏FPS或服务器基准**。更高预算有成本，不采用高负载自动降预算，也不加未经验证的远近动态切换。
- 探针无水/地形/重力/Control Craft约束；空壳质量惯量仍用外接实心盒。原存档、约束对接、海水及专服多人实际表现待验；不宣称运行游戏验收通过。
- 用户实测：用原两船相撞后倒车/转向分离；另试正常停靠、控制学约束仍保持、多人近旁碰撞时PhysTPS。若仍卡，保留船型尺寸及本次碰撞时段日志继续查其他原因。

## 4 构建与发布

- 源码 `e99f1582ec31` 已推 `fix/vs-collision-lod-20261026`。`reobfJar --offline` + `sealCores` 成功（1分51秒；84条既有编译警告）；CRC、三核封存、Work移除、语言JSON、版本/提交/dirty=false通过。
- `early-warning-0.1.3.jar`：68081294字节；SHA256 `B0E2A4B95715F4C476C1AA0DFD105EC33BC35C51656D86B089ED930883DC4EF2`。保留GPS/回放；协议不变。
- 已核对无游戏/服务端Java进程，仅部署本机 `大冒险海权论V2.3 海猴V1.0`，未同步未知专服。旧包EECEADC0逐字节备份并校验，新包暂存校验后原子替换。
- 原包：运行目录 `radaraddon-backups/vs-collision-jar-8141b605dc514f8592dc926d4e61fd80/`；原配置：`radaraddon-backups/vs-collision-882bdf25af0d42a1bace6149f1ed46d4/`。两处含manifest；存档未动。须重新启动，不需重新入库。
- 配置恢复（退出游戏后）：`python tools/ai/vs_collision_config.py restore --game-dir '<海猴运行目录>' --backup '<上述配置备份目录>'`。若后来修改过该配置，工具会拒绝覆盖，需人工只恢复LOD。不要不经判断把新VS版本降回本版配置。
- `workspace.py check`：新增链接/经验预算通过；存在两条基线历史失败：AGENTS_HANDOFF.md 6151>6144字节、airborne-own-airframe经验>3KiB，本轮未改它们。编译通过/探针已验/原存档运行待验分别记录，没有用构建替代实机验收。
