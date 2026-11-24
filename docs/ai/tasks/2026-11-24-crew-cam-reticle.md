# CREW-CAM-R 炮手第三人称：战雷式双标记瞄准 + 视角怪现象

- 状态：进行中
- 来源：用户 11-24“继续深化成员系统的驾驶，目前视角诡异，那个和战雷差不多的瞄准环居然是只看玩家准星的，导致在第三人称下瞄准环只能趴在玩家头上”；整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 派单
- 执行：Claude Opus 5.5（session_01AcTM7PWoeDf9NSX9Viaqtx）；crew/* 原 owner CREW（session_01AcTM7PVjPjDZbNL42FkLrE）已告知
- 审查：整合会话指定
- 基线：integrate-20261014@b52c2eb3 ｜分支：fix/crew-cam-reticle
- 部署：本卡不部署
- 相关技术卡：TK-017（容器真游戏）、TK-004（船坞坐标换算）
- 不许碰：crew 协议语义（CrewGunPacket/CrewGunStatusPacket 字段不改）、Registry/NBT、第一人称炮镜与 SCOPE-M1 炮镜行为

## 1 目标
炮手第三人称照战雷：屏幕中心小准星 = 想打的点（镜头中心射线求世界点：方块/实体/他船，否则远点），炮塔向该点转；另画一个随炮管走的大圆环 = 炮管实际落点（真实炮管方向的预测落点投影回屏幕），两者重合才变绿。不再用玩家实体视线/准星。

## 2 已证事实（静态，b52c2eb3）
- 镜头：`CrewGunnerCam` 绕整车轨道（pivot=炮塔顶+1，距离 D，抬升 0.2D）。仅在 `THIRD_PERSON_BACK`、镜头实体=玩家、无 observer/feed 时接管（`CrewGunnerCam.wants`）。
- 控炮：`CrewGunView` tick 里 `thirdPerson()` 只看“非第一人称”，**不看 CrewGunnerCam 是否接管**（`CrewGunView.java:295`）。不接管时用的是原版/CAM-1 镜头：屏幕中心=原版第三人称准星，正好在玩家头顶，射线也从原版镜头出发 → 现象“趴在玩家头上”的一条路径。
- HUD：`CrewGunHud.third` 把**大环 + 四刻线固定在屏幕中心**，炮管落点只是 r=3 的小圈（`CrewGunHud.java:~190`）；没有枪实体（`gunEntity==null`）或落点未知时小圈也不画 → 玩家只看到一个跟准星走的大环 = “瞄准环只看玩家准星”。
- `send()`：第三人称没有 sightWorld/thirdAim 时退回玩家视角角度（`CrewGunView.java:451-458`）。

## 3 改法
- `CrewGunnerCam.canOwn(mc)`：接管条件（去掉对 `CrewGunView.thirdPerson()` 的依赖，前后两种第三人称都接）；`CrewGunView` 第三人称控炮 = 原条件 && `canOwn`。镜头不接管就不进第三人称控炮、不画战雷标记（回原版准星）。
- 想打的点：只在 `CrewGunnerCam.active()` 时用主镜头求（镜头就是我们的）；第一次接管前一刻用镜头视线方向（与玩家朝向同向，仅缺视差）。
- HUD：中心画小十字（固定）；大圆环 + 装填弧画在炮管落点（`CrewImpactMark` 预测落点；未知时沿真实炮管从炮口求命中方块/他船，否则远点）；屏幕距离 ≤ `CrewSightRules.MARK_ON_PX` 或服务器报已瞄好且装填 → 绿；落点在屏外 → 屏边箭头。纯规则 `CrewSightRules.markOn / markEdge` 进离线测试。
- 用户 11-24（经 CREW 转达）“准星过于复杂了，需要简洁到单线条”：中心 = 1 px 细圆（想打的点），本身即装填钟（已装填部分实色、其余半透明）；炮管落点 = 1 px 小圆（r=3，无中心点）；屏外 = 1 px 菱形；一种浅色 `0xE8FFE8`，就绪时更不透明；无描边/刻度/多圈；弹种数量小字无底框。
- CREW 约束：射线忽略本车/炮塔、远点回退保留；预测落点用炮膛弹真实弹道（eeaadb75）；服务端开火闸门不动；装填弧继续按上次用时估算，不加包。
- 不改协议、不改第一人称/炮镜。

## 4 验收（不许删改）
1. 离线：`python tools/ai/test_crew_rules.py` 全过；新增标记规则检查，至少一条在旧代码上失败（变异可杀）。
2. 容器真游戏（TK-017）：炮手座第三人称，前后对比截图：旧——中心大环在玩家头上方；新——中心小十字 + 炮管大环，转向后大环跟炮塔慢慢追上中心，重合变绿。日志 `CrewGunnerCam.active=true`、thirdAim 起点=镜头位置。
3. 第一人称炮镜/SCOPE-M1：代码路径未改（diff 只动 third/HUD third 分支）。
4. 实机（用户）：运行待验。

## 5 自检
- [ ] 已推送
- [ ] test_crew_rules 通过数
- [ ] 协议/存档/注册：未改
- [ ] 容器截图路径

## 6 结果
（待填）

## 7 视角怪现象（容器复现后填；拿不准的请用户确认）
- 待复现：跟随中心、本车遮挡、抖动、俯仰限位（-25°..+40°）、切座位跳变、驾驶座第三人称是否也要这套。
