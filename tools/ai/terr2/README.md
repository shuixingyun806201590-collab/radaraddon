# TERR-2 大陆引导图：离线台与容器真游戏

## 现行（v2 算法；12-09 资源隔离，调用仓库真类）
- `ContinentPackGen.java`：从原版 1.20.1 注册表重建现行 v2 大陆图，生成 `src/main/resources/radaraddon_packs/continent_terrain`。主世界模板位于 `radaraddon:continent_v2/overworld`，依赖的 19 个密度函数全在 `radaraddon:continent_v2/...`；不再覆盖任何 `minecraft` 世界生成资源。NormalNoise 参数键不改，保持种子对应关系。再次运行会删除该生成器原来拥有的 7 份全局覆盖文件。
- `python tools/ai/terr2/check_private_pack.py --runtime <真实1.20.1运行目录>`：清洁编译生产地形类，复生成并对照已提交资源；用真正 Minecraft codec 解析私有闭包，然后与未变的 v2 台架/已存 seed-12345 guide 比较 15 路密度和原生完整列。运行目录需含 `classpath.txt` 和 `out12345/guide.bin`。独立测试只临时开放静态类型 registry 注册真实 `ContinentField` codec，再立即冻结；不启动 Forge、不代表用户群岛包实机验收。
- `ContinentBench.java`：真生成器 + `worldgen/continent`、`worldgen/zone` 真类（重绑注册表持有者模拟数据包）。准备同 TERR-1 台（`mapped-at.jar` + 服务端 jar 的库）。
  - `all <种子> <输出目录> [格距=40]`：建引导图（时间、内存、确定性）、区外与无区 = 原版、全图审计与出图、3D 列检查（补洞后）、河的全部检查、两块 4 格局部图；写 `poi.txt`（最大落差、平原河、峡湾、山口）。`-Dbench.quick=true` 只跑列检查和河。
  - `all <种子> <目录> 40 probe x z ...`：打印列；`... view 名 x z ...`：8 格 200×200 局部图；`cmp <种子> <目录> <tsv>`：真游戏列高度对离线。
- `realgame/`（`.txt` 后缀）：`build.sh`、`run.sh <case> <gen|offgen|verify> <初始包> [fresh|keep] [c2me] [enable-pack]`（`POI=`、`EXTRA=`），驱动 `Terr2RealTest`。数字见卡 §6，坑见 [TK-025](../../../工作经验/tech/TK-025-continent-guide-rivers.md)。

## 11-23 原型（Python 引导图，留作对照）

卡：[TERR-2](../../../docs/ai/tasks/2026-11-24-terr2-continent-guide.md)；对照图：`docs/ai/previews/terr2/`。
这是城市会话 11-23 的原型，引导图用 Python 算（`guide.py`），生成用真实 1.20.1 生成器（`GuideBench.java`）。TERR-2 执行时把引导图移植成 Java 真类，再让本台调用真类。

## 准备
- 和 [TERR-1 离线台](../terr1/README.md) 一样：官方名 1.20.1 jar（要带 `data/` 和 `assets/`，否则 `Bootstrap` 读语言文件会空指针）加服务端 jar 里 `META-INF/libraries/*` 的库，组成类路径 `$CP`。
- Python 要 numpy、scipy、Pillow；中文标注用 `/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc`。
- 所有中间文件放在同一个工作目录（`TERR2_WORK`，默认当前目录）。

## 步骤（在工作目录里跑；种子 12345 为例）
1. 区的多边形：先编译仓库的 `campaign/CampaignSingleZone.java`，再 `java ZonePoly 12345 > poly12345.txt`。
2. 引导图第一步（不带水位）：`python3 guide.py 12345 guide.bin`，写出 `guide.bin`、`rivcells.bin`、`rivpts.bin`。
3. 沿河取地面高度：`java -cp cls:$CP GuideBench 12345 guide.bin levels rivcells.bin rivt.bin`。
4. 引导图第二步（有 `rivt.bin` 时定水位）：再跑一次 `python3 guide.py 12345 guide.bin`，写出 `profile.json`（最高那条河的纵剖面）。
5. 取样：`java -cp cls:$CP GuideBench 12345 guide.bin <x0> <z0> <nx> <nz> <格距> out.bin`。全图用格距 40，局部用 4–8。
   - 原版或数据包对照：`java ETRender <种子> <x0> <z0> <nx> <nz> <格距> out.bin [数据包.zip]`。
6. 3D 检查：`java ... GuideBench 12345 guide.bin columns 20000 [vanilla]`，看 `EXPOSED` 行（补洞前后两个数）。
   - `-Db3dCut=0.85`：3D 噪声压掉的比例；`-DnoFloat=0`：不压 3D 噪声、不关洞口（对照用）。
7. 出图和检查：
   - `python3 render2.py full.bin zoom.bin`：河按水面高度着色，并画纵剖面；
   - `python3 compare_h.py`：原版、史诗地形、新做法三联对比，要 `van.bin`、`et.bin`、`hyb3.bin`；
   - `python3 audit.py x.bin`：陡崖、河岸、群系、高度等统计；
   - `python3 render_bin.py x.bin`：单张图。

## 坑
- `GuideBench` 用反射换掉 `VanillaRegistries` 里地形函数持有者的值（同 TERR-1 的台），路由里的温度、湿度、最终密度直接新建 `NoiseRouter`。
- 河点每 4 格一个；弯曲偏移必须连续取值，再补点，否则河断成虚线（见卡第 2 段）。
- 旧的"地面下有 4 格以上空气就算悬空"把洞穴也算进去了；看 `EXPOSED`（相邻柱看得见）才是浮空和岩檐。
