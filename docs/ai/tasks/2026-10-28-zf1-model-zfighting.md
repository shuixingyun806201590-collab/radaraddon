# ZF-1 模型衔接处贴图闪烁（z-fighting）全量清理

- 状态：已交付待验（全量扫描为零；相关资源 / 仿真测试通过；游戏待验；未部署）
- 来源：用户 10-28：「部分体素衔接的地方有贴图闪烁问题需要解决」
- 执行：Claude（本会话）；审查：Claude Fable 5.1 / 中；部署：不部署，合入 integrate 后由 Grok 4.6 构建
- 基线：`integrate-20261014@c13b0673`｜分支 `feat/zf1-emals-r5`
- 文件范围：`tools/ai/zfight_lib.py`（新）、`tools/ai/test_model_zfight.py`（新）、`art/landing_gear/{geometry,build,zfight}.py`、`art/emals/build.py`、
  `client/LandingGearRenderer.java`、生成脚本 `tools/ai/build_{original_rotors,pbk500_assets,fixed_array_assets,radar_feed_model}.py`（写出前调 `fix_data`）、
  `src/main/resources/assets/radaraddon/{models,geo,blockbench}` 下 900 个模型文件（只改坐标数字）
- 相关经验：[贴图闪烁](../../../工作经验/lessons/zfight.md)

## 1 判定
两个块的面同一平面（±0.002 px）、朝向相同、重叠面积 > 0.001 px²，且重叠处往外 0.02 px 不在任何实心块里 → 闪。
方块模型的零厚度贴片也算；起落架 geo 按游戏姿态（放下 / 收好 / 加长 1.5 格）查，不查骨骼静止姿态。

## 2 修复
- 我们自己生成的（起落架、EMALS、阻拦）在生成器里按设计错开：八角轮四条臂端面错 0.06 px 一级、舱壁止于顶板下、
  同层板 45° 段比竖直段窄一级 / 铰座凸一级、轴端和铰销藏进件里、撑杆筋只在法兰之间、舱门边框让开门面、EMALS 导轨止于封槽块、
  操作台比机柜窄 0.1；没加长的撑杆（缩到 1e-4 高）渲染器直接隐藏。
- 其余（多数是 Blockbench 手搓的 `models/custom`）：`zfight_lib --fix` 把冲突里面积小的面往外挪 0.05 px（贴边界时往里），
  反复到零；只替换改过的数字、格式不动；最大改动 0.5 px，零新增越界坐标。
- 有生成器的在写出前调 `zfight_lib.fix_data`，`test_original_rotors.py` 的"生成器可复现"仍过。

## 3 结果
- 扫描：修前 913 个文件约 2.9 万处 → 修后 1426 个模型 + 起落架三种姿态为零（`test_model_zfight.py`）。
- 回归：起落架 animcheck / 资源契约、EMALS 与阻拦资源、旋翼 446344 项、重型炸弹 87、火箭吊舱 24、固定阵列 121 全过；
  `check_pbk500_assets.py` / `check_fixed_array_assets.py` 本环境缺 `imageio_ffmpeg` 跑不了（修前同样）。
- 游戏待验：起落架机轮侧面、舱体顶角、支柱接头、坦克舱盖 / 发射架等自定义模型近看远看不再闪；外观无可见变化。

## 4 风险
- 生成器以外的手搓模型以后在 Blockbench 里重新导出会把错开抹掉 → `test_model_zfight.py` 会报，按提示 `--fix`。
- `art/{smerch,heavy_bombs,boarding_ladder}/build.py --check` 会改写文件（不是只读检查），跑完需 `git checkout` 还原。
