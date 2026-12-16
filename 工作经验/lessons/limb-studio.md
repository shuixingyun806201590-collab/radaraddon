# 逐腿控制与步态试验场
此前 LimbLeg.of 和 LimbCoreWalker.angles 分别把长腿折成三段、只下发前三个关节。只改最后的数组长度无法驱动第四节。JointChain 用实际铰链间距，采用逐节限位的 CCD，并先让未指定姿势的关节补偿。最初的从末端开始补偿会抵消最后一节的 30° 样例。
交接时不可使用界面序号代替实际基座。玩家的设计只传几何偏好，世界接地点和操作者不写入设计。先测纯 Java 的 StudioTest，再对照真实 VS 接触、多人分配和 VMod 复制。
见[测试卡](../../docs/ai/tasks/2026-12-16-limb-studio.md)。

整合包 options.txt 的 G 同时绑定 Curios、ControlCraft 等，原先 GLFW 硬读绕过了游戏改键。新入口在 LimbStationClientSetup 注册 KeyMapping，HUD 跟随映射。实际按键优先级待实机复核。控件复用 RadarWorkstationUi 和 RadarGuiTheme。预览中先用 double 做船坞坐标减法，再给 PoseStack，腿段和实际运行共用 LimbKinematics.solve。复制要保留目标安装位，默认保留原迈步顺序。GTP2 在每条腿的原参数后增加外展与步幅，GTP1 缺项分别为 0 和 1。
