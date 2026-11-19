# GRP-1 B1：钩锁炮在真 Create + CBC + VS 里装弹、开火、钩船、收绳（容器内回归）

把钩锁炮的**真源码**（`grapple/*.java`、`vs2/Tether*`、`VsTetherInducer`）和两个真 CBC Mixin（`MixinMountedBigCannonFire`、`MixinBigCannonNavalMunition`）放进真游戏跑：Forge 47.2.0、Create 0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10。搭环境照 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)。A3 的两船对拉驱动在 [`../realvs/`](../realvs/README.md)，两者编进同一个 jar，用系统属性选跑哪个。

文件都带 `.txt` 后缀，原因同 realvs：要 MC / Create / CBC / VS 才能编译。用时去掉后缀、按包名放进 `grpb/src/`。

| 文件 | 放到 | 作用 |
|---|---|---|
| `GrappleCannonTest.java.txt` | `com/yourname/radaraddon/selftest/` | B1 驱动（服务端）：搭场景、装弹、开火、判据 |
| `../realvs/GrappleVsTest`、`GrappleVsPush`、`GrappleVsClient` | 同上 | A3 驱动；`GrappleVsTest` 只在 `grp.vs` 且没有 `grp.cannon` 时跑。`GrappleVsClient` 两边共用（截图、退出） |
| `RadarAddonMod.java.txt` | `com/yourname/radaraddon/` | 主类替身：注册钩锁炮的方块、物品、实体、CBC 材料，以及测试用渲染器 |
| `VsPhysics.java.txt`、`VS2ReflectionHelper.java.txt` | `com/yourname/radaraddon/vs2/` | 门面替身：签名同真门面，直接调 VS API（含 `shipAt`） |
| `NavalCbcBridge.java.txt` | `com/yourname/radaraddon/cannon/naval/` | 桥替身：两个 mixin 反射的方法都有。钩锁炮的两段（`refusesHook` 和开火绑定）照抄仓库；`isNavalBlock` 认海军炮管替身；海军部分置空 |
| `OwnShipCbcBridge.java.txt` | `com/yourname/radaraddon/munitions/` | 桩：本船穿透不测 |
| `GrappleTestNavalTube.java.txt` | `com/yourname/radaraddon/selftest/` | 海军炮管替身，只用于装填规则。它是 CBC 钢管，用 CBC 自己的炮管行为（真 `NavalCannonBlockEntity` 只覆写 `blockCanHandle`），桥替身按海军部件算它 |
| `GrappleTestRenderers.java.txt` | `com/yourname/radaraddon/client/` | 钩弹实体的测试渲染器（C 期之前用方块模型代替） |
| `Nullable.java.txt` | `org/jetbrains/annotations/` | 注解替身 |
| `mods.toml.txt`、`mixins.grptest.json.txt` | `grpb/res/META-INF/`、`grpb/res/` | 测试模组壳，只挂两个真 CBC Mixin |
| `MANIFEST.MF.txt` | `grpb/` | jar 清单（声明 mixin 配置） |
| `build.sh.txt` | `grpb/` | 编译 → 打包（顺带拷仓库里所有 `*grapple*` 资源和语言键）→ ForgeAutoRenamingTool 改 SRG 名 |
| `record.sh.txt` | `client/` | 在 Xvfb 下跑客户端并用 ffmpeg 录屏 |
| `run-quick.sh.txt` | `client/` | 不录屏跑一轮：`run-quick.sh <jar> <标签> [秒]`，结果在 `vid/q-<标签>.log` |

## 编译
- `grpb/cp.txt`：一行冒号分隔的类路径。内容是 TK-017 的 `mc-forge-official-at.jar` 加客户端 `libraries/` 下全部 jar，再加：
  - VS、KFF、Create、CBC 本体；
  - Create 的 Registrate、Flywheel；
  - CBC 的 mixinextras、ritchiesprojectilelib；
  - VS 的依赖（`vsjars/`，从 VS jar 的 `META-INF/jarjar` 解出）。
- FART 的 `--lib` 同上，名字表用 TK-017 的 `official2srg.tsrg`。
- 用旧代码跑回归时，可用环境变量换源码和输出目录：
  - `REPO=<旧提交的 git worktree>`：从那里取真源码；
  - `T=<另一份 grpb>`：放旧版的替身。
  - 审查 r2 第 4 节就是这样证明：修复前"海军炮管拒收钩弹"FAIL。
- 注意：仓库编译用 `libs/createbigcannons-5.8.3edited.jar`，容器里跑的是官方 5.8.2。B1 用到的 CBC 方法签名两版一致，换版本要用 `javap` 重核（卡 §2.1）。

## 运行
1. 游戏目录 `mods/`：VS、KFF、Create、CBC、`grpb.jar`。存档用 realvs 生成的平海 `grpsea`，留一份干净的 `grpsea-clean`，每次跑前整份重拷，并删 `session.lock`。
2. JVM 参数：
   - B1 加 `-Dgrp.vs=true -Dgrp.cannon=true`；
   - A3 只加 `-Dgrp.vs=true`。
   - 两种都加 `--quickPlaySingleplayer grpsea`。
3. 运行：`bash record.sh`（软件渲染，约 2 分钟）。结果看：
   - B1：`grp-cannon.log` 的 `PASS` / `FAIL` / `SUMMARY`；
   - A3：`grp-vs.log`；
   - 录像：`grp-b1-raw.mp4` / `grp-a3b-raw.mp4`；
   - 近景截图：`screenshots/`。

## B1 场景（判据见任务卡 §4 B1）
平台上四个 CBC 炮座 C1–C4，各朝发射方向，钩锁炮在炮座上方 2 格。
- 靶船 12×8×6 在 x 40..51；
- 石墙在 x −30；
- 木筏 9×7×2，C5 装在木筏上。

各炮的任务：
- C1：
  - 压 3° 俯角，从快速炮闩手动装钩弹（开闩、塞弹、关闩），红石开火；
  - 钩船、收到 6 格；
  - 再开一炮，旧绳先松开；
  - 最后删船断绳。
- C2：陆对陆打墙，按设计拒绝，钩弹掉落。
- C3：仰 3°，打空。
- C4：俯 10°，打水，算打空。
- C5（木筏上）：钩墙、拉木筏靠墙，打掉被钩的方块后松绳。

装填和扳手另测五项：
- 钩锁炮管只吃钩弹；
- CBC 铸铁炮管拒收钩弹；
- 海军炮管（替身）拒收钩弹；
- 扳手无效；
- C1 开闩后手持实心弹、推进剂经速射炮闩装弹被拒，手里不少（B-a 审查 r1 中 3）。

另有两项：
- t=73 给 C2 绑一个钩头，再按区块卸载移除它（`setRemoved(UNLOADED_TO_CHUNK)`），飞行中钩弹数应回到原值（中 1）；
- 删船后 2 tick 内断绳（低 3）。

结果见卡 §6：
- 第 9 轮 19/19；
- 第 10 轮加了海军炮管一项，20/20；
- 第 12 轮 22/22。

## 坑
- **CBC 组装**：炮必须在炮座上方 2 格（`assemblyPos = pos.relative(VERTICAL_DIRECTION, -2)`），炮座的 `HORIZONTAL_FACING` 轴要和炮管方向同轴。
- **船上的炮**：在世界里搭好炮再把它变成 VS 船，组装会失败。要先造船，再在船坞里搭炮座和炮：
  - 炮座位置从 `getShipAABB` 找，不能用造船时的变换去算；
  - 红石直接调炮座 BE 的 `onRedstoneUpdate`。
- **俯仰**：俯仰角至少要比开火早一个 tick 设好，开火那一 tick 设的不生效。
- **靶船**：靶船太矮、太短会晃或翻，C1 就会打偏。现在用 8 格高、12 格长的船，C1 压 3°。
- **钩弹回位**：CBC 弹的 `tick` 在穿透回调之后把位置设到命中点。钩住后必须在 CBC 的 `tick` 之后再把钩弹放回锚点（`settleAnchor`）；不然钩弹会离船 17 格。
- **区块**：C3 的 500 m 弹道沿途区块要强制加载，否则钩弹在未加载区块里停住，测不到"打空"。
- **速射炮闩手动装弹**：CBC 不管炮管收不收，照样扣一发。所以判断"被拒"要同时看炮管仍空、手里数量不变。两次交互之间要等 `onInteractionCooldown()` 过去，否则第二次被冷却吞掉，看起来像"被拒"。
