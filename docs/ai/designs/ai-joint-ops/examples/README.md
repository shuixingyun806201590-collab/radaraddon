# 示例脚本

- `*.blk`：积木语言 B1，和 jar 内 `data/radaraddon/ai_v2/blocks/*.blk` 同格式。`542d17cd` 起 J1/J3/J5/J7/J8 块已进目录；内置脚本含 `sead_weasel`/`sead_striker`/`torpedo_fan`/`minelayer_air`/`xgetl`。离线 codec+compiler 过（无 UNKNOWN_BLOCK）。游戏 **运行待验**。
- 块：J1 `wingman_engaged(dist)`、`cover_wingman`；J3 `in_salvo_window`、`wait_salvo(sec)`、`open_window(sec)`；J7 `torpedo`、`torpedo_envelope`、`arm`、`pgm(guide=GPS|LASER|TV)`、`rwr_fcr`、`rwr_search`、`rwr_in_cone(deg)`、`face_rwr`；J5 `fan_bearing_ok`；J8 `on_mine_line(line)`、`fly_to_line(line)`、`mine_drop(line,spacing)`、`mines_empty`。
- `*.legacy.txt`：旧图文本（`id,KIND,next,alt,arg;...`）；文件里 `#` 开头是注释，**只把最后一行**放进脑资产 `par=<inst>|graph|...`，今天就能跑（解析器不认注释行）。
- 每个文件头两行注释写"玩家看到什么"和"依赖哪些原语"。B1 不支持注释，所以注释放在同名 `.md` 旁注或本文件里：

| 文件 | 玩家看到 | 依赖 |
|---|---|---|
| `pair_mutual_support.blk` | 长机被咬，僚机回头反咬 | J1 |
| `pair_today.legacy.txt` | 今天能跑的近似：两机同目标、被导弹锁抛干扰 | 无 |
| `salvo_saturation.blk` | 四机同窗口齐射 | J3 |
| `torpedo_fan.blk` | 鱼雷机分扇面低空放雷 | J4、J5 |
| `sead_weasel.blk` | 野鼬：雷达一开就打，关机计窗口 | J6、J7、J3 |
| `sead_striker.blk` | 打击机：压制窗口内投制导弹 | J3、J7 |
| `minelayer_air.blk` | 布雷机沿线撒雷 | J8 |
| `minelayer_ship.txt` | 布雷舰沿航线布雷（船脑无脚本，写成策略需求） | J2、J8 |
