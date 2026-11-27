# HSE 三卡整合与整机验收

工作树 `D:/5-hse-20261127`，分支 `integrate/hse-20261127`。VIS-2 已含 VIS-1。合入 FLY-1 后在同一份候选包上验证。当前用户运行目录、存档与服务器不参加台架测试。

## 修复与边界

- FLY 受保护的 onHit 使用项目已有的 Forge 反射工具解析。47.3.32 整机启动自检报告 `ready=true hooks=63 expectedServerMask=63`。重新载入存档的弹药不会二次叠加载具初速。
- 原生 StopTracking 后可在当 tick 送首个回显。进入原生跟踪后客户端按 UUID 防重。按玩家先选最近 64 枚再采样；同 tick 的观察者共享姿态，Forge SimpleChannel 在发送线程同步编码。Forge 的网络缓冲与发包自身仍有成本。
- 分离爆炸复用面包军火库 AGM 对地命中的 `EXPLOSIONLARGE` 和 `EXPLOSIONSMALL` 注册粒子、各自的动画图集及 `explode_far_sound3`。远处缩放相机相对位置和绘制尺寸，保留真实方向与动画；不请求区块。粒子占用与尾迹共用 256 个/tick、4096 个存活预算，大粒子预留 360 tick。
- 通用爆点用 Forge `Explosion.getPosition()`。仅半径读取 SRG `f_46017_`（float）；可识别发射者时兴趣距离为 8192 格，其他玩家 2048 格。目录弹药向虚拟表示转移时，原实体离开触发飞行记录与租约清理。

## 可复现实验

在 Forge 1.20.1-47.3.32 的 TK-017 整机环境运行，单个 Xvfb 和 Java 进程，基线和候选串行，世界从一次性种子快照重建。测试辅助模组只装在隔离台架。见 `tools/ai/hse/realgame/build_probe.py --help`；传入版本 JSON、libraries 目录、生产映射 jar 和辅助输出位置。启动属性 `-Dhse.bench=base` 或 `candidate` 选择基线及候选。附加 `-Dhse.coverage=true` 在截图后批量遍历真实标签。

- 基线与候选的未加载出生区块均为 (1800,2000)。基线从出生到第 5 tick 一直 age=0、x=28800.8000；候选在前 2 tick 依次为 age=1、x=28803.1200 与 age=2、x=28805.4168，第 5 tick 到 x=28812.1703。此处是服务端直接生成 farmissile_1tanshe 并设置初速；载机验收另计。[逐 tick 原始坐标](evidence/hse-20261127/unloaded-flight.txt)
- `test_hse_echo_server.py` 调用生产事件处理器。单次 8000 tick 分配计数覆盖空世界、200 枚全由原生跟踪、200 枚全在兴趣范围外。四名玩家同 tick 收到首批最近 64 行，共采样 64 次。包往返用 `test_hse_vis_codec.py`；FLY 判据用 `test_hse_fly1_policy.py`。
- 包内真实注册表检查为 projectile=119, missing=0, unknown=0。数据审计覆盖 148 个源注册 ID、119 种投射物；FLY 标签逐项核对 79 种。数据审计与逐种试飞分别记录。
- 工作区通用检查原有四份其他任务的经验文件超过 5 KiB，详见 `build/hse-workspace.log`。

## 面包军火库远爆实拍

同一候选包 0a2b58fe2f86，SHA-256 `66754B124B296BF437F87FF7C99ACAF42AB73C83896D874A10A094794A1186C6`。集成服务端调用原版 Level.explode，Forge Detonate 经过弹药通道发送到本地客户端。960×540 画面中，96 / 500 / 1500 格的亮焰帧相对发射前分别改变 39×29 / 37×38 / 33×30 像素的包围盒。统计基于中心 140×140 区域，RGB 任一通道差值 ≥22。第二、三组发射前可见上一发尚未散去的面包爆烟。台架静音；只确认声音资源与播放代码接通，未做听感验收。

[原始像素对照](evidence/hse-20261127/bread-distances.png) · [帧动画](evidence/hse-20261127/bread-animation.webp)

## 高速挂架与无区块航弹

首轮两个同种子世界以五套生产挂架发射。五次均满足实际速度 ≥200 m/s、出生区域未探索、无全区块且未在 ticking。旧包第 2 tick 仅远程空空弹移动。首轮候选中远程空空、AGM、巡航弹移动；普通航弹进入虚拟表示，等到第 4 tick 才移动。第三人称实测只统计客户端座椅仍关联、速度 ≥200 m/s、且原生未画的合格帧，旧包 95 帧均缺画，候选 153 帧均补画。座椅脱离帧单列，软件渲染下不同轮次的样本数不同。[旧包](evidence/hse-20261127/carrier-base.txt) · [首轮候选](evidence/hse-20261127/carrier-candidate.txt)

- 近距空空二型不在旧区块票标签。按 FLY 卡的本模组投射物覆盖要求，把原有 79 项保留，再按真实投射物注册补齐无区块资格。旧票标签未扩张。Warium Frag 是客户端碎片，生产类在服务器 tick 第一行主动 discard；不应制造持续飞行或服务端回显，已列入 far_visible_exempt。抓钩必须像生产炮口一样绑定后发射；裸构造会在第二 tick 主动回收。动态僚机需先组装 Create 结构。
- 用户确认未知地形的优先级后，对确认未生成的列，虚拟弹用实际飞行内核立即推进，照常检测已加载方块、实体和 VS 船体。无地表样本继续飞，有样本后在穿越上界的位置只发视觉事件并清理；已存盘、正在保存、状态未知或有未知船体几何的区段仍需准确数据。
