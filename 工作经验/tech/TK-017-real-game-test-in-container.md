# TK-017 容器里跑真游戏（Forge + VS 2.3 + Create）做回归，以及玩家实机怎么查

- 状态：可用（方法卡，不是故障卡）｜首次：2026-11-16｜最近更新：2026-12-27｜耗时：搭建约 1 轮，之后每轮 7 分钟
- 关键词：容器 实机 真 VS 真游戏 xvfb llvmpipe 软件渲染 离线启动 quickPlaySingleplayer 测试模组 替身 selftest AircVsTest build_vsmod launch-vs ForgeAutoRenamingTool official2srg 截图 libs 缺失 编不过 运行已验 `/radar_airc`
- 牵涉模块：`tools/ai/airc/realvs/`（脚本与逐步说明）、任何想在合线前自己跑一遍的模块
- 相关任务卡 / 经验：[AIRC-3a](../../docs/ai/tasks/2026-11-16-airc3a-dry-cabins.md)、[airc-real-vs-run](../lessons/airc-real-vs-run.md)

## 多会话接力池（统一入口）

**只在重视觉对照、UI、着色器、天气云雾、辐射区、3D 效果和 VS2 实机联动时用真游戏**。小改动和纯逻辑只编译、单测或回放。所有截图自检从 [tk017_submit.sh](../../tools/ai/tk017_pool/tk017_submit.sh) 提交，禁止手工启动游戏、绕开池调用 xvfb-run 或 launch-vs.sh，也不要结束其他会话的客户端。

### 玩家优先

WSL 上统一使用含 `d739ca45ff26` 的入口。提交前先确认玩家已退出。每个槽位在冷启动、热接力前检查 Windows 的 Minecraft 客户端，等回执和保温时约每 6 秒复查，末棒原子替换前再查一次。需要可用的 Windows PowerShell 互操作。识别 Forge 客户端、原版入口、海猴版本路径或相符的 Java 窗口标题。只返回忙闲，不输出启动命令或令牌。独立 Linux 不调用 Windows 探针。

遇到 `TK017_PLAYER_ACTIVE` 或 `TK017_PROBE_FAILED` 时，不启动新客户端。运行中的任务给出失败回执，只关闭本槽测试进程。已出图的任务保留验图结果，部署复查遇阻则 `DEPLOY_STATUS=failed`，目标不换包。没有后台重试。待玩家下线或恢复互操作后，重新核验分支并换新任务 ID 提交。沿用旧工作树时可把脚本入口指向已更新的工作树，Jar、场景和输出传原任务的绝对路径。真游戏只能通过池运行。

### 准备一次

同机各工作树使用同一 Linux 或 WSL 发行版、同一账号、同一 PID 命名空间、共享本地 `/tmp/tk017_pool`。两把 flock 不能跨不同宿主或不共享 /tmp 的容器计数。需要 Python 3.10+、Bash、OpenJDK 17、Mesa llvmpipe、Xvfb。这里不支持 Windows 原生 GPU 录制、DLSS-G 或第三方启动脚本直通。

按下文准备离线 Forge 实验环境，指定 `TK017_HOME`。其下保留 `libraries/`、`assets/`、`versions/1.20.1/` 和 `versions/1.20.1-forge-47.2.0/`。用下列两套只读模板，按需准备。

- `profiles/plain/world/level.dat` 与 `profiles/plain/mods/` 用于单模块。模板包含整个测试世界，mods 只放依赖。
- `profiles/vs2/world/level.dat` 与 `profiles/vs2/mods/` 需带兼容的 VS2、Kotlin 及该场景的额外依赖。模板可带 config 和 defaultconfigs。两套均不放待测包、旧驱动或玩家存档。

旧样例是按模块写的专项 Tick 驱动，没有共用父类。接力版把公共动作放进独立 [PoolDriver](../../tools/ai/tk017_pool/driver/PoolDriver.java.txt)，专项脚本可继续布置场景，但要关闭原来的自动退出。SRG 直编，不要二次改名。以下命令从源码根执行，cp.txt 是单行、冒号分隔的 SRG 客户端和依赖路径。若类路径为官方映射，另加 `--srg-jar /path/to/forge-patched-srg.jar`。

```bash
export TK017_HOME=/opt/tk017-forge
python3 tools/ai/tk017_pool/build_driver.py --classpath-file "$TK017_HOME/cp.txt" --out "$TK017_HOME/tk017-driver.jar"
python3 -B tools/ai/tk017_pool/test_pool_relay.py
```

自测只模拟游戏，用独立临时目录，检查两槽上限、进程复用、重启、崩溃恢复、视距切换和原子部署，不触碰正式目标。可用 TK017_JAVA、TK017_VERSION、TK017_DRIVER 指定对应 Java、Forge 版本名和驱动路径。

### 提交和验图

```bash
pool=tools/ai/tk017_pool/tk017_submit.sh
bash "$pool" --task-id "rain-$(date +%s%N)" --jar "$PWD/build/libs/test.jar" \
  --mode hot_shader --out "$PWD/build/shots" \
  --scene '{"reload_resources":true,"set_weather":"rain","set_time":6000,"teleport_camera":[10,81,20,90,10],"settle_ticks":30,"grab_screenshot":true}'
bash "$pool" --task-id "ship-$(date +%s%N)" --jar "$PWD/build/libs/ship.jar" \
  --mode java_restart --vs2 --out "$PWD/build/shots" --scene "$PWD/ship.json"
```

- `--scene` 可直接传 JSON 对象或文件路径。天气可选 clear、rain、thunder。相机数组是眼睛位置 x、y、z 和 yaw、pitch。截图默认开启。可设 hide_gui，或 expect_screen 断言测试模组已经打开的 Screen 类名。切镜后至少等两张实际渲染帧。热任务目标 5–10 秒见图，机器负载和资源包重载会影响时长。
- 多阶段探针可传 `{"await_marker":"probe-42.done","timeout_seconds":600,"settle_ticks":20}`。探针须等自己的截图全部写完，再在私有游戏目录原子生成该文件。每次用新文件名，以字母或数字开头，只用 ASCII 字母、数字、点、横线和下划线，后缀 .done。驱动等到标记出现再计稳定帧、截图和回执。本轮新增或更新的 screenshots/*.png 另存到 `--out` 下的 `<task_id>-screenshots/`，见回执 extra_screenshots。仅设有标记的任务可把总超时设为 1–1800 整秒，未指定则冷启动 420 秒、热接力 90 秒。
- 同 SHA、同启动环境、同 VS2 与分辨率的 `hot_shader` 在空闲暖槽接力。只更新着色器或贴图可用 `resource_pack` 传含 assets/ 的独立**绝对目录**，每次提交完整覆盖层，下一任务未传会移除上次覆盖并重载。热任务共用同一测试世界，显式设定所需天气、时间和相机。换 Jar、换 VS2 或 Java/Mixin 改动必须重启，`java_restart` 即使同 SHA 也会在持锁状态关闭旧 JVM，再建私有世界副本。
- 默认 `--resolution 960x540x24`，视距 4，`--ui` 为 2。强制 LIBGL_ALWAYS_SOFTWARE=1、GALLIUM_DRIVER=llvmpipe、LP_NUM_THREADS=2。普通客户端 512/1536 MiB 与 SerialGC，VS2 512/2560 MiB 与 G1GC，不继承外部堆参数。
- **必须亲自打开截图对照预览和验收红线**。有穿帮就改后再次提交。驱动确认场景与 PNG 完成，无法代替人工视觉判断。首次看图不要带部署目标，确认验收、合线清单及正式包后再给可交付任务加 `--deploy-target "/path/to/mods"` 或明确的 .jar 路径。也可设置 TK017_DEPLOY_TARGET，普通预览前取消该变量。禁止把测试替身、驱动或不含完整资源的预览包部署给玩家。

### 等待与收尾

`queue/<timestamp>_<task_id>.json` 原子入队，`running/` 记录认领和结果。任务 ID 不可重用。提交者每 30 秒续租，死 PID 或 600 秒未续租会清理，槽位以 `slots/slot_0.lock` 和 `slot_1.lock` 为准。驱动每 5 tick 查看 `slot_<N>_cmd.json`，用客户端 ID 和指令 ID 与 `slot_<N>_ack.json` 配对。截图和日志保留在 --out，提交端会先打印已出图路径。空队列每 2 秒轮询，宽限 25 秒，接力或关机后才返回最终 `done/<task_id>.json`。

检查 IS_LAST_CLEANUP 和 DEPLOY_STATUS。非末棒只汇报本任务。末棒必须先关掉测试客户端、在 finalizer.lock 内确认两槽均空且没有排队任务。取本批**按提交时间最新、执行成功且指定部署目标**的 Jar 快照，写目标同目录临时文件，替换前后核验 SHA256。后完成的旧包不会回滚新包。没有目标或部署失败均不得说已覆盖。仅当 is_last_cleanup 与 deployed 均为 true，且真实回执打印 `=== TK017_ALL_DONE_DEPLOYED_READY_TO_PLAY ===`，在最终回复醒目提醒 **所有测试客户端已关闭，最新 Mod 已覆盖部署完成，现在可以直接进入游戏实测了！** 模拟回执仅供自测。

## 什么时候用
云容器没有 `libs/`，整模组编不过、进不了游戏，所以默认只能报“编译通过 / 运行待验”。本卡的办法能把**一个模块的真源码**放进真 Forge 47.2.0 + 真 VS 2.3.0-beta.10（可加 Create 0.5.1.j）的客户端里跑脚本化场景，拿到日志和截图，把一部分“运行待验”变成“运行已验（容器）”。它不能代替用户整合包里的实机：别的模组、光影、多人、真显卡都不在场。

## 症状（没有它时会怎样）
纯核心测试全过，进真 VS 第一次就露出三处接线错误（VS 自己往实体写世界水、客户端要等方块变动才有舱、遮罩盖住自家水面）。只靠读代码和替身测不出来。

## 搭建（一次；脚本与细节在 `tools/ai/airc/realvs/README.md` “从零搭建”）
1. Forge 1.20.1-47.2.0 安装器装服务端和客户端库；`fetch.py` 下原版库与 assets；`launch.py` 打印离线启动命令（`--accessToken 0 --userType legacy --quickPlaySingleplayer <存档>`），供核对版本参数，现由池内客户端读取清单启动。
2. 准备编译用的官方名 jar 和类路径（`compile.sh`）；`mkmap.py` 生成官方名 → SRG 的 tsrg。
3. Modrinth 下 VS、Kotlin for Forge、需要时 Create（自带 Flywheel / Registrate），放进游戏目录 `mods/`，同时进编译类路径。
4. 用服务端生成一片海的 `world`，以后每轮拷进客户端 `saves/`。

## 怎么用（每轮）
1. **测试模组 = 要测的包的真源码 + 替身**：替身主类只注册该模块要的配置/通道/注册表；`VsPhysics` 替身只写该模块用到的方法，直接调 VS API。源码改动不用同步，脚本直接从工作树取。
2. **驱动类**（`selftest/…Test`，系统属性开关）：`ServerTickEvent` / `ClientTickEvent` 里按秒走状态机——造结构、`ShipAssemblyKt.createNewShipWithBlocks` 装成船、改方块、摆相机、`Screenshot.grab`；每秒往游戏目录写一行状态。
3. `build_vsmod.sh`：javac（官方名）→ 打包 → ForgeAutoRenamingTool 改 SRG；只看输出里有没有 `error`。
4. 运行只走上面的两槽入口，使用私有模板副本。
5. 看结果：日志里的逐秒数值（判据事先写好，例如“凿洞后水量逐秒升、龙骨逐秒降”）+ 截图逐张看。改了驱动就把它拷回 `tools/ai/airc/realvs/*.txt`。

## 不带 VS 的单模块：编译与真游戏（PC-7，11-17 跑通）
- 做法：伞降包的真源码，其余模组类用替身。详见 `tools/ai/pc7/realgame/README.md`。准备约 10 分钟，每轮约 2 分钟。
- 坑一：只把 MC 改成官方名还不够编译，还要把 Forge 的 `META-INF/accesstransformer.cfg` 应用到 jar 上（`ApplyAt.java`，ASM 实现）。否则 `BlockEntitySupplier` 等仍是私有的，基线代码就编不过。
- 坑二：Forge 安装器不下原版库（例如 joml）。要先从 piston-meta 取 `1.20.1.json`，再跑 `fetch.py`。

## 容器里自己采 spark（11-17 跑通）
- Modrinth 下 `spark-1.10.53-forge.jar` 放进 `mods/`；启动命令加 `-Dairc.spark=true`（`Boolean.getBoolean` 只认 `true`，写 `=1` 无效）。
- 驱动里用服务端命令源执行 `spark profiler start --thread *`，结束前执行 `spark profiler stop --save-to-file`（不上传），退出前多等约 15 秒让它写完；文件在游戏目录 `config/spark/profile-*.sparkprofile`。
- 读：`python3 tools/ai/spark_report.py <那个文件> "<词>" "Render thread,Server thread,Physics"`（文件格式与网页版相同）。
- 数字怎么用：Linux 下 spark 走 async-profiler，记的是 CPU 时间；软件渲染下渲染线程的绝对值没有意义。可用的是**同一线程里各部分的比例**和**改动前后的对比**；服务端线程、物理线程的占比可参考。

## 容器里跑光影（VFX-HIT-2，11-18 跑通）
- Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4 在 llvmpipe（GL 4.5）上能进世界，日志有 `Using shaderpack: BSL_v8.4.zip`。只在这一轮放进 `mods/`、`shaderpacks/` 并写 `config/oculus.properties`，跑完删掉；下载放单独目录、核对 sha512。
- 光影下首次建地形很慢：驱动要整体推迟（`-Dsfx.lead=400`），否则第一道还在“Loading terrain”。
- 测光影分支必须用**真** `ShaderPipelineCompat`（只靠反射找 Oculus），替身恒为“无光影”，跑出来的只是原版路径在光影下的样子。细节见 `tools/ai/sfx_hit/realgame/README.md`。

## 玩家实机怎么查（用户整合包）
- `/radar_airc`：每条船的舱数、水量、求解耗时、钩子是否生效。
- `/radar_airc here`：脚下、眼睛、准星所指方块前后各一点算什么（船壳 / 舱外 / 第几舱、容积、水量、水面高度、开口数），以及所指方块的全名、状态、是否算水密。**画面不对先要这几行，再改代码。**
- `/radar_airc drain`：清空所有舱的水。
- 掉帧：日志里 `[AIRC] drawing the chambers' water took … ms a frame`（均值 > 1 ms 才打）；物理卡顿用 `/spark profiler start --thread *`。
- spark 报告自己能读：`curl -sSL -o r.bin https://spark-usercontent.lucko.me/<链接末尾的码>`，再 `python3 tools/ai/spark_report.py r.bin "radaraddon.airc,Airc,airc" "Render thread,Server thread,Physics"`，按线程给出本模组占比和最热的自身耗时（网页的 `?raw=1` 只有元数据）。要全线程数据，用户须用 `--thread *` 采样。
- 对照开关（`config/radaraddon-airc.toml`）：`waterWeight = 0`、`chamberBuoyancy = false`、`leakEffects = false`、`drawWater = false`，逐个关来定位是哪一部分。

## 录像展示的坑（11-17 ROT 展示，`tools/ai/rotary/realgame/`）
- 没组装的 CBC 炮座，转台和支臂一直朝正北。展示渲染器在它上面画炮时，要每帧把客户端炮座方块实体的 `cannonYaw/prevYaw/cannonPitch/prevPitch` 设成与炮一致（CBC 画 `YP(-yaw)`、`XP(-pitch)`，取负），否则炮一偏航就穿过支臂。
- 镜头在开拍那一刻才瞬移过去，远处区块会缺半秒（地平线锯齿）：等待期间就把镜头放在第一个机位。超平坦世界会刷史莱姆：关 `doMobSpawning` 并清掉实体。
- 炮口焰、烟这类贴片是平面四边形，会切进炮身，留下一道直线：把中心往镜头方向挪半个尺寸。

## 不变量
- 报告里“运行已验”必须写明是**容器**还是**用户实机**；容器场景没覆盖到的改动仍写“运行待验”。
- 测试模组只进测试目录，不进仓库的 `src/`；替身与驱动以 `.txt` 后缀存 `tools/ai/airc/realvs/`，不被别的脚本当源码扫。
- 每次冷启动重拷测试模板，热接力显式还原场景。判据先写后跑，对照实验一次只改一个量。
- 用到别的模组父类时，该模组 jar 同时加进编译类路径和改名工具的 `--lib`。
- 快炮弹的替身别用原版 `Projectile` 的同步：原版生成 / 速度包每轴把速度截到 3.9 格/刻，8 格/刻、仰 30° 的弹在客户端被画成 45°，航迹忽前忽后（ROT-2b 11-17，用户看录像发现）。照 CBC `AbstractCannonProjectile` 那样在生成数据里发精确速度、实体类型不收速度更新；查角度用 `tools/ai/rotary/realgame/giantimpl` 的 `GIANT_PROBE=1`。

## 无效试法
- 用替身服务端（不装 VS）代替：VS 的混入不在，测不出与 VS 抢同一个钩子的问题。
- 船位置用创建时的 `worldToShip` 推：错位；用 `ship.getShipAABB()`。
- 拿上一轮的日志数值和这一轮比：船的姿态不同，只能算旁证，不算对照。
- 在 Forge 47.2.0 上加载要求更高版本的模组（如 Copyfoxies）：起不来，只能静态看 jar。
- 把 `timeout` 设短：软件渲染进世界就要 60–90 秒，一轮 80 秒场景约 6–7 分钟。

## 回归保护
`tools/ai/airc/realvs/AircVsTest.java.txt`（两舱木船：浮起、干舱、水线下破口、进水、倾覆下沉；可加泵与创造马达）；`tools/ai/test_airc_core.py`（纯核心 201 项）。

## 复发记录
无。
