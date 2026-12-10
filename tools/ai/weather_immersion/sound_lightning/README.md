# 原版风格雨雷声音与可见闪电专项

基线：`feat/dh-native-warzone-20261210@8644982798f18b74bed14a4f5e202c7a0d0b6e86`。

## 实现与依据

实际检查 MC 1.20.1 客户端 `LevelRenderer.tickRain` 与 `LightningBolt.tick` 字节码，指纹和行为摘要在 [vanilla-reference.json](evidence/vanilla-reference.json)。雨声使用原版 `WEATHER_RAIN` / `WEATHER_RAIN_ABOVE` 和对应音量、音高、天气分类；每段独立选择原版样本，以原版随机节奏重叠播放。屋檐和位置直接读取雨组已经预热的缓存，最多4个候选/客户端game tick，不增加世界扫描或区块加载。

雨声固定16个音源槽；新一段不等待上一段结束，满池时丢弃新层而不中断正在播放的样本。失效音源有20tick启动宽限，资源/设备丢源后后续短样本可恢复，不再依赖一条循环声音对象永久存活。关闭接管或换世界只停止本扩展记录的声音。

雷声保留出生tick传播延迟、8个待播槽和64个事件去重；增加8个实际音源槽、事件世界坐标方向、原版 `.8..1` 音高范围。音高由共同事件种子决定。满音源池不截断已有雷鸣；失效/切世界清理自己的声音，不构造实际雷击实体或触发伤害、火灾、铜氧化、避雷针。

原闪电全部位于1300–2300m高空云内，地面观察常被视锥或云遮住。现在保留四分之一云内事件，其余分叉从实际天气云底附近伸出；出生时的天气样本固定事件几何。它是云底可见视觉分叉，末端使用实际场景/DH深度遮挡，**不是读取远方未加载地形并生成真实落雷**。现有分叉shader、短远裁面处理和真实深度契约保留。`StormWeatherVisual.needsDraw` 支持没有计算前缀时的单位透射/场景深度路径；Cumulus共享调度接点由云影组修改。

近处强闪沿原版入口短暂设置 `skyFlashTime=2`，按game tick检查，已有更强闪光不被覆盖，不按render FPS延长。暂停接管清除事件/旧世界引用；GL程序只在重载时释放。

## 实际验证

[结果与源码身份](evidence/results.json) 区分初轮Java21 source/target17专项、最终真正JDK17 `--release 17` 编译和受影响入口复跑。**13个实际生产源码在官方MC客户端API上完成 `--release 17` 编译；API编译不使用net.minecraft替身。** Forge和相关项目入口仍是明确边界。

- 实际 `RegionalRainAudio.tick`：持续雨在片段结束前创建新one-shot、原版室外/屋檐参数、位置变化、同tick不重复、满池不截断、资源/设备恢复、换世界只清理自有源。最终JDK17复跑344断言；因真实随机调度，逐声音断言数量会变化，不代表344个独立场景。
- 实际 `StormThunderAudio.offer/tick`：传播时间、事件去重、原版音源/音高、世界方向、槽位上限、过期/失效与世界清理，14断言。
- 实际 `StormFlashField.fill`：共同事件、低云底分叉与高空云内共存、时限、坐标和时间边界，4853断言含重复tick/事件检查。
- 实际 `StormWeatherVisual.prepare/program`：原版天空闪、同tick反复render不续命、无compute前缀仍可绘制、保留更强原版闪光、停用清世界和重载，最终JDK17复跑8断言。
- 相同入口替换精确旧五文件，先成功编译，随后四组分别因旧循环声音、固定雷声音高、高空云内几何、缺少天空闪光而失败。`old-*.txt` 保留原失败，没有把编译失败计作行为反例。

行为测试控制客户端世界、相机、Forge事件、音频设备与资源注册边界。`SoundInstance` / `SimpleSoundInstance` / `AbstractTickableSoundInstance`、声音解析载荷、位置、随机和矩阵类型使用实际MC/JOML类。它没有打开真实音频设备，**不证明实际听感和声音文件时长**。

### 实际GLSL证据

[lightning-gpu.json](evidence/lightning-gpu.json) 使用同一实际生产事件（birth1175，seed38487）的旧/新几何，以及未修改的生产 `lightning.vert/frag`，通过真实Mesa/EGL编译、实例化绘制和像素回读：

| 场景 | 观察 |
|---|---|
| 地面水平观察、256m原版短远裁面、闪电1.5km外 | 旧0像素；新373个有alpha像素、285个有发光对比的像素 |
| 向上看旧云内闪、无云遮挡 | 185个发光像素，说明旧shader本身能绘制 |
| 同一旧云内闪、解析不透明云前缀 | 0个发光对比像素 |
| 新云底分叉、同样的不透明云前缀 | 云下部分保留246个发光像素 |
| 近景实际depth / DH depth遮挡 | 都是0像素 |
| 闪光寿命结束 | 0像素 |

共16条GL检查。云前缀是解析测试输入，未代替真实体积云渲染或游戏画面验收。该软件离屏结果不是硬件帧率或优化幅度。

## 复跑

```bash
python tools/ai/weather_immersion/sound_lightning/run.py \
  --java /path/to/jdk17/bin/java \
  --client-classpath /path/to/client-runtime/classpath.txt \
  --output /tmp/weather-sound-new

python tools/ai/weather_immersion/sound_lightning/run.py \
  --java /path/to/jdk17/bin/java \
  --client-classpath /path/to/client-runtime/classpath.txt \
  --source-override /path/to/verified-old-five-files \
  --expect-old --output /tmp/weather-sound-old

python tools/ai/weather_immersion/sound_lightning/lightning_gpu.py \
  --before /tmp/weather-sound-old/field-scene.json \
  --after /tmp/weather-sound-new/field-scene.json \
  --output /tmp/weather-lightning-gl
```

旧五文件相对路径在结果身份表；新增 `RainAudioSample` 只作为两侧测试边界的缓存载荷类型，不替换旧音频逻辑。独立生命周期复跑可用 `--checks visual`；不要为无变化代码重复整组。完整Forge/封存、BSL实际运行、声音听感、用户场景可见性与FPS/MSPT仍由整体验收记录。
