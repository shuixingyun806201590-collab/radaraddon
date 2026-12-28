# 观瞄隔离联验

单独复核火箭、锁数与烟带时可在 pack.py 的候选包参数后加 `--repeat`，跳过已验证的两张跟飞图。仅在已分配的 TK-017 窗口、玩家离线、清单核对后使用。夹具不进入正常源集或部署包。沿用 [nativecheck](../../director/nativecheck/README.md) 的编译路径与重混淆映射，在源码树准备 build/director.cp 和已含 cbfea7f58f3f 的联合候选。

1. Windows 在源码树运行 `python tools/ai/optics28/pack.py 已封装候选包的路径`，生成 build/optics28/check-optics28.jar 测试副本。
2. WSL HseBench 在同一源码树运行 `bash tools/ai/optics28/run.sh`，使用唯一分配的 java_restart 世界，禁止部署。实际任务号保存在 build/optics28/latest。先用 workspace.py log 分组，再核对 OPTICS_ 行及原图。
3. 预期有两条地形交点、两枚模拟接收体真实观测及关光、2311 双锁 S2C、跟飞快照与替身两次验证、终态清理。十张图按尾迹、四阶段爆点、两帧跟飞和三帧 10 倍视场保存。单一机位下 23 tick 空场和两条尾迹的帧间隔只作当前测试机参考。

WorldCheck 在测试世界临时放一座火箭巢及一列石块后复原，用两支不加入世界的箭承载激光合同，不做命中或伤害测试。烟火和跟飞采用可控输入驱动游戏实际渲染器。HUD 以测试挂架和受控落点回放，锁数只来自服务端计数回执。测试没有模拟真人键鼠、多人、完整起飞与投放，不能推断玩家实机帧率。
