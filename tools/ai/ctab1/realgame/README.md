# CTAB-1：容器真客户端验收（创造页子分类）

方法沿用 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md) 的“单模块 + 替身”做法，11-18 跑通。文件带 `.txt` 后缀，用时去掉；`$S` 换成自己的工作目录。

## 准备（一次，约 10 分钟）
- Forge 1.20.1-47.2.0、原版库、官方名 jar：照 `tools/ai/pc7/realgame/README.md` 的 1–3 步（`setup.sh`、`fetch.py`、`mkjar.sh`）。本卡不需要 ApplyAt。
- 截图要中文：从资源索引只下 `pack.mcmeta`、`minecraft/lang/zh_cn.json`、`minecraft/font/*` 三类对象，`game/options.txt` 写 `lang:zh_cn`。
- JEI：用户给的 `jei-1.20.1-forge-15.3.0.4.jar` 放进 `client/game/mods/`（验收 15）；拿掉它再跑一轮验证“没装 JEI 也不报错”。
- 世界：服务端 `level-type=minecraft:flat`、`gamemode=creative` 跑一次，`world` 拷到 `client/game/saves/ctab1`。

## 测试模组
- 替身 `stubs/RadarAddonMod`：按 `models/item/*.json` 的 1530 个真 path 各注册一个普通物品，加真页 ID `radaraddon:radaraddon_tab`。
- 真源码：`ctab/*`、`client/ctab/*`、`mixin/client/MixinCreativeModeInventoryScreenSubTab`、`compat/jei/*`。
- 驱动 `Ctab1TestClient`（`-Dctab1.test=true`）：所有点击都按 MouseHandler 的顺序走 Forge 的 Pre 事件、屏幕、Post 事件；`Ctab1TestJeiPlugin` 只用来向 JEI 查询它看到的排除区。
- `build.sh`：javac（官方名）→ 打包 → ForgeAutoRenamingTool 改 SRG → 放进 `mods/`。

## 运行
`LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout 600 xvfb-run -a -s "-screen 0 1280x720x24" bash launch-ctab1.sh`，约 2.5 分钟；看日志里 `[CTAB1T]` 开头的行，截图在 `game/screenshots/`。

## 坑
- 悬停截图要真光标：xvfb 下 `glfwSetCursorPos` 不会回报给游戏，驱动同时用反射写 `MouseHandler` 的 `xpos/ypos`（`f_91507_` / `f_91508_`）。
- 驱动直接调 `screen.mouseClicked` 会绕过 Forge 事件，测不到“吞右键 / 吞松开”，所以必须走 `ForgeHooksClient.onScreenMouse*Pre/Post`。
- 拖拽要先在起点格子上 `mouseDragged` 一次（真鼠标会经过起点）；直接跳到终点会测成“掉物品”的假阳性。
- 掉落物计数要换物品种类做对照（掉落物会合并成一个实体）。
- 替身包里 81 个 `radaraddon:custom/*` 模型报 FileNotFound（文件在 jar 里），格子显示紫黑块；与本卡无关，实机是否一样未验。
