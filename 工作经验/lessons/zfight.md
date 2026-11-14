# 模型衔接处贴图闪烁（z-fighting）：同平面同朝向的重叠面

- 状态：全 mod 1426 个方块 / 物品 / geo 模型 + 起落架实际姿态扫描为零；游戏待验（ZF-1）
- 适用范围：`src/main/resources/assets/radaraddon/{models,geo,blockbench}`、各模型生成脚本、`art/landing_gear`；2026-10-28
- 检索词：闪烁 z-fighting 共面 衔接处 贴图闪 八角轮 撑杆 Blockbench 重叠方块 深度写入 冰面透明 履带印
- 来源：[ZF-1 任务卡](../../docs/ai/tasks/2026-10-28-zf1-model-zfighting.md)；`tools/ai/zfight_lib.py`、`tools/ai/test_model_zfight.py`、`art/landing_gear/zfight.py`

## 事实与根因
- 两个块的面在同一平面、朝向相同、有重叠且露在外面 → 深度缓冲分不清，远看闪。朝向相反（两块贴合处）、被别的块挡住的不闪。
- 扫出 913 个文件约 2.9 万处：手搓 Blockbench 模型的重叠方块 / 贴片最多；八角轮四条臂端面同平面；舱壁顶面与顶板同平面；同一层板的竖直段 / 45° 段 / 铰座侧面同平面；缩到 1e-4 高的撑杆骨骼所有端面压在接头一个平面上。
- GeckoLib 起落架用 `entityCutoutNoCull`（不剔背面），骨骼静止姿态不代表游戏姿态，要按放下 / 收好 / 加长查。
- 贴地半透明特效（履带印）在 `AFTER_ENTITIES` 画、却用写深度的 `entityTranslucent`：冰 / 水 / 染色玻璃在它之后才画，被印的深度挡掉 → 冰面开洞透出海底（10-31）。贴地特效只写颜色（`TrackMarkRenderType`）。

## 修复与无效尝试
- 有效：生成器里按设计错开（八角轮臂两端各缩 k×0.06 px、舱壁止于顶板下、45° 段比竖直段窄一级、铰座凸一级、轴端藏进件里、筋只在法兰之间）；没加长的撑杆渲染器直接隐藏。
- 手搓模型统一用 `zfight_lib --fix`：小面往外挪 0.05 px（小件压在大面上），贴边界（−16..32）时改往里、薄片整体平移；同一面方向不变、每轮每块每轴只挪一次（否则互相弹回）；只替换改过的数字，格式不动。最大改动 0.5 px。
- 有生成器的（旋翼 / PBK-500 / 固定阵列 / 雷达馈源 / 起落架物品图标）在写出前调 `fix_data`，重生成逐值一致。
- IB-1（11-12）大轮面「一条条白线 + 细细的白线」：16 边形 = 8 块过中心的长方块，ZF-1 逐块缩 k×0.02 → 斜看露出台阶侧面（粗白线）；
  另有淡白细线是**浏览器预览 MSAA** 把块内部侧面的边漏出来（关 MSAA 渲染就没有，MC 没 MSAA）。修：侧面纯色材质（整格一色）的多边形
  `polygon(flat=True)` 不错开（同色同法线共面看不出闪），各块记同一 `grp`，`animcheck` 闪烁检查跳过同 grp 块对；预览关 MSAA、按 2 倍分辨率超采样。
  带花纹的贴图（`hub` 亮边 + 暗方块、`tbar` 棋盘）不能 flat。
- 无效：整份 `json.dumps` 重写（压缩格式的 geo 膨胀几十倍）；只按"面积小的往里缩"（贴花 / 条纹会被大面盖掉）。

## 下次如何验证
`python tools/ai/test_model_zfight.py`；新模型 `python tools/ai/zfight_lib.py --fix <文件>`。别在 art 生成器上跑 `--check` 以为只读：smerch / heavy_bombs / boarding_ladder 的 build 会改写文件，跑完 `git checkout` 还原。

## 定位入口
`zfight_lib.find / fix_data / dump_like`、`art/landing_gear/zfight.py gear_poses`、`geometry.py add_wheel / ZF_STEP`、`LandingGearRenderer`（ext 隐藏）。
