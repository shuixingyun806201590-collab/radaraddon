# 110KG 航弹挂架样板

两套原创游戏美术挂架，复用已确认外观的航弹；弹体只标 **110KG**。本轮是模型资源，尚未注册为游戏中的新挂架。

- 单发：机翼或机腹连接板、梯形支柱、双挂点、四个侧向承托臂。
- 六发：弹舱内前后两组三发并排，双纵梁与四横梁，每枚独立双挂点，下方保留投放通道。
- `single_loaded.bbmodel` / `six_loaded.bbmodel`：可编辑装弹工程，含 `release_demo` 示意动作。
- `single_empty.bbmodel` / `six_empty.bbmodel`：空架工程，不含投放动作。
- `single_rack.png` / `six_rack.png`：256×256 共用图集，BB 内嵌同一贴图。对应 OBJ/MTL 仅为静态导出。
- `*_loaded.png`、`*_empty.png`、`*_multiview.png`：实际工程的离线预览。
- `*_release.gif`：先收回插销再落弹；六发依次释放。工程动作结束保持，GIF 为方便查看而重播，不代表游戏循环投弹。

![单发](single_loaded.png)
![六发](six_loaded.png)

## 编辑与接入

1 格 = 16 模型单位；前方为 -X，上方为 +Y。单发顶部连接面 Y=2.17 格，六发为 Y=2.10 格。六发站位 X=±1.98 格、Z=-0.90/0/+0.90 格。它们是本模型的美术尺寸，不是现实装配参数。

每个 `payload_XX` 组是完整航弹；`sN_release_pin_0/1` 是可动插销，框架和承托臂固定。原弹几何未缩放，挂耳位置与原工程一致。后续游戏接入需转换含 mesh 的自由模型、配置坐标/渲染边界，并把投放动作绑定服务端弹药状态；不能将 BB 或静态 OBJ 直接冒充已适配的方块模型。

## 重建与验证

仓库根目录运行 `python art/bomb_racks_20261104/build.py`，再运行 `python art/bomb_racks_20261104/verify.py`。依赖 Python、NumPy、Pillow；预览中文字体采用 Windows 微软雅黑。生成器复用 `art/phalanx_20261104/` 的五个绘制/几何模块及 `model_class.py.inc`，读取 `docs/ai/assets/mk82_study_20261104/mk82.bbmodel` 和 `mk82.png`。独立 ZIP 保留相同目录结构及这些依赖。

`validation.json` 记录导出哈希与基础检查；`verification.json` 记录导出工程的附加检查。装载/空架元素数：单发 38/21，六发 228/126；六发载荷包围盒最小分离约 0.257 格。已检查挂耳接触、纹理一致、固定件稳定、解锁先于下落；已人工查看关键视图。未做全模型碰撞认证、Blockbench GUI 往返或游戏验证；这不是现实承重或机构设计。

原航弹来源与标识取值见仓库 [航弹说明](../mk82_study_20261104/README_CN.md)；建模规范见 [建模卡](../../reference/munition-modeling.md)。
