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

3. 校验通过后，在录制所在世界和维度执行 `/director export director_plan.json`。先退出观战、武器或载具独立视角。多人服沿用观战权限，导出需旁观或管理员身份，录制可正常进行。保持原场景区块已加载，窗口固定为 16:9，建议 1920×1080。世界继续运行，导出期间可按 Esc 或执行 `/director abort`。等客户端报告本次导出完成，避免用到上一次的清单。
4. 回到同一 PowerShell 窗口，执行一条合成命令。

```powershell
python "$tools/assemble_cut.py" $plan
```

成片在 `config/radaraddon/director/exports/<takeId>/final_cut.mp4`。默认保留已有计划和成片。更换文件名可用 `-o`，明确覆盖时加 `--force`。计划文件名只能使用字母、数字、下划线或短横线，后缀为 `.json`。如找不到 FFmpeg，可加 `--ffmpeg 'D:/工具/ffmpeg.exe'` 或设置 `FFMPEG`。脚本也会在 Windows 当前 Python 的本地二进制目录查找已有程序。

## 选镜与修改

- 自动编排读取 v2 take。至少需要 400 tick 连续素材，缺主角轨迹超过一秒会提示重录。书签和阵列可用于开场，随后按事件选取提前 1.5 秒的目标近景、交会低位追焦和弹道跟拍，按加速程度填补伴飞镜头，最后从命中点或主角附近后拉。队列只追焦同组成员，找不到时看向主轴中心。锁定与发射很近时，脚本会尝试缩短近景，在发射处切到弹道。重叠或不可用的事件可能被跳过，无事件时改用不同跟拍角度。成片目标为 20–30 秒。
- 校验器兼容 v1/v2，游戏导出使用 v2。时间轴包含起点、排除终点，按 20 tick/秒计时，变速后时长为各段 `(endTick - startTick) / (20 × speed)` 之和，许可 18–32 秒。滚转范围为 ±8°。必须写 `output.subtitles=false`。校验器自动查找计划旁的 `takes/<takeId>.json`，也可用 `--take` 明确指定。只有实际读到 take 才能核实录制尾界和跟拍对象。
- `quiet_build` 默认首尾轻淡化，`whip_cut` 硬切，`impact_hold` 默认末尾淡出 0.5 秒。计划内的 `fadeInSec`、`fadeOutSec` 按变速后的秒数覆盖默认值。导出后可修改速度和淡化再剪辑，修改机位、源区间或帧率后需要重新导出。

## 素材与声音

单次录制到 6000 tick 自动收尾，按 20 tick/秒约 5 分钟。每两 tick 在 192 格内分批检查船与投射物、160 格内检查队列，优先保留瞄准对象。声音最多 4096 条。船体外观只分批读取已加载方块，最多 12 艘合计 24576 格。回放优先使用仍在场的船体，已卸载时用记录的静态外壳。大型载具、动态材质、角色装备与动作可能不完整。地形采用当前世界，已改变或卸载的场景无法从轨迹重建。原画幅由游戏主窗口决定，导出前留出数 GiB 空间。清单中的 missingModels 和 unavailableSounds 标出缺失素材。

游戏在 `exports/<takeId>/` 下完成一轮导出后发布 `manifest.json`，每段记录源区间、帧数、从零开始的 `run_…/shot_001/%06d.png` 和可选的 `audio.wav`。可把清单路径作为合成命令的第二个位置参数。缺帧、未完成清单、已声明但缺失的音轨会阻止合成。剪辑逐段处理并等比例缩放至 1920×1080，必要时补边，最后封装 H.264 和可选 AAC，无字幕轨和水印。

游戏按录到的本地音效事件重建分段音轨，不录麦克风或桌面混音。素材缺音时会警告并补齐相应静音。如有同一次录制从第 0 tick 开始的整段游戏音效，可指定 `--original 'D:/素材/现场原声.wav'` 使用 PCM WAV，长度须覆盖镜头终点。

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
