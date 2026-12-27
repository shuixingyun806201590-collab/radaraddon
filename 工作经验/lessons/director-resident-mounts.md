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

## 远切地形与实兵重影

仅移动 Camera 不会改变玩家订阅。集成服用距离 2 的短期区域票维持实体模拟，按 FULL 外扩两圈反推预算，先退旧票再加新票。Forge 强制模拟索引必须用相同的 forceTicks=true 显式退票，不能只等过期。用 DistanceManager.shouldForceTicks 与 getForcedChunks 分别核验内存强制模拟和永久列表。

先查目标 UUID 和区块是否真的已从客户端卸载，等待旁观订阅、目标邻块与近景网格，再看导出首帧。TK-017 director-anchor01 已查到一个 UUID 同屏两具模型。SiegeSoldierRenderer 直接继承 EntityRenderer，绕过 RenderLivingEvent。只对回放本帧已有的 UUID 取消实兵 shouldRender，保留实体同步。复核实兵绘制时钟、代理模型和 PNG，见[192 格验收](../../docs/ai/tasks/2026-12-27-director-anchor.md)。

## 断件与联机时钟

TK-017 隔离服装不出 S50 时先看蓝图缺块和 TAOV 核心绑定。缺 Railways、Copycats 时有 1053 个缺块，恢复依赖后四腿一爪装配成功。不要放松阵营或所有权判定。

在软件渲染下，200 个客户端 tick 曾只收到 33 种关节姿态。先等 VS 装配后质心稳定，再把集成服同 tick 的锚点、旋转、质心、缩放及关节一起入队。船体和关节使用不同步的变换会造成支撑脚漂移。按实际触地事件对齐服务端日志，区分多足同拍与声音重复。

只比事件数量会漏过 3–4 tick 的残骸提前出现。按船号、原服务端时刻和残骸 UUID 匹配，校验原件末帧、首个断件姿态和事件帧。炮管剥离后 VS 包围盒可保留无块的角，检查活动区块集合。确认殉爆的输入来源，直接向核心施伤不算主炮命中。复现见[原生联验](../../tools/director/nativecheck/README.md)。

## 侧向开炮和灰石炮塔的分项核验

先对齐服务端出生刻与客户端采样刻。v3t 的 AP 弹 e5595d91 是在录制刻 202 出生、217 命中，客户端从 205 才有实体。不能把首个客户端采样当成炮口。用同船位置、枢轴和炮塔局部四元数测管轴，检查与真实出生点的垂距及首段飞行夹角。实体出现不代表轴向正确，CBC 模型另读 orientation。

同 UUID 的 Create 炮塔要在 applyLocalTransforms 后、光照与相机矩阵合成前还原局部姿态。旧跨场素材 v3m 的 14 号装配有 437 格，170 格 Copycat 未录视觉槽。只允许同船且局部坐标和方块状态全相等的装配提供材质。核对 donor 数和实拍画面。禁止按车名猜材质。以上录制数据已离线核对，修复后实机画面待验。
