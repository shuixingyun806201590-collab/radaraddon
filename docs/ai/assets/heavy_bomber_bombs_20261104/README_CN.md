# 轰炸机三档常规航弹

2026-11-04，原创像素美术。按用户后续提供的接入会话截图，现补交至 `art/weapon-style-studies-20261104` 分支，便于接入会话取用；不构建或替换 jar。

![三档对照](three_sizes.png)

## 本轮资源

- `heavy_1`：中型，参考 Mk 83 的低阻外形，标 `240KG`，长约 4.05 格。
- `heavy_2`：重型，参考 Mk 84 的较粗弹体，标 `540KG`，长约 4.70 格。
- `heavy_3`：大型，参考 M118 的饱满弹体和宽尾翼，标 `870KG`，长约 5.20 格。
- 各款包含 `.bbmodel`、独立 `.png`、静态 `.obj/.mtl`、斜视及六视图。BB 贴图内嵌，OBJ 一单位一格，BB 一格 16 单位。
- `six_bombs_display.bbmodel` / `.png` 和 `six_bombs_preview.png`：每档两枚，共六枚，六个独立顶层组便于移动。这是陈列工程，不是挂架、舱位或游戏装载功能。
- `mount_interfaces.json`：两点游戏挂接坐标；`validation.json`：三款尺寸及检查结果。

## 风格与接口

连续八面弹体、低对比局部像素阴影、四色灰绿尾部、四片有厚度且接实的尾翼；色带和文字走贴图。三款保持已有 110KG 样板的画法，分别改变长径比、头部过渡与尾翼尺寸，没有给表面堆装饰方块。

双挂耳尺寸和 0.75 格间距沿用已接受的游戏美术接口，不是现实飞机悬挂标准。由于弹体半径不同，挂耳高度随之提高；已有挂轨需要按接口高度对齐。未缩小大弹体来宣称旧 2×2×2 六发舱兼容；那套紧凑装配本身使用过半尺寸载荷，不能与这些独立工程混为一谈。

## 标识来源

仍遵循用户要求：弹体只写数字与 KG，不写具体型号和 TNT 字母；其含义为原型参考当量，不是整弹重量。

本次统一采用 REASeuro / 荷兰 RVO 的 [2020 年 IJmuiden Ver 报告，图 35，印刷页 68 / PDF 第 71 页](https://offshorewind.rvo.nl/file/download/c076ab4b-bd84-431c-aa39-62c8b4a71177/ijv_20200514_uxo-desk-study_reaseuro.pdf#page=71)。已实际渲染并查看该页，只读取横轴上 Mk83 mod 3/4/5、Mk84 mod 1–7、M118 三个标记，分别约 240、540、870 kg，并按约 10 kg 精度取整用于外观。它们是图表近似读值，不是假定所有装填版本都有统一精确当量；没有根据图表计算任何伤害或作用距离。来源元数据保存于生成器旁 `labels_source.json`。尚未绑定游戏爆炸参数。

外形照片：Mk83/Mk84 的[博物馆照片](https://cdn.defence24.pl/2025/01/27/originals/lQ1zMbpWguJJpQGDE1uTYJNkdOy6fSEt18XQTu9l.jpg)；M118 的[美国空军博物馆照片入口](https://www.nationalmuseum.af.mil/Upcoming/Photos/igphoto/2000547177/)，官方页抓取 403，本轮查看[该照片的公共镜像](https://en-academic.com/pictures/enwiki/77/M-118Bomb.jpg)。只观察外壳轮廓，未复制第三方模型、贴图或展示台；照片与报告不包含在资源包中。

## 检查与重建

已重新读取生成的 BB JSON，检查三款 UV 范围、唯一 UUID/层级、内嵌/外置贴图一致、四翼根部和挂耳底座接触。六枚陈列检查独立组、合并图集 UV 和六个包围盒互不重叠。已查看实际模型渲染的斜视、六视图及双侧文字。

已另补 [加大贴墙挂架的装配与投放演示](rack_demo/README_CN.md)。未执行 Blockbench GUI 往返或游戏导出/注册。free/mesh BB 和 OBJ 是美术工程，不能直接等同于已接入 Minecraft。用户视觉定稿待验。

源码 `art/heavy_bomber_bombs_20261104/make_bombs.py`，配置 `specs.json`。Python + NumPy + Pillow；从包根运行 `python art/heavy_bomber_bombs_20261104/make_bombs.py`。资源包保留目录结构，包含六个共享几何/渲染源文件；Windows 中文预览使用微软雅黑。
