# 天气沉浸修复与验证入口

任务：[WX-IMMERSION-1](../../../docs/ai/tasks/2026-12-10-weather-immersion.md)。基于已推DH原生扩展 `8644982798f18b74bed14a4f5e202c7a0d0b6e86`，本目录与雨专项记录实际源码、受控Java/GL验证和未验边界。已推[Draft PR32](https://github.com/shuixingyun806201590-collab/radaraddon/pull/32)；最终源码候选 `40041578643632545d44249012aabea5a5300d00`，23个生产文件；[独立审查](review/FINAL.md)已关闭RAIN-1，源码无已知遗留，发行/实机门槛未闭。

## 玩家可见行为

- 雨线与实际竖直速度一致，层和下落周期具有各自落点；世界对齐不会随镜头一起滑动。原先仅视觉倾斜的假风已去掉，本轮未新建风驱动雨滴物理。
- 实际已加载地面的碰撞表面显示短时水花，水面显示扩散衰减环。近雨维持2048实例，加128个固定落点实例，合在一次draw；8192字节stream。落点每tick最多8候选，与雨列共享64次预算，不为效果加载区块。
- 原版雨声和屋檐雨声以独立短样本随机重叠，保持原版音量/音高区别，固定16音源；雷声保留传播延迟和去重，使用世界来源和原版音高范围，最多8待播、8播放音源。
- 雷暴保留云内闪，增加从实际云底伸出的分叉和短暂原版天空闪光；使用真实场景与DH遮挡，不新增伤害雷实体。没有GL4.3云前缀时，雨雷仍可用真实深度和单位透射绘制。
- 地表按真实云场、太阳方向和实际表面高度读取云影；天空、夜间和云上表面不受地面阴影影响。云体原有密度、形状、水平规模不改。

## 云影成本与独立对照

`config/radaraddon-weather.toml` 的 `volumeCloudGroundShadows=true` 默认开启。设为 `false` 只关闭新增地面云影，云、雨、落点和雷保留各自设置。可用于相同场景/设置下的实机开关配对；不要同时改云质量、DH距离或光影。

云影使用两个64×64×8层R16F atlas，总计128KiB，一帧最多更新一层，每层最多65,536次密度候选采样；完整8层形成一个冻结代际后换代。正常启动间隔至少4tick，现有composite对真实表面做两次双线性缓存读取，不新增全屏分类pass或逐像素长步进。

这项视觉新增有成本。软件GL完整缓存加合成的首批相对旧合成增加约8.6–10.3%，后续批次约17.2%；全部结果保留，不择优报数。只把整代频率降到2Hz的尝试，在同样风/日照下明暗阶跃超出既定0.02阈值，节省有限，未采用。这里比较的是软件离屏的该渲染阶段，不是整场游戏FPS或用户显卡成绩。

BSL开启时继续由其现有管线负责云/天气渲染，未取消兼容门控，也未修改或发布BSL包。研究参考来自官方BSL8.4发布及项目历史版本记录，不能据此断言当前安装包已测。[参考身份](../../../docs/ai/evidence/weather-immersion-20261210/references.json)。无G-buffer的地面衰减是直射份额近似，自发光和复杂透明材质仍需实机复核。

## 独立返修

初次a3a515e的水花高度采样在非XZ对称楼梯上把MC API横坐标顺序用反。RAIN-1只更正RainSurface的Y轴参数约定，永久回归补四朝向16点独立AABB oracle；旧源实际失败、修后雨14825/renderer15/34类联合编译通过。独立探针16点从8错降为0错。[保留的旧失败与修复证据](../../../docs/ai/evidence/weather-immersion-20261210/rain-r1/README.md)。其余未变GL/声音/云影结果继续绑定原字节，未重复跑性能择优。

## 验证入口

- [雨滴、实际碰撞/水面、预算、GLSL与旧失败](../weather_20261210/rain/README.md)
- [声音、雷暴事件、实际入口与GLSL](sound_lightning/README.md)
- [云影、生命周期、真实GL与完整阶段成本](lighting/README.md)
- `compile_client.py`：完整Cumulus、雨、雷、cache、prefix、program和音频协作类一起编译；实际MC/LWJGL类型，JDK17 `--release 17`。Forge事件/配置、未改项目服务及原网络snapshot是明确边界，不替换这些生产入口，也不替换net.minecraft或LWJGL。

组合编译命令：

```bash
python tools/ai/weather_immersion/compile_client.py \
  --javac /path/to/jdk17/bin/javac \
  --classpath /path/to/client-classpath.txt \
  --output /path/to/weather-combined-compile
```

输出目录的fixtures/classes由该工具独占并重建；原始编译输出、源文件身份和全部边界写results.json。完整项目构建另见[实际尝试](../../../docs/ai/evidence/weather-immersion-20261210/full-build-attempt.txt)：已补齐并验证JDK17/Gradle8.1.1，offline在ForgeGradle插件缺缓存阶段失败，未进入reobf/seal。另缺完整项目本地libs和Windows游戏环境。

没有发行jar、没有部署。完整Forge、实际音频设备/连续听感、BSL实机、多人和同场景FPS尚未验；独立复审结论以任务卡第8节为准。
