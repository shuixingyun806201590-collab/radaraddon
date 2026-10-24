# S-25-O / O-25 游戏接入

- 执行：GPT，本会话用户直接要求实现；独立审查：未安排 / NOT_RUN，不能以自测代替。
- 构建：本会话本机构建候选包；整合与部署：遵循仓库整合线、Grok 4.6 部署约定，未覆盖运行包。
- 基线：origin/integrate-20261014@58bf2205；资产：origin/art/s25o-model-20261023@3ccb96b9。
- 实现分支：feat/s25o-integration-20261023；隔离目录 D:/5-s25o，不改 D:/5 其他会话文件。
- 范围：fleet 注册、发射/渲染、独立火箭实体/弹道、挂载 kind 48、HUD/三通道版本、资源导入和回归。

## 现实参考与游戏取值

[ARES / OSMP S-25-O](https://osmp.ngo/model/s-25-o/)：无制导航空高爆破片火箭，O-25 单管，420 mm 超口径弹头。
[GICHD 第三版图鉴](https://www.gichd.org/fileadmin/user_upload/Explosive_Ordnance_Guide_for_Ukraine__GICHD_-_Third_edition__v06_WEB.pdf)：参考全弹约385 kg、长3.76 m、弹体266 mm，接触/近炸引信。表内装药项可能混入战斗部总重，未把150 kg当成TNT装药。

以下均为游戏平衡数值，非现实武器复刻：出筒3.4格/tick，动力上限6.4格/tick，推力0.075格/tick²，燃烧50tick，重力0.0245格/tick²，空气速度保留0.9985，最大航程3000格/寿命900tick，保险12tick并沿用母船安全距离，爆炸强度12，下降至已加载地面约5格近炸、接触备用。
现有轻/中火箭上限4.6/5.2，旧火箭爆炸强度3；Kh-38为12、Kh-35U为18，故本弹更快更重但弱于大型反舰战斗部。强度不是伤害倍数或爆炸半径。

## 实现约束

- 追加枚举，不改变已有序号；独立 AbstractArrow 火箭，无雷达、激光、光电转向，保留载机惯性。
- 原始模型不单独重心归零；折叠载荷、空筒、飞行弹体共用挂载坐标；四尾翼出筒后展开。
- 合成 O-25 后装一枚 S-25-O；禁止普通裸挂架免费变出发射筒。发射成功才扣弹，空筒保留，可重新装填。
- 未知区块等待现有弹药票据，不穿过未加载地形；年龄/已飞距离/入水熄火持久化；终结使用统一去重爆炸链。
- 复用现有火箭尾焰/烟、航空爆炸/水下爆炸及伤害链，不新造贴图烟团。
- 主协议364 / EO8 / fleet15：新kind/枚举双端语义，客户端和服务器必须同包。

## 编译基线修复

首次 compileJava 暴露三处基线错误：AiCiwsBlockEntity 重复 @Override、RocketpodOps 对已知 Level 再做 instanceof Level、ArmSeeker 调用 Entity 不存在的 getRandom()。分别删重复注解、保留空检查取 Level、使用传入 ServerLevel 的随机源。单独记录，未重写相关功能。

## 验收（不得删除）

1. 创造/合成可得弹药和 O-25；装填1发，满筒不吞弹，发射失败不扣弹，打空后筒仍在，拆除/重载不复制弹药。
2. 四朝向/VS姿态挂载正确；出筒姿态和速度连续；尾翼展开，尾焰燃尽停止。
3. 无锁定可发射；已有雷达/光电目标不能令其转向；重力弹道、载机惯性、近炸/接触保险正常。
4. 未加载地形等待；存读档不复燃、不重复爆炸；母船不被出筒碰撞误炸。
5. HUD kind48、图标、资源无缺失；既有火箭/导弹不回归。
6. compileJava + reobfJar（含sealCores）通过；客户端/专服实机验收待执行，不以编译通过冒充。

## 结果

- compileJava 离线真实依赖编译通过（83条既有警告）；首次失败三处修复见上。
- test_s25o：生产弹道1883项断言，八个尾翼构件逐顶点匹配原始折叠姿态；模型/UV/法线/纹理/原点/掉落检查通过。
- test_new_fleet_weapons：111项通过；更新协议预期到364/8/15。
- test_fleet_models：生产弹仓179915项断言及16原贴图/8旧发射架资源检查通过。
- test_fleet_flight：已有制导弹种回归通过；无制导S25O不参与雷达制导命中断言，由独立真实弹道测试覆盖。
- test_fleet_runtime / test_fleet_structure / test_fleet_catalog 未通过：旧测试桩遗漏现有SamCatalog、KH35U/KH32/VIKHR以及水雷 DsQueuedWeapon/MineRailVisualState 等依赖，不是实际Gradle编译失败；未删断言或以此宣称通过。
- 实机项目均 NOT_RUN；独立审查 NOT_RUN。完整 reobfJar --offline + sealCores 通过；未覆盖运行整合包。

### 构建交付

- 代码提交 e9192c21；GitHub 草稿 PR #7（目标 integrate-20261014），独立审查待执行。
- 候选包：D:/5-s25o/build/libs/early-warning-0.1.1.jar；沿用该整合基线版本，没有覆盖当前运行包或降级其版本。
- SHA256：`8bb80f3d69e7c60808f815d37bcc28ab24240f1b07945fa088127ca512a4c832`；大小 64906022 字节。
- 包内 build.properties 对应 e9192c21 / dirty=false；三份 seal 数据存在、核心 Work 类不在发行包，新火箭实体与三个模型/纹理均已核对。
- workspace check 未通过：基线 AGENTS_HANDOFF.md 6177/6144、工作经验/INDEX.md 6172/6144 已超预算；本任务未改这两文件。
- 后续从整合线合入并由既定部署者构建当前版本，客户端/服务器同包；按上列场景实测。
