# 台架B · 水面十字格线三态（③c）

证据等级：**整机台架已验**（无光影、DH 开、00173fd90 合成关、RD8 正午）。三态在两次启动中拍（态 3 需改配置重启），DH 覆盖范围随生成进度略有不同。

| 态 | 配置 | 图 |
|---|---|---|
| 1 网格开 | `[client] enabled=true`、mesh=true、meshComposite=false | `g*-mesh-on-00173-composite-off.png` |
| 2 网格关 | 同上，`/radar_farmesh off` | `g*-mesh-off.png` |
| 3 网格关且 dhground 客户端关 | `[client] enabled=false`、mesh=false | `g*-client-disabled.png` |

机位：g1 4848.5,300,-1356.5 朝北俯 35°；g2 h200 俯 60°；g3 h120 俯 20°。放大对比：`g1-right-crop-3states.png`（上→下 态 1/2/3，画面右侧两岛之间的水面）。

结论：
- **十字格线（水面上成格的浅色横线/斜线）在三态都出现**，位置相同（g1 右侧两岛之间，距相机约 190 m，超出 RD8 的 128 m，在 DH 区内）⇒ **不是网格（FAR-MESH）造成的**，dhground 客户端整体关掉仍在；来源应在 DH（LOD 段接缝 / FAKE 透明水）一侧（读图推断，DH 关的对照未拍）。
- 网格开时另有一种线：**DH 区边缘与网格水交界处的浅色台阶线**（态 1 的 g1 图沿 DH 区轮廓），网格关时那里是天空，两路径（合成关/开）都有。这条是网格相关的，与十字格线不是一回事。
- 用户图 user-desert-island-grid-lines 在实机上的格线是否同为 DH 自身接缝：形态一致（直线、成格、只在水面上），但本台架未在用户机位复现，只能说"同形"。
