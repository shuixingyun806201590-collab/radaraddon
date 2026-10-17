# ACM 训练：随机人数、合作击杀、冠军互打

- 状态：runtime-pending
- owner：Grok / 本会话；构建负责人：Grok；reviewer：待他人
- 基线：`D:/5-deploy` `integrate-20261014`（实现树）；游戏交付 `reobfJar --offline`
- 文件范围：`ai/acm/train/*`、`bench/BenchRoundPlan|Scenario|Runner|Tally|Inline`、`AcmCommands`、训练单测。不改协议/NBT/Registry。

## 目标与验收
- 每局像距离一样再抽 1v1/2v2/3v3；`train start` 默认 mix。旧存档无 `modeMix` 仍锁定。
- 两架以上友机打到同一敌机：击杀分 + `W_COOP`，同队都加。
- 每 2 代把历代冠军凑到一起打：1v1 循环或 2v2/3v3。
- 成功：`python tools/ai/test_acm_train.py --no-demo` 过；进世界后新 `train start` 的 status 带 `mix`，2v2/3v3 局会出现，满 2 代后 status 带 `hall`。

## 本轮实施
- `AcmTrainModes` / `AcmTrainHall` / `W_COOP` / `BenchTally.coopKills` / 每局 `withPerSide`。
- 旧 `run.json` 可 resume；要 mix/合作/互打请新开 `train start`。

## 交付
- 检查：`python tools/ai/test_acm_train.py --no-demo` PASS；`reobfJar --offline` + sealCores SUCCESS（fingerprint `c1cd4be4`）
- 产物：`early-warning-1.0.0.jar` 59782844 SHA256 `FFCE61D0…` 已拷三包；备份 `.4DCF76D7.bak`
- 运行验收：未运行。须全退再进后新开 `/radar_acm train start <蓝> <红> mix`（或仍写 1v1，start 也会 mix）
- 经验：[训练适应度](../../../工作经验/lessons/acm-fitness-ttk-exhaust.md)
