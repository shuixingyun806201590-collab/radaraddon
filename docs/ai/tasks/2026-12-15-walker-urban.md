# 街区跨障和触手直控

执行 Codex，复核为本会话离线测试，实机待玩家验证。范围为机械肢、头显、输入、语言和离线模拟。
最终海猴运行 279516032bb6，SHA256 12FD859484F342A8E917ABBBD842E83EC6DB892BEC784814D1BB9F1E7B5103BB，limb_drive 13、craft_input 6、island_profile 1、radionet 8。含铁路与关节、弹射、VS 物理岛、队伍机动与渲染更新，未动专服。137 个机械肢及相关客户端类与已测构建一致，语言键和整包 CRC 已校验。
原 3852D212 的 VS 施力统计与 VSafe 1.1.1 的两个 Redirect 冲突，部署旧包的 latest.log 384–385、422 行，离线可复现。BB7583B5 同样包含旧实现。最终使用 8179fb3fb 的 WrapOperation 组合两层调用，保留本任务新增的双顺序校验。用安装包运行 tools/ai/vs_idle/run.py，VSafe 优先、后加载、无 VSafe 三条路径及原生物理测试通过。04:52:34 新启动日志 1018 行 build=279516032bb6，已过 CONSTRUCT。备份位于 D:/CodexBuilds/releases/vs-abc-279516032bb6/previous-BB7583B5.jar.bak，因上述冲突不建议使用。

- 驾驶模式校正半砖、路面和栅栏的落脚高度。窄高点降低候选优先级，机身姿态跨过孤立窄脊，脚和底盘保留真实高度。腿长、负载和速度影响踏地声与尘土，每四 tick 最多一次。
- 连接有触手的驾驶座或头盔。短按选取方块键，准星对生物抓取、对 VS 举起、空处收回，已持物则放手。按到第 4 tick 持续控制一条空臂或自己抓取的主臂，滚轮改变准星目标距离，松开后空爪恢复待机，持物恢复携带。旧 Alt 组合与轮盘保留。第三人称使用相机射线，服务端复核座位、距离和占用，控制包最多 10 Hz，8 tick 无刷新退出。保持原有支撑与载重规则。目标距离不代表爪尖已抵达。
- 复测 check_motion.py 输入和 18 组快捷操作、48 组伸缩、11 组运动、9 组村庄通过。longside 是长腿侧向安装，7 格每秒最大倾角 13.72° 降至 9.09°，15 秒进度 71.47 到 78.51。体积检查按半砖真实高度，离线体积不统计脚球内侧。check_banks、check_slopes、check_brakes 均通过。轮盘 55、IK 51、IK2 26、路径 5、站点 43 全部通过。reobfJar 和 sealCores 完成。工作区交接与经验索引超长度预算，未删其他会话条目。
- 实机验收重点是混合座位的鼠标占用、跨栅栏时腿的稳定性、重机踏地、抓取后转向、负重与断连恢复。尚无 FPS 数据。模拟不含完整 VS 碰撞形状。
- 设计参考 [物理搬运交互](https://wiki.facepunch.com/gmod/Using_your_Physgun) 与 [MoveIt Servo](https://moveit.picknik.ai/main/doc/examples/realtime_servo/realtime_servo_tutorial.html)。后续可保留现有关节约束，在目标和解算之间试验 [XPBD](https://matthias-research.github.io/pages/publications/XPBD.pdf) 柔性引导链，比较末端跟随误差、急停回摆、绕障和每 tick 开销，尚未实现。
