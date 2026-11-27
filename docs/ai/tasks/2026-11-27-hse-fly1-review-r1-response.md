# HSE-FLY-1 R1 审查整改（M1）

## M1：修正两个 Redirect 的外层方法签名

审查证据来自 Claude 台架 B 的 Forge 1.20.1-47.2.0 official/SRG 字节码核对，见 [R1 审查原文](2026-11-27-hse-fly1-review-r1.md)。台架提供的原始签名为：

```text
private void lambda$tick$6(net.minecraft.util.profiling.ProfilerFiller, net.minecraft.world.entity.Entity)
SRG: m_184063_
(Lnet/minecraft/util/profiling/ProfilerFiller;Lnet/minecraft/world/entity/Entity;)V
```

两处 @Redirect 的 method descriptor 同时改为完整双参数；两处 handler 均按调用接收者、原调用参数、外层捕获参数的顺序改为 DistanceManager, long, ProfilerFiller, Entity。保留 require=0、原版 fallback 和启动审计，没有强行设置 TICK 位或跳过自检。未改其他生产代码。

本轮通过 GitHub 读回源码及独立正则/参数静态检查：17 项（其中 2 项标签集合检查）。旧选择器不能匹配审查给出的完整 descriptor；新选择器匹配 Moj/SRG 名称及完整 descriptor，并排除旧单参 descriptor。不等同于实际 Mixin 织入，不声称本机 javap：当前环境未取得 Forge mapped/SRG jar，47.3.32 复核仍待台架。

## 防漏覆盖口径（回应意见 3）

现有 check_chunk_free_weapon_tag.py 只做基线武器标签递归展开及显式标签集合、元数据对照，不覆盖注册表所有 Projectile 子类。
运行时 TagsUpdatedEvent 仅检查本模组注册类型中属于旧 chunkload_weapons 的漏项；EntityJoinLevelEvent 对实际加入真实世界的本模组 Projectile 补充 WARN。未生成、未列旧标签的 Projectile 注册类型不会被这两层完整扫描；不能声称满足 §3-A 全注册表启动防漏。far_visible_exempt 尚未实现完整共用审计，后续与 VIS-2 联合补齐。此项按 R1 为非阻断，明确保留待验，不修改验收条款。

## 79 项逐一对照（回应意见 5）

读取固定基线 b9e701f43 的 chunkload_weapons.json、missile.json、bomb.json，与审查提交 6227e3de6 的 chunk_free_weapons.json 对照。28 + 25 + 26 = 79；没有新增、遗漏、重复或 required 元数据变化；基线展开本身没有外部命名空间实体，无需排除条目。optional 是 JSON 的 required=false，不代表实机已确认注册。

| 基线来源 | 实体 ID | 基线元数据 | 新标签 |
|---|---|---|---|
| missile | `radaraddon:antiairmissiletanshe` | optional | 一致 |
| missile | `radaraddon:antitankmissile_1tanshe` | optional | 一致 |
| missile | `radaraddon:antitankmissile_2tanshe` | optional | 一致 |
| missile | `radaraddon:antitankmissile_3tanshe` | optional | 一致 |
| missile | `radaraddon:antitankmissile_4tanshe` | optional | 一致 |
| missile | `radaraddon:antitankmissile_5tanshe` | optional | 一致 |
| missile | `radaraddon:antitankmissile_6tanshe` | optional | 一致 |
| missile | `radaraddon:closemissile_1tanshe` | optional | 一致 |
| missile | `radaraddon:cruisemissiletanshe` | optional | 一致 |
| missile | `radaraddon:farmissile_1tanshe` | optional | 一致 |
| missile | `radaraddon:groundmissile_2tanshe` | optional | 一致 |
| missile | `radaraddon:groundmissile_3tanshe` | optional | 一致 |
| missile | `radaraddon:groundmissiletanshe` | optional | 一致 |
| missile | `radaraddon:missile_2tanshe` | optional | 一致 |
| missile | `radaraddon:missiletanshe` | optional | 一致 |
| missile | `radaraddon:missileturret_missiletanshe` | optional | 一致 |
| missile | `radaraddon:portableantiairmissiletanshe` | optional | 一致 |
| missile | `radaraddon:portableantiairmissiletanshe_2` | optional | 一致 |
| missile | `radaraddon:portableantiairsystemmissiletanshe` | optional | 一致 |
| missile | `radaraddon:portableantimissilemissiletanshe` | optional | 一致 |
| missile | `radaraddon:rim7_portableantimissilemissile` | optional | 一致 |
| missile | `radaraddon:nuclearcruisemissiletanshe` | optional | 一致 |
| missile | `radaraddon:agm_1tanshe` | optional | 一致 |
| missile | `radaraddon:agm_2tanshe` | optional | 一致 |
| missile | `radaraddon:tv_guided_tanshe` | optional | 一致 |
| missile | `radaraddon:lasermissilelaunchertanshe` | optional | 一致 |
| missile | `radaraddon:arm_missile_tanshe` | optional | 一致 |
| missile | `radaraddon:ordinance_missile` | optional | 一致 |
| bomb | `radaraddon:bombtanshe` | optional | 一致 |
| bomb | `radaraddon:clusterbombtanshe` | optional | 一致 |
| bomb | `radaraddon:earthpenetratorbombtanshe` | optional | 一致 |
| bomb | `radaraddon:fire_bombtanshe` | optional | 一致 |
| bomb | `radaraddon:airminetanshe` | optional | 一致 |
| bomb | `radaraddon:firebombfiretanshe` | optional | 一致 |
| bomb | `radaraddon:jdam_1tanshe` | optional | 一致 |
| bomb | `radaraddon:jdam_2_tanshe` | optional | 一致 |
| bomb | `radaraddon:glidebombtanshe` | optional | 一致 |
| bomb | `radaraddon:medium_bombtanshe` | optional | 一致 |
| bomb | `radaraddon:littlebomb` | optional | 一致 |
| bomb | `radaraddon:littlebomb_2` | optional | 一致 |
| bomb | `radaraddon:nuclearbombtanshe` | optional | 一致 |
| bomb | `radaraddon:heavy_bomb` | optional | 一致 |
| bomb | `radaraddon:kg110_bomb` | optional | 一致 |
| bomb | `radaraddon:kg110_bomb_compact` | optional | 一致 |
| bomb | `radaraddon:kg240_bomb` | optional | 一致 |
| bomb | `radaraddon:kg540_bomb` | optional | 一致 |
| bomb | `radaraddon:kg870_bomb` | optional | 一致 |
| bomb | `radaraddon:fire250_bomb` | optional | 一致 |
| bomb | `radaraddon:fire500_bomb` | optional | 一致 |
| bomb | `radaraddon:fire1000_bomb` | optional | 一致 |
| bomb | `radaraddon:cluster250_bomb` | optional | 一致 |
| bomb | `radaraddon:cluster500_bomb` | optional | 一致 |
| bomb | `radaraddon:cluster1000_bomb` | optional | 一致 |
| direct | `radaraddon:highresistancebombtanshe` | optional | 一致 |
| direct | `radaraddon:groundnuclearcruisemissiletanshe` | optional | 一致 |
| direct | `radaraddon:rocketstanshewu` | optional | 一致 |
| direct | `radaraddon:farrocketexplosiontanshe` | optional | 一致 |
| direct | `radaraddon:farrocketlaserguidedtanshe` | optional | 一致 |
| direct | `radaraddon:farrocketfiretanshe` | optional | 一致 |
| direct | `radaraddon:farrocketwptanshe` | optional | 一致 |
| direct | `radaraddon:farrocketwpsubtanshe` | optional | 一致 |
| direct | `radaraddon:farrocketclustertanshe` | optional | 一致 |
| direct | `radaraddon:rocket_shrapnel` | optional | 一致 |
| direct | `radaraddon:shrapnel` | optional | 一致 |
| direct | `radaraddon:shrapnel_2` | optional | 一致 |
| direct | `radaraddon:nukeshrapnel` | optional | 一致 |
| direct | `radaraddon:highexplosivetorpedotanshe` | optional | 一致 |
| direct | `radaraddon:highexplosiveguidedtorpedotanshe` | optional | 一致 |
| direct | `radaraddon:countermeasure` | optional | 一致 |
| direct | `radaraddon:loyal_wingman` | optional | 一致 |
| direct | `radaraddon:rgm84_cruisemissile` | required | 一致 |
| direct | `radaraddon:spike_tvguided` | required | 一致 |
| direct | `radaraddon:p800_cruisemissile` | required | 一致 |
| direct | `radaraddon:p15_cruisemissile` | required | 一致 |
| direct | `radaraddon:naval_ap_shell` | required | 一致 |
| direct | `radaraddon:naval_he_shell` | required | 一致 |
| direct | `radaraddon:naval_nuke_shell` | required | 一致 |
| direct | `radaraddon:naval_ap_shot` | required | 一致 |
| direct | `radaraddon:grapple_hook` | required | 一致 |

## 移交台架 B

整包编译 → 进世界 /radar_vsahead 核查 ready=true、服务端所需位齐全（63；若集成客户端额外位 64，可能显示 127）→ 未生成区块 5 tick 最小回归及旧基线对照 → 原卡 0–13 全验收。任何实际织入或编译失败继续返修。未合线、未部署。
