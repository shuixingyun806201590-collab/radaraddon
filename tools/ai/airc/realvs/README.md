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
