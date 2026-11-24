# 历史经验入口

## 旧笔记（按章节选读，环境/流程信息可能过期）
- [世界tick与飞行弹](世界tick与飞行弹.md)：剖面区别、注油机、武器日志。
- [机载FCR-世界图-性能与GUI](机载FCR-世界图-性能与GUI.md)：雷达 tick、GUI、工业维。
- [远火箭弹道与激光制导](远火箭弹道与激光制导.md)：高抛、出膛速度、激光/IFF、体素命中。
- [远距加固会话](远距加固会话.md)：类加载、扫描、坐标、历史事故。
- 旧交接完整备份：`docs/ai/archive/2026-10-12-workflow/AGENTS_HANDOFF.md`，只按符号搜索；部署/协作规则以根入口为准。

## 未入树笔记（10-25 自索引移入）
- `ordinance_missile kind5 CORE ord_fuel` → 模块弹压测（未入树）；salvo 须盖 HE+油。
- `xgetl 烟雾弹 邻船 蓝图方块` → 导弹船认船（未入树）；只认本船 schematic BE。
- `DsNdjson debug-7be50b D:/5 主线程同步日志` → [发行热路径禁止写死盘符](lessons/sync-debug-log.md)；调用已删，kind3/滑翔弹运行待验。
- `GPS 火控只剩地图 scissor depth GUI` → [界面状态泄漏](lessons/gui-state.md)。（10-26 自索引移入）
- 舰载模型落地/整合缺类 → [接入](lessons/naval-model-integration.md)、[目录](lessons/fleet-catalog-runtime.md)、[水雷轨道与旋翼](lessons/fleet-visual-rework.md)。（10-26 自索引移入）
- `副本刷物品` → [剥物品](lessons/shipyard-copy-strip.md)。（10-28 自索引移入，索引超预算）
- `KH38 巡航弹 穿船 碰炸不炸 AABB穿越` → [船体接触引信](lessons/hull-contact-fuze.md)。（10-28 自索引移入，索引超预算）
- `旋翼别人看不转 扬尘不一致` → [旋翼同步](lessons/rotor-sync.md)；待验。（10-29 自索引移入，索引超预算）
- `AI打自己人` → [互射](lessons/ai-friendly-fire.md)。（10-29 自索引移入，索引超预算）
- `武器栏合并 舰空绑垂发 rackKind` → [自有kind](lessons/fleet-rack-kinds.md)；待验。（10-29 自索引移入，索引超预算）
- `pfm No chunk exists` → [PFM邻读](lessons/pfm-worldgen-neighbor-read.md)。（10-26 自索引移入）
- `CNF NoClassDefFoundError FakeLevel getBlockEntity Already building Tesselator` → [运行边界](lessons/runtime-boundaries.md)；`错配BE KH38崩` → [换块](lessons/contraption-be-mismatch.md)。（10-26 自索引移入）
- `log刷屏 VMod Copycats 蓝图预览 AssertionError` → [待修记录](../docs/ai/tasks/2026-10-12-stability-followup.md)；未验。（10-26 自索引移入）
- 常规冲击环/水雾/纯展示 → [接线与介质](lessons/conventional-shockwave.md)（10-26 自索引移入）。
- `吊舱稳像 准星漂 狂按F 丢锁 天顶天底狂转` → [吊舱稳像/跟踪/过顶](lessons/eo-gimbal-stab-track.md)；替身过，游戏待验。（10-26 自索引移入）
- `AcmPromotion 跨代高分 红方不开火 同拍抢先` → [配对晋级](lessons/acm-promotion-validation.md)；回归过，实机待验。（10-26 自索引移入）
- `激光挂架 无BE 离轴 MITL 白屏 镜头位置 热像 大块体素` → [光电实测/热像表面](lessons/eo-field-thermal.md)；画面待验。
- `排雷索 长索去重` → [UR77](lessons/ur77-line-charge.md)
- `站在实体上 登机梯 PartEntity 飞行踢出` → [可站立实体](lessons/standable-entity-parts.md)
- `getPartEntities dragonParts 全局部件表 getEntities 卡顿` → [登机梯部件索引](lessons/ladder-part-index.md)
- `对地机编队 僚机 集结 SEPARATE抖` → [编队](lessons/ga-formation.md)；`舰船 侧舷 舵机pivot 舰队 寻路` → [舰船AI](lessons/ship-ai.md)/[寻路](lessons/ship-nav.md)（10-27 自索引移入）
- `工坊 保存重试 CAS 旧草稿覆盖 hullHash 半资产` → [工坊保存事务](lessons/ds-workbench-transactions.md)；故障注入过，游戏未验。（10-28 自索引移入）
- `AI弹早爆` → [AI近炸](lessons/ai-missile-fuze-hull.md)；`AI近距不开炮` → [机炮](lessons/ai-close-guns.md)；`红外弹弱` → [红外](lessons/ir-aam-weak.md)（10-27 自索引移入）
- `远距尾烟 硬色带 余烟`→[尾烟柔边](lessons/missile-far-trail.md)（2026-11-02 自索引移来）
- `旋翼别人看不转 扬尘不一致`→[旋翼同步](lessons/rotor-sync.md)（11-05 自索引移入，AGGR-1 腾预算）
- `远距停飞 前探票 船坞缺块`→[远距](lessons/munition-farflight.md)（11-06 自索引移入，OBS-07 腾预算）
- [AI 舵面补装重复刷出](lessons/ai-flap-contraption-leak.md)：按位置判断存在失效，每 10 秒补一整套；改为按数量判断，并加去重和上限。
- `攻城坦克 建好就删 ground_ai 0`→[攻城坦克建删循环](lessons/siege-tank-rebuild-loop.md)（11-09 整合挂入；索引已满）
- `守城坦克 不动 建不出 铁轨 住宅区 节点重建 停火`→[守城坦克全线审查](lessons/siege-defenders-town.md)（11-12；索引已满）
- `CONSTRUCT Flak Shadow level`→[CBC父类字段](lessons/cbc-flak-parent-shadow.md)（11-09 自索引移入，BSL 合线腾预算）

## 自索引移入（11-18，预算）
- `机载雷达自锁 附属船 AESA 串台 ANT 光栅`→[本机](lessons/airborne-own-airframe.md)/[AR-ANT](lessons/airborne-ant-crosstalk.md)/[AR-1](lessons/airborne-radar-raster.md)
- [回放/模型/交战/天空](lessons/replay-quality.md)/[补录](lessons/replay-server-feed.md)/[服录](lessons/replay-server-record.md)/[跟弹](lessons/observer-weapon-cam.md) · [GPS补绘](lessons/gps-shared-atlas.md)；[帧序](lessons/vs-render-frame-timing.md)/[音爆/BSL](lessons/sonic-boom-game-scale.md)/[光影落点](lessons/shader-pack-draw-landing.md)；隐形/F3+A→[VSR-1](lessons/vs-ship-render-heal.md)
- `阵面朝向 收放卡住 BB动画 倾斜拼接 紫黑缺材质`→[阵面](lessons/fixed-array-modeling.md)
- `缺面 负缩放 开翼 挂架 红石 垂发 翻转 黑影`→[占位](lessons/fleet-model-rendering.md)；[贴图闪](lessons/zfight.md)；`透缝 孤立灰板 省面`→[封闭](lessons/block-model-closed-hull.md)；`操作台走线 3D部件`→[A3](lessons/console-3d-backwire.md)

- `Create SRG remap final IBE`→[构建入口](lessons/create-srg-render-build.md)；`多级转台 出盒`→[复审](lessons/tel-nest-review.md)
- `ECS 天线 余迹`→[观测授权](lessons/ecs-observation-authority.md)/[ECS-2](lessons/ecs2-reset.md)；`友弹被拦 电台`→[IFF](lessons/iff1.md)/[台](lessons/radio-net.md)

- `实物弹药 实扣 断链 挂架 假发射 跨世界`→[R2武器](lessons/ds-weapon-facts.md)
- `BER 黑色多边形 手消失 旧缓冲`→[现取缓冲](lessons/ber-stale-vertex-consumer.md)
- `缺面 负缩放 开翼 挂架 红石 垂发 翻转 黑影`→[占位](lessons/fleet-model-rendering.md)；[贴图闪](lessons/zfight.md)；`透缝 孤立灰板 省面`→[封闭](lessons/block-model-closed-hull.md)；`操作台走线 3D部件`→[A3](lessons/console-3d-backwire.md)
- `半球坑 480 限额 船心补炸 穿甲方洞 核爆拉块 接触存档`→[破坏](lessons/weapon-destruction.md)；PvP船没坑→[绝对R](lessons/absolute-destruction-radius.md)；重弹→[卡](../docs/ai/tasks/2026-10-25-heavy-bombs-ingame.md)/[UMPK](lessons/fab-umpk-glide.md)/[原创](lessons/art-bombs.md)/[六发舱缺面](lessons/kg-model-fit.md)；`5分钟才坏 卡死 rays=128`→[调度](lessons/destruction-queue-latency.md)/[防空](lessons/aadmg.md)/[射线](lessons/blast-rays.md)
- `打船不破坏 低伤害 船坞坐标 copycat 到达不炸 空空打地`→[坐标](lessons/destruction-ship-coords.md)/[船](lessons/vs-weapon-damage.md)/[AAM](lessons/aam-arm.md)/[闸](lessons/terminal-cancel.md)/[舰](lessons/own-ship-guard.md)/[失导](lessons/sam-blind-radar-sync.md)
