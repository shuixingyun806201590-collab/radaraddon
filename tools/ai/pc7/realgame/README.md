# PC-7：容器里编译（A11a）与真游戏跑 NPC 伞降（A11b）

方法沿用 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)。这里是**不带 VS 的单模块**版本：伞降包的真源码，其余模组类用替身。11-17 跑通。文件都带 `.txt` 后缀，用时去掉；`$S` 换成自己的工作目录。

## 准备（一次，约 10 分钟）
1. 下载并安装 Forge：`setup.sh` 下 Forge 1.20.1-47.2.0 安装器，`--installClient client`、`--installServer server`。
2. 原版库：
   - 从 piston-meta 取 `1.20.1.json`，放到 `client/versions/1.20.1/`；
   - 跑 TK-017 的 `fetch.py`。不设 `FETCH_ASSETS` 就只下库、不下 assets，进游戏只少声音和图标。
3. 官方名 jar：跑 `mkjar.sh`。它做三件事：
   - 把 MC 的 srg jar 和 Forge 的补丁 jar 合并；
   - 用 TK-017 的 `mkmap.py` 生成 `official2srg.tsrg`；
   - 用 ForgeAutoRenamingTool `--reverse` 改名，得到 `mc-forge-official.jar`。
4. **应用 Forge 的访问转换（AT）**：
   - Forge 在运行时才放开权限，所以改名后的 jar 里 `BlockEntityType$BlockEntitySupplier`、`SimpleParticleType(boolean)` 等仍是私有的。
   - `ApplyAt.java` 用 ASM 把 Forge 通用 jar 里的 `META-INF/accesstransformer.cfg`（SRG 名，先按 tsrg 换成官方名）应用上去，得到 `mc-forge-official-at.jar`，再把它和各库一起写进 `cp.txt`。
5. 世界：服务端以 `level-type=minecraft:flat` 跑一次，把生成的 `world` 拷到 `client/game/saves/pc7`。

## A11a 编译
`pc7compile.sh <仓库> <输出目录>`：
- 源码路径依次是 `stubs`（替身）和真源码；
- 编译 `parachute/*` 以及相关的 client 类和 mixin，末行打印 `javac exit 0`。
- 替身只有伞降包用到的几个成员，签名与真类一致：`RadarAddonMod.MOD_ID`、`vs2`（无船）、雷达 HUD、导弹烟预算、声音。
- `test_pc7_npc_parachute.py --compile <目录>` 会调用它。

## A11b 真游戏
- 打包：`build.sh` 把下面这些编进去，打成 jar，再用 ForgeAutoRenamingTool 改成 SRG 名，放进 `client/game/mods/`：
  - 运行用的 `RadarAddonMod`：只注册伞降包，以及它的两个通道；
  - 驱动 `Pc7Test`：服务端场景；
  - `Pc7TestClient`：截图；
  - `Pc7TestLayers`：把 `T5PackHumanoidLayer` 加到僵尸渲染器上。
- 启动命令：TK-017 的 `launch.py`，改成 `-Dpc7.test=true` 和 `--quickPlaySingleplayer pc7`。
- 运行：`LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout 600 xvfb-run -a -s "-screen 0 1280x720x24" bash launch-pc7.sh`，一轮约 2 分钟。
- 场景（判据见任务卡 §6）：两座 80 格高台，各有一段钢索，两只戴头盔、穿 T-5 的僵尸。
  - t=30：两只挂钩；另一只没穿背包的僵尸挂钩应被拒绝。
  - t=60：先查跳伞灯（红），点自动绿（变绿），t=70 取消（变红）。
  - t=100：撤掉高台，僵尸出台、解锁、自由落体、自动开伞、落地。
  - B 在下落途中按自己的 NBT 卸载并读回，验证读档后能接着流程走。
  - 日志看 `[PC7]` 开头的行，截图在 `game/screenshots/`。
- 坑：
  - 僵尸模型在 `HumanoidModel.setupAnim` 之后还会改手臂，所以截图里看不到悬挂时的抓伞带手势。CREW 的伞兵模型不能这样覆盖。
  - 缺 assets 时日志里刷"找不到图标或声音"，无害。
