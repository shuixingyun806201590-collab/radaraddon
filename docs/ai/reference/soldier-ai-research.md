# 步兵 AI 参考调研（SOLDIER-2b，11-09）

用户 11-09："还需要让你专门去上网学习其他游戏的 ai 来对比和吸取经验和设计思维，并且加上巡逻和搜索玩家。"
下表是公开资料（演讲、论文、二手总结）里能查到的做法，二手材料已标注；"本模组"一列是我们采用的版本。

| 游戏 / 来源 | 公开资料里的做法 | 吸取 | 本模组（SOLDIER-2 / 2b） |
|---|---|---|---|
| F.E.A.R.（Orkin, GDC 2006） | GOAP 每人目标（巡逻、杀敌、伏击）+ 动作（换弹、压制）；小队只用简单行为：进掩体、掩体推进（一人压制、其余前进）；"包抄"其实是掩体到掩体的移动；喊话（"Flanking left!"）撑起了大半"聪明感"（二手） | 用几种简单行为叠出复杂感；包抄 = 换到侧面的掩体；压制和前进分工 | 火力组交替推进、机枪压制、奇数序号去侧面掩体点；无喊话音频（没有授权音源，留作后续） |
| Halo 2/3（Isla） | 行为树（HFSM/DAG）；AI 记住"最后知道的位置"，玩家悄悄移动时 AI 仍以为人在原处；"压制射击"打最后看到的地方；Halo 3 小队按优先级认领任务 | 记忆可以是错的，这本身是设计；按优先级认领目标 | 机枪丢失视线后对最后位置压制；城级"最后已知位置"记忆，不知道玩家真实位置；小队目标按优先级（被占分区 > 派单分区） |
| The Last of Us（McIntosh GDC 2014；Game AI Pro 二手总结） | 丢失玩家后全体进入搜索：搜索图从最后已知位置向外扩散，被看到的格子清掉、算已搜；人类敌人重掩体、潜行、包抄、成组行动 | 扩散式搜索图 + 已搜清除 + 分派不同格子 | `SoldierSearch`：8 格网格，从最后已知位置每 4 s 外扩一圈（最多 5 圈）；士兵走近或看到的格子标记已搜；每个兵认领不同的未搜格 |
| Killzone（Straatman, GDC Europe 2005） | 选点用加权评分：对主威胁的掩护、对其他威胁的掩护、距离等；最短路往往不安全 | 位置评分而不是只找"最近的墙" | 掩体搜索按"离自己 + 离目标点"打分（S8 起）；本轮不做战术寻路（成本高，留后续） |
| 战地 2042（EA / 媒体） | 机器人会占点、用载具，可激进推进或留后支援；测试版被批：占完点马上离开、同时两个点处理不好、移动飘忽 | 不要占完就跑、不要乱跳目标 | 目标每 10 s 才重选，且只在出现"玩家正在占的分区"时改；到点后在分区内按路线巡逻，不离开 |
| 潜行类常见做法（Unreal/Godot 教程、The Dark Mod wiki；非权威） | 状态梯：巡逻 → 可疑 → 调查 → 警报 → 搜索 → 回巡逻；声音刺激累积到阈值才升级；巡逻按路点、每点可设停留时间；听觉按路径长度（隔墙衰减）；不给 AI 全知信息；用 ?/! 或喊话让玩家看懂 | 听到动静先调查再升级；路点巡逻带停留；不全知 | 巡逻（路点 + 停留）→ 听到响声 / 队友看到 → 去调查 → 交火 → 丢失后搜索 → 60 s 无新信息回巡逻；听觉只认音量 ≥0.8 的声音、半径随音量；无 ?/! 提示（不加网络包） |

## CS2 对枪（SOLDIER-3，用户 11-09 "参考CS2的玩家的对枪思路 比如大拉和Peak"）
社区攻略（非 Valve 官方，侧重各异）里的共识，和本模组的对应：
| 概念 | 攻略里的说法 | 本模组（`SoldierDuel` / `SoldierBrain`） |
|---|---|---|
| 大拉（wide swing） | 高速大幅横移出掩体，逼架点的人大幅甩枪；对长角度、对狙更有效 | 侧移 4 格并前压 1.5 格；已知对方在架点（最后两次看到几乎没动）时 70% 选大拉 |
| 小拉 / 晃身（jiggle / shoulder peek） | 短暂探出骗枪或拿信息，马上急停回掩体；信息不足时的默认选择 | 侧移 1.3 格，看 6 tick 就退回原位；信息不足时 70% 选小拉 |
| 先骗后拉 | 先用小拉骗对方开枪，趁对方没拉回来再大拉 | 小拉之后下一次必定大拉 |
| 急停（counter-strafe） | 先停住再开枪，否则散布大 | 水平速度近 0 持续 2 tick 才开枪；移动中散布 ×2（SOLDIER-2） |
| 架点 / 预瞄（holding / pre-aim） | 把准星放在对方可能出现的位置；peek 方有先手 | 丢失目标后在掩体里瞄着最后位置等 3 s；已架枪的兵反应 4 tick，没架的 8 tick（再加举枪 1.2 s） |
| 补枪（trade） | 队友倒下立刻拉出去打同一个位置 | 队友阵亡 3 s 内、24 格内的兵把凶手位置当成最后位置，直接大拉 |

## 采用的设计思维
1. **简单行为叠加**（F.E.A.R.）：不做大规划器；状态机 + 小队轮换 + 选点评分。
2. **不完美信息**（Halo、潜行）：士兵只知道看到的和听到的；城级记忆是"最后已知位置"，会过时、会错。
3. **搜索要有范围和进度**（TLOU）：从最后位置向外扩，已搜的格子不重复，班员分开搜。
4. **目标稳定**（战地 2042 反例）：目标少换、到点不走。
5. **可读性**（潜行）：本轮没有喊话/图标（需音源或网络包），列为后续项。

## 来源
- CS2 对枪攻略：https://csdb.gg/guides/advanced-mechanics-guide/ ；https://dignitas.gg/articles/cs2-how-to-improve-your-peeks ；https://metabot.gg/en/cs2/guides/cs2-peeking-guide-wide-jiggle-shoulder ；https://www.steamanalyst.com/guides/cs2-shooting-peeking-movement-guide ；https://blix.gg/?p=20415 ；https://blog.cs2.ad/?p=2666 ；https://xplay.gg/blog/duels-drills-used-by-pros-micro-scenarios-to-sharpen-aim ；https://cs.money/blog/esports/guide-how-to-peek-in-csgo
- Orkin, "Three States and a Plan: The A.I. of F.E.A.R." GDC 2006：https://pages.cs.wisc.edu/~dyer/cs540/handouts/gdc2006_orkin_jeff_fear.pdf ；GDC Vault：https://gdcvault.com/play/1013282/Three-States-and-a-Plan
- F.E.A.R. 设计日记（GameSpot）：https://www.gamespot.com/articles/fear-designer-diary-2-a-study-of-smart-ai-part-ii/1100-6134022/ ；技术解读（二手）：https://techenclave.com/threads/f-e-a-r-s-ai-demystified.12465 ；https://www.lancaster.ac.uk/stor-i-student-sites/tamas-papp/?p=617
- Isla, "Handling Complexity in the Halo 2 AI" GDC 2005：https://gamedeveloper.com/programming/gdc-2005-proceeding-handling-complexity-in-the-i-halo-2-i-ai ；Halo 3 遭遇设计：https://www.gamedeveloper.com/design/combat-evolved-the-encounter-design-of-halo-3 ；Halo 2 行为列表：https://scour.ing/p/https://learn.microsoft.com/en-us/halo-master-chief-collection/h2/ai/aibehaviorlist
- McIntosh, "The Last of Us: Human Enemy AI" GDC 2014：https://gdcvault.com/play/1020338/The-Last-of-Us-Human ；搜索图二手总结：https://nicholasperell.vercel.app/posts/tlou-ai-study ；案例研究：https://arxiv.org/abs/2207.00682v2
- Straatman, Killzone AI GDC Europe 2005：https://www.guerrilla-games.com/media/News/Files/gdce05_killzone_ai.pdf
- 战地 2042 机器人：https://mp1st.com/news/battlefield-2042-ai-bots-will-be-really-hard-to-tell-apart-from-humans-says-devs ；https://mein-mmo.de/en/the-bots-in-battlefield-2042-are-either-incredibly-dumb-or-better-than-agents-from-the-matrix,732868 ；https://forums.ea.com/discussions/battlefield-2042-general-discussion-en/revive-and-bots/6871726/replies/6871727
- 潜行 AI 状态与感知：https://wiki.thedarkmod.com/index.php/AI_stats ；https://bluebubblebee.itch.io/ue4-tutorial-stealth-game/devlog/159454/episode-6-improving-the-ai-guard-behaviour-tree ；https://forums.unrealengine.com/t/nexforgesystems-stealth-ai-kit-blueprint-guard-ai-sight-hearing-detection-gauge/2835553 ；https://www.wayline.io/blog/predictable-problem-stealth-game-ai-overhaul ；https://claudeskills.info/ja/skills/thedivergentai/gd-agentic-skills/genre-stealth/
