# AIRC：在真 Valkyrien Skies 里跑气室（容器内回归）

仓库的 `test_airc_core.py` 只测纯核心。这里是把 **airc 的真源码 + 真 `VsFloodInducer`** 装进真 Forge 47.2.0 + 真 VS 2.3.0-beta.10 里跑一条真船的材料；为什么需要它见 `工作经验/lessons/airc-real-vs-run.md`。

文件都带 `.txt` 后缀（它们要 Minecraft / VS 才能编译，不能被仓库里别的脚本当源码扫到），用时去掉后缀、按包名放好：

| 文件 | 放到 | 作用 |
|---|---|---|
| `RadarAddonMod.java.txt` | `com/yourname/radaraddon/` | 模组主类替身：只注册气室的配置与通道 |
| `VsPhysics.java.txt` | `com/yourname/radaraddon/vs2/` | 气室用到的 `VsPhysics` 方法，直接调 VS API |
| `VS2ReflectionHelper.java.txt` | 同上 | 施力器要的一个方法 |
| `AircVsTest.java.txt` | `com/yourname/radaraddon/selftest/` | 驱动（`-Dairc.vs=1`）：造两舱木船 → VS 装配 → 记录 → 凿洞 → 截图 |
| `build_vsmod.sh.txt` | 任意 | 编译（官方名）→ 打包 → ForgeAutoRenamingTool 改 SRG 名；`$SCRATCH` 换成工作目录 |

准备（一次）：Forge 1.20.1-47.2.0 安装器装服务端与客户端库；官方名 → SRG 的 tsrg；Modrinth 下 `valkyrienskies-120-2.3.0-beta.10.jar` 与 `kotlinforforge-4.11.0-all.jar`；VS jar 解开，`META-INF/jars/*.jar` 与 KFF jar 根目录进编译类路径。还要 `mods.toml`、`mixins.radaraddon.json`（三个 AIRC 混入）、`pack.mcmeta`。

运行：`LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" java … -Dairc.vs=1 … --quickPlaySingleplayer <一片平海存档>`。结果在游戏目录的 `airc-vs.log` 与 `screenshots/`。

判据（看 `airc-vs.log`）：凿洞前 `pig … in water false`、截图行 `fog NONE` 且 `client:` 行有舱；凿洞后水量逐秒上升、`keel y` 逐秒下降。

## 从零搭建（给别的会话照做；以下是按容器里留下的文件整理的，没有重新从头跑过一遍）

能访问的主机（本环境实测下载成功）：`maven.minecraftforge.net`（Forge 安装器）、`piston-meta.mojang.com` / `piston-data.mojang.com` / `libraries.minecraft.net` / `resources.download.minecraft.net`（原版 jar、库、资源）、Modrinth CDN（VS、KFF、Create 0.5.1.j；Create 自带 Flywheel 和 Registrate）。

1. **服务端与客户端库**：`java -jar forge-1.20.1-47.2.0-installer.jar --installServer <dir>/server`，再 `--installClient <dir>/client`（客户端要先放一个 `launcher_profiles.json`，内容 `{"profiles":{}}`）。
2. **原版库与资源**：在 `client/` 里跑 `fetch.py`（读 `versions/1.20.1/1.20.1.json`，24 线程下载 Linux 库与全部 assets）。
3. **启动命令**：`launch.py` 按两份版本 json 拼出离线启动命令并打印（`--username Tester --accessToken 0 --userType legacy --quickPlaySingleplayer <存档名>`，不登录）；存成 `launch-vs.sh`，把 `--gameDir` 指到自己的游戏目录，JVM 参数里加自己的开关（这里是 `-Dairc.vs=1`）。
4. **编译用的官方名 jar**：`mc-forge-official.jar` = 打过 Forge 补丁、成员名换成 Mojang 官方名的客户端 jar（安装器产物 `joined-patched-…-srg.jar` 用 ForgeAutoRenamingTool 反向改名得到），加上 Forge 各库组成 `cp.txt`；`compile.sh <输出目录> <源文件…>` 用它编译，`EXTRA_CP` 追加 VS（解开的 jar 与 `META-INF/jars/*.jar`）、KFF、Create。**只编得过不依赖全模组的那部分类**：把要测的包的真源码 + 自己写的替身（主类、`VsPhysics` 等）一起编。
5. **改回 SRG 名**：`mkmap.py <Mojang client.txt> <安装器的 merged-mappings.tsrg> official2srg.tsrg`；`build_vsmod.sh` 末尾用 ForgeAutoRenamingTool `--names official2srg.tsrg --lib mc-forge-official.jar --lib <用到的模组 jar>` 把测试模组改成运行时的名字。用到别的模组的父类（如 Create 的 `KineticBlockEntity`）必须把那个 jar 也加进 `--lib`，否则继承来的 MC 成员不改名。
6. **测试模组的壳**：`mods.toml`、`mixins.radaraddon.json`、`pack.mcmeta` 放进 jar；清单里 `MixinConfigs: mixins.radaraddon.json`。
7. **驱动**：测试模组里一个 `@Mod.EventBusSubscriber` 类，用系统属性开关；`ServerTickEvent` / `ClientTickEvent` 里按秒数走状态机（造结构、装配成船、改方块、摆相机、`Screenshot.grab`），结果写游戏目录下的日志文件。见 `AircVsTest.java.txt`。
8. **存档**：先用服务端（`server.properties` 设超平坦或一片海、`eula=true`）跑一次生成 `world`，拷到 `game-vs/saves/<名>`，**每次跑前删 `session.lock`、整份重拷**（否则上次的船还在）。
9. **运行**：`LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout 420 xvfb-run -a -s "-screen 0 1280x720x24" bash launch-vs.sh > run.out 2>&1`。

坑：
- 软件渲染很慢：进世界约 60–90 秒，之后 5–15 帧；一次 80 秒的场景整轮约 6–7 分钟，`timeout` 给足，工具调用超时要 ≥ 9 分钟。
- 声音设备打不开会刷 `Failed to open OpenAL device`，无害。
- 测试模组不带资源时模型/贴图是紫黑块，日志里有 missing model 警告，无害。
- Copyfoxies 这类要求更高 Forge 版本的模组在 47.2.0 上加载不了。
- 用 SRG 名的模组 jar 做编译类路径时，接口里的 MC 默认方法（如 `IBE.newBlockEntity`）名字是 `m_…`，javac 会报“未实现抽象方法”，自己显式覆写即可。
- VS 船的位置别用创建时的 `worldToShip` 推算，用 `ship.getShipAABB()`。
