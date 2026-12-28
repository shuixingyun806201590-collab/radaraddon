# 武直回归

轻量规则与资源检查运行 `python tools/ai/heli_rts/check.py`。仅查模型、注册和接线可加 `--resources`。
独立实机夹具沿用项目 TK-017 公共驱动，仅在分配到窗口并确认玩家离线后运行。先按 tools/director/nativecheck/README.md 输出 build/director.cp 和正式封包。Windows 运行 `python tools/ai/heli_rts/pack.py build/libs/early-warning-0.1.7.0.jar`，WSL 源码工作树内运行 `bash tools/ai/heli_rts/run.sh 唯一英文任务号`。不传部署参数。
夹具仅在测试世界请求真实编制、检验挂点与余弹、指令权限、视野和禁火预瞄，先打开战略计划并保留 strategy.png，在客户端短暂注入城市命中和标绘拖动用的坐标，恢复后再打开已放置的战术电台选择武直。检索 HeliProbe 的 END 结果并人工审图。开火后检查计数，战役步兵为禁用移动和免伤的靶标。
完整 180 秒整备、动态基地、实际弹药结算、无人机队修复、实弹激光断照/转火和多机编队需在联验另测。测试模组不得安装到玩家目录。

平地返航模拟运行 `python tools/ai/heli_rts/mission_check.py`。使用正式 HeliMission、HeliOrder、HeliFlight、HeliRoute、HeliBody 与 SupplyBaseEndpoint，替代 Minecraft 世界、载荷、玩家和仓库。逐刻模拟补给停留、重新归队、驻留、修复交接、基地消失和库存拒付。只验证修复请求，实际换船必须另做实机验证。

补充回归

- audit_check.py 提取正式归属选择、开火检查和扣弹方法，直接编译 RemoteBattle 与支援机账簿。世界、NBT、货架和客舱用测试替身，不能据此认定真实断线与换船已通过。
- far_check.py 需要 build/director.cp。使用真实 FarContact、最近 OBB 拾取方法和专用观测分支，场景裁切、阵营和烟雾测量由夹具注入。
- 联合成品使用 python tools/ai/heli_rts/pack.py 正式包路径 对应源码工作树，仅读取该树的 class 与映射。实机检查在同一真实武直槽位内短暂依次装配长钉、KH-38MT、近距红外、火箭巢并逐发扣除、重装，完成后恢复激光挂架。另验证战术电台左键选中、右键移动与集火、F/H 到服、R 无基地回执、Tab 轮换、Esc 及按钮取消后恢复普通输入。

## 战术电台 APP-6 单实例实拍

- 运行 `python tools/ai/heli_rts/nato/check.py` 对照 6fb1e57da86a 的兵牌绘制指令。用测试替身记录 fill 和 drawString，不能代替游戏截图。
- 有本树的 Forge 编译类、director.cp、reobfJar 映射时，在 Windows 运行 `python tools/ai/heli_rts/nato/pack.py 原版联合包路径 该包SHA256`。只读游戏包，临时替换 HeliMap、RadioMapChrome、RadioNatoSymbology 并加入测试探针。此步骤与普通武直探针共用私有测试路径，每次拍摄前选一套打包。严禁安装。
- 确认玩家离线并取得 TK-017 独占时段后，使用 `HELI_RESOLUTION=1440x900x24 bash tools/ai/heli_rts/run.sh 唯一任务号`。核对 BadgeProbe 完成记录、三张原图和实际拍摄过程仅一个游戏实例。
- 探针使用一架实际出营的武直，在同一界面用真实点击和 H 切换状态。两侧友军步兵和装甲兵牌是隔离客户端临时放入 RadioNetClient 的标记，用已有 RadioNetMarksOverlay 作为参照。没有向玩家的电台网络发标。
