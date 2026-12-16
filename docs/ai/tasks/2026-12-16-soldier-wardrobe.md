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

## 本机预览交付

- 代码 a8975b02fc0c，离线 reobfJar 与 sealCores 成功。首次 Gradle 配置时该工作树的 libs 联接指向已缺依赖的旧目录，仅将该联接改回 D:/5/libs 解决。完整性检查通过，封存三项、47 个美术文件逐项匹配，构建标识 clean。
- D:/CodexBuilds/releases/wardrobe16-a8975b02fc0c/early-warning-0.1.7.0.jar，SHA256 eed37a36adfb81b952e5c9e618940df86657cffaabfbd54f1ab62a37b7188302。旧安装包 15090567d91466645b2af447fd12c72f0898afaf5e4ee0a1b7d73dd580cd96f4 保持不变。候选与安装包核对仅缺单独待确认的城市 430a48f3a23e。
- 同目录 wardrobe.html 独立转台支持站、跪、坐、装备展示及两种阵营袖带，Edge 检验 80 个组合。展示装备为转台专用姿势。另有原模型导出的特种四视图、十套总览及 19.2 秒视频。
- 本轮按用户要求看图，本机候选未外推、未通知、未覆盖。后续进入正式合线时复核安装包和共享队列，避免跨会话相互回退。

## 2026-12-17 海猴覆盖

用户已确认步兵预览并要求覆盖海猴。01:57 本机会话在游戏关闭时备份旧包并原子替换，复核已装构建 a8975b02fc0c，SHA256 与上列 EED37A36 候选完全相同。旧包校验值与 15090567 一致，位于候选目录 previous-15090567D9-early-warning-0.1.7.0.jar。部署记录见同目录 wardrobe-install.txt 和 deploy-log.md。

覆盖前后从实际工作树核对共享队列，另案仅 430a48f3a23e（V55）、53d820fdad15（V58）按城市会话的待看图要求保留，不带入本次步兵覆盖。本机已登记 a8975b02fc0c，未外推未通知。待游戏内实测，专服未同步，未改存档。
