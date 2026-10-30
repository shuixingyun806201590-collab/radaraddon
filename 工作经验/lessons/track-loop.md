# 履带环带几何：下段 = 拉紧的链条，峰上反弯圆，板让开画出来的轮子

- 状态：离线仿真 / 三份同式已过；游戏待验
- 适用范围：`TrackLoop`/`TrackShoeChain`/`TrackPegTrial`、`art/track/geometry.py`、预览 `template.html`、`WheelGround`（截顶硬接触）；2026-10-29
- 检索词：履带 穿模 环带 凸包 下段 反弯 峰 漏斗 拉紧 履带板 弓高 主动轮齿 打坏负重轮 drawPen animcheck
- 来源：[TR-5](../../docs/ai/tasks/2026-10-29-tracks-tr5.md)；`test_track_sim.py`（drawPen/wheelPen）、`test_track_assets.py`（三份同式）、`animcheck.py`

## 事实与根因
- 凸包环带：某格被顶起时下段从邻格直线穿过去，画面履带陷进地形 20–29 cm；原门槛查的是物理接地外形，不是画出来的履带。
- 刚性板两销在环带上绕轮子时，两销连线比环带往里一个弓高 ρ(1−cos(节距/2ρ)) ≈ 0.3 px，压进诱导轮 / 主动轮齿 / 负重轮。
- 下段过尖峰（格界凹口、台阶边）时尖折，相邻两块胶垫 / 导向齿相撞（0.5–1 px）。

## 修复与反例
- 有效：下段 = 从每个压着的圆下面、每个剖面峰（各格接地外形下轮廓取最低的峰，降 0.03 px 让静载小凹不算）上面过的最短路；
  点峰漏斗求接触链，再把尖折的峰局部换成反弯圆（ρ ≤ 接地圆半径，切向黄金分割，二分到整链合法）——比直接把圆放进漏斗稳。
- 有效：板按两销连线摆，再沿法线推出画出来的轮子（容 0.04 px，推多了过渡处板角扎地，drawPen 超 3 cm）；齿方块的角收进内表面。
- 有效：端格虚接地圆（没画轮子）挡住反弯圆时半径不变往上挪（只在悬空 / 下垂那格碰上），履带从棱上斜搭下去。
- 无效：漏斗里直接放大反弯圆（排序 / 回头切，3000 随机里 50+ 条穿轮）；峰圆顶水平（斜段上的峰被顶出驼峰）；
  端格虚接地圆底点不动往里缩（凸弯半径太小，导向齿撞 1.2 px）；不让它动（窄梁两边悬空时尖折，胶垫碰 0.96 px）。
- 反弯圆近乎满 2π 时 `_wrap` 绕一整圈（负转角要单独判 π）；切点重合判"无公切线"要放 1e-9。
- TR-5 C 返修：客户端排状态 / 板数一变就重建 TrackUnwind → 已铺板丢、断口瞬移；铺点按水平距离 → 坑上架空。有效：同步 TrackUnwindData、格没加载不重建、沿地面逐销铺、铺点真移动才送链、板侧转 ≤ 24°、新铺板插值（`TrackUnwindSmooth`）。

## 验证
`test_track_sim.py`（608 门）、`test_track_assets.py`（Java / JS 各对 geometry，含打坏格 / 端轮截住）、`animcheck.py`；
几何改动先跑 3840 组合法性（不低于剖面、不进压着的圆、连续）。

## 定位
`geometry._round_pegs/_chain_ok/link_place`、`TrackLoop.wrap/roundPegs/links/rest`、`TrackPegTrial.run`、`TrackRenderer.layoutLoop`（lost / 坏轮搭带）。
