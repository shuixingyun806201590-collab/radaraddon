# 武直回归

轻量规则与资源检查运行 `python tools/ai/heli_rts/check.py`。仅查模型、注册和接线可加 `--resources`。
独立实机夹具沿用项目 TK-017 公共驱动，仅在分配到窗口并确认玩家离线后运行。先按 tools/director/nativecheck/README.md 输出 build/director.cp 和正式封包。Windows 运行 `python tools/ai/heli_rts/pack.py build/libs/early-warning-0.1.7.0.jar`，WSL 源码工作树内运行 `bash tools/ai/heli_rts/run.sh 唯一英文任务号`。不传部署参数。
夹具仅在测试世界请求真实编制、检验挂点与余弹、指令权限、视野和禁火预瞄，并打开战术地图选择已部署武直。检索 HeliProbe 的 END 结果并人工审图。开火后检查计数，战役步兵为禁用移动和免伤的靶标。
完整 180 秒整备、动态基地、实际弹药结算、无人机队修复、实弹激光断照/转火和多机编队需在联验另测。测试模组不得安装到玩家目录。

平地返航模拟运行 `python tools/ai/heli_rts/mission_check.py`。使用正式 HeliMission、HeliOrder、HeliFlight、HeliRoute、HeliBody 与 SupplyBaseEndpoint，替代 Minecraft 世界、载荷、玩家和仓库。逐刻模拟补给停留、重新归队、驻留、修复交接、基地消失和库存拒付。只验证修复请求，实际换船必须另做实机验证。
