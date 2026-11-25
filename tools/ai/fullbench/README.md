# 整机台架（full bench）

用户整合包（bench/pack-jars e245836：136 个顶层 mod + early-warning）在真实 Forge 客户端里跑。Forge 1.20.1-47.3.32 与用户一致，JDK 17，Mesa llvmpipe 软件渲染，Xvfb。帧率只有 1 fps 级，**不能代表用户 GPU**。

## 目录
- `pack/`：bench/pack-jars 的浅克隆加稀疏检出，只读。不要推送，不要把其中文件放进别的分支。
  - `libs/` 只取了 build.gradle 引用的 16 个 jar。SHA 校验方法：`grep -F -f <(列出的路径) SHA256SUMS.txt | sha256sum -c`
- `client/`：Forge 47.3.32 客户端安装（库从 /root/mcdev 复制而来）；assets 只读引用 /root/bench/client/assets
- `game/`：游戏目录。mods 是从 pack 硬链接过来的，config 从 pack 复制
  - kubejs 数据包放在 `game/kubejs/data/`
  - 光影包 `game/shaderpacks/BSL_v8.4.zip`：实际内容是 BSL v8.4.02.2，借用了用户配置里的文件名
- `launch.sh`：启动与停止脚本；`tools/xdrive.py`：XTEST 键鼠和截图
- `worlds/`：世界快照（fb2 = FM2-0 基线，seed -6920831520268182253）
- `jars/`：本机构建的 radaraddon jar（**BENCHKEY-NOT-DEPLOYABLE**：用的是 `benchkey.bin` 这个台架专用密钥，不能发给用户）
- `results/`：各次运行的输出；`shots/`：截图

## 启动
```sh
/root/fullbench/launch.sh start          # 停在标题画面；WORLD=fb1 时直接进存档
WORLD=fb1 /root/fullbench/launch.sh start
/root/fullbench/launch.sh stop
```
- 默认值：`-Xmx6G`，显示 `:77`，`LP_NUM_THREADS=3`。5G 堆在 DH 生成一段时间后会 GC 抖动
- 启动前确认机器上没有其他大的 java 游戏在跑（`ps aux | grep java`）。内存一共只有约 15 G
- 启动到标题画面约 4 分钟，进世界约 2.5 分钟

## 换 radaraddon jar
```sh
RADAR_JAR=/path/to/early-warning-x.jar WORLD=fb1 /root/fullbench/launch.sh start
```
setup 会删掉 `game/mods/early-warning*.jar`，再把指定 jar 复制为 `early-warning-bench.jar`。其他 mod 不动。

## 操作游戏（DISPLAY=:77）
```sh
X="env DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
$X cmd "radar_farmesh status"     # 按 '/' 打开聊天，等 CHAT_WAIT 秒（默认 2；刚进世界时用 6）后输入
$X shot /root/fullbench/shots/x.png
$X key F3 ; $X click 640 360 ; $X sweep 40 60   # sweep：鼠标匀速右移，0.15°/像素，即每秒 6°
```
- 命令的回显在 `game/logs/latest.log` 里，搜 `[CHAT]`
- 创造模式在本机无法用双击空格起飞（帧太慢），所以悬停时用旁观者模式 `gamemode spectator`

## 日志和输出
- `game/logs/latest.log`、`game/out.txt`（标准输出）、`game/crash-reports/`
- selfcheck 输出：`game/radaraddon-selfcheck-*.txt` 和 `*-frames.csv`
- FM2-0 各组脚本：`tools/fm20_case*.sh` 会自动复制到 `results/fm20/<组>/`

## 为了能启动而做的改动（都不是用户配置值）
1. `LC_ALL=C.UTF-8`：不设的话，带中文文件名的 mod（如“[铁氧体磁芯] ferritecore”）读不出来，FerriteCore 的 mixin 不会加载，ModernFix 的 FakeStateMap 随之崩溃
2. `config/canary.properties` 加 `mixin.chunk.replace_streams=false`：Canary 的这个 @Redirect 和 C2ME 的 MixinChunkTicketManager 都作用在 DistanceManager 上，进世界时报 Critical injection failure。整合包里没有 canary 配置，用户真实值未知，**涉及区块加载的结论都要注明这项偏差**
3. `options.txt` 只改客户端选项：guiScale 2、音量 0、pauseOnLostFocus false、renderDistance 10 等
4. 首次启动的一次性操作：SimpleLogin 设了本地占位密码；手动关掉了 FancyMenu 欢迎页和 Xaero 更新提示
5. `/radar_farmesh on|off` 会把 mesh 写回 `radaraddon-dhground.toml`。每次测试后都要恢复为 `mesh = true`（用户原值）

## 在容器里构建 radaraddon
```sh
cd <工作树>; ln -s /root/fullbench/pack/libs libs     # libs 被 .gitignore 忽略，不要提交
export LANG=C.UTF-8 LC_ALL=C.UTF-8 JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
bash ./gradlew reobfJar --offline -Dorg.gradle.jvmargs=-Xmx3g -PewSealKeyFile=/root/fullbench/benchkey.bin
```
- 第一次构建不能加 `--offline`，要先联网下载 ForgeGradle 依赖
- LC_ALL 必须设：源码里有中文文件名
- gradle.properties 默认的 768m 在 processResources 阶段会 OOM，所以命令行里改成 3g
- 产物在 `build/libs/early-warning-<版本>.jar`，已经过 sealCores
