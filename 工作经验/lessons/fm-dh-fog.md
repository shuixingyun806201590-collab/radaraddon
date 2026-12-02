# DH 旧山、云雾轮廓与时间重建

2026-12-02；基线 `integrate-20261014@df5ab3729`。水面阻塞、整包/实机未验；台架与旧失败见[任务卡](../../docs/ai/tasks/2026-12-02-farmesh-dh-cloud.md)。

## 地面覆盖与近区规则
- 铲平后旧山露出：像素深度不能表示列归属。本帧世界/相机 opaque pass、同代上传容器的最终 CPU 顶点才是证明；不能用配置半径、数据库、GPU 读回或旧帧代替。
- section 可部分空。只压完整 16 格覆盖，再合并已满四子块；非空 section 不等于满外框，部分区块仍用像素深度。Atlas 整数世界原点+局部偏移，负坐标 floor；深度有效与覆盖完整分开。
- **水面未解**：opaque 海床不证明水面归属；候选判水前统一 discard、DOWN 面、DH 额外近裁剪仍有反例。旧 `FarDhYield` 写 0 深度跨 G/W 挡住更近水面，已用生产 GLSL 复现；全放开水又会淹低处干地。
- DH 未知全局停画待修；近区未知用有限方框保护。DH 活跃用 deferred composite 避免 AFTER_SKY 过早，同步清理 FBO。几何远面估计不证明深度；雾盘禁列剔除，整数 sampler 独占单元，GL/游戏缓存同步。
- DH 3.2 近面方法改名、远面为 float，旧反射/Integer 强转异常后永久失效。两版 raw near 均可能未经过 7.5 限制；用实际 `dhProjectionMatrix.m23/(m22-1)` 并校验正向透视，far 保留有效字段，避免极远矩阵消减。
- 高速同时解除 shader 方框和 composite loadedHalf 名义禁画，仍让位真实列。每 tick 三维相机速度或服务端恢复信号触发，G/W 同帧锁存、慢速滞回退出。
- vanilla ViewArea 槽取模，须核对 RenderChunk.origin；Embeddium 0.3.31 查绝对 section。完整 256 表面与所需 compiled section 才证明列；五点/16 区块圆不能代替实际 RD32 方窗。冷扫有预算，pending 不宣称覆盖；移窗/缩圈释放旧区块引用。

## 云深度与时间教训
- 细轮廓无低分辨率支持，旧 composite 输出透明、resolve 标无支持为有效；三项旧 GLSL 失败已复现，不代表用户 jar 全部黑线已定位。共用深度/积分器，超积分距离等同天空；缺支持补算自身射线，真实 clear 保持透明。云平均距离不是最近边界。
- `long ticks + float partial` 先丢精度，再赋 double 无效。2²⁴ ticks（20 TPS 约 9.7 天）跳 100ms，绝对 float Time 再量化，与 WindDelta 失配。只强转 double 不足：CloudMotion 先做 long tick 差求 dt；96000/48000/20000/8000/10000/900/1800 七个独立水平周期，CPU 先整数取模再合成相机/风相位。XZ 每 tick 30/100、9/100 格，100×周期闭合两轴，不能截断。GPU XZ 相机相对、Y 世界高度；march/composite 同相位，重投影用真实相机差/dt。
- 四相位 selected 是本射线实测，须在历史拒绝前作为回退；实测透明不能被邻云改写。未 selected 的空间估计只供显示，不能证明本射线有云/clear 或刷新年龄。透明历史参与加权年龄，勿用极小旧邻居令整像素过期。
- 颜色/metadata 校验同一四 texel，非法/过期/遮挡 tap 不贡献颜色；最近邻深度不能认证双线性邻色。有效权重作置信度，不能把极小 tap 归一成整云。clear 须覆盖当前整条有效射线，旧遮挡前透明不证明新露出的远方；单 tap/合并结果微小残留分类一致。
- 深度按 opacity 贡献混合：`(freshDepth*freshMass + oldDepth*oldMass)/(freshMass+oldMass)`。透明回退没有云深度；降置信度应淡颜色，不能把云深度拖到 scene，造成下帧拒绝/复活。

入口：`dhground/client/cloud/CloudMotion.java`、`CumulusRenderer.java`；`shaders/cloud/{volume.glsl,resolve.frag,composite.frag}`。时间缺陷初版即有；四相位历史见任务卡 §11，不能全归优化。

## 无效试法与证据边界
- 只调顺序/depth bias/有 DH 深度才丢弃，空气中旧山仍露出；名义距离或 section 外框会吞空地。放宽全部雾深度容差/统一模糊会越过近物体。
- 只设正确纹理参数不检查原生 GL 错误，上传失败不一定抛 Java 异常。只删低 opacity 提前返回或调历史权重也不足：缺测 mean=scene 后仍会拒绝历史。
- 云中间方案过保护合同却加重四相位摆动，已拒绝；截图、单次非零 alpha、无 NaN 不证明运动稳定。最终 GL 结果见任务卡 §12。

[测试说明](../../tools/ai/farmesh_cloud_regression/README.md)；[报告](../../docs/ai/evidence/farmesh-dh-cloud-20261202/README.md)。历史 cloud 13/13、coverage 27/27 不覆盖水面反例；近区证据与旧接线 18 失败保留。RD32 冷证明 34 帧不是性能测量；外部 API fixture 不代表 Forge/Mixin 实机通过。

实机仍需原机场、DH 开关/距离、换世界/瞬移、光影、高空俯视及连续飞行；补算须同场景测帧时，软件 GL/截图不证明性能改善。DH 仅核对官方 1.20.1 的 2.4.5-b/3.2.0-b，未知结构停用桥接。
