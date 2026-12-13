# N90M / Z90M 战斗接入验证索引

基线 `integrate-sead-dead-20261210@ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`。用户要求两个 AI 管理块入车体、结构化武器可射击、索敌玩家及玩家友军步兵、MG 8 秒/炮 5.5 秒、免电红石且每车终身四发 APS。本目录仅记录本轮证据。

## 生产结果

- N90M 原生 CBC 炮，Z90M 原生 heavy RCWS；主、副武器共享当前目标身份但各用原生弹丸、装填和安全检查。自动机炮保留射速。
- 副武器通过上一轮已合入的 Create/TAOV 结构桥取真实世界枪口，手动操纵让权。敌方坦克可攻击玩家阵营 FriendlySoldier；同侧仍受当前敌我和曲线友军保护。
- APS 发射器封闭弹仓、核心共享预算、战役持久预算三级只减不增；免电/免红石不再等于无限弹药。
- 生成中/失败锁、核心拆卸、卸载、时间回退与船号池复用有明确处理。

## 证据入口

| 范围 | 入口 | 验证边界 |
| --- | --- | --- |
| 两车蓝图与原件比对 | [blueprints](blueprints/README.md) / [独立蓝图检查](review/blueprint-review.json) | 原始 vschem 不改，四份 NBT 可确定重建；没有声称游戏装配 |
| 封闭 APS | [APS 检查](../nz90m_20261213/aps/README.md) | 完整生产类和真实 MC/Forge API；原生游戏拦截仍待验 |
| Guard 核心/副武器/API | [Guard 检查](../guards_combat_20261213/README.md) | 完整被测生产入口；外部运行时边界显式标出 |
| N90 主炮装填/让权 | [主炮专项](../guards_combat_20261213/cannon/README.md) | 15 完整生产类、335 断言；外部 CBC 炮口为明确边界 |
| 出生/回池/战役 | [独立 lifecycle 检查](lifecycle/README.md) / [原生 NBT](campaign/result.json) | 原生 Minecraft NBT 往返、完整生产分支；无真实世界实例运行 |
| APS/核心/战役联合扣弹 | [独立集成结果](review/aps-integration-result.json) | 23 完整生产类，7 场景/51 断言；引擎事件与装配边界独立 |
| 完整构建 | [wrapper 阻塞](build-evidence/reobf.log) | Network is unreachable；没有 reobf/seal/JAR/部署结论 |

## 原机验收

1. 更新并构建完整包后，在测试世界执行 `/radar_ai n90m spawn` 与 `/radar_ai z90m spawn`；等车落地，核对管理块在车体里及炮塔仍正确组成。
2. 用生存玩家和玩家友军步兵作目标；确认主炮和顶部武器站/HMG 索敌、发射并按射线保护同侧单位。创造/旁观应不被主动选中。
3. `/radar_ai n90m status` 或 `z90m status` 读取火控/APS；`combat off` 应停攻击而 APS 保持激活。
4. 不供电、不接红石连续发射来袭弹，确认总共四次成功拦截后不再防御；手动/容器/漏斗无法补回，拆装/重进世界/同战役单位远近切换不回满。
5. MG 打空后8秒、N90主炮每发5.5秒、Z90机炮空弹箱5.5秒。

旧车布局不会因资源替换自动搬块；重生成才能使用藏入车体的新布局。源码合线与本机换包是两件独立的完成项。
