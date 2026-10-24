# 柳叶刀与地面发射架 · 像素美术

原创双 X 翼柳叶刀风格游戏模型，灰白弹体、前端光电窗口、尾部推进桨、橄榄灰地面弹射架。用户已取消地面控制箱，交付中不含此配件。

## 文件

- `models/lancet_set/`：整套待发状态，含 `launch` 发射展示、`propeller_idle` 尾桨动画。
- `models/lancet_aircraft/`：单独弹体，含尾桨动画。
- `models/lancet_launcher/`：空发射架。
- 每套含可编辑 `model.bbmodel`、独立 `model.glb`、`model.gltf` / `model.bin`、`palette.png` 和动画事件说明。
- `preview/`：可旋转、切换视角和拖动动画时间轴的本地预览；附整体和支架侧面截图。

使用 Python 安装 NumPy、Pillow 后运行 `python art/lancet/build.py` 可重建模型。预览运行 `python -m http.server 8784 --bind 127.0.0.1 --directory art/lancet`，打开 http://127.0.0.1:8784/preview/ 。Three.js 预览依赖随目录提供，许可证见 `preview/vendor/LICENSE.txt`。

## 约定与状态

朝向为 -Z，Y 向上；模型使用游戏美术单位。独立弹体保留整套中的静置姿态，接入游戏时需要处理实体原点和初始倾角。模型尺寸和动画时间用于视觉演示，不是现实装备工程参数。

支架横梁、支腿和斜撑端点由与导轨一致的倾斜变换计算，修复了第一版连接端悬空的问题。当前三套三角面数分别为 1500 / 900 / 600。

已验证导出数据、浏览器加载和整体/侧面外观。尚未注册游戏物品或方块，没有实机验收、打包或部署。动画事件是后续接入参考，不是游戏逻辑。

公开外观参考：[柳叶刀外观与弹射架照片（第 5–6 页）](https://isis-online.org/uploads/isis-reports/documents/Russian_Lancet-3_Kamikaze_Drone_Depends_on_Western_Parts_December_18_2023_FINAL.pdf)。仅参考外观；几何和像素色图为本项目新建，未导入第三方网格或参考照片。
