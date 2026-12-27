# 智能导演 v2

录制、导出在海猴客户端完成。编排和剪辑在本机运行，使用 Python 3.10 以上版本和支持 libx264、AAC 的 FFmpeg。无需安装 Python 第三方库。所有游戏路径都以当前版本目录为起点。

## 从录制到成片

1. 在游戏中输入 `/director rec start test`。建议连续录 60 秒，瞄准同一目标至少 0.4 秒，飞过队列或发射投射物。好看的位置可输入 `/director mark river`。用 `/director rec status` 查状态，结束时输入 `/director rec stop`，等聊天栏报告写入结果。
2. 在游戏版本目录打开 PowerShell。将下面的 `take_实际编号.json` 换成刚录完的文件名，脚本目录按本机工作树填写。

```powershell
$tools = 'D:/CodexBuilds/director1227/tools/director'
$root = 'config/radaraddon/director'
$take = "$root/takes/take_实际编号.json"
$plan = "$root/director_plan.json"
python "$tools/plan_director.py" $take
python "$tools/validate_director_plan.py" $plan --take $take
```

3. 在原世界和维度执行 `/director export director_plan.json`。离开坐骑、床和独立视角，放下肩宠。固定 16:9 窗口，建议 1920×1080。世界继续运行，Esc 或 `/director abort` 可取消。等客户端报告导出完成。

单机录制跟随录制中心，导出时临时旁观跟随目标，结束还原。用 `/director anchor set [radiusChunks]` 固定当前位置，半径 2–5，默认 4。状态显示模拟票和完整区块范围。空闲五分钟、停录、导出结束、退出或 `/director anchor clear` 自动释放。导出中清除会取消导出。远程服不移动玩家，导出需旁观或管理员且目标已加载。
4. 回到同一 PowerShell 窗口，执行一条合成命令。

```powershell
python "$tools/assemble_cut.py" $plan
```

成片在 `config/radaraddon/director/exports/<takeId>/final_cut.mp4`。默认保留已有计划和成片。更换文件名可用 `-o`，明确覆盖时加 `--force`。计划文件名只能使用字母、数字、下划线或短横线，后缀为 `.json`。如找不到 FFmpeg，可加 `--ffmpeg 'D:/工具/ffmpeg.exe'` 或设置 `FFMPEG`。脚本也会在 Windows 当前 Python 的本地二进制目录查找已有程序。

## 选镜与修改

- 自动编排读取 v2 take。至少需要 400 tick 连续素材，缺主角轨迹超过一秒会提示重录。书签和阵列可用于开场，随后按事件选取提前 1.5 秒的目标近景、交会低位追焦和弹道跟拍，按加速程度填补伴飞镜头，最后从命中点或主角附近后拉。队列只追焦同组成员，找不到时看向主轴中心。锁定与发射很近时，脚本会尝试缩短近景，在发射处切到弹道。重叠或不可用的事件可能被跳过，无事件时改用不同跟拍角度。成片目标为 20–30 秒。
- 校验器兼容 v1/v2，游戏导出使用 v2。时间轴包含起点、排除终点，按 20 tick/秒计时，变速后时长为各段 `(endTick - startTick) / (20 × speed)` 之和，许可 18–32 秒。滚转范围为 ±8°。必须写 `output.subtitles=false`。校验器自动查找计划旁的 `takes/<takeId>.json`，也可用 `--take` 明确指定。只有实际读到 take 才能核实录制尾界和跟拍对象。
- 全片首镜和末镜才应用默认画面淡化。`quiet_build` 默认轻淡化，`whip_cut` 硬切，`impact_hold` 默认末尾淡出 0.5 秒。中途需要画面淡化时须显式指定 `fadeInSec`、`fadeOutSec`，单位是变速后的秒。导出后可修改速度和淡化再剪辑，修改机位、源区间或帧率后需要重新导出。

## 素材与声音

单次录制到 6000 tick 自动收尾，按 20 tick/秒约 5 分钟。每两 tick 在 192 格内分批检查船与投射物、160 格内检查队列，优先保留瞄准对象。声音最多 4096 条。船体外观只分批读取已加载方块，最多 12 艘合计 24576 格。原画幅由游戏主窗口决定，导出前留出数 GiB 空间。清单中的 missingModels 和 unavailableSounds 标出缺失素材。

请保留现场和原船，录完立即导出。带挂载依赖的船体会核对原船、方块实体、朝向与活动装配，超过 5 秒仍不齐会中止。无挂载依赖的船离场时可用静态外壳。地形及原生 Create、BER 动作采用当前世界的同步状态，无法从轨迹复原已回收的机构或精确倒放每个关节。每镜首帧及中间帧的 `[DirectorTrace]` 可核对相机、视锥、船 ID、渲染调用及 Flywheel pass。

游戏在 `exports/<takeId>/` 下完成一轮导出后发布 `manifest.json`，每段记录源区间、帧数、从零开始的 `run_…/shot_001/%06d.png` 和可选的 `audio.wav`。可把清单路径作为合成命令的第二个位置参数。缺帧、未完成清单、已声明但缺失的音轨会阻止合成。剪辑逐段处理并等比例缩放至 1920×1080，必要时补边，最后封装 H.264 和可选 AAC，无字幕轨和水印。

游戏按录到的本地音效事件重建分段音轨，不录麦克风或桌面混音。素材缺音时会警告并补齐相应静音。如有同一次录制从第 0 tick 开始的整段游戏音效，可指定 `--original 'D:/素材/现场原声.wav'` 使用 PCM WAV，长度须覆盖镜头终点。

## 37.8 秒战线宣传片

已有实拍帧时直接复剪。使用本机提供的音乐，FFmpeg 取第一条音轨，先测再以 loudnorm 归一到 −14 LUFS，游戏效果音调低 8 dB。输出固定 1134 帧，不引入音乐源的视频、字幕或章节。末 24 帧与音轨一起淡出。

```powershell
$d = 'D:/CodexBuilds/director1227-promo38-v2'
python -B tools/director/assemble_promo.py "$d/director_plan.json" --bgm "$env:USERPROFILE/Desktop/202612270631.mp4" -o "$d/rebuilt.mp4" --force
python -B tools/director/promo/audit.py "$d/director_plan.json" "$d/rebuilt.mp4" "$d/recheck"
```

重拍须使用本机 Windows、JDK 17、Python 3.11+、已构建的 radaraddon 与映射、directorClasspath、Forge 47.3.32 客户端、本机隔离测试依赖副本和独立模板，且要有可用的独占拍摄窗口。默认依赖见 `promo/shoot.py`、`promo/forge.py`。游戏启动命令仅供本次指定的原生宣传片实拍，普通截图测试按工作区现行流程。不要把场景驱动装进正式实例。

```powershell
python -B tools/director/promo/shoot.py --bgm "$env:USERPROFILE/Desktop/202612270631.mp4"
```

场景驱动只在新建的隔离目录中运行。它筛选 TERR2 内陆平原，建立主壕、交通壕与掩体，排布 24 名步兵和 4 艘 VS 结构。N1000 与步兵朝 −Z，S50 与 N90M 朝 +Z。两车实弹瞄准对方侧翼的土堤，命中数表示实体与实块接触。步兵用游戏的班组寻路、姿势、散布和命中射线。战斗机取 AI 蓝图 `default:noxes-FOX2`，用 VS 运动接口控制航线。只在当次临时目录关闭区域降水，使不同批次都按同一黄昏拍摄。

驱动调用 `/director rec start promo`，标记并停止，保留 `raw_client.json`。每 5 tick 记录全部士兵的坐标和朝向。近邻名额可能被野生动物占满，按原 UUID 将服务器轨迹补入回放。S50 采用对角步态，关节按录制时间滤波。仅检查关节角变化会漏掉两腿原地反复点地，须同时核对四脚落地次数和船体净位移。

`preflight.py` 用同一弹丸 UUID 关联发射与命中，将统计写入 take 的 `summary.battle`，重新读取并打印 `gate.txt`。摄像机沿实际参射者和移动载具布置，按每 tick 的船体四元数、比例和包围盒检查距离。校验失败不会写出 `go.txt`。只在校验成功后按顺序执行 `/director export batch1.json` 和 `/director export batch2.json`。原船与挂载在两批中均须驻留。清单另存为 manifest_01.json 和 manifest_02.json。预拍仅用于地形加载。离线总计划使用 promo38，原单批仍按 18–32 秒校验。

输出位于 `build/promo38/run-promo<标签>/`。要复剪已录画面，运行交付目录的 `rebuild.cmd`。它从 PNG、WAV、效果音与本机原配乐生成 rebuilt.mp4 并逐帧检查。每次重新实拍的 AI 与物理轨迹都会变化。要复核门禁，可用 `python -B tools/director/promo/test_gates.py <take文件>` 在临时副本里模拟缺失的主体、未开火、无命中与同向行驶。

混音按实测事件触发炮声，在 25.5–29.5 秒将配乐压低 3.6 dB，30 秒恢复。两个空白音效占位文件的替代关系记在 `summary.soundSubstitutions`。炮口闪光、曳光、爆炸、足部扬尘和飞机尾烟均在回放中依照录制轨迹绘制。

## 离线回归

在仓库根目录执行。前两条验证合成数据和真实 FFmpeg 编解码，第三条还需要 JDK 17。

```powershell
python -B tools/director/validate_director_plan.py tools/director/director_plan.json --take tools/director/take_v2_sample.json
python -B tools/director/test_director.py
python -B tools/director/test_audio/run.py
python -B tools/director/test_capture/run.py
python -B tools/director/test_camera/run.py
./gradlew.bat directorClasspath --offline -I tools/director/test_export/classpath.gradle
python -B tools/director/test_export/run.py
```

仓库[样例轨迹](take_v2_sample.json)和[样例计划](director_plan.json)使用合成数据，七段覆盖六种机位。测试临时生成色块和非音乐测试信号，检查 622 帧、约 20.73 秒、1080p、非静音 AAC 与零字幕。音频专项从生产混音类生成 WAV，经 FFmpeg 解码后核对每个样本。临时媒体随测试结束清理。实录样片、性能对照和已知限制见[隔离世界验收记录](../../docs/ai/tasks/2026-12-27-director.md)。

录制与镜头测试需本项目的 Gradle 依赖缓存，镜头和导出测试要先完成 compileJava。导出专项用真实 NativeImage 写出 616 张源帧，验证中断重导仍保留已完成的清单，再交给 Python 读回。成片的帧数由变速和时间轴累计取整决定。
