# RIM-162 ESSM 模型交付

依据用户发射照片制作，按窄前段的 Block 1 外形取型。保留长边条翼、四片尾舵、黄/棕识别环和尾喷口。未把RIM-7的大中翼套在本模型上；不含发射火焰实体、挂架或弹筒。

文件：rim162_essm.bbmodel（可编辑且内嵌贴图）；rim162_essm.png（256×256像素材质）；ModelRim162Essm.java（1.20.1风格实体模型候选）；OBJ/MTL（通用查看）；preview.png、orthographic.png。Java留在文档资产目录，不自动注册进游戏。

尺寸：公开长度12英尺=3.6576米，主弹体直径10英寸=0.254米，前段8英寸=0.2032米。翼尖总宽/高0.61米仅按图片的美术估值，不声称官方尺寸。外包围尺寸约3.66×0.61×0.61米。建议1格=1米，默认实体缩放1.0；不要再乘前面玛瑙模型的1.6。原始模型单位16=1格，长度约58.52单位。

坐标：Blockbench/OBJ鼻端+Y，Java鼻端-Y，模型中点在原点，四尾舵独立分组。接入时显式注册模型层及贴图，按现有fleet渲染朝向适配；无需负Y缩放。保持有厚度翼面及entityCutoutNoCull，检查双面、物品栏独立缩放和光影；不要用碰撞箱决定显示比例。本次不改气动、射程、伤害或现有jar。

参考：[美国海军ESSM Block 1资料](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168978/evolved-seasparrow-missile-block-1-essm-rim-162d/)；用户提供的发射图。官方资料用于长度/直径及前后段差异，翼面轮廓、识别环位置和尾部细节按照片美术近似，不是制造图。

复现：python tools/ai/build_rim162_model.py；Python需要Pillow/NumPy。生成器复用项目鱼叉的立方体、UV及离线光栅预览流程。验证见validation.json；预览为真实导出几何渲染，不是游戏截图。Blockbench GUI和Minecraft实机尚未验证。

当前游戏接入工作见 [舰载武器接入卡](../../tasks/2026-10-16-naval-weapons-integration.md)，分支 `feat/naval-weapons-integration`。下文原“仅美术”状态属于初始资产阶段；本轮完整游戏包另行封存，不使用原美术分支候选覆盖整合包。
