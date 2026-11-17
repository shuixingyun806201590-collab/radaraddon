# War Thunder GAU-8 音效与合成试听

来源：本机 War Thunder 的 sound/aircraft_guns.assets.bank。只收录内部名称明确以 gau8a_ 开头的 12 个音频样本；不包含其他 GAU 型号或归属未确定的通用样本。

- gau8a_*.wav：解码后的原始分段素材。
- gau8_combined_preview.wav：8 秒混音试听，转管启动、开火、持续射击、停火收尾。
- mix_preview.py：使用 Python + numpy 重新生成试听；在本目录运行即可。
- preview_mix.json：混音时间轴、交叉淡化和增益。
- source.json：源音频包路径、样本时长、采样率及 SHA256。

试听采用 48 kHz 双声道 PCM16，循环使用 35 ms 交叉淡化，输出峰值 0.92，无新增数字削波。此试听是人工编排的素材混合，不代表完整复现游戏 FMOD 事件；未接入 Minecraft 或替换 jar。

原始游戏音效归其权利人所有，本次提取和整理不改变资源权属。
