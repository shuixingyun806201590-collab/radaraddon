# AI 导弹提前引爆、打不伤玩家载具：近炸测到 VS 船的世界 AABB

- 状态：已修（MF-1），源码契约过；游戏内待验
- 适用范围：`guidance/ir/IrSeekerFlight`（AI 红外弹）、`campaign/CampaignCombat`（战役 R-37M/防空弹）、`ai/tac/TacPilot`（雷达弹照射）；2026-10-25
- 检索词：`提前引爆` `近炸` `fuseRadius` `pass` `worldBounds` `SHIP_FUSE` `segmentToBox` `illuminated` `searchInflate`
- 来源：用户 10-25 “ai的导弹总是提前引爆 导致伤害不了玩家载具”

## 事实与根因
1. 红外弹（Tac / 王牌 / 直升机 / 旧战斗机共用）对船测的是 `VsPhysics.worldBounds`（世界 AABB，转向/横滚的船大半是空气），且“掠过”规则在 AABB 外 3×5=15 格内、距离一变大就炸 → 爆点离船块十几格，HE16 够不着。
2. 战役弹：进入 AABB 外 6 格的壳就在壳上起爆，威力 5–10 → 基本无伤。`test_campaign_threat_hud` 还锁着 6 格（仍保留作“进入判定”）。
3. TacPilot 的雷达弹从不被照射 → `AamSeekerLogic` 惯性飞、瞄点抖 18–58 格，末段过靶或燃尽自毁。

## 修复
- `vs2/ShipHullRange`：从某点沿“指向船心”找第一块真实碰撞体素。
- 红外：直接体素接触；否则真实船体距离 ≤ 引信半径才炸；“掠过”只在离船块 ≤1.6 倍半径后才算，并在最近点起爆（`minAt` 随导引头状态持久化）。人/战役虚拟单位仍用原规则。
- 战役：进入 6 格壳后要求真实船体在 6 格内（体素射线 / 船心方向），爆点贴船外 0.5 格；够不着就继续飞。
- TacPilot：发射雷达弹后 40 s 内对目标发 TRACK 照射（玩家 RWR 也会报锁定）。

## 验证
`python tools/ai/test_ai_missile_fuze.py`（`--old` 应失败）；游戏内被 AI 红外/雷达弹、战役 S-400/PAC/R-37M 打，爆点在船上且掉耐久。
