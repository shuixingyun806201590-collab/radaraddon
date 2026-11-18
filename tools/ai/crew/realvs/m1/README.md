# SCOPE-M1：容器真客户端测试台（TK-017）

卡：`docs/ai/tasks/2026-11-18-scope-m1-abrams-gps.md` §4.2。在 P3S 测试台（`../p3s/`）上加真现代炮镜方块（`cannonscope_1/2`，真 `CannonScope1Block` / `ModernCannonScopeBlockEntity`）、M1 驱动和热像链。

- 构建：`build_p3s-m1.sh.txt`（P3S 清单 + 本卡新文件 + 热像链 `LaserPodFlirEffects`、`client/thermal/*`、`thermal/*`、shaders）；`NOPATCH=1` = 不打任何源码补丁（11-18 第六轮 0 error）。源码清单 `m1list.txt.txt`。
- 替身：`stub-*.txt`（吊舱 / 导弹镜头 / EO / 夜视等够不着的控制器一律“未激活”；主通道多注册 5 个现代炮镜包，并记录每个包的处理刻）。
- 驱动：`CrewM1Test.java.txt`（服务端）+ `CrewM1Client.java.txt`（客户端），`-Dcrew.p3s=m1 -Dcrew.m1=run`；真按键 E / T / X / Esc 走 `../p3s/xkey.py.txt`（XTest）。一轮约 3 分钟。
- 判读：`m1excerpt.py.txt`（日志摘录）、`roi.py.txt`（热像 ROI：实体包围盒投影框 vs 2 倍外扩环，去天空）、`reticle.py.txt`（分划质心）。
- 结果：`m1-excerpt-r6.txt`（第六轮，`feat/scope-m1@d2496cd4`）、`p3s-gun-xkey-r6-excerpt.txt`（同 jar P3S 回归 42/0）；截图 `shots/`。
- 坑：方块射线只测穿过的格子，栅栏 1.5 格碰撞箱的上半格测不到——多回波场景要把视线压在栅栏那一格顶部以下。热像 ROI 用正对镜头的实体（侧身时模型超出包围盒，ROI 偏小）。
- 搭建与运行命令见 `SETUP-M1.md`（摘自测试台 SETUP_NOTES）。
