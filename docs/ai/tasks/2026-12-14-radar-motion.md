# 机头雷达动画
执行与构建负责人 Codex，用户指定。独立审查待定。源码提交 integrate-radar-motion-20261214 基线 8c3c0930c。
六款 BER 和模型、HudRadarScope 共用扫描采样。保留物品、贴图和静态机架。按型号与绑定选择近期画面，掉电、失联、无画面回中。机械扫掠、分层、跟踪，相控阵电子扫描只在 HUD 显示。无新增网络或存档。
检查六套网格、时钟、方向、停机、打包与封存。飞行中近景、帧率和多人待实机。

初版（已取代）源码 f67bf6c00bfe 已推送。client/RadarMotion、RadarMesh、AirborneBeam 与 Sapfir23、N001、TieredAirborneRadar 各模型和渲染器、hmd/HudRadarScope。电子扫描以阵面顶点着色表现，按显式绑定、同机型号或天线原点匹配。没有近期 HUD 画面不模拟扫描。同机多副同型号自动绑定时无法唯一识别。
离线替身环境跑实际动作和光栅代码，六型锁定、侧倾、停机、过期、交替时钟通过。build/radar-motion.mp4 为原网格离线预览，非游戏录像。未测游戏内帧率、穿模与多人。
首次 List.getFirst 改为 Java 17 接口；默认堆不足，本轮单次 3G 构建。unknown 已按 windows-gradle-git-identity 处理。reobfJar --offline 与 sealCores、包内提交、dirty=false、资源及 CRC 通过。主协议 387 未改。SHA256 0b01b26f29ac1402072cf83ced3db016eb24a74b500c8fbea85428106a1102d4。
海猴单人游戏运行，5F5EB68F 未替换，须全退后再核对基线备份部署。其他两目录不存在，未同步专服。无存档改动。workspace check 既有交接和索引超预算、旧卡断链，未改其他任务。

## 原型外观修订
取消阵面亮带。前三款沿用机械扫描动画，Zhuk 前线缆与背板联动。Bars 只随中心缓转，Irbis 支架方位与阵面滚转分批，Byelka 固定。仅机械模型读逐条扫线。轴幅、缓动、回中和滚转映射属于美术近似，不宣称复现实物控制律。未改游戏雷达逻辑。

dcfc2e059bb5 已构建封存覆盖海猴 DA166A75，核对来源、CRC、三项封存及部署 SHA256。旧包 5F5EB68F 见 deploy-log。其他两目录不存在，自动记录失败，手工补海猴一行。未同步专服。修订版离线测试覆盖居中搜索、偏侧跟踪、交替驻留、侧倾、断电回中和过期。build/radar-motion-v2.mp4 是离线预览，游戏内效果及性能待验。重启生效，不涉及入库。

## 用户指定最终表现
N001、Sapfir-23 外部固定，继续显示 HUD。Zhuk-ME 保留机械扫描，Bars 保留方位，Irbis 保留支架和阵面动作，Byelka 保留固定阵面和 HUD 电子扫描。仅 RadarMotion、RadarMesh 改动。

最终源码 6ada72eeef94，离线 320 帧逐型号对比，两个外部模型保持静止，其余四款和六组 HUD 方位与前版一致。build/radar-motion-v3.mp4。reobfJar、sealCores、CRC、干净提交号和部署哈希通过。海猴 5E37B573，备份 DA166A75。另两目录不存在，手记单包部署。未同步专服，游戏内待验，启动生效，无需重新入库。
