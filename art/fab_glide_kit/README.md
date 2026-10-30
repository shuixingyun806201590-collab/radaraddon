# FAB 游戏滑翔套件 · 外观第一版

执行：本会话 Codex，按用户直接请求制作。基线：art/fab-minecraft-textures @ f529105。
范围：仅 art/fab_glide_kit；无共享游戏代码修改。独立审查未进行，构建/部署不适用。

两款原弹体的几何、UV、法线与贴图保留，增加固定箍、背梁、横梁、盖板和左右折叠翼。沿用原贴图的颜色取样，不增加斑点。9000 是游戏外观设计，套件比例不代表现实装备规格。

每款有 animated（deploy 动画）、open（展开）、folded（收拢）三组文件。model.bbmodel 为 Blockbench 自由模型工程；model.glb 为内嵌贴图模型；model.gltf / model.bin / palette.png 须一起保存。animated 的 GLB 默认收拢；Blockbench 默认建模姿态为展开，播放 deploy 动画查看收拢到展开。

预览：在本目录运行 `python -m http.server 8792`，浏览器打开 http://localhost:8792/preview/ 。不需要联网。按钮切换型号/姿态，滑条逐帧查看。PNG 截图是实际 GLB 的浏览器渲染。

复现：仓库根目录运行 `python art/fab_glide_kit/build.py`，需要 Python、numpy、Pillow，复用 art/heavy_bombs/exporter.py 和 build.py。预览服务器开启后运行 `node art/fab_glide_kit/check.cjs`，需要 Playwright 与 /usr/bin/chromium。

验证：两款 GLB 加载及展开播放通过；有限坐标、非退化三角面、UV 范围通过；弹体原始几何/UV/法线数值相同，套件贴图与源 PNG 解码像素一致。人工查看收拢/展开截图，调整过翼间和盖板间隙。未接入挂架、游戏展开状态或滑翔逻辑，未构建游戏 jar，未上传 GitHub。
