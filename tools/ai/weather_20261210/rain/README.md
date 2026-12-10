# 雨线、地面溅水与水面涟漪

冻结基线：`feat/dh-native-warzone-20261210@8644982798f18b74bed14a4f5e202c7a0d0b6e86`。
本目录是实现者的定向证据，不代替独立审查、完整 Forge 构建或游戏性能验收。

## 行为与预算

- 旧雨中心只沿 Y 移动，长轴却被画成斜线。本轮真实下降速度和雨线长轴统一为竖直 45 格/秒；没有保留只有外观的假风倾斜，也没有新增风场模拟。
- 原来一列8层永久共享一个XZ落点。本轮每层、每次循环独立散布，但始终落在 CPU 已采样的同一方块内部。世界高度带补偿整数/小数周期，移动相机不会拖动整片雨，跨 `128/3 tick` 的小数进位也不会重置正在下落的雨滴。
- 地面小水花和水面扩散环使用128条固定事件。只查询已经加载的区块，按实际碰撞形状与 fluid height 选择表面；水、实心地面、水淹半砖、岩浆和空形状分别处理。碰撞查询使用限制在当前已加载区块内的 BlockGetter，不触发邻块加载，不创建方块实体。
- 每tick最多8个落点候选，与旧列缓存共享64次总预算。降低粒子档位减为4，最少档位停止新增落点。水面事件16tick、地面8tick后清除，世界切换/断开/关闭/重载清除所有旧事件。
- 2048个原雨实例加128个落点实例，**同一个draw共2176实例**；固定纹理缓冲由4096变为8192字节。保留原 orphan/upload/bind/finally 恢复路径，samplerBuffer仍使用独立槽2；没有新增全屏水面扫描、雨滴实体或逐滴CPU射线。
- `sampleRainSound` 只读取已缓存、采样时已加载的近处雨面，不额外扫描地形。`needsDraw` 包含落点寿命；`suspend` 给云/光影禁用入口清缓存，资源程序仍由原reload/release统一回收。
- 云透射前缀是可选项；缺GL4.3 compute prefix时，雨和落点仍可使用实际场景深度绘制。

参考了官方BSL 8.4的周期换落点与扩散衰减思路，采用自有固定事件池和简单环/水花绘制；没有复制BSL代码、修改它的包或声称复现其完整反射/积水法线。

## 实际验证

| 检查 | 结果与边界 |
|---|---|
| 真实生产GLSL | 1300项：transform feedback直接读取真实顶点输出，1240条可见轨迹长轴/速度对齐1.0；层/周期变化、相机稳定、小数周期进位、1024个真实Java采样anchor的8192层方块约束；水环扩散、水花可见，遮挡/过期/缺失无像素 |
| 旧shader反例 | 同一方向断言，精确基线顶点/片元编译链接成功后按预期失败；未把编译失败当行为反例 |
| 实际MC表面/缓存 | 14777条断言，包含重复预算与只读区块检查。真实BlockState、FluidState、VoxelShape、Biome和官方ClientLevel/LevelChunk API；物理世界/区块源用显式受控子类 |
| 实际renderer入口 | 15项：prepare/begin/suspend/release、无prefix、浸水、禁用、换世界/断开、重载与注入编译失败恢复。Minecraft单例/options、Forge event及GL程序/state是明确边界，非完整游戏 |
| 保留的旧组 | 原Java1724条断言不删不放宽；原GLSL27条条件通过，CPU/GPU采样anchor与hash最大误差0。雨强、雪、屋顶、地形遮挡等原检查保留 |
| API编译 | 16份生产Java源码以真实MC 1.20.1 classpath和官方JDK17 `--release 17`编译通过；Forge/项目服务边界列在runner中；不等于完整reobf/seal |

`renderer-lifecycle-checks.txt` 的注入 shader compile failure 是主动验证的失败分支，随后恢复通过。

### 旧测试的明确适配

原 `precipitation_probe.py` 将所有雨层中心等同于CPU采样点，这与新增落点随机性相冲突。现在诊断仍读取实际shader里的 **sampled anchor/hash** 并对照原Java oracle，原阈值不变；另外的新GPU组确认每一层新中心仍位于那个同一已采样方块。sampler2D对照也扩充了新impact读取表达式的合法格式，旧雨场绘制/逐像素等价检查保持。

原Java cache fixture没有碰撞或fluid形状，因此只给它增加一个拒绝impact的显式RainSurface边界，并编入实际RainImpactPool和RainAudioSample；全部旧断言保留。新增impact/材质/总预算另由上面的实际MC组验证。

## 复跑

在仓库根目录，使用完整Java17工具链：

```bash
python tools/ai/test_regional_precipitation.py
python tools/ai/farmesh_cloud_regression/precipitation_probe.py
python tools/ai/weather_20261210/rain/gpu_checks.py --output /tmp/weather-rain-gpu
python tools/ai/weather_20261210/rain/gpu_checks.py --baseline --output /tmp/weather-rain-old
python tools/ai/weather_20261210/rain/run_java_checks.py \
  --classpath /path/to/official-client-classpath.txt \
  --javac /path/to/jdk17/bin/javac --output /tmp/weather-rain-java
```

`--baseline` 预期exit1，读取本隔离副本HEAD中的冻结shader。移植到其他分支时应显式检出上面的冻结源码，不能用修改后的HEAD冒充旧反例。GL测试需Mesa surfaceless EGL及numpy。真实MC classpath与JDK身份由根任务记录；此次绝对路径和输出保存在 `evidence/`。

源码Git blob/SHA256、预算、结果及边界见 [summary.json](evidence/summary.json)。完整游戏、真实BSL/多人、GPU硬件帧时间和主观雨效/听感仍未验，不以这些离屏和API测试声明FPS提高。
