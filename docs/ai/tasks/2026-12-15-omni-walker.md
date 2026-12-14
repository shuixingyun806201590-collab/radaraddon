# 全向步行机 P1–P6
6261bdb0ad531a921d44994bcf2cfd0e494a3208 含 7d4e9fca1、490a6c0ae、bc85889fb、a702897cb。limb_drive 12、radionet 7、craft_input 5，客户端服务端需同步。海猴已覆盖，实机待验。
包 D:\CodexBuilds\releases\omniradio-20261215-040325\early-warning-0.1.7.0.jar SHA256 6c5e3d19494beb423356a1aa8701b5683858e5e60a74a9122fdedc47b5f55041
备份 D:\CodexBuilds\releases\omniradio-20261215-040325\previous-early-warning-0.1.7.0.jar

- 乘员座激活步行核心后 WASD 斜跑和横移，S 行进时制动，松开再按倒退，W+S 压低并长按趴下。第三人称随鼠标，Alt 自由看，Ctrl 与疾跑重合时移动中优先疾跑。双击方向间隔≤6 tick，爆发 13 tick，冷却 20 tick。跑动空格借力短跳。
- 支撑与步幅随真实承载、惯量、坡度和步态调节。低速逐腿与高速分组交替。趴伏、制动、转向和落地改变机身姿态。各关节独立伸缩，跨窄沟预选对岸落点，最多两条空闲爪在慢速攀爬辅助抓地，专用爬行优先。
- tools/ai/limb/check_motion.py 输入、48 组伸缩、11 组运动通过，check_banks.py 12/12，check_slopes.py 10/10，check_brakes.py 6/6。额外 manual+brake 长腿 18 档六地形，碎地剩余最大重叠体积 0.0018。仿真不涵盖真实 VS、触手抓握、多人同步和 FPS。
- 实机复测车长座与驾驶座、多组伸缩、触手混合机体、切换驾驶和损坏回收。看 [limb-slip]。
