"""Write the human-readable source/decision record from the checked-in calibration manifest."""
import json
from inventory import ROOT

report=json.loads((ROOT/'docs/ai/reference/bread-mounted-scale.json').read_text(encoding='utf8'))
lines=['# 旧面包挂载弹药：保留比例的尺寸调整', '',
'用户最后修订优先：不要把导弹拉成长细杆，尽量保留原比例。最终版所有弹药均为等比缩放；不再分别硬套现实长度和弹径。现实数据用于判断大小级别，不能将游戏模型称为准确复刻。', '',
'全部原型识别均为外形、词条和同系列资源的**推测**，不改物品游戏名称。低置信度巡航弹以 AGM-86 作比较，但整体放大限制为原长的 1.5 倍，最终约 3.96 m，并未硬拉至参考资料的 6.32 m。', '',
'## 实现范围', '',
'- 34 种在用弹药、81 个原模型文件、99 个独立弹药分组、35 个飞行渲染入口。单挂架与复合挂架分别保持自己的挂点；1112 个挂架元素不缩放。',
'- 挂载变换固定弹体上侧接触面和原挂位中心；实体变换保留原网格中心。物品/方块模型与飞行模型独立测量，因为原作有不同网格、折翼/展翼状态。',
'- 原几何元素、UV、贴图文件和物品 display 参数保持不变；客户端加载器在资源烘焙时处理分组变换。每帧不解析 JSON、不增加实体或网络消息。',
'- MunitionDisplay 远距代理沿用实体 renderer 的同一变换，不额外缩放一次。',
'- 空空弹属于机载挂载范围。SAM、垂发、地面独立发射器壳体、火箭巢壳体及新增自研重型火箭排除。远程火箭也能装通用挂架，故其弹体纳入；独立发射器不改。',
'- 三种新增空投雷借用了燃烧弹模型：为它们保存原尺寸父模型，避免此次调整影响排除项。',
'- 制导、伤害、弹药消耗、注册 ID、存档、服务端碰撞均未改变。', '',
'## 前后对照', '',
'以下是从同一资源生成的独立预览，不是游戏截图。左右相机比例一致，每个网格 1 m。', '',
'![导弹与挂架前后对照](bread-mounted-scale/missiles.webp)', '',
'![航弹和复合挂架前后对照](bread-mounted-scale/bombs-and-racks.webp)', '',
'## 逐项参考与实际选择', '',
'“参考弹径”来自公开外廓资料；最终模型保留原长宽比，因此不保证模型弹径/翼展与实物相等。旧方块模型的“弹体宽”是主弹体包围盒宽度，并非圆柱数学直径。70 mm 火箭弹头组合不明，保留原总长。', '']
for p in report['profiles']:
    lines += [f"- **{p['label']}**（`{p['id']}`）：{p['reference']}，**推测**。参考长 {p['target_length']:.3f} m、参考弹径 {p['target_body_width']:.3f} m；实际长 {p['applied_length']:.3f} m，等比缩放。{p['reason']} [外廓来源]({p['source']})"]
lines += ['', '## 排除与边界', '']
for key,note in report['excluded'].items():lines.append(f'- `{key}`：{note}')
lines += ['', '## 复现与验证', '',
'在仓库根目录运行，Python 工具需要 numpy；图像合成另外需要 Pillow。生成器读取固定基线，重跑会重建这些目标文件，不用于无审查覆盖未来模型更新。', '',
'```text',
'python tools/ai/bread_scale/calibrate.py --write',
'python tools/ai/bread_scale/validate.py',
'python tools/ai/bread_scale/preview.py',
'python -m http.server 8789 --directory build/bread-scale-preview',
'gradlew.bat -I tools/ai/bread_scale/checks.gradle breadModelProbe reobfJar --offline',
'```', '',
'打开 `http://127.0.0.1:8789/comparison.html`。预览使用仓库已有 Three.js 模块，原贴图按父子资源关系解析。', '',
'几何验证：34 个档案、99 个变换的长宽比和长度、挂点高度、原贴图/UV/几何不变、35 个实体网格与原中心、纹理继承以及源码变更范围。',
'Forge 烘焙验证：81 个模型 × 16 种旋转，共 1296 次，334656 个四边面；核对变换后的坐标、UV、静止挂架逐字节不变、继承纹理有效和重复分组索引拒绝。测试启动原版注册表与内存 Forge 默认配置，使用虚拟图集，不启动世界。',
'浏览器预览：81 组前后图已渲染，无页面错误；重点检查 Hellfire、Phoenix、巡航弹、三联航弹与四联导弹挂点。',
'游戏中的 VS 组装、各朝向实装挂架、发射切换和资源重载仍需实机验收；不能把编译或独立预览称为实机通过。构建/推送最终结果见任务卡。', '',
'## 本次避坑', '',
'旧 custom 父模型通常不绑定纹理，由 item/block 子模型绑定。不能将它们机械拆成自带固定贴图的复合模型，否则会丢继承贴图或串色。变换在最终继承上下文中烘焙，并保留原 UV。',
'原型分析不确定时应降低尺寸修正幅度；分别强套长度与直径会破坏原像素轮廓。用户已否定该方案，最终不采用。',
'头less 烘焙工具最初未初始化注册表/Forge 配置而失败；补充测试环境初始化后通过，生产模型代码未用吞异常或降级绕过。', '']
(ROOT/'docs/ai/reference/bread-mounted-scale.md').write_text('\n'.join(lines),encoding='utf8')
