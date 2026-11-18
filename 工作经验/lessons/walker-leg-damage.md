# 步行机腿受伤损毁：CBC 打得中部件实体、自家炮口判定、残骸重力、实机检查窗口

- 状态：容器真客户端已验（场景 X，Forge 47.2.0 + Create 0.5.1.j + VS 2.3.0-beta.10 + CBC 5.8.2）；用户整合包运行待验
- 适用范围：船上 / 地上的 Create 部件实体（装配体）要吃 CBC 弹丸；自写的掉落 / 抛射实体；实机场景里判“会不会翻”
- 检索词：LimbArmor、tryHitClip、onClip、部件实体打不中、MUZZLE、自家火力、炮口、LimbDebrisEntity、move 不保留速度、重力、残骸漂浮、半截埋地、legLost、翻车
- 来源：[LIMB-4](../../docs/ai/tasks/2026-11-17-limb4-walker-art-damage.md) §3.1、§6、§7

## 事实与根因
- **CBC 默认打不中组装后的腿**：方块已被部件实体收走；实体检查只查世界坐标，部件实体在船坞里，且 `isPickable` / `hurt` 恒 false。入口用 `AbstractCannonProjectile.onClip(ctx, start, end)`（每段飞行都调，HEAD 注入、按类名反射），线段先换到船坞（`VsPhysics.pointToLocal`），再换到各部件的局部坐标（Create `toLocalVector`），和每个方块做单位格求交。
- **“自家火力”不能按弹龄判**：原规则是“弹龄 ≤ 3 tick 且这一段起点离底座 < 6 格就跳过”。CBC 实弹一 tick 飞几十格，近距离敌弹的第 2、3 段起点正好落进 6 格内 → 实机一发都没命中。改为记每发弹第一次出现的位置（炮口，弱引用表），只有炮口离这条腿的底座 < 6 格才算自家火力。
- **`Entity.move(SELF, v)` 只走这一步、不改速度**（碰撞时才清零分量）。“v = 速度 + 重力；move(v)；再读速度”这种写法重力永远不累积：残骸带着向上的初速往上飘，之后每 tick 最多降 0.04。要先 `setDeltaMovement(速度 + 重力)` 再按速度 move。
- **实体位置是碰撞箱底**：残骸原点放在方块中心、箱子 1×1 → 半截埋进地里。碰撞箱取转动后形状的实际外形（`getDimensions` + `refreshDimensions`），方块画在箱底以上半高处；落地后 slerp 到最近的 24 种方正朝向，看起来就是倒在地上的一段腿。
- **模型不填满整格的方块必须 `noOcclusion()`**（11-18 用户放大截图“这贴图不烂了吗”）：底座原是不透光实心方块，邻居贴着它的面被剔掉，新外观的空隙里露出黑洞；内缩的面取的是自己格子里的光（0）。铰链方块早就 `noOcclusion`。离线检查看不出来，只能实机近景看（场景 X 的 `X-15-base-*`：底座朝外面敞开、旁边一块石头）。
- **大烟雾 `LARGE_SMOKE` 远看是黑点**：受损冒烟用 `SMOKE`（灰丝），断口用 `CAMPFIRE_COSY_SMOKE`（`addAlwaysVisibleParticle`，远处也能看到的灰烟柱）。命中时用关节自己的方块碎片（`BlockParticleOption(BLOCK, 关节状态)`），像原版挖方块。

## 无效 / 撤回
- “不翻车”检查只看断后 1.5～3 s：车是在 2～4 s 之间翻的，漏判。改为从断腿一直看到修好。
- 测试弹打进地里挖坑，正好在脚下，把“修好后站不起”和控制问题搅在一起；场景 X 先把 CBC `damageRestriction` 设为 NO_DAMAGE、关反弹。
- 单看整车录像判断视觉效果：车一翻，镜头全被车身挡住。加“单腿立柱”段（世界里、无船）单独看断裂、落地和修复。

## 下次如何验证
- `python tools/ai/test_limb_damage.py`（纯逻辑 + 变异 + 接线）。
- 实机：`LIMB_SCENES=X`（game/mods 里放 CBC 5.8.x）；只看效果用 `LIMB_X_LONE=1`（约 1.5 分钟）。录像用固定 Xvfb + `ffmpeg -f x11grab`，按 latest.log 时间戳对时间轴。
- 已解决（控制会话 R3g / R3i，11-18）：四足断一条腿后先挪车身让三条腿站住，站不住才趴平；场景 X 39/39。
