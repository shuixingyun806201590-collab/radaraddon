# 街区跨障和触手直控

执行 Codex，复核为本会话离线测试，实机待玩家验证。范围为机械肢、头显、输入、语言和离线模拟。
构建 e2b50ed377a267b710b9287fe265491487c6b009，含铁路与关节、弹射、VS 物理岛，limb_drive 13、craft_input 6、island_profile 1。海猴客户端与封存包 SHA256 均为 3852d2125fb9d44c9aee3ea04e7678ff3df3044224a6e94d6c87de701499da39，同步部署记录见 464225629，未动专服。备份 D:/CodexBuilds/releases/walkerurban-20261215-043556/previous-early-warning-0.1.7.0.jar。

- 驾驶模式校正半砖、路面和栅栏的落脚高度。窄高点降低候选优先级，机身姿态跨过孤立窄脊，脚和底盘保留真实高度。腿长、负载和速度影响踏地声与尘土，每四 tick 最多一次。
- 连接有触手的驾驶座或头盔。短按选取方块键，准星对生物抓取、对 VS 举起、空处收回，已持物则放手。按到第 4 tick 持续控制一条空臂或自己抓取的主臂，滚轮改变准星目标距离，松开后空爪恢复待机，持物恢复携带。旧 Alt 组合与轮盘保留。第三人称使用相机射线，服务端复核座位、距离和占用，控制包最多 10 Hz，8 tick 无刷新退出。保持原有支撑与载重规则。目标距离不代表爪尖已抵达。
- 复测 check_motion.py 输入和 18 组快捷操作、48 组伸缩、11 组运动、9 组村庄通过。longside 是长腿侧向安装，7 格每秒最大倾角 13.72° 降至 9.09°，15 秒进度 71.47 到 78.51。体积检查按半砖真实高度，离线体积不统计脚球内侧。check_banks、check_slopes、check_brakes 均通过。轮盘 55、IK 51、IK2 26、路径 5、站点 43 全部通过。reobfJar 和 sealCores 完成。工作区交接与经验索引超长度预算，未删其他会话条目。
- 实机验收重点是混合座位的鼠标占用、跨栅栏时腿的稳定性、重机踏地、抓取后转向、负重与断连恢复。尚无 FPS 数据。模拟不含完整 VS 碰撞形状。
- 设计参考 [物理搬运交互](https://wiki.facepunch.com/gmod/Using_your_Physgun) 与 [MoveIt Servo](https://moveit.picknik.ai/main/doc/examples/realtime_servo/realtime_servo_tutorial.html)。后续可保留现有关节约束，在目标和解算之间试验 [XPBD](https://matthias-research.github.io/pages/publications/XPBD.pdf) 柔性引导链，比较末端跟随误差、急停回摆、绕障和每 tick 开销，尚未实现。
