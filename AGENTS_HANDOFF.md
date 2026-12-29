# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务
- 12-30 海猴 · guard-50 · integrate-flow-1228 在 flow1228 负责[原生主炮与座椅两期](docs/ai/tasks/2026-12-30-tank-system.md)、火控、视觉与音效。单实例验收后统一备份覆盖。
- [12-30 机载航炮](docs/ai/tasks/2026-12-30-cannon.md) · Codex · D:/CodexBuilds/cannon1230，feature/cannon-20mm-1230@d38eb74d8f3d 六档特效、三包 PCM。海猴 integrate-cannon-1230@903761f32e13 保留雨面，已装 50638AB9，269/269，已通知 guard-50。TK-017 通过，seat_cannon v4 双端同步。飞行与多人待验。
- 12-30 海猴 · guard-50 · integrate-flow-1228 · [战线四层遭遇](docs/ai/tasks/2026-12-30-encounters.md) 涉战役、瞄具只读接入与独立音效。功能 fa4c9a88b、1619b0c29 已离线验证，合入同轮航炮后推送，随坦克统包。
- 12-29 海猴 · guard-50 · integrate-flow-1228@e807c146aae7 光电重捕、离架轴向与短按 T 圆弧运镜。已装 integrate-haihou-orbit-1229@b3b656a677fb / C9CDA65A，254/254，未跑 TK-017。合包单独保留 a45cec35dffb 雨天试验，雨效待确认再回主线。
- 12-29 海猴 · rivers · investigate-wet-footprint-1229 · 湿面连续覆盖、顶面法线与草地亮度。用户指定跳过 TK-017，退出后备份并安装独立测试包，待原景确认再合线。
- guard-50 · [交接与待验](docs/ai/archive/2026-12-29-flow.md) 原机高帧、火箭双视角仍待实机。服务端由玩家同步。
- [12-29 海猴联机交界](docs/ai/tasks/2026-12-29-dh-seam.md) · integrate-flow-1228 已装 0199b1e5ce25 / A1B7F819，244/244。服端由玩家同步。

- 12-29 [VS2 机库遮雨](docs/ai/tasks/2026-12-29-shiprain.md) · integrate-shiprain-1229@1c708337f7c6 含 705e5f84dd8b，已推登记。客户端专项编译、姿态与离屏已过，实机舱室待验，交 guard-50 统包。
- **cm31229 · [近距离格斗导弹三型](docs/ai/tasks/2026-12-29-close3.md)**　Codex，D:/CodexBuilds/cm31229，海猴 integrate-optics-20261228@dc8f0f8f3eaa 含 e1206fa26b9d，88／主协议 390，251 包。初版 23 组通过，前翼后掠及薄尖已修，封装及单实例 TK-017 九图已复验。交 guard-50 统包，未覆盖。

- [12-27 至 12-29 各组交付与原待复验事项](docs/ai/archive/2026-12-30-flow-history.md)

## 最近 3 条结果

1. **短按 T 与光电末段** guard-50 · integrate-flow-1228 · b1474c424、6426aece2 合入 d03c3082c482，已推登记。海猴安装 9AA3EE46，250/250。旋翼 27 组、框内裁剪、飞行内核通过，游戏待复核。
2. **键位与旋翼** f33a26cd92b9 / 30061873，已被本轮替代。
3. **科技树** 17e05e2c090c / C27A4CEC，已合入。
