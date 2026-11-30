# 体积云：矩阵阶段与远地形细线

2026-12-01，Forge 47.3.32 / 海猴。源码 b7b8212ec847，候选3E83FCE3；后台实机专项通过，整体天气视觉/性能仍待任务卡验收，未部署。

## 症状与已证实根因
- 初始化、draw计数与GL error均正常也可能没有云。此整合包的AFTER_LEVEL pose已不是世界相机；R1/R2显卡读回证明inverseView等同inverseProjection。必须在世界阶段保存矩阵，后续合成使用同一帧保存值。
- 云内地平线出现一像素蓝色横线。R6原始纹理证实1311像素被上采样全部拒绝：本像素地形深度54..70km、邻像素天空深度1e7，但云最多积分14km。深度不同，实际遮挡结果却相同。

## 修复与边界
AFTER_WEATHER保存世界view/projection与主目标深度，AFTER_LEVEL再合成。原blit失败的具体格式原因未证实，不写成通用结论。
云积分及metadata、全分辨率合成统一使用径向距离，并裁至云积分上限。远于该范围的地形和天空视为同一无遮挡情况。只裁渲染比较值，不改游戏远景距离或地形。
不要通过放宽所有深度容差或整体模糊掩盖：会把云涂到近处飞机上。

## 回归证据
台架 D:/CodexBuilds/radar-bench-1129/cloud-1201。
R6 runs/20261201-060528-candidate-9d220 的cloud-photos/pixel-proof*.json：同份数据错误拒绝1311→0，平均alpha 0→0.9914，飞机<30格仍alpha<0.01。
R7 runs/20261201-061702-candidate-23fbc：修复包实飞END，GL error 0，s7-7.png横线消失；pixel-proof-native.json通过。另实点Esc入口及四种开关组合并检查保存。
照片/同步GPU读回/录制会改变帧时间，严禁充当性能样本。独立GPU渲染也不是Minecraft实机。性能用独立无截图的同航线配对，记录jar、探针、世界模板及设置哈希。

## 资源与无效方向
单尺度噪声加模糊会产生石墙或气泡，前两预览被用户否决。改用分层形状/侵蚀不代表自动通过艺术验收。
原始GPU噪声资源需在.gitattributes标binary，防换行转换。通道配方引用TileableVolumeNoise时随包保留MIT许可。
