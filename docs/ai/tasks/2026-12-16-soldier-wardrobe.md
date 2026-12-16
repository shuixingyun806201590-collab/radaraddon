# 海猴 AI 步兵服装与动作

Codex 执行及本机自检，integrate-coordination-20261215，基线 8a60027845e2 已合海猴安装提交 3d2eb331fc0d（含内存降载 02b3bffd269c）。共享队列 430a48f3a23e 属于城市与奇观预览，需单独确认。依照合线说明单独制作本机候选，不将两组待看图改动互相带入。

## 用户要求和范围

- 普通兵、山地兵、突击兵、特种部队、伞兵各两身。用户否定细纹和换脸，要求原灾厄村民、MC 大色块、重做特种部队。保留原始 head、nose 的全部面、UV 和骨骼变换，手持物仍走原始模型。新增双镜电台款和宽风镜卷包款。使用 node tools/ai/soldier/wardrobe.cjs 可复现服装和道具。
- 敌友共用衣型并以袖带区分。服务器以既有班员序号、兵种、机降来源选类别，UUID 决定稳定变体。保存 InfantryOutfit 字符串和原投掷物余量。新 outfit 同步字节与 infantry_flash 物品要求双端 campaign 23。
- 特种部队使用 MC 状态效果，突击兵复用原有投掷实体。保留原投掷时钟及班组互斥。加速仅限当前班组已获准的移动，不能自行改写玩家命令。
- 动作覆盖待命、步态、单膝跪、趴姿、乘坐、攀爬、绳降及两种投掷的附加动作。旧渲染路径保留兜底，禁用 soldier.rig 时仍用旧美术。

## 验证

- Java 17 定向编译通过。python tools/ai/test_soldier_rules.py --no-mutants 16575 通过，0 失败。GrenadeStateChecks 442 项。GrenadeAttachmentChecks 928 帧 27040 断言，最大绝对误差 0。
- tools/ai/soldier/UniformMeshChecks.java 通过 5 骨骼 × 10 衣型 × 3 距离档，使用原版 PoseStack 和实际 SamNode 提交，逐点比对 head、nose 及手持物顶点、法线、UV。
- 本机离线预览 D:/CodexBuilds/research/wardrobe16 下 uniforms.png、special.png、infantry.mp4，使用游戏模型、动作轨和 Java 附加动作离线采样。预览展示姿态，不运行 MC 世界或网络。
- 实机待验为新旧存档角色、敌友同屏、物品耗尽后重载、特效互斥、混编 RTS 暂停/转向与客户端资源重载。未部署不改当前游戏或存档。
