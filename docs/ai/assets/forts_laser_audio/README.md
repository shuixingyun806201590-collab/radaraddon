# Forts 激光音效素材

用户于 2026-11-06 试听确认开火音效，随后按截图选择追加装填、停火收尾和命中三个原始样本。

- [laser_fire_01.wav](laser_fire_01.wav)：开火，8.059 秒，双声道。
- [laser_reload_01.wav](laser_reload_01.wav)：装填／重新充能，5.504 秒。
- [laser_post_fire_01.wav](laser_post_fire_01.wav)：停火收尾，4.000 秒。
- [laser_impact_01.wav](laser_impact_01.wav)：命中，3.371 秒。

来源为本地 Forts 安装音频。所有文件均为 48 kHz、16 bit 原始 WAV，未裁切、变速或转码；声道数、SHA-256 和来源信息见 [manifest.json](manifest.json)。样本时长不代表游戏中实际光束持续时间。

已核对修正版验证记录及复制前后哈希。原解码验证使用 FMOD OPENONLY + SeekData(0) 与 CREATESAMPLE + Sound_Lock，两种方式 PCM 逐字节一致；流式读取必须先 SeekData(0)，避免共享解码位置导致读到其他武器音频。

第三方游戏音频权利归原权利人；未确认再分发许可，不标记为项目原创或 CC0。

本次仅入素材库，未添加 sounds.json、未接游戏、未打包部署。战地 1 喷火器试听素材不在本目录。
