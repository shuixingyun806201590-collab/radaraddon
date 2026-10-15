# 3S14 与玛瑙弹筒：独立开盖 / 出筒动画 V1

2026-10-15，GPT。沿用此前制作的 3S14、P-800 收翼弹和岸基风格弹筒美术资产，增加真实骨骼关键帧，而不是仅提供几张静态姿态。没有修改原模型或游戏代码。

## 直接使用

优先用 Blockbench 打开本目录的 `*_metre_scale.bbmodel`。这些文件是支持动画的 Generic Model，自带纹理；切到 Animate，选择片段后播放。一个演示片段对应一发弹，只播放选中的一个 launch 片段；不要同时叠加多个 launch 片段。

- `3s14_metre_scale.bbmodel`：8 个独立舱盖，共 24 段动画。
  - `hatch_1_open` 至 `hatch_8_open`：各自打开。
  - `hatch_1_close` 至 `hatch_8_close`：各自关闭。
  - `launch_cell_01` 至 `launch_cell_08`：只开选中舱盖，玛瑙升出，弹尾离开后关盖。
- `twin_canister_metre_scale.bbmodel`：双联弹筒，左右各有 `cap_left/right_open`、`cap_left/right_reset`、`launch_left/right`，共 6 段。
- `single_canister_metre_scale.bbmodel`：独立单筒，`cap_single_open`、`cap_single_reset`、`launch_single`，共 3 段。

原始编辑尺度文件为 `*_animated.bbmodel`，每米 10 单位；米制文件每米 16 单位，已整体乘 1.6。平移关键帧也同步缩放，角度、时间、UV 不缩放；接入时不要再乘一次 1.6。全部模型朝 +Y 出筒。每套图集为 1024×1024，BB 内嵌并另附 PNG。

关闭片段从全开姿态起步。如果要在游戏里中途反转，应从当前开度向目标开度插值，不应直接重播完整关闭片段。门的 open/close 片段仅包含自己的盖板轨道，可独立组合；launch 片段共享一枚 `ONIKS_DEMO` 演示弹，不是八枚实弹的齐射控制器。

## 观看预览

- `3s14_launch.gif`：6 号舱盖单独打开，其他七盖保持关闭；右侧为开盖特写。
- `twin_canister_launch.gif`：左筒开盖出弹，右筒不动。
- `single_canister_launch.gif`：单筒开盖出弹。
- `*_storyboard.png`：六个关键时刻对照，`*_preview.png` 为出筒中途画面。

预览直接读取交付 BB 中的关键帧与几何、使用真实 UV 图集离线渲染。相机固定，不随弹体升高自动缩放。GIF 每轮结束后从新的展示场景重新开始，循环复位不代表导弹倒飞、自动再装填或端盖回收。

## 动画与外观约定

舱盖编号：Z<0 一排为 1–4，Z>0 一排为 5–8；各排 X 从小到大。`hatch_1`…`hatch_8` 沿各自外缘铰链打开 100°，继承上一版枢轴。动画中 0.3–1.5 秒开盖，1.8 秒后出弹，4.7–5.9 秒关盖，片段总长 6.5 秒。**这些时序、开角和出筒位移仅供游戏展示，不是真实发射数据。**

弹筒端盖采用先轴向抬离、再侧向移开的清晰展示路径。没有参考资料证实本模型端盖真实开启机构，因此没有把它做成声称真实的铰链或爆破机构；`reset` 是编辑/展示复位。发射演示结束后盖子留在旁边。

弹体沿用已交付的 8.6 米收翼美术版本，收翼板本身是近似造型。本轮展示到出筒离场，不声称实现真实翼片展开、助推器分离、尾焰、发射控制或气动模拟。

参考外廓沿用前一版：3S14 闭盖 3.760×1.970×9.580 格；单筒 9.136×0.916×0.916 格（高×宽×深）；双联总成 9.526×2.620×1.550 格。按 1 格≈1 米理解；实际资料依据与近似范围见相邻原资产 README。3S14 甲板 Y=0，主体位于甲板下方。

## 后续 agent 对接

游戏端复用已有 3S14 Java 的 `setHatchOpen(index, progress)` 姿态入口，index 为 0–7。BB 坐标 Y 向上，旧 Java ModelPart 导出反射 Y，因此 X/Z 旋转和 Y 平移需要相应变号。以原 Java 导出约定为准，不直接把 BB 角度抄进游戏。

`ONIKS_DEMO` 只用于资产展示。接入实际发射时必须用权威弹药的显示代理；不得让这枚演示弹再产生碰撞、伤害或真实发射事件。筒口开闭与实弹出生由现有服务控制，勿将本演示时间轴用于控制实弹物理。

生成器：`tools/ai/build_oniks_launch_animations.py`。依赖 Python、Pillow、NumPy 及相邻原有模型渲染工具；运行 `python tools/ai/build_oniks_launch_animations.py` 重建模型、图集、预览和 ZIP；`--no-preview` 只更新资产与自检。输入模型 SHA256 写入 `validation.json`；生成器确认输入未被修改。

已检查：唯一 ID、完整层级、动画指向有效骨骼、有限坐标、单盖/单筒独立轨道、完全开盖后出筒、弹尾离开后关盖、全部八格开盖净空、1.6 缩放后动画姿态一致；离线预览另做目视检查。

Blockbench 格式按官方 [Generic Model 定义](https://github.com/JannisX11/blockbench/blob/master/js/formats/generic.ts)及[骨骼动画实现](https://github.com/JannisX11/blockbench/blob/master/js/animations/timeline_animators.js)核对。**尚未做 Blockbench GUI 播放验证和 Minecraft 接入/实测。** 没有构建或覆盖游戏 jar，没有提交或推送 GitHub。

兼容提示：BB 文件使用 4.10 格式，其动画 X 平移、X/Y 旋转与静态模型坐标的符号约定不同，导出与预览已做对应转换。Blockbench 5 会通过官方兼容加载器自动转换。不要只修改 `format_version` 为 5.0，否则会反转开盖或选筒方向。
