# Forts 转管机枪音效分段

来源：本地 Forts 音效库，FMOD 子音频 85，实际名称 `mini_gun_fire_01`。原文件与来源哈希保留，未冒称原创音效。

- `mini_gun_fire_01.wav`：原始 4 秒音频。
- `split/minigun_start.wav`：起射 0.44 秒。
- `split/minigun_sustain_loop.wav`：持续射击循环 0.84 秒。
- `split/minigun_stop.wav`：停火收尾 2.08 秒。
- `split/minigun_sequence_preview.wav`：起射、循环五次、收尾的 6.68 秒试听。

这是按波形与音量包络制作的美术分段，不是游戏原库中三个独立事件。持续段采用 80 ms 交叉淡化，试听收尾使用 40 ms 重叠；不变速、不变调。原始末尾空白未进入收尾文件。

`split/split_manifest.json` 记录裁剪区间与验证：混音无削波，循环最低 20 ms RMS 与中位数比约 0.740。听感仍由用户试听确认；未注册游戏音效或替换 jar。

复现：在本目录运行 `python split_minigun.py`，依赖 numpy；脚本从同目录原始 WAV 生成 split 下的文件。
