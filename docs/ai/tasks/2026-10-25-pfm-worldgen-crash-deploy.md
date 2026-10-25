# PFM-1 专服区块生成崩溃修复：部署卡

- 状态：已构建，待 Grok 4.6 部署；专服运行待验
- 来源：紧急 bug——专用服 2026-10-24 11:25/11:31、10-25 04:08/07:53 四次 `Exception ticking world`
- 执行：Grok 4.6（部署）；写卡/修复：Claude Opus 5.5
- 基线：`origin/release/0.1.2-20261021@09e1105d` ｜ 分支 `fix/pfm-worldgen-neighbor`（提交见下）
- 部署：只构建；三包与专服 mods 由 Grok 按本卡写入（[边界约定](../BOUNDARIES.md)）
- 不许碰：存档、配置、Registry ID、其他会话占用的雷达/破坏/扳手文件（本修复未动）

## 1 结论
四份崩溃同一根因，见 [经验](../../../工作经验/lessons/pfm-worldgen-neighbor-read.md)：Paladin's Furniture 1.2.1 `BasicTableBlock.getShape` 在区块生成刷怪碰撞检查中读隔壁区块，`WorldGenRegion` 越界抛 `NullPointerException: No chunk exists at [575, 1355]`。不是 radaraddon 代码引起。玩家 NOVA0369 停在 (9057,61,21612)，一上线就复现。

## 2 修复
`mixin/pfm/MixinPfmWorldGenNeighborRead`（@Pseudo，19 个 PFM 类）+ `RadarMixinPlugin` `.pfm.` 门控 + `mixins.radaraddon.json` 登记。只在原本必崩的越界读取返回空气。

## 3 产物
- 见第 5 段。
- 注意：专服崩溃时跑的是 `build=d57c17368723`（主通道 363）；本包基于 release 线最新，含其后 236 个提交（主通道 364，与三包最近 deploy-log 一致）。专服与客户端须同包全退再进。

## 4 部署步骤（Grok）
1. 动包前跑 deploy-log 目录检查；三包 jar 与最新 deploy-log SHA 不一致则停手报用户。
2. 确认专服/客户端已停；备份原 `early-warning-0.1.2.jar`，再按既定目标覆盖，核对 hash，记 deploy-log。
3. 启动专服，日志不得有本 mixin 应用失败；让 NOVA0369 上线或 tp 到 (9200, ~, 21688)，区块生成完不崩 → 运行已验。仍崩则收集新崩溃报告，不要回退成吞异常。

## 5 构建记录
- 2026-10-25 16:12 `reobfJar --offline` 含 sealCores 通过（2m09s），worktree `D:/5/.claude/worktrees/sharp-cartwright-a9ac4c`，源码提交 `0b865d2d`。
- 候选 `D:/5/.claude/worktrees/sharp-cartwright-a9ac4c/build/release-candidates/0.1.2-0b865d2d/early-warning-0.1.2.jar`，66928030 bytes；SHA256 `5FA5F9DDDCA4C737F46A774576D4A7D9B31E148C4DD1CAF40A1BE9A7D5D0F82E`。
- jar 内 `commit=0b865d2de92f dirty=false seal=aes-gcm sealKey=c1cd4be4`；f/r/p.dat 在，Work.class 缺席；mixin 已 reobf（`WorldGenRegion.m_7232_`、`BlockGetter.m_8055_`）。
- 编译通过；运行未验（未进游戏/专服）。worktree 被清理前请先复制候选 jar；也可从本分支重建。
