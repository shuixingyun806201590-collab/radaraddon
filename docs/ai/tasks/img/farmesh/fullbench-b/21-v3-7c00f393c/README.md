# 台架B · test/guided-v3-review@7c00f393c（V3，common 改名）BSL 黄昏

整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位 3860.5,160,-767.5 yaw90 pitch4，time 12500，昼夜循环冻结。
- Java 编译通过（reobfJar --offline + sealCores，0 错误），SHA-256 94e08b96…63d6c7（BENCHKEY）。
- GLSL：日志无任何着色器编译/链接报错，无 "V3 edge MRT unavailable"；GL debug 0；after its composite 156 帧，0 releases；FAR-MESH on，1101/1101/1101。
- 跳变（66265 / acd5a / 699b / V3）：x=700 3.0 / 3.3 / 3.3 / 2.7；x=1000 44.7 / 6.3 / 36.0 / 13.3；x=1150 38.0 / 17.0 / 30.7 / 19.3。
- 平均色（V3 / 同帧关网格）：台地山 205,129,59 / 209,130,58；树丛 224,166,79 / 236,167,77；橙区 204,127,62 / 204,127,61。
- 四联图 edge-66265-acd5a-699b-V3.png：V3 没有 699b 的亮边和雾斑，台地山颜色正常；交界仍可辨，但比 699b 柔得多，略逊于 acd5a。
- 前景差：平均 11.75，但差异来自近处区块仍在加载（开网格那张有缺块，关网格那张晚约 20 s 已补齐，见 on-vs-off.png、diff-V3-vs-meshoff-x4.png）和天空的云，不是网格造成的。这一轮仍没有有效的前景差数据。
- 读回（meshpix.txt）：dhDepth() 返回纹理 id 87，DhGroundMeshDh.depthTex 也是 87，**两者相等**。其余像素值与 17-2dfa9901e 相同（台地山 sceneCopy 1.0、Iris DH 深度约 0.955、colourTex alpha 255）。
