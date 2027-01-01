# 飞行、武器与作战

[返回修复经验索引](INDEX.md)

- [活动载具、阵地与整备边界](lessons/2026-12-30-event-flow.md)
- [连射确认归属、友军误杀、地空命中音与残骸循环](lessons/2026-12-30-hit-feedback.md)
- [弹射分离后的救生伞与跳跃键](lessons/2027-01-01-ejection-reserve.md)
- [原生航空器战损、续跟与运输机耐久](lessons/2027-01-01-native-airframes.md)
- [飞控战损计量和接管](lessons/2026-12-30-flight-damage.md)
- [守军出车、空投回执与甲板目标](lessons/2026-12-30-siege-lift.md)
- [光影履带、攻城圆环、热表面与客户端回调](lessons/2026-12-30-combat-hotspots.md)
- [专服伴随件 ClassValue 重试与 RuntimeDistCleaner](lessons/2026-12-30-companion-cache.md)

## 机载雷达、光电与飞行控制

- [12-30 战术活动平台](lessons/2026-12-30-event-platform.md) 蓝图清空、装备隔离、队伍恢复、整备与实机验收。
- [12-30 飞行座椅与航弹声音](lessons/2026-12-30-whistle.md) 四档录音、来袭变调、交接和停止。
- [12-30 气流俯冲啸叫器](lessons/2026-12-30-dive-siren.md) 船体气流、同船合声、掠过误播、循环续播与双机离线试听。

- [座舱玻璃、晚绘深度、同船多桨与高速弹道](lessons/2026-12-30-cannon-canopy.md)

- [航炮远景截停、冷查询额度、曳光拐点与 DH 采样验收](lessons/2026-12-30-cannon-far.md)

- [机炮减面、接触回声与船载红石](lessons/2026-12-30-cannon-contact.md)

- [吊舱点射与着弹反馈验收](lessons/2026-12-30-sight-charge.md)

- [机腹武器站随动与短 T 验收](lessons/2026-12-30-belly-turret.md)

- [航炮日夜整帧验收、映射与独立音频采集](lessons/2026-12-30-cannon-vfx.md)
- [补充包启动时找不到挂架微调方法，登录数据与半像素兼容](lessons/2026-12-30-cannon-shift-compat.md)
- [航炮缺列推进、跨区命中与末刻引信](lessons/2026-12-30-cannon-flight.md)
- [航炮弹链方向、弧形滑槽入仓与跨格右键](lessons/2026-12-30-cannon-feed.md)

- [电台出击、油弹结算和战损](lessons/2026-12-28-radio-air.md)
- [海上 FOB、登陆、编制与极速测试](lessons/2026-12-28-sea-support.md)
- `换弹沿用捕获 挂架视锥 基础热源 机载红外分档 前翼后掠方向` → [机载红外判定和换弹](lessons/close3-1229.md)

- `B跟飞叠影 T高倍地稳 火箭落点 LOCK计数 断节尾烟`→[观瞄与弹效](lessons/optics-flight-fx-1228.md)
- [rseji 跟随时哑火、禁火预瞄、挂架结算和返航](lessons/2026-12-28-heli-rts.md)

- `机载雷达 近处消失 拉远出现 雷达屏中心点不中 黄框没出现 红外圈一直捕获中 临近雷达串图 高速 NONE S0 红外探针 空中分类未通过 TAOV默认船舶 1200m 雷达贴脸 丢失后 SLV`→[近距离航迹显示](lessons/airborne-close-contact-display.md)
- `超速飞机 X 预热圈停在原地 挂架数据中断回中`→[机载预热圈逐帧投影](lessons/aam-warmup-render-pose.md)
- `AESA漏点 干扰框冻结 TWS窄窗 ESM续龄 PPI点不中 型号/量程/候选扩展`→[机载观测](lessons/airborne-observation-hud.md)
- `机载HUD重复读数 REJ丢目标 告警 地空大小筛选 僚机分类副本 误归因普通卡顿`→[HUD开销归因](lessons/airborne-hud-cost-attribution.md)
- `光电 运镜 三圈 飞控 L/F`→[光电](lessons/eo-observation-authority.md)、[T 机位左右、光点投弹与响应](lessons/flight-photo-optics.md)
- `F15 控制学 seatblock 乘员漂移 高速弹射 换座 EscapeRide 弃机 CrashRide 通用固定翼 俯仰反向 油门超调 高速翻摆 隐式气动阻尼`→[实飞校准](lessons/f15-controlcraft-native-flight.md)
- [头盔 HUD C 飞控读数与雷达重叠](lessons/helmet-hud-c.md)

## 挂架、导弹与命中判定

- [道路取高与导弹旁观](lessons/2026-12-28-road-flight.md) · CampaignRoadLevelTerrain、RoadColumnGate、MunitionSyncPolicy、lerpTo、跳格
- `主动中距 83/87 alternate 旧半主动标签 具体架号 开机距离` → [中距弹分流与验图](lessons/2026-12-29-aam-med.md)

- `雷达弹擦过玩家VS 红外命中 无anchor 同目标重捕 snap空停扫 radar-flight 分频hold 连续舵令 control_exit`→[雷达船体近炸与重捕](lessons/radar-player-vs-fuze-reacquire.md)
- `静态船回调 超时丢命中 靶墙干扰`→[原生接触结果](lessons/native-contact-publication.md)
- `HUD干扰弹 四联挂架分组 旋风APU6首发丢架/不跟光点`→[挂架发射与分组](lessons/hud-rack-live-ammo.md)
- `导弹过靶 AGM回追 关车悬停`→[气动](lessons/missile-aero-energy.md)；`弹入海`→[海面](lessons/fleet-sea-level.md)；`目标点-64 抢锁`→[ONX](lessons/onx-target-point.md)
- 红外/AI/乘员→[排错](lessons/ir-ai-vehicle-capture.md)
- `固定VS CAPT后打不中 擦过绕圈 目标点随弹偏移 离架MEMORY 无引擎热 旧船位 AamOrient反号 挂架锁太阳 2度60tick太阳延迟`→[红外发射接续](lessons/ir-rack-flight-handoff.md)
- `虚拟IR丢跟踪 模块点火延迟 无尾烟 反复装配 powered`→[适配](lessons/munition-adapter-audit.md)
- `失锁旧方向 哑弹继续飞 动态配置 穿透重复 船几何`→[寻的接触](lessons/munition-guidance-contact.md)
- `滑翔定速 舵角存档 预测过期 未知高度 封存测试`→[控制预测](lessons/munition-control-prediction.md)
- `逻辑弹 UUID 区块 弹轴 舰速 座椅 尖啸 音爆 拖尾`→[逻辑弹](lessons/munition-runtime.md)、[越区与声音](lessons/hse-flight-presentation.md)、[高速弹平滑](lessons/flight-stamped-poses.md)
- `EVENT 169 租约全表扫描 等待永不过期 owns kind3`→[EVENT](lessons/munition-event-leases.md)；替身过G1/G2
- `虚拟弹/扫射特效 烟预算 高度代次 ID冲突`→[特效高度](lessons/munition-fx-height.md)
- `机炮吊舱 开一炮卡一下 CBC穿甲高爆`→[吊舱弹](lessons/gun-pod-cbc.md)
- `CBC TAOV 炮弹消失 鱼雷 船坞 pin discard`→[弹坐标](lessons/projectile-shipyard.md)；`炮射哑弹`→[碰炸](lessons/hull-contact-fuze.md)；`巨炮没坑多方块`→[重置](lessons/naval-gun-reset.md)；`舰船AI核心 敌我 炮塔`→[SH-3](lessons/ship-ai-player-core.md)/`浮力`→[SH-4](lessons/ship-ai-buoyancy.md)
- `武器栏合并 舰空绑垂发 rackKind 复合挂架新弹 冷离架`→[自有kind](lessons/fleet-rack-kinds.md)；`四联装 构件库存 局部坐标 扣弹同步`→[四联装](lessons/quad-moving-inventory.md)

## 地面载具与步兵

- [步兵跨区唤醒、街面落位与行军绕障](lessons/2026-12-30-infantry-wake.md)

- `GroundTacGun.ammo IFV8 遥测空指针` → [车辆状态崩溃](lessons/ground-telemetry-null.md)
- [履带预览时钟](lessons/track-preview-clock.md)
- `RPG 穿墙 穿船 首tick 枪口 12格` → [碰撞](lessons/rpg-collision.md)
- `N90M Z90M 管理块 炮塔胶 只转炮管 创造模式不打步兵 玩家VS载具 APS四发 装填` → [近卫坦克火控](lessons/guard-tank-combat.md)；`击毁回正 车尾四块 炮塔爆反 殉爆 弹塔 RPG断履带` → [接续与损伤](lessons/guard-tank-damage.md)
- `RPG打中无特效 爆反只消失 APS有弹空模型 VMOD蓝图`→[命中反馈与弹药外观恢复](lessons/rpg-aps-feedback.md)；源码/台架/API已验，实机待验
- [TAOV 蓝图错位](lessons/taov-palette.md)
- `本车在途 回收串弹 同弹观察仍线控`→[来源与视角](lessons/2026-12-02-crew-roster.md)
- `伞兵没门 运输机半砖`→[蓝图门](lessons/para-blueprint-floor-door.md)
- `摩托化 火炮 HE 全服名额 原生炮弹 卸载/维度交接` → [支援生命周期](lessons/motor-artillery-lifetime.md)；源码/台架/API已验，原机待验。

## 战役、电台与 AI

- [战线物理预算、节点编号与波次时间](lessons/2026-12-30-front-encounters.md)

- [电台兵牌方框、菱形越界与无呼号标签](lessons/2026-12-29-radio-ui.md)

- [战役雷达持续照射、电子对抗与友军过滤](lessons/2026-12-28-sam-iff.md)

- 电台工厂旧单、出货口换块、真实弹药入库、旧址解绑、战略库重试、武直挂载与前线收货见 [旧订单交付与端口绑定](lessons/2026-12-28-factory-orders.md)。

- [第七频道后方日报、战果去重与旧报还原](lessons/2026-12-27-rear-daily.md)

- `TAOV假驾驶员 多AI FPS 客户端遍历 seenBy`→[假驾驶员客户端工作裁剪](lessons/ai-fake-player-client-work.md)
- `召唤AI 天气channel空指针 FakePlayer`→[假玩家发包保护](lessons/weather-fake-player-channel.md)
- [战壕接驳与损毁](lessons/front-sites.md) · 战役身份/增援/回收→[领奖](lessons/campaign-identity.md)；`支线战区炸不掉`→[战区开关](lessons/campaign-zone-strike-off.md)；`TAOV删战役机 一船两单位`→[互不删](lessons/taov-campaign-separation.md)/[船主](lessons/campaign-hull-owner.md)；`工业维`→[维度](lessons/campaign-dimension.md)；`核弹锁节点、核爆灰区、重武器与防毒面具`→[3小时](lessons/campaign-nuke-lock.md)；岸舰RWR→[链路](lessons/campaign-asm-chain.md)；`来袭`→[CZ3](lessons/cz3-herald.md)
- `工坊 上传 下载串包 付费重放 dsDeploy 船坞坐标 假发射`→[部署](lessons/ds-workbench-deployment.md)；V2未放行
- `jh17/直升机/串台/战区机拉开距离`→[瞄准](lessons/ga-aim.md)/[直升机](lessons/heli-aim.md)/[RTS 双图/编制/心理/搜楼换窗/快移](lessons/radio-squads.md)/[接送与进近卡停](lessons/heli-flight.md)/[逼近](lessons/aggr1.md)

## 操控与机械肢

- [S50 挂墙四足承重仍滑移、倒挂恢复与动态复验](lessons/s50-grip-1228.md)

- [转桨、超载与弹射崩溃](lessons/seat-heli.md)
- [跨城、转向、测试车身份与旧残骸](lessons/region-march.md)
- [VSafe 施力计时冲突](lessons/vs-inducer-vsafe.md)
- [腿型轮廓、步态直操、VS 预览、按键冲突、多人分工和四节以上关节](lessons/limb-studio.md)
- [斜装四足、触手滑移、S50 装配、尾爪卡槽、跳杀及仿生步兵](lessons/limb-bio.md)
- [机械肢存档、跑跳、自动攻击、街区跨障与驾驶松键](lessons/limb-drive.md)
- [触手反馈、悬吊、VS 抓取、铰链限位与移动俯瞄、光矛轴线与扫掠、光矛末段](lessons/limb-claw.md)
