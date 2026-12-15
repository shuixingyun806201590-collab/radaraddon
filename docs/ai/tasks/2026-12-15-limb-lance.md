# 光矛触手

2b8e11dc8 合入 5de0e4a6d1a4 后 eac5a94c63be 封存构建通过，D:/CodexBuilds/releases/limblance-eac5a94c63be。游戏运行中未覆盖，替换前复核正在使用的版本及进程。

最后一个关节后同段直线安装机匣、散热、可选导轨、末端出光口。基座邻接 FE，驾驶座或头盔按攻击键，GUIDE 3/4，手动优先，自动共用目标。单次发射限制 100 tick。触手不申请额外区块票。HUD 任务 20 至 25。

tools/ai/limb/LimbLanceCheck.java 用 build/classes/java/main 作 classpath，java -ea 通过 12 个核心 600 tick 断电隔离、布局和循环检查。待实机检查第三人称偏移、同时开火与爪混装、移动载具目标、自动关闭、跨存档重绑和性能。

## 末端脱离复测

25597271351d 启动日志确认含首版，22:32 装配显示 1/4/9/10 共四个关节，未记录方块名单。CBC 5.8.3edited 的 BigCannonBaseBlock 构造器设置 BLOCK，旧代码对不允许移动的方块返回 END。现场回调结果仍需探针确认。
a8241bd26dcb 限定机械肢扫描、校验捕获、增加提示与 [limb-lance] 探针。python tools/ai/limb/check_lance_tip.py 用真实扫描和模拟方块/移动拒绝验证整臂、单段与区块边界。封存构建通过，合线清单含 d20b391847af。待实机确认末端跟随和 HUD。
