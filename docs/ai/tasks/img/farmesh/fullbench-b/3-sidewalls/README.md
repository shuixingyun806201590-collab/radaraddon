# 台架B · 侧墙复现（③a）与合成开/关对比（④）

证据等级：**整机台架已验**（无光影：Oculus 装着未启用；DH 开；llvmpipe）。jar 00173fd90（BENCHKEY）。RD 8、正午晴。世界 fbb（seed -6920831520268182253）。canary replace_streams=false 偏差。
三个会话：网格关 = `/radar_farmesh off`（同会话即时切）；"composite-on" 会话 meshComposite=true；"composite-off" 会话 meshComposite=false（旧路径：AFTER_SKY 主遍 + AFTER_SOLID 第二遍盖 DH 墙）。两会话间 DH 继续生成，DH 覆盖范围不完全相同，同名机位的网格关图各拍一张（`*-mesh-off.png` 属 composite-on 会话，`*-composite-off-mesh-off.png` 属 composite-off 会话）。
起始状态：两会话网格均热（composite-on 1215/1215/1215，composite-off 1161/1161/1161）。

| 构型 | 机位 | 网格关 | 合成关（旧路径）网格开 | 合成开 网格开 |
|---|---|---|---|---|
| S1 已加载/DH 大片区域的外缘，从区外看（用户 user-dh-wall-over-mesh 构型） | 4848.5,300,-2200.5 朝南俯 30° | **整块悬空区域，四周黑色/地层侧墙到底**（out-h300-p30-mesh-off） | 侧墙不可见，网格海面接续；DH 区边有细浅色台阶线 | 侧墙不可见；DH 段边界处有细浅色线 |
| S2 高速后身后零散区块（6 次 200 m tp 跳跃后回看） | 6300,300,-2200 朝西俯 40° | **零散区块各自露出灰色石质/黑色侧墙**，近处未构网区段透天 | 侧墙不可见；近处未构网区段由网格补齐 | 侧墙不可见；同左 |
| S3 DH 稀疏段（孤立 DH 段） | 4848.5,300,-1356.5 朝北俯 35° | 远处孤立 DH 段带灰色侧墙；本会话 DH 区边缘一圈黑色侧墙 | 不可见 | 不可见（仅见该段淡轮廓） |

结论（本台架、无光影、00173fd90）：
- **侧墙本身复现了**（网格关时三构型都有，与 field-1124 的 user-dh-walls-circled / user-dh-wall-over-mesh 形态一致）。
- **"侧墙压在网格上"未复现**：网格开时，合成关（旧路径）与合成开都把三构型的侧墙盖住。用户图是冻结版 777191339 时期拍的；下一步用冻结版 jar（叠 ZONE-1 编译修复）在同机位补拍，并补 BSL 组（用户实机开 BSL）。
- 网格开时 DH 区与网格水交界有细浅色线（两路径都有），与"十字格线"是否同源见 `../4-gridlines/`。

图：`S1-region-edge/`、`S2-scattered-after-fast/`、`S3-dh-sparse/`；脚本 `tools/ai/fullbench-b/sidewalls.sh`。
