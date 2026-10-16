# 原创旋翼外观替换

- 执行/构建负责人：GPT 本会话；基线 feat/naval-weapons-integration@b50211a0；源码提交待填，独立审查未执行。
- 用户确认：重新建模、重画材质；保留现有功能和安装尺寸。继续保留待安装包。
- 来源证据：RotorKind 原注释明确写 WariumVS、extracted valkyrien_warium assets；HeliRotorGeoRenderer 原注释提到 Warium Blur。不是根据相似外观推断。
- 技术卡索引已查，无对应项。范围：11款已注册 LIGHT/HEAVY 2–6桨 + TAIL；geo/rotor、animations/rotor、textures/block/rotor、textures/item/rotor、11个物品模型；只更新Java来源注释，不改转速/推力/碰撞/底部Create轴/控制/注册或存档。
- 兼容约束：保留原资源路径和 Propeller/Blades 名称，主桨根旋转[-90,0,0]、Propeller pivot[0,8,-18]、叶片平面z=-30；尾桨轴心[0,8,-12]、叶片平面z=-12；主/大/尾半径149/221/48模型单位，分别直径18.625/27.625/6格；基础安装壳体16×16×14模型单位。外围仅重做外观，不新加物理尺寸。
- 设计：分层轴承与传动罩、分体桨毂和根部夹具、渐缩有厚度桨叶、金属前缘、琥珀色端部识别条；普通/大型外壳和加强件区分；每个桨数单独物品图标。
- 新模型/纹理由仓库生成器从零构造，不读取旧像素/几何作为生成输入。旧几何仅用于确认尺寸/轴心；旧无引用的两个兼容geo及纹理也替换为原创版本。
- 验证：生成确定性、逐面UV不越界/全不透明、桨叶数/轴心/尺寸、旧资源路径闭合、静态预览和旋转预览、完整封存。游戏/VS/CBC/专服：NOT_RUN。

## 实现与证据
- 原创源：`tools/ai/build_original_rotors.py`；输出13个geo（11款+2兼容别名）、13个动画、5张全不透明UV图集、16个图标。以原路径覆盖，已有方块无需重放。
- `tools/ai/test_original_rotors.py`：114685断言通过，检查各桨数/角间距、五个转角的扫掠半径、六面UV、无零厚度面、128px物品图标填充、模型生成确定性；5个功能/物理源码与b50211a0逐字节一致。
- [全系列几何预览](../previews/original-rotors/rotor-series.png) / [旋转预览](../previews/original-rotors/rotor-spin.gif)。人工检查：桨根连着桨毂，主桨水平/尾桨竖直，前缘与端部识别条可见；预览使用几何投影，不是游戏截图。
- 底部Create轴、碰撞体、推力/转速联动、修复交互、声音、VS逻辑及原ID/NBT均未修改；渲染器/枚举只改来源注释，动画仍由原Propeller转速控制。独立审查未运行。
- workspace check：已有 `naval-model-integration.md` 超3KiB预算，非本任务新增；根入口与短交接预算通过。未为此次模型任务改旧经验正文。
- 编译封存/包身份随后记录；游戏/专服尚未实测，三包不覆盖。

## 发布结果
- 源码 `86287d2c`，已推 `feat/naval-weapons-integration`。reobfJar --offline + sealCores 通过（1m31s）。
- 完整包 `build/pending-install/original-rotors-86287d2c/early-warning-1.0.0.jar`，58,903,562字节；SHA256 `dc5829d14298e29acedfbd7cf50ee035a02c122bd3da1c406a04c87811a7139b`。
- commit=86287d2c、dirty=false；ZIP CRC通过，58个旋翼资源与源码逐字节一致；f/r/p三payload齐全，无明文Work类，旧包类缺失0，导弹倍率4个新类齐全。
- [发布清单](../releases/original-rotors-86287d2c.json)。包含之前舰载武器目录与倍率指令；只安装这一份完整包，不叠加多个radaraddon jar。
- 海猴、TAOV2 Sea Power、2.3c仍未覆盖；只读核对安装包hash仍为B1915CB3…；专用服未部署，Minecraft/VS实际显示与联机待验。
