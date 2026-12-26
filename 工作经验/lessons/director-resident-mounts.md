# 导出时船身仍在，活动机构消失

## 先分辨现场和回放

旧样片的船 6 在 04:33:06 被 AIPool.reset 回收，27 个肢段拆除，04:33:21 后才重新导出。轨迹的方块外壳仍可绘制；重机枪的静态模型为空，依赖 BreadHmgRenderer，活动结构依赖原生实体。不要用放宽视锥、强制常显或再画一套网格掩盖卸载。

用 workspace.py log 分组后对照回收时间及 [DirectorTrace]。先看镜头首帧和中帧 camera / cull、stage、Flywheel，再按船 ID 看动态实体归属、变换误差、视锥、实际分派与 Create 矩阵。BE 分开看注册、列表和 BER。视野外无需强行绘制，BER 被调用也不能证明没有被装甲遮住，须从成片核对机位。

## 依赖与例外

v2 保持 hull 元组兼容，occupiedMounts 与 activeMounts 是有上限的船厂坐标集合，随 take 释放，不读取任意 BE 数据。S50、Create 轴承、重机枪、CBC 炮座检查原船和部件，已装配的肢体与活动轴承还核对原生实体。缺失时最多等 5 秒，仍不齐中断并保留已有清单。原生部件取现场同步姿态，不能复原已回收的关节状态。

N1000 首次实拍误报 track_giant_sprocket 的 part=0。hasBlockEntity 只说明方块类型，工厂只在轴端产生实体。新 take 记实际占位，旧 take 按原工厂规则筛选。不可对整车所有格子要求 BE，也不可全车跳过 BE。

## 分段黑帧与验证

分段 PTS 都从零开始。旧片第 464 帧源 Y=97，quiet_build 默认重新淡入，输出 Y=16。默认画面淡化仅用于首尾，片中需显式指定；音轨独立处理。原片 655 帧源图、重剪 661 帧核过。新机位遇到未编完的地形时用单独预拍镜头，主时间线不收录。

证据在 D:/CodexBuilds/director1227-live-8ad6ec4bfb5c 和 D:/CodexBuilds/director1227-promo38。隔离实机验证范围见[任务卡](../../docs/ai/tasks/2026-12-27-director.md)。
