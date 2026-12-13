# RPG-APS-FEEDBACK：RPG 命中反馈与 APS 弹药外观 / VMOD 恢复
- 执行：GPT（用户直接交办），workspace c4c02b9f52ff；登记时间：2026-12-13 15:06:35（UTC+8）。
- 独立审查：本任务 independent_review 会话；实现者不自填审查通过。
- 构建负责人：本会话尝试容器构建与专项验证；原机发行由现有构建流程完成。
- 基线：integrate-sead-dead-20261210 @ ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494。
- 源码分支：fix/rpg-aps-feedback-20261213；源码提交：25f5f03e5234583f89cbf8548b304e3bf744558b；合线前正常合并上游73bda2cc至4d6cb05c；PR #52已合，merge70a3ddefa27010c691df3cae38541c5ecab2214f。

## 1. 用户问题与本阶段交付
portable_rpg_item_2 命中无 APS / 爆反车辆看不到爆炸；命中爆反只掉装甲；APS 拦截反馈少。
APS 实际有弹但模型显示空仓；VMOD 保存 / 放置后又显示无弹。
本阶段修实际代码与必要回归，交付 GitHub 源码并报告构建 / 实机边界。

## 2. 已查经验与不变量
已查技术卡索引，命中 TK-001 船坞爆心、TK-010 胶附设备唯一库存及生命周期。
- RPG 沿现有真实碰撞 / 世界爆点入口，声音与粒子只用已确认的世界坐标；不重复换算。
- 保留 B2A §3.2a/r4：RPG / APS 效果不调用 level.explode、WeaponDestruction 写入口、ExplosionEvent 或额外载具 HP 通路。
- ERA 保留单次消耗与拦停；APS 保留敌我、概率、弹药 / FE、冷却、CIWS 收尾。
- APS 库存仍以 Items 为权威；不能根据外观造弹，不能绕过 VMOD 容器保存设置。
- Create / TAOV 装配体库存只有一个持有者；AI 租约失效须恢复真实玩家开关及弹药外观。

## 3. 施工范围
- effects 子任务：bread/rpg/BreadRpgTerminal、bread/hardkill/BreadApsEngage、必要纯视觉发送 helper。
- aps_state 子任务：BreadApsBlockEntity / BreadApsLauncherBlock / BreadApsContraptionDevice 的库存到外观刷新。
- 主会话：入口 / 依赖 / 资源核对、文档、集成、必要构建；独立子会话只审查。
- 本轮不调整 RPG 杀伤、APS 拦截能力或虚空装填规则。

## 4. 固定验收项
1. 普通命中、VS 车体命中、ERA 吸收、APS 拦截分别有可见 / 可听反馈；通常 RPG 射距不能被默认 32 格粒子分发截掉。
2. ERA 与 APS 反馈仅视觉 / 声音，不追加真实爆炸或载具 HP 伤害；每枚弹只收尾一次。
3. 地面、VS、Create / TAOV 上 APS 的 0 / 1 / 2 / 3 / 4 发外观与现有容量映射一致；开关 / 无电不妨碍库存恢复后的显示修正。
4. NBT 在 onLoad 之前或之后加载均恢复弹药显示；模拟 VMOD 保存再放置，Items / FE / 冷却保留，旧 NBT 仍可读。
5. 客户端更新包及渲染状态不被旧方块状态回写覆盖；保留 AI 虚拟外观、租约撤销与拆装唯一库存。
6. 新回归需在实际旧源上能失败；真实 MC / Forge API 局部编译与整包 reobfJar --offline 分开记录，不能用替身通过冒充游戏已验。
7. 推送前检查上游是否推进、保留其他会话改动，独立审查真实最终差异。

## 5. 当前证据
- 已验证当前远端源 blob，独立工作目录不改其他会话。
- BreadRpgTerminal 的 ERA 分支在 effects 之前返回；RPG / APS sendParticles 默认距离仅 32 格（将以 MC 1.20.1 字节码核实）。
- BreadApsBlockEntity.load 不要求刷新 rounds，关机 launcher 无 ticker；延迟载入 NBT 可能保持空外观。
- 真 RadarFeBuffer.setStored 不触发 dirty；既有 APS 测试 facade 曾触发 dirty，会掩盖本次顺序问题。
- VMOD 上游 SchematicActionsQueue 先 addAndRegisterBlockEntity 再 load；当前整合包版本另待核对，不把上游实现等同已验用户安装包。

## 6. 验证与发布
实现已完成，源码独立审查无阻断；保留全部第4段验收，源码结果与实机待验分别记录。

| 验收 | 源码 / 离线结论 | 仍待原机 |
|---|---|---|
| 1–2 命中与拦截反馈 | 768格世界视点粒子；声音沿原范围；ERA纯效果；APS单次收尾。效果80断言，旧源3个真实行为反例失败 | 实际联网、BSL / 雾 / 可见距离、玩家感受 |
| 3–5 库存和外观 | APS8场景198断言；旧源晚NBT反例失败；176状态映射/38模型引用存在；无库存制造 | 实际VMOD .vschem、VS / Create拆装、用户安装版本 |
| 6 编译 | 6生产类真实MC1.20.1/Forge47.2 API局部编译通过；独立原生包编码/解码10项通过 | 整包与原生依赖启动 |
| 7 交付 | PR #52已合；66个预期变更路径/6生产blob一致，无删除；合并完整树f50b35f0与独立审查候选完全相同 | 原机发行验收 |

真实构建命令 bash gradlew reobfJar --offline 已执行一次：wrapper下载Gradle8.1.1失败，Network is unreachable。未到reobf/seal，未生成新jar、未部署、未运行用户整合包。局部API编译使用已核实Forge声明补丁及明确的Create / 其他服务声明边界，台架使用引擎/容器/网络替身，不冒充实机。

## 7. 实际改动
6个生产文件：BreadCombatEffects（新增）、BreadRpgTerminal、BreadApsEngage、BreadApsBlockEntity、BreadApsLauncherBlock、BreadApsContraptionDevice。Registry ID、NBT键、协议与伤害数值不变。
- RPG和APS继续使用原有烟火/碎屑及声音资源，添加一枚短闪光；粒子接收范围768格覆盖现有约600格最大飞行距离，仍受客户端地形/雾/粒子预算影响。
- 新发送器先排除Forge/TAOV假玩家及无效网络连接，再解析世界视点；去掉该生产保护会重现空指针。
- 声音按实际世界视点投递，仍使用sound.getRange(volume)和原音量/音调。
- APS关闭时只处理一次待同步标记；干净100tick无读世界/无新包，模型由真实库存和既有AI租约共同决定。
- 存量蓝图若Items仍在，放置后按库存校正外观；若原蓝图未含库存（包括VMOD容器开关关闭），不从模型造弹，须重新保存实际装弹原车。

## 8. 证据与独立审查
目录 tools/ai/rpg_aps_feedback_20261213：aps、effects、api、asset-audit.json、build-attempt。独立会话复跑198+80，并核实原生包10项、Forge/VMOD载入顺序；最终报告已收入本目录independent/，含首次候选及同步上游后的远端复核。生产哈希全部与API编译、专项和审查版本一致。
后续原机检查：无防护/ERA/APS三种目标，近距/64/300/600格，步行与坐车；六种APS部分装填后关闭、VMOD保存/重放、射掉一发再保存、重进世界和companion拆装。

## 9. 合线回执
2026-12-13 15:24:20（UTC+8）收尾：原候选25f5f03e；施工期间整合线推进到73bda2cc，仅交接文件重叠，按正常双亲合并生成4d6cb05c，完整保留上游16路径（含履带、近卫坦克师、VMod原件和BlockEntity官方/SRG命名修复）。独立复审确认6生产blob不变、65源码/证据payload加交接共66路径无遗漏/无删除。PR #52合并70a3ddef，树f50b35f0aa9d70f841894a5b6de020ebb664ca92等于已审组合树，未重跑无关检查。
本任务源码施工占用释放；发行包、原机VMOD/VS/Create/光影/多人实机验收继续保留，未记PASS。用户运行包须由原机按现有发行流程reobf/seal并更换后重启；存量蓝图库存条件见第7段。
