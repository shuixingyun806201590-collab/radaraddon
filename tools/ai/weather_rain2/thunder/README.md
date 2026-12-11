# WX-RAIN-2：雷声只在对应天气覆盖和真实云柱下播放

基线：`integrate-20261014@67a2fd3a`。原 `StormThunderAudio.java` 的 Git blob 为
`a58b9305f9d1ed681f53b8fc77fc1de6a3a8b030`，精确快照保留在 `baseline/`。

## 生产入口与行为

- 修改 `weather/client/StormThunderAudio.java`，新增顶层 `StormThunderCoverage.java`。
- `offer` 使用当前玩家眼位判断是否允许登记；事件登记后，无论等待传播还是正在播放，每个客户端 tick 都重新判断。
- 条件包括启用状态、当前玩家、同一个客户端世界、仍在雷暴天气场、源事件与听者之间没有采样到的干燥间隔，以及 `StormCloudFootprint.belowCloud` 的真实头顶云柱见证。
- 几何见证由云体专项实现，复用实际 shape128 资源；纹理未就绪、头顶云洞、云中或云上返回 false。不得用普通 `WeatherSample.cloudBase` 代替实际最低有云高度。
- 天气场没有持久云对象/云 ID。事件所有权锚点沿现有风向从出生位置移动：X 每 tick 减 .3，Z 每 tick 减 .09；共享天气场的连接线最多每 500 m 采样一次。它是保守、有限成本的区域连接判断，不声称进行了每一朵 GPU 云体的精确拓扑分割。
- 资格丢失立即丢弃待播项或停止本扩展持有的活动声音；重新入云不补播被取消的旧事件。换世界、无玩家、停用及游戏时间回退清理旧状态，不停止别的系统的声音。
- 眼位通过现有 `VsPhysics.viewerPosition(player)` 转为实际世界位置后加眼高，排除仍处于船坞的 fallback。第三人称/自由相机不决定听音资格；没有待播或活动雷声时不执行 VS 位置查询。
- 保留 8 待播槽、8 活动声源、64 事件去重、出生 tick 的声速传播延迟、原版天气声音分类和事件音高、原闪电世界位置提供的方向、设备启动宽限与满池丢新事件。20 km 只是原有的输入/工作上限，不能单独授权播放。
- `Attenuation.NONE` 保留原版专项断言所覆盖的人工音量和世界方向路径，但持续的云下资格检查会终止云外路径。没有提高全局声音广播范围，也没有构造真实闪电实体。
- 原有 `MixinRegionalWeatherChunk` 会继续产生原版闪电实体，其声音不经过自定义事件队列，因此同类新增 `PlaySoundEvent` 入口。在区域天气接管期间，`LIGHTNING_BOLT_THUNDER` 只允许当前世界 `playing[]` 中的对象，避免原版雷声从旁路传播。未接管时完全放行，其他声音资产不改，也不改实体伤害、火灾和原版落雷机制。

## 官方 Forge 声音入口

直接读取官方 `MinecraftForge/MinecraftForge` 的 `1.20.1` 分支固定提交
`c974df523e776da36f436433e8623307d433f381`。来源、原始 Git blob 在
[`reference/forge-api.json`](reference/forge-api.json)，保留许可证的完整参考类一并保存。
实际源码确认 `PlaySoundEvent` 提供 `getSound()`、`setSound(null)`，而声音引擎补丁在解析/启动声音之前调用该入口。

专项实际编译官方 `PlaySoundEvent` 与 `SoundEvent` 两类，而不是只编同名自制事件；外围 Forge 基类/注解和缺失的 JetBrains 注解是明确测试边界。这不是完整 Forge 启动或事件总线运行证明。首次加入官方类因环境缺 JetBrains 注解编译失败，补注解边界后成功；该失败没有记作行为反例。

## 专项边界与复跑

```bash
python tools/ai/weather_rain2/thunder/run.py \
  --java /path/to/jdk17/bin/java \
  --client-classpath /path/to/real-mc-1.20.1/classpath.txt \
  --output /tmp/weather-rain2-thunder-new

python tools/ai/weather_rain2/thunder/run.py \
  --java /path/to/jdk17/bin/java \
  --client-classpath /path/to/real-mc-1.20.1/classpath.txt \
  --baseline --output /tmp/weather-rain2-thunder-old
```

每次先冻结生产源码字节，再进行真实 MC 1.20.1 / JDK17 `--release 17` API 编译，避免并行施工让身份记录与实际编译源码不同。

行为阶段调用实际 `StormThunderAudio.offer/tick` 和 `StormThunderCoverage`。世界、玩家、VS 位置服务、外围 Forge 和音频设备是明确替身；`SoundInstance`、`SimpleSoundInstance`、`Vec3`、`BlockPos` 等使用真实 MC 类型。云柱在本专项是可控项目边界，真实资源/GLSL 对应关系由同任务云体专项独立验证。另有使用生产 `RegionalWeatherField` 的接收与飞离行为，避免全部只验证人工天气。

旧 `weather_immersion/sound_lightning/WeatherAudioChecks.java` 完整保留，编译后直接运行其 `thunder` 模式，14 条原断言未删除、未放宽；只是提供符合新增前置条件的有效玩家和云覆盖。它仍只检查排队/播放生命周期，保持原夹具不触发 Forge 总线的边界；新增 `native` / `vanilla_restore` 场景单独开启声音事件分发，使用官方事件类验证旁路过滤和未接管放行。

新增 20 场景覆盖云外登记、不同雷暴区域之间的干燥间隔、等待期间飞出后再进入、正在播放时飞出、云洞、云中/云上、资源未就绪、玩家与相机不同位置、源天气消散、无玩家、到时重查、世界切换、随风移动的源所有权、实际云底下的飞行、真实天气场离区、原版雷声旁路、未接管放行、VS 世界位转换、船坞拒绝和无雷时零 VS 查询。旧源反例先成功编译，然后 15 个修复场景必须在相应行为断言失败，另 5 个正例继续通过；编译错误不算回归证据。

本专项不打开声音设备，不证明最终听感、VS 座椅实机表现或 FPS。整包 Forge/reobf/seal、资源重载、多人和用户画面验收见任务卡。
