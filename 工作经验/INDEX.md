# 修复经验索引

历史≠已修；[模板](../docs/ai/templates/lesson.md)、[技术卡](tech/INDEX.md)。

## 高频定位
- 战役身份/增援/回收 → [收据](lessons/campaign-identity.md)；岸舰/RWR → [链路](lessons/campaign-asm-chain.md)。
- `阵面朝向 收放卡住 BB动画 倾斜拼接 紫黑缺材质` → [可动阵面](lessons/fixed-array-modeling.md)；游戏待验。
- `ECS 天线 余迹` → [观测授权](lessons/ecs-observation-authority.md)。
- `实物弹药 实扣伤害 断链补位 无挂架投弹 假发射 跨世界武备` → [R2武器事实](lessons/ds-weapon-facts.md)；生产替身回归通过，整层/游戏待验。
- `远距尾烟 硬色带 余烟` → [尾烟柔边](lessons/missile-far-trail.md)。
- `模型透明/缺面 负缩放 悬盖 开翼 挂架 多方块 红石不发射 锁定坠地 垂发不转弯 翻转 黑影` → [模型渲染与占位](lessons/fleet-model-rendering.md)；替身过，游戏待验。
- `半球坑 480 限额 船心补炸 穿甲方洞 核爆拉块 接触存档` → [破坏边界](lessons/weapon-destruction.md)；PvP打船没坑→[绝对半径](lessons/absolute-destruction-radius.md)；重弹接入→[卡](../docs/ai/tasks/2026-10-25-heavy-bombs-ingame.md)
- `光电卡手 假锁 解锁误发 无人机横滚 串弹` → [光电观测与发射边界](lessons/eo-observation-authority.md)；替身回归，实机待验。
- `导弹过靶 AGM回追 关车悬停` → [气动能量](lessons/missile-aero-energy.md)。
- `工坊 上传 下载串包 付费重放 dsDeploy 船坞坐标 假发射` → [部署与传输](lessons/ds-workbench-deployment.md)；已修生产接缝，V2缺口仍未放行。
- `工坊 保存重试 CAS 旧草稿覆盖 hullHash 半资产` → [工坊保存事务](lessons/ds-workbench-transactions.md)；10-13故障注入已验，游戏未验。
- `虚拟IR丢跟踪 模块点火延迟 无尾烟 反复装配 powered` → [实体早退适配审查](lessons/munition-adapter-audit.md)；替身已验，实机待验。
- `失锁旧方向 哑弹继续飞 动态配置 穿透重复 船几何` → [寻的与接触事件](lessons/munition-guidance-contact.md)；核心替身已验，实机待验。
- `KH38 巡航弹 穿船 碰炸不炸 AABB穿越` → [船体接触引信](lessons/hull-contact-fuze.md)；契约过，实机待验。
- `spark CC广播` → [服务端性能](lessons/server-perf-patches.md)；`vsphys 重启掉静态船` → [vsphys](lessons/vsphys-static-ownership.md)；`静态壳 传送朝向` → [静态壳](lessons/campaign-shell.md)；`Create 幽灵转速` → [传动](lessons/create-kinetics-guard.md)。实机待验。
- `No chunk exists WorldGenRegion pfm 家具 BasicTableBlock 区块生成炸服` → [PFM生成期邻读](lessons/pfm-worldgen-neighbor-read.md)；编译过，专服待验。
- `滑翔定速 舵角存档 预测过期 未知高度 封存测试` → [控制与预测边界](lessons/munition-control-prediction.md)；G2核心/替身已验，滑翔弹实机未验。
- `逻辑弹 重复UUID 存档复活 代次 区块就绪 弹轴` → [逻辑弹药边界](lessons/munition-runtime.md)；10-12替身回归，游戏待验。
- `EVENT 169 租约全表扫描 等待永不过期 owns kind3` → [EVENT一票与等待过期](lessons/munition-event-leases.md)；替身已验，G1/G2 运行待验。
- `远距停飞 近似1835 等待1937 前探票 船坞缺块` → [远距续飞与租约](lessons/munition-farflight.md)；10-12替身回归，实机待验。
- `虚拟弹无特效 烟预算超限 高度任务代次 ID冲突` → [特效与高度任务](lessons/munition-fx-height.md)；10-12替身回归，游戏待验。
- `CNF NoClassDefFoundError FakeLevel getBlockEntity Already building Tesselator` → [运行边界](lessons/runtime-boundaries.md)。
- `CBC TAOV 炮弹消失 鱼雷 船坞 pin discard` → [飞行弹坐标](lessons/projectile-shipyard.md)。
- `GPS 火控只剩地图 scissor depth GUI` → [界面状态泄漏](lessons/gui-state.md)。
- `所有船消失 industry dropShips claim 维度` → [跨维度删船](lessons/ship-dimension.md)。
- `ordinance_missile kind5 CORE ord_fuel` → 模块弹压测（未入树）；salvo 须盖 HE+油。
- `xgetl 烟雾弹 邻船 蓝图方块` → 导弹船认船（未入树）；只认本船 schematic BE。
- `VarInt too big 锁定掉线 256 registerMessage 协议` → [网络容量](lessons/network-capacity.md)；2026-10-13 末包已迁出，实机未验。
- `DsNdjson debug-7be50b D:/5 主线程同步日志` → [发行热路径禁止写死盘符](lessons/sync-debug-log.md)；调用已删，kind3/滑翔弹运行待验。
- `log刷屏 VMod Copycats 蓝图预览 AssertionError` → 当前待修记录在 [项目待验任务](../docs/ai/tasks/2026-10-12-stability-followup.md)，尚不写成已验证修复经验。

- `机载雷达自锁 锁到自己 附属船 襟翼 AESA看不到 750m 处理增益 近距串台 邻机HUD` → [本机机体与机载探测距离](lessons/airborne-own-airframe.md)；2026-10-25 真实内核替身通过，游戏待验。
- `激光挂架 无BE 离轴 MITL 白屏 镜头位置 热像 大块体素` → [光电实测/热像表面](lessons/eo-field-thermal.md)；GPU/生产类回归通过，游戏画面待验。

## 旧笔记

[历史经验入口](legacy-index.md)：世界tick、火控、飞行弹、远距加固与旧交接；仅按需追溯。

## 维护
- 未验假设留任务卡；保留反例、失败记录与版本，编译不等于运行验证。
- 普适重要约束放 AGENTS；经验 ≤3 KiB、索引 ≤6 KiB；归档保留证据与复发判据。
- `吊舱手感 甩鼠标丢输入 跟踪跳动 视场跟玩家FOV 热像剪纸` → [吊舱手感](lessons/eo-tgp-feel.md)；纯函数过，游戏待验。
- `吊舱稳像 准星漂 狂按F 丢锁 天顶天底狂转` → [吊舱稳像/跟踪/过顶](lessons/eo-gimbal-stab-track.md)；2026-10-14 纯函数/生产类替身通过，游戏待验。
- [导弹打船不破坏方块（船坞坐标爆心）；薄 copycat 外壳不破](lessons/destruction-ship-coords.md)
- 舰载模型落地/整合缺类 → [接入](lessons/naval-model-integration.md)、[目录](lessons/fleet-catalog-runtime.md)、[水雷轨道与旋翼](lessons/fleet-visual-rework.md)。

- `AcmPromotion 跨代高分 红方不开火 同拍抢先` → [配对晋级](lessons/acm-promotion-validation.md)；回归通过，实机待验。
- Krunch：[计数](tech/TK-ACM-native-lifetime.md) / [排队快照](lessons/vs-krunch-voxel-remove.md)，运行待验。
- 常规冲击环/水雾/纯展示 → [接线与介质](lessons/conventional-shockwave.md)。
