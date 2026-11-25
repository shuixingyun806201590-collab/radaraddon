# 台架B · 岛屿修复 issue/farmesh-far-island-flat@2cf111957 一次集中验收（按任务卡 §7）
整机台架已验（Xvfb + Mesa llvmpipe）；帧时只作参考，不可外推。旧基线复用 ../27-island-scale（f5f6563ac）。

## 1 测试脚本（分支 checkout /root/wt-isl）
- test_farmesh_island_canopy.py：PASS total 63（t-canopy.log）。
- test_farmesh_island_gl.py：全部 PASS，含 legacy 48/48 byte-identical（t-gl.log）。
- test_dh_ground.py：**FAIL，143 passed，5 failed**（t-dhg.log）。5 条都是变异自检：
  - 2 条 "goes unnoticed"（SEAM、FINE）；
  - 3 条 "its place in the source was not found exactly once"。
  - 未在主线上对照跑过。

## 2 编译与进世界
- 整包编译 0 错误，SHA-256 5c79c4db…bc378a31（worktree 需补 libs/）。
- 无光影默认配置进世界：网格画出，far_mesh 无编译/链接报错，GL debug 0，无 FAR-MESH 新增 ERROR/WARN。

## 3 主岛（3834,-746）default 与 noCanopy
设置：DH rendererMode DISABLED（只看网格），RD 4，time 6000。基线 f5f6563ac 同设置。
- 俯视面积比（网格 ÷ 真实，扣掉 DH 未渲染块）：
  - f5f6 0.890；default 0.892；noCanopy 0.891。
  - 真实岸线到网格岸线最大偏移，三者都是 98 格（东侧沙嘴），网格岸线到真实岸线最大都是 14.8 格。
- 近 400 m 轮廓顶（x480–900 中位行，越小越高）：
  - 真实 371；f5f6 376；default 373；noCanopy 376。
  - default 与真实约差 2 行（约 1.5 格），旧版约差 5 行（约 4 格）。
- 远 2.5 km（zoom-far-target-old-noCanopy-new.png，8 倍放大）：
  - f5f6 和 noCanopy 都是约 1 像素高的细条。
  - default 约 5 像素高（约 24 格）。按 400 m 真实轮廓推算应约 6 像素（约 29 格），**视高比由约 0.17 升到约 0.83**。
  - 视宽：default 可见段约 55 像素，旧细条约 46–74 像素，宽度比在 0.8–0.9 之间（远处薄雾使边缘难定）。
- 近/远拼图：near-truth-old-new.png（真实 / 旧网格 / 新网格），far-old-new.png。

## 4 无树岛（约 4584,-1031 一组沙洲和岩礁，几棵棕榈；从 4584,80,-431 向北看）
- 沙洲/岩礁区（x665–740）顶行：default 355，noCanopy 356，**没有被抬高**。
- 棕榈小洲顶行都是 346。
- 右侧真实有丛林的岛被抬起冠层，正确。图：treeless-truth-noCanopy-default.png。

## 5 LOD 与断言 J
- 由 6334 向西每次 tp 300–500 格，每个位置隔 2 s 连拍两张（lod-approach-strip.png、lod-flicker-check.png）：
  - **x=5334 处，相机静止 2 s 内冠层形状明显跳变**：大块圆丘变成一排尖锥，交界带差值大于 12 的像素 8459、最大 126。x=4334 也有（最大 161）。
  - 档间裂缝：未见。
  - 冠层外形普遍呈锯齿状尖锥，不是连续的树冠面。
- 断言 J（J-pair.png）：已加载区（RD 4）内是原版树，加载区外紧接着网格冠层尖锥；未见网格冠层露在已加载树之上。
  - 北侧视角的近处有原版区块未全部到齐的空洞，这一项只算初步。

## 6 V8（无光影，3860.5,160,-767.5 yaw 90 pitch 4，time 12500；V8-f5f6-vs-isl-diff.png）
- 上部天空（约第 230 行以上）逐像素相同。
- 地平线光带（约第 230–330 行）有差，最大 53–67 级，可能是网格远云/雾带。
- 每版只拍一张，未重复确认。

## 7 islandProbe（DH 开，默认配置）
- `[FARMESH-ISLAND-SUMMARY] dense=1449 missingDH=0 dryDH=199 dryDHBelowApproxMeshSea=9 dryDHNoMesh=0`
- 逐点日志 island-dense.txt（1449 行）。

## 8 帧时（渲染线程，本模组；B-far 机位，resetstats 后 60 s；llvmpipe，不可外推）
- default：median 192.2 / p99 873.2 / max 992.5 ms。
- noCanopy：median 184.9 / p99 742.2 / max 813.9 ms。
