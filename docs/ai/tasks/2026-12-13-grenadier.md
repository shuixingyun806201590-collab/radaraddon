# 枪榴弹兵
执行 Codex，待审。摩托化编制、同步身份、专属外观与统计。

- integrate-sead-dead-20261210 / integrate-20261014 542704c8f。三个角色使用独立身份 32，状态从实体读取。动画与行为仍走步枪兵，未增加爆炸效果和范围伤害。两套制服附加模型复用最后插值骨架，40 格外不绘制。campaign 16 两端同更。
- python tools/ai/grenadier_uniform.py --check 骨架 14/18 节点，python tools/ai/test_soldier_rules.py --no-mutants 16329 项通过，reobfJar、sealCores、CRC、两份制服资源匹配。实机未验。
- D:/CodexBuilds/releases/grenadier-20261213-033456 0080C491。海猴游戏进程仍在，待退出覆盖 E25EA060，未同步专服。
