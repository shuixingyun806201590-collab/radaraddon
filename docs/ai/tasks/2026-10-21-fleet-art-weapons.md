# Kh-35U / Kh-32 / 旋风 + APU-6 接入游戏

- 执行：Opus（用户 10-21 要求"先把武器接入"）。审查：未执行。
- 美术来源：`origin/art/vikhr-apu6-20261021`@968498f2（含 art/kh35u、art/kh32、art/vikhr）。美术分支未合入，只取生成物。
- 交付：`feat/arm-seeker` → `integrate-20261014`。地面载具（Tor / Gepard / T-72）未接。

## 做法

- 渲染：自由网格 OBJ → `tools/ai/import_obj_mesh.py` → `sam_models/<id>.json`（SamNode 四边形格式，三角形重复末点），
  纹理 `textures/sam/<id>.png`。飞行坐标系：机头 -Y、背 +Z、居中；挂架按合同 `translate·YP180·XP-90`。
  APU-6 去掉原挂架材质面（由真实 rack 方块画），每管导弹 `missile_N`、管盖 `cover_*_N` 按弹位掩码隐藏。
- 注册：`FleetRound` KH35U/KH32/VIKHR、`FleetLauncherKind` kh35u_rack/kh32_rack/vikhr_apu6（6 管，普通挂架逐发装填）。
- 机制：Kh-35U / Kh-32 走反舰巡航（kind 5，雷达锁舰或 GPS）；旋风新 kind 47：AGM + 光学 + 激光
  （光电吊舱激光照射时走 LASER 制导，没有激光按雷达锁定），NavalWarhead 爆炸 + 破甲射流下限。
- 协议：主 362→363、EO 6→7、舰队 13→14（新 kind 字节与新注册项）。

## 数值（游戏比例，相对现有 Harpoon / Oniks / Spike）

| 弹 | 速度 | 射程 | 弹头等级 | 原型依据 |
|---|---|---|---|---|
| Kh-35U | 3.4 | 8500 | 18 | 亚音速掠海，145 kg（Harpoon 221 kg = 20） |
| Kh-32 | 8.0 | 11000 | 30 | 4 马赫以上，500 kg（Oniks 300 kg = 24） |
| 旋风 | 4.8 | 2200 | 5 + HEAT 射流 | 约 600 m/s、10 km、8 kg 串联破甲 |

## 未做 / 待验

- Kh-32 高空巡航后陡俯冲弹道、Kh-35U 专门掠海高度：沿用现有反舰巡航飞控。
- 旋风真实驾束（不是半主动激光点）与螺旋飞行动画、开盖/开翼动画：未接，美术 GLB 里有。
- 科技目录未加（舰队导弹本来就不在目录里）；配方为临时无序配方。
- 运行：编译待 Grok 打包；挂载位置、飞行朝向、六管顺序与激光制导需进游戏验收。
- 测试：`tools/ai/test_new_fleet_weapons.py`。
