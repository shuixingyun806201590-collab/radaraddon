# 整机台架从零搭建（给第二台架；第一台架实测走通的步骤）

上面的 README 是第一台架当前的目录说明。新容器里没有 `/root/mcdev`、`/root/bench/client`，要先补齐下面三样。

## 1. JDK 与 Forge 47.3.32 客户端
- 安装 `openjdk-17-jdk`（apt）。Gradle 8.1.1 不支持 JDK 21；Forge installer 用 JDK 17 或 21 都能跑。
- Forge installer：`forge-1.20.1-47.3.32-installer.jar`，从 maven.minecraftforge.net 下载，执行 `java -jar <installer> --installClient <目录>`。
  - 需要先手工建好 `<目录>/launcher_profiles.json`，内容 `{"profiles":{}}`，否则 installer 拒绝安装。
  - 库会从 maven.creeperhost.net / piston-data.mojang.com 下载，确认网络策略放行。
- installer 不会下 1.20.1 原版库（含 Linux natives）和 assets。用 `client-fetch.py` 补：放到客户端目录里运行，它读取 `versions/1.20.1/1.20.1.json`。
- `launch.sh` 里的 `cmdline()` 由版本 json 拼出 classpath。路径变量 C（客户端）、G（游戏目录）、assetsDir 改成你的实际位置。

## 2. 整合包（只读）
- `git clone --filter=blob:none --no-checkout --depth 1 -b bench/pack-jars <repo> pack`，再 `git sparse-checkout set mods config datapacks jar SHA256SUMS.txt`（按需加 libs 的具体路径），然后 checkout。
- 校验：`cd pack && grep -E ' \*mods/' SHA256SUMS.txt | sed 's/ \*/  /' | sha256sum -c --quiet`。
- 禁止向 bench/pack-jars 推送，也不要把其中的文件拷进其他分支。

## 3. 运行环境
- `apt install xvfb mesa-utils libgl1-mesa-dri python3-xlib`；xdrive.py 依赖 python-xlib，放在 venv 里。
- 环境变量：`LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=3 LC_ALL=C.UTF-8`。不设 LC_ALL 会导致中文文件名的 mod 读不出来，进而让 ModernFix 崩溃。
- 堆用 -Xmx6G：5G 在 DH 生成一段时间后会 GC 抖动。机器约 15G 内存，同一时间只跑一个整机游戏。
- 首次进游戏的一次性手工操作：SimpleLogin 设本地占位密码；关掉 FancyMenu 欢迎页和 Xaero 更新提示。

## 4. 已知偏差、坑与卡死点
- canary：要在 config 里加 `mixin.chunk.replace_streams=false`（与 C2ME 冲突，进世界报 Critical injection failure）。用户真实值未知，所有涉及区块票级的结论都要注明这项偏差。
- `/radar_farmesh on|off` 会把 mesh 写回 toml，测完要恢复为 `mesh = true`。
- 帧率约 1 fps：client tick 每帧最多补 10 个。selfcheck 的 `route` 模式在本机跑不完，改用 `watch N`，玩家原地不动。
- 25df9cabd 之前的 selfcheck 在 mesh off 时永远不结束（已修）。
- Embeddium 在 RD 8 下只画 128 m 球内的区块：h200 以上看不到真实区块，交界类镜头要压低到 h100～h160。
- DH：新世界要预热约 30 分钟才有 LOD。fb 世界的南向（出生朝向）一直没有 LOD，原因未查。
- 光影：`shaderpacks/BSL_v8.4.zip` 实际是 BSL v8.4.02.2，借用了用户配置里的文件名；用户的光影设置没有。
- bench/pack-jars 里没有 options.txt，用户的图像品质（是否 Fabulous）未知。

## 5. radaraddon jar
- 完整构建步骤见 README 的"在容器里构建"。第一次构建要联网，不能加 `--offline`；LC_ALL 必须设；用 `-Dorg.gradle.jvmargs=-Xmx3g`。
- sealCores 需要 32 字节密钥文件：自己生成一个台架专用随机密钥，放在 git 树外，不打印、不提交。产物命名带 `BENCHKEY-NOT-DEPLOYABLE`，不能发给用户。
- 带 ZONE-1 的分支必须含 810e3b9b0 的修复（CampaignRuntime 被注释吞掉了一个变量声明），否则编译不过。
