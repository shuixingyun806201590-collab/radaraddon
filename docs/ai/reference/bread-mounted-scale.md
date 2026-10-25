# 旧面包挂载弹药：保留比例的尺寸调整

用户最后修订优先：不要把导弹拉成长细杆，尽量保留原比例。最终版所有弹药均为等比缩放；不再分别硬套现实长度和弹径。现实数据用于判断大小级别，不能将游戏模型称为准确复刻。

全部原型识别均为外形、词条和同系列资源的**推测**，不改物品游戏名称。低置信度巡航弹以 AGM-86 作比较，但整体放大限制为原长的 1.5 倍，最终约 3.96 m，并未硬拉至参考资料的 6.32 m。

## 实现范围

- 34 种在用弹药、81 个原模型文件、99 个独立弹药分组、35 个飞行渲染入口。单挂架与复合挂架分别保持自己的挂点；1112 个挂架元素不缩放。
- 挂载变换固定弹体上侧接触面和原挂位中心；实体变换保留原网格中心。物品/方块模型与飞行模型独立测量，因为原作有不同网格、折翼/展翼状态。
- 原几何元素、UV、贴图文件和物品 display 参数保持不变；客户端加载器在资源烘焙时处理分组变换。每帧不解析 JSON、不增加实体或网络消息。
- MunitionDisplay 远距代理沿用实体 renderer 的同一变换，不额外缩放一次。
- 空空弹属于机载挂载范围。SAM、垂发、地面独立发射器壳体、火箭巢壳体及新增自研重型火箭排除。远程火箭也能装通用挂架，故其弹体纳入；独立发射器不改。
- 三种新增空投雷借用了燃烧弹模型：为它们保存原尺寸父模型，避免此次调整影响排除项。
- 制导、伤害、弹药消耗、注册 ID、存档、服务端碰撞均未改变。

## 前后对照

以下是从同一资源生成的独立预览，不是游戏截图。左右相机比例一致，每个网格 1 m。

![导弹与挂架前后对照](bread-mounted-scale/missiles.webp)

![航弹和复合挂架前后对照](bread-mounted-scale/bombs-and-racks.webp)

## 逐项参考与实际选择

“参考弹径”来自公开外廓资料；最终模型保留原长宽比，因此不保证模型弹径/翼展与实物相等。旧方块模型的“弹体宽”是主弹体包围盒宽度，并非圆柱数学直径。70 mm 火箭弹头组合不明，保留原总长。

- **反辐射导弹（物品）**（`arm_missile`）：AGM-88 外形家族，**推测**。参考长 4.166 m、参考弹径 0.254 m；实际长 4.166 m，等比缩放。尖鼻、前部控制翼与反辐射词条，按 HARM 家族推测；尺寸采用 NAVAIR 同壳体 AQM-88A 的英制外廓，避开部分网页错误换算。 [外廓来源](https://www.navair.navy.mil/product/AQM-88A)
- **光学制导导弹**（`tvguidedmissile`）：GBU-15 外形级别，**推测**。参考长 3.910 m、参考弹径 0.457 m；实际长 3.910 m，等比缩放。光学头与大滑翔翼、人在回路词条；按 GBU-15 外形尺寸推测，不修改游戏动力。 [外廓来源](https://www.af.mil/AboutUs/FactSheets/Display/tabid/224/Article/104578/gbu-15.aspx)
- **高爆破甲火箭弹**（`farrocketsexplosion`）：122 mm GRAD 外形级别，**推测**。参考长 2.870 m、参考弹径 0.122 m；实际长 2.870 m，等比缩放。长杆弹体、尾部稳定翼，作为可挂载远程火箭按 GRAD 尺度推测；不改变独立发射器。 [外廓来源](https://vexcron.com/wp-content/uploads/2024/07/VEXCRON-COMPANY-PROFILE.pdf)
- **燃烧火箭弹**（`farrocketsfire`）：122 mm GRAD 同壳体外形级别，**推测**。参考长 2.870 m、参考弹径 0.122 m；实际长 2.870 m，等比缩放。沿用高爆火箭同壳体尺寸；涂装和玩法不对应某一实物变型。 [外廓来源](https://vexcron.com/wp-content/uploads/2024/07/VEXCRON-COMPANY-PROFILE.pdf)
- **白磷火箭弹**（`farrocketswp`）：122 mm GRAD 同壳体外形级别，**推测**。参考长 2.870 m、参考弹径 0.122 m；实际长 2.870 m，等比缩放。沿用同壳体外观尺度；不参考或实现真实载荷。 [外廓来源](https://vexcron.com/wp-content/uploads/2024/07/VEXCRON-COMPANY-PROFILE.pdf)
- **集束火箭弹**（`farrocketscluster`）：122 mm GRAD 同壳体外形级别，**推测**。参考长 2.870 m、参考弹径 0.122 m；实际长 2.870 m，等比缩放。沿用同壳体外观尺度；不对应某一实物变型。 [外廓来源](https://vexcron.com/wp-content/uploads/2024/07/VEXCRON-COMPANY-PROFILE.pdf)
- **激光制导火箭弹**（`farrocketlaserguided`）：122 mm GRAD 同壳体外形级别，**推测**。参考长 2.870 m、参考弹径 0.122 m；实际长 2.870 m，等比缩放。游戏激光制导版本仍沿用同壳体外廓，不宣称为现实型号。 [外廓来源](https://vexcron.com/wp-content/uploads/2024/07/VEXCRON-COMPANY-PROFILE.pdf)
- **航空炸弹(物品）**（`bombitem`）：FAB-500 尺寸级别（早期圆柱外形），**推测**。参考长 2.500 m、参考弹径 0.450 m；实际长 2.500 m，等比缩放。钝头圆柱与箱形尾翼更像早期苏式炸弹，不按流线 Mk 84 拉长；依据 1941 年公开外廓上限作风格化尺寸参考，非 M-54/M-62 的精确复刻。 [外廓来源](https://wki.istmat.org/node/58586)
- **核炸弹(物品)**（`nuclearbombitem`）：同壳体重型炸弹外形级别，**推测**。参考长 2.500 m、参考弹径 0.450 m；实际长 2.500 m，等比缩放。与重型航弹完全同形的虚构涂装版，沿用同壳体尺度；不声称对应现实核武器型号。 [外廓来源](https://wki.istmat.org/node/58586)
- **毒气炸弹（物品）**（`gasbombitem`）：CBU-87 形状级别的圆柱容器，**推测**。参考长 2.337 m、参考弹径 0.396 m；实际长 2.337 m，等比缩放。白色平头圆柱与尾翼；仅用常规撒布器外廓作美术参照，不将游戏毒气弹认定为现实化学武器型号。 [外廓来源](https://www.bulletpicker.com/pdf/Weapons-File-2003.pdf)
- **高阻炸弹（物品）**（`highresistancebomb`）：Mk 82 炸弹家族（收拢尾部），**推测**。参考长 2.220 m、参考弹径 0.273 m；实际长 2.220 m，等比缩放。细长通用弹体与收拢阻力尾部，按 Mk 82 尺寸级别推测；保持旧尾部状态，不声称尾部附件与某实际批次一致。 [外廓来源](https://mapsairmuseum.org/wp-content/uploads/2024/02/Mark-82-500-lb-Bomb.pdf)
- **火箭弹**（`rockets`）：70 mm 航空火箭尺寸级别，**推测**。参考长 1.844 m、参考弹径 0.070 m；实际长 1.844 m，等比缩放。小口径折叠尾翼火箭；只校准 2.75 英寸级口径，弹头组合不明，保留原总长（不是实物长度断言）。 [外廓来源](https://www.gd-ots.com/wp-content/uploads/2017/12/GDOTS-Hydra70-10-18-16-1.pdf)
- **空对地导弹（普通）**（`agmmissile_1`）：AGM-65 Maverick，**推测**。参考长 2.489 m、参考弹径 0.305 m；实际长 2.489 m，等比缩放。黑色光学头、长弦三角翼，外形接近 Maverick。 [外廓来源](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168374/agm-65-maverick-guided-missile/)
- **空对地导弹（攻顶）**（`agmmissile_2`）：AGM-65 外形家族，**推测**。参考长 2.489 m、参考弹径 0.305 m；实际长 2.489 m，等比缩放。与一型共用外形，仅按同壳体家族推测；攻顶玩法不代表实际 AGM-65。 [外廓来源](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168374/agm-65-maverick-guided-missile/)
- **空对地导弹二型（物品）**（`agmmissile_3`）：AGM-65 尺寸级别，**推测**。参考长 2.489 m、参考弹径 0.305 m；实际长 2.489 m，等比缩放。光学头与短翼混合造型，型号低置信度；以同系列 Maverick 尺寸级别统一。 [外廓来源](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168374/agm-65-maverick-guided-missile/)
- **空对地导弹攻顶二型（物品）**（`agmmissile_4`）：AGM-65 尺寸级别，**推测**。参考长 2.489 m、参考弹径 0.305 m；实际长 2.489 m，等比缩放。三型的攻顶版本；同壳体家族推测，非真实型号确认。 [外廓来源](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168374/agm-65-maverick-guided-missile/)
- **近距离空空格斗导弹**（`closemissile_1`）：AIM-9 家族，**推测**。参考长 2.870 m、参考弹径 0.130 m；实际长 2.870 m，等比缩放。细长红外弹与尾翼，保留旧翼形；尺寸参考 AIM-9，不能确定具体批次。 [外廓来源](https://www.af.mil/About-Us/Fact-Sheets/Display/Article/104557/aim-9-sidewinder/)
- **近距离格斗导弹二型（物品）**（`closemissile_2`）：AIM-9M 家族，**推测**。参考长 2.870 m、参考弹径 0.130 m；实际长 2.870 m，等比缩放。前舵、尾翼与光学头更接近 Sidewinder。 [外廓来源](https://www.af.mil/About-Us/Fact-Sheets/Display/Article/104557/aim-9-sidewinder/)
- **中距离空空导弹**（`medium_missile`）：AIM-120 家族，**推测**。参考长 3.660 m、参考弹径 0.178 m；实际长 3.660 m，等比缩放。尖锥头、两组小翼；实体使用历史 Missile2 模型，独立测量。 [外廓来源](https://www.af.mil/News/Fact-Sheets/Display/Article/104576/aim-120-amraam/)
- **远距离空空导弹**（`far_missile_1`）：AIM-120 尺寸级别，**推测**。参考长 3.660 m、参考弹径 0.178 m；实际长 3.660 m，等比缩放。与中距弹相近的尖锥小翼外形，远距名称不能确定型号；采用同家族尺度。 [外廓来源](https://www.af.mil/News/Fact-Sheets/Display/Article/104576/aim-120-amraam/)
- **远距离空空导弹二型（物品）**（`far_missile_2`）：AIM-54A Phoenix，**推测**。参考长 3.960 m、参考弹径 0.380 m；实际长 3.960 m，等比缩放。较粗弹体与长弦翼，接近 Phoenix；采用 A 型公开外廓。 [外廓来源](https://www.navair.navy.mil/node/12701)
- **中型航空炸弹(物品）**（`medium_bombitem`）：Mk 82，**推测**。参考长 2.220 m、参考弹径 0.273 m；实际长 2.220 m，等比缩放。普通航空炸弹的尖头、尾翼与 500 磅级外形；实体原长与物品不同，分别校准。 [外廓来源](https://mapsairmuseum.org/wp-content/uploads/2024/02/Mark-82-500-lb-Bomb.pdf)
- **小炸弹**（`littlebombitem`）：Mk 81，**推测**。参考长 1.880 m、参考弹径 0.229 m；实际长 1.880 m，等比缩放。小型通用炸弹，按 250 磅级 Mk 81 推测；保留旧尾翼。 [外廓来源](https://mapsairmuseum.org/wp-content/uploads/2024/02/Mark-81-250-lb-Bomb.pdf)
- **集束炸弹（物品）**（`clusterbombitem`）：CBU-87/B 外壳，**推测**。参考长 2.337 m、参考弹径 0.396 m；实际长 2.337 m，等比缩放。平头圆柱撒布器与尾部稳定翼；采用 USAF 2003 外廓数据。 [外廓来源](https://www.bulletpicker.com/pdf/Weapons-File-2003.pdf)
- **钻地弹（物品）**（`earthpenetratorbombitem`）：BLU-109 低阻完整弹外形，**推测**。参考长 3.734 m、参考弹径 0.368 m；实际长 3.734 m，等比缩放。长圆柱穿透弹，按带低阻尾翼的完整外形参考，不把裸弹体长度当总长。 [外廓来源](https://www.bulletpicker.com/pdf/Weapons-File-2003.pdf)
- **凝固汽油炸弹(物品）**（`fire_bombitem`）：BLU-27/B 外形级别，**推测**。参考长 3.302 m、参考弹径 0.470 m；实际长 3.302 m，等比缩放。银色长罐与稳定尾翼；参考公开完整弹外廓，非其内部结构。 [外廓来源](https://www.bulletpicker.com/pdf/TM-9-1325-200.pdf)
- **激光制导炸弹（物品）**（`jdam_1`）：GBU-12 Paveway II，**推测**。参考长 3.277 m、参考弹径 0.279 m；实际长 3.277 m，等比缩放。名称虽叫 JDAM，模型具有前部激光导引头/舵面，应按 Paveway 外形参考。 [外廓来源](https://www.af.mil/News/Art/igtag/bombs/)
- **复合制导炸弹（物品）**（`jdam_2`）：GBU-10 Paveway II 尺寸级别，**推测**。参考长 4.496 m、参考弹径 0.457 m；实际长 4.496 m，等比缩放。大弹体、激光头和大尾翼；采用 USAF 插图标注的 14 ft 9 in 版本，不混用其它尾翼批次长度。 [外廓来源](https://www.af.mil/News/Art/igtag/bombs/)
- **滑翔炸弹（物品）**（`glidebombitem`）：GBU-39/B SDB，**推测**。参考长 1.798 m、参考弹径 0.190 m；实际长 1.798 m，等比缩放。折叠滑翔翼与细长弹体；挂载折翼与飞行展翼保留不同状态。 [外廓来源](https://www.boeing.com/content/dam/boeing/boeingdotcom/defense/weapons-weapons/images/small_diameter_bomb_product_card.pdf)
- **巡航导弹(物品）**（`cruisemissileitem`）：AGM-86 外形级别，**推测**。参考长 6.325 m、参考弹径 0.622 m；实际长 3.957 m，等比缩放。圆柱巡航弹、折翼和进气外形，按空射 ALCM 大小推测；原型识别低置信度。 [外廓来源](https://www.afnwc.af.mil/Weapon-Systems/ALCM-AGM-86/)
- **巡航核导弹(物品)**（`nuclearcruisemissileitem`）：AGM-86B 外形级别，**推测**。参考长 6.325 m、参考弹径 0.622 m；实际长 3.957 m，等比缩放。与普通巡航弹同壳体，保持两者外廓一致；仅外观尺寸。 [外廓来源](https://www.afnwc.af.mil/Weapon-Systems/ALCM-AGM-86/)
- **激光制导导弹**（`laser_guided_missile`）：AGM-114N Hellfire，**推测**。参考长 1.630 m、参考弹径 0.180 m；实际长 1.630 m，等比缩放。黑色小口径弹体、导引头与十字翼，最接近 Hellfire。 [外廓来源](https://www.navy.gov.au/capabilities/weapons/agm-114n-hellfire)
- **高爆鱼雷（物品）**（`highexplosivetorpedoitem`）：Mk 46 外形级别，**推测**。参考长 2.601 m、参考弹径 0.324 m；实际长 2.601 m，等比缩放。轻型空投鱼雷的圆鼻与尾部推进组件，采用 Mk 46 外廓。 [外廓来源](https://www.navy.mil/DesktopModules/ArticleCS/Print.aspx?Article=2167898&ModuleId=724&PortalId=1)
- **高爆制导鱼雷（物品）**（`highexplosiveguidedtorpedoitem`）：Mk 46 外形级别，**推测**。参考长 2.601 m、参考弹径 0.324 m；实际长 2.601 m，等比缩放。同壳体不同涂装与玩法，外廓与普通版一致。 [外廓来源](https://www.navy.mil/DesktopModules/ArticleCS/Print.aspx?Article=2167898&ModuleId=724&PortalId=1)

## 排除与边界

- `medium_ai_mmissile_2`：遗留资源未注册，没有现行装填/发射链；不把它误报为已接入武器。
- `laserguidedmissilesecond`：遗留资源未注册。
- `highexplosivevisualguidedtorpedoitem`：遗留资源未注册。
- `rocketpod`：发射器壳体；排除主动改尺寸，保留现有挂架基准。
- `rocketpodsecond`：发射器壳体。
- `mediumrocketpod`：发射器壳体。
- `heavy_rocketpod`：发射器壳体。
- `heavy_rocket`：新增自研多方块重型火箭；物品是二维图标，RocketRackBlockEntity 发射 HEAVY_ROCKET_ENTITY，不是旧面包挂载弹，排除。

## 复现与验证

在仓库根目录运行，Python 工具需要 numpy；图像合成另外需要 Pillow。生成器读取固定基线，重跑会重建这些目标文件，不用于无审查覆盖未来模型更新。

```text
python tools/ai/bread_scale/calibrate.py --write
python tools/ai/bread_scale/validate.py
python tools/ai/bread_scale/preview.py
python -m http.server 8789 --directory build/bread-scale-preview
gradlew.bat -I tools/ai/bread_scale/checks.gradle breadModelProbe reobfJar --offline
```

打开 `http://127.0.0.1:8789/comparison.html`。预览使用仓库已有 Three.js 模块，原贴图按父子资源关系解析。

几何验证：34 个档案、99 个变换的长宽比和长度、挂点高度、原贴图/UV/几何不变、35 个实体网格与原中心、纹理继承以及源码变更范围。
Forge 烘焙验证：81 个模型 × 16 种旋转，共 1296 次，334656 个四边面；核对变换后的坐标、UV、静止挂架逐字节不变、继承纹理有效和重复分组索引拒绝。测试启动原版注册表与内存 Forge 默认配置，使用虚拟图集，不启动世界。
浏览器预览：81 组前后图已渲染，无页面错误；重点检查 Hellfire、Phoenix、巡航弹、三联航弹与四联导弹挂点。
游戏中的 VS 组装、各朝向实装挂架、发射切换和资源重载仍需实机验收；不能把编译或独立预览称为实机通过。构建/推送最终结果见任务卡。

## 本次避坑

旧 custom 父模型通常不绑定纹理，由 item/block 子模型绑定。不能将它们机械拆成自带固定贴图的复合模型，否则会丢继承贴图或串色。变换在最终继承上下文中烘焙，并保留原 UV。
原型分析不确定时应降低尺寸修正幅度；分别强套长度与直径会破坏原像素轮廓。用户已否定该方案，最终不采用。
头less 烘焙工具最初未初始化注册表/Forge 配置而失败；补充测试环境初始化后通过，生产模型代码未用吞异常或降级绕过。
