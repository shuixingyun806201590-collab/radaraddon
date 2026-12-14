# 步行机制动与分段伸缩
0c7d7d9226e12150d8347b6175de32a81ffa92e7 含 f92738071。limb_drive 11、radionet 6，需两端同步。已覆盖，实机待验。
包 D:\CodexBuilds\releases\limbbrake-20261215-030532\early-warning-0.1.7.0.jar SHA256 a2a5203800637ab19b8a28008dddf3882f16addcf8536345e9ad98fa829123a2

- CoreSim 三关节侧装长腿，lagjit=3，speed=18 stop=6。松 W 按实速继续换步，S 优先制动，停稳长按保留趴下。平地、复合坡、碎地滑停 4.25/5.10/5.35 秒，S 制动 2.90/3.50/3.55 秒。仿真一次停稳定义为水平速度低于 0.3 且指令归零。
- check_banks.py 12/12，check_slopes.py 10/10，check_brakes.py 6/6，SlideTest 48/48。复合坡长腿 10 格/秒最大偏航 41.20° → 4.05°。仿真地面重叠体积不包含脚球，不能替代游戏画面检查。
- 真实 VS 复测同一机体跑下坡松 W、按 S、横坡转向，异常时看 [limb-slip]。每个相邻关节间可沿基座朝向贴下一关节放一组，单组最多 16，按各组节数分配总行程。检查多节腿、爪及旁观者。无末端独立伸缩。
