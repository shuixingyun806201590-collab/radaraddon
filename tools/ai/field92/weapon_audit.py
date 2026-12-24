"""Read-only server source audit. Write a Markdown inventory beside this script with --write.
No jar inspection or game/dev launch. A textual call path is evidence, not a runtime coverage claim.
"""
from pathlib import Path
from collections import deque, Counter
from functools import cache
import argparse, json, re

HERE = Path(__file__).resolve().parent
MAIN = HERE.parents[2] / "src/main"
SRC = MAIN / "java/com/yourname/radaraddon"
TAGS = MAIN / "resources/data/radaraddon/tags/entity_types"
REGISTRIES = ("RadarAddonMod", "MianbaosModernwarfareModEntities", "FleetRegistry", "HeavyBombRegistry",
              "QuadRegistry", "AmRegistry", "GiantRegistry", "LanceRegistry")
FILES = {p.stem: p for p in SRC.rglob("*.java") if "/client/" not in p.as_posix()}
CACHE = {}


def code(cls):
    if cls not in CACHE:
        text = FILES[cls].read_text(encoding="utf-8-sig")
        CACHE[cls] = re.sub(r"/\*.*?\*/|//[^\n]*", lambda m: "\n"*m[0].count("\n"), text, flags=re.S)
    return CACHE[cls]


def tags(name, seen):
    if name in seen or not (TAGS/(name+".json")).exists():
        return set()
    seen.add(name)
    result=set()
    for raw in json.loads((TAGS/(name+".json")).read_text(encoding="utf-8-sig"))["values"]:
        value = raw if isinstance(raw,str) else raw["id"]
        if value.startswith("#radaraddon:"):
            result.update(tags(value.split(":")[1],seen))
        elif value.startswith("radaraddon:"):
            result.add(value.split(":")[1])
    return result


def registered():
    rows={}
    for source in REGISTRIES:
        for cls,item in re.findall(r"RegistryObject\s*<\s*EntityType\s*<([\w.]+)>>\s+\w+\s*=\s*[\w.]+\(\s*\"([^\"]+)\"",code(source)):
            cls=cls.split(".")[-1]
            if re.search("Seat|Countermeasure|Laserpoint|CranePart|RailCarriage|Thrown|Camera|FleetCap|GrappleHook|LandingPod|LoyalWingman",cls):
                continue
            rows[item]=(cls,source)
    if 't.id + "_bomb"' in code("KgBombRegistry"):
        for key,item,bay in re.findall(r'^\s*(\w+)\("(\w+)",\s*\d+,\s*(true|false)',code("KgBombType"),re.M):
            cls = "Kg"+("Cluster" if key.startswith("CLUSTER") else "Fire" if key.startswith("FIRE") else "")+"BombtansheEntity"
            rows[item+"_bomb"]=(cls,"KgBombRegistry")
            if bay=="true":
                rows[item+"_bomb_compact"]=(cls,"KgBombRegistry")
    for key in re.findall(r'h.register\(id\("([\w]+)"\),\s*(?:JSOW|BOMB|SUB)_ENTITY\)',code("PbkContent")):
        rows[key]=("PbkBombEntity","PbkContent")
    for key in re.findall(r'new ResourceLocation\("radaraddon",\s*"(soldier_grenade)"\)',code("SoldierContent")):
        rows[key]=("SoldierGrenadeEntity","SoldierContent")
    return rows


# Follow explicit static project calls and inheritance only. Avoid accidental routes via the logger, AI and UI.
LINKS = re.compile(r"(?:(\w+)\s*\.\s*(\w+)\s*\(|extends\s+([\w.]+))")
TERMINAL = re.compile(r"(?:explode|blast|warhead|impact|burst|collision|cluster|detonat|terminal|bomblet|nuke|nuclear|^Pbk|^FarRocketOps|^OrdinanceContact|^BreadRpgRocketOps|^HeavyBombOps|^MissileGuidanceSystem|^KgBombOps|^GuidanceTerminal|^FireBombIgnite|^TorpedoOps)",re.I)
SINKS = [
    (r"RegionOrders\.splash\(", "远程"),
    (r"WeaponDestruction\.(?:highExplosive|atStorage|withEntityDamage|directed|child\w*|submit)\(", "破坏"),
    (r"CampaignCollision\.blast\(", "战役"),
    (r"(?:\bl|\blevel|\bserver|\bsl|\.level\(\)|\bworld)\.explode\(", "事件"),
    (r"AiCombatMass\.onBurst\(", "AI回调"),
    (r"CampaignNuke\.strike\(", "特殊核爆"),
]


@cache
def route(start):
    search=deque([(start,[])])
    visited=set()
    paths=[]
    while search:
        name,path=search.popleft()
        if name in visited or name not in FILES or len(path)>5:
            continue
        visited.add(name)
        src=code(name)
        if name == "ClusterMunitionProjectile" and "CbcMsApSpawn.spawnApShot(" in src and "new ClusterSubProjectile(" in src:
            return "分裂", name+" → CbcMsApSpawn（外部动能） / ClusterSubProjectile（回退）"
        if "TaovNukeStrike.onNuclearBomb(" in src and ("Nuc" in start or "Nuke" in start):
            search.appendleft(("TaovNukeStrike",path+[name]))
            continue
        for i,(pattern,result) in enumerate(SINKS):
            match=re.search(pattern,src)
            if match:
                paths.append((int(i>=4), len(path),i,result,path+[name+":"+str(src.count("\n",0,match.start())+1)]))
        for cls,method,parent in LINKS.findall(src):
            target=parent.split(".")[-1] if parent else cls
            if target not in FILES or target in visited:
                continue
            if not parent and not TERMINAL.search(target) and not TERMINAL.search(method):
                continue
            if target in {"BombDropSafe","AamDropSafe","NukeDetonationGuard","WeaponFxGate"}:
                continue
            if start=="PortableantitankrockettansheEntity" and target=="PortableRpgHeExplode":
                continue
            if start=="Portableantitankrockettanshe2Entity" and target=="PortableRpgHeatExplode":
                continue
            if target=="MissileGuidanceSystem" and method!="explodeNow":
                continue
            if target in ("WeaponDestruction","CampaignCollision","CampaignCombat","CampaignProtection","AiCombatMass"):
                continue
            search.append((target,path+[name]))
    if not paths:
        return "待核对",start
    _,_,_,result,best=min(paths)
    return result," → ".join(best)


def build():
    keys=registered()
    definitions=dict(re.findall(r'new MunitionDefinition\([^,]+,\s*"radaraddon:([^"]+)",\s*(\w+)\.class',code("MunitionTypes")))
    assert definitions and len(keys)>90, "source registration shape changed, review parser"
    tags_on=tags("chunkload_weapons",set())
    chunk_free=tags("chunk_free_weapons",set())
    ticket=code("WeaponFlightChunkSupport").split("boolean isChunkloadWeapon",1)[1].split("}",1)[0]
    supported=re.findall(r'n.contains\("(\w+)"\)',ticket.split("return n.contains",1)[-1])
    supported=["missile"]+supported if "return n.contains" in ticket else []
    lines=["# 战役远程伤害路径审计", "",
           "本表由同目录的 \x60python weapon_audit.py --write\x60 按工作树 Java 注册表及弹药实体标签生成。默认仅在控制台打印。未读取第三方模组包、用户资产或存档，未启动客户端和服务端。","",
           "## 判读", "",
           "表中列出本树可解析的弹药、子弹药、破片、烟气及特效实体。发射架、座椅、诱饵、运载舱和载具不计入。PBK 与公斤级炸弹按实际注册分列。外部 CBC、CBCMS 和 TAOV 只审计本树接入点，无法由本树枚举外部模组全部弹种。","",
           "飞行列按注册类精确匹配 MunitionTypes，或者按实体标签、名称与 CBC 继承链推断候选路径。无区块标签来自 chunk_free_weapons，需开关、Mixin 与运行期准入均满足。区块票飞行仍依赖区块到位。战役接管只对实际满足 CampaignCombat.adopt 条件的导弹生效。","",
           "末端列取源码中可达的一个类级调用候选，数字为末端所在行。继承、重载和条件分支均可能导致实际调用不同。待核对包含无爆炸的特效、动能弹和动态派发。任何行都不能视为实机测试通过。","",
           "## 公共结算链",""]
    probes=[
        ("WeaponDestruction",r"CampaignCollision\.blast\(","破坏请求成功后送达战役爆炸"),
        ("CampaignCollision",r"RegionOrders\.splash\(","战役爆炸转入远程伤害"),
        ("CampaignProtection",r"RegionOrders\.splash\(","Forge Detonate 及 CBC 兼容事件"),
        ("CbcExplosionHooks",r"CampaignProtection\.explosion\(","CBC 未发送 Detonate 时的补调"),
        ("AiCombatMass",r"RegionOrders\.splash\(","AI 回调，受非空来源和首发标识约束"),
        ("RegionOrders",r"outside\.blast\(","战役启用、未暂停、主线程、主世界及远程系统开关"),
        ("RemoteSquads",r"receipts\.accept\(","按爆炸标识核销"),
        ("RemoteSquads",r"FrontReserve\.of\(l\)\.blast\(","远程战壕"),
        ("RemoteSquads",r"FieldDamage\.explosion\(","按班员位置扣血"),
        ("ClusterSubOps",r"AmmoChunkLeases\.request\(","集束子弹药异步请求缺失区块"),
        ("ClusterFlight",r"AmmoChunkLeases\.request\(","PBK 与 CBC 回退子弹药按段等待低空地形"),
        ("ChunkFreeWeapons",r"if \(independentSweep\(e\)\) continue","独立扫掠弹保留跨区块 tick，绕开通用二次命中"),
        ("PbkBombEntity",r"flight\.ready\(","PBK 母弹与子弹药飞行确认"),
        ("ClusterSubProjectile",r"PbkTrace\.contact\(","CBC 回退子弹药逐段复核真实体素"),
        ("ClusterSubOps",r"WeaponDestruction\.withEntityDamage\(sl,\s*null","各子弹药独立提交"),
        ("CampaignCombat",r"RegionOrders\.splash\(","战役导弹直接命中虚拟部件的邻近伤害"),
        ("MunitionRuntime",r"requestImpact\(r,at\)","逻辑弹在战场直接命中虚拟部件，按注册弹头提交"),
        ("ChunkFreeWeapons",r"ON_HIT\.invoke","无区块飞行命中通过投射物回调转发"),
        ("BreadRpgTerminal",r"RegionOrders\.splash\(","便携 RPG 独立破片范围伤害"),
        ("CampaignNuke",r"RegionOrders\.splash\(","核爆单独结算"),
    ]
    for cls,pattern,title in probes:
        match=re.search(pattern,code(cls))
        at=str(code(cls).count("\n",0,match.start())+1) if match else "未见直接调用，需复核转发"
        lines.append(f"- {title} \x60{cls}.java\x60 · {at}")
    lines += ["", "TAOV 本树弹药的 TaovHeBlast 可以走破坏请求。独立第三方弹药只有实际触发 Forge 爆炸事件或已有适配器时才能据此判定有路径。纯动能命中、程序直接扣血、烟气和 EMP 不能套用爆炸结论。",
              "", "## 测试清单","",
              "1. 在无人旁观且未投信号弹的已生成地形上放置虚拟步兵与战壕记录。分别验证中心、边缘、范围外、敌军、友军和已登机班组。记录坐标、半径、事件 UUID、前后成员 HP 和伤亡。","2. 对每一类候选飞行路径分别测试地面、船体、跨区块、直接命中虚拟部件和转入实体时的单次结算。包括已卸载地形和未生成地形。近似地表只可引导复核。","3. 对 CBC 同时测试发出和未发出 Forge Detonate 的版本，检查不重伤。对 TAOV 外部弹药验证是否真实发送事件。禁止把视觉爆炸当成服务器命中。","4. 同一母弹各子弹药分别命中同一点，检查每个有效子弹只扣一次。模拟缺区块、票池拥堵、地形恢复、穿越水面和平台。核对取消、哑弹、拦截和服务端重启。","5. 使用未开启战役、暂停、远程系统关闭等状态作对照。保留各武器的特殊效果，不用普通爆炸替代非爆炸弹药。","",
              f"## 本树注册清单（{len(keys)} 条）","",
              "MunitionTypes 注册项为 "+"、".join(f"\x60{k}\x60" for k in definitions)+"。","",
              "| 实体 ID | 注册源 | 飞行候选 | 末端候选 | 源码线索 |","|---|---|---|---|---|"]
    counts=Counter()
    for item,(cls,source) in sorted(keys.items()):
        if cls in definitions.values():
            flight="逻辑目录"
        elif cls.startswith(("Naval","GuidedShell","CannonMissile","RAP","EMP","ClusterMunition","GasShell","Illumination","HeavyRocket")) and cls.endswith("Projectile"):
            flight="CBC/RPL"
        elif item in tags_on:
            flight="票标签"
        elif any(word in item for word in supported) and not any(ex in item for ex in ("shell","cannon")):
            flight="票名称"
        else:
            flight="其他/待核对"
        if item in chunk_free:
            flight="无区块标签" + (" / "+flight if flight!="其他/待核对" else "")
        result,trail=route(cls)
        counts[result]+=1
        lines.append(f"| {item} | {source} | {flight} | {result} | {trail} |")
    lines+=["","来源于注册实体以外的逻辑子弹药","",
            "- ClusterSubOps 的拆分队列由 ClusterSubDetonation 记录，每次接触单独提交 WeaponDestruction。临时队列在维度卸载、服务端停止时清除，连续无法确认地形时有超时清理。",
            "- CBC 子母弹另行派发。ClusterMunitionProjectile 优先调用 CbcMsApSpawn 生成外部动能弹，回退 ClusterSubProjectile。回退弹使用 ClusterFlight 和 PbkTrace，按真实碰撞或满 60 个飞行 tick 引爆。外部动能弹仍需独立核对。",
            "- PBK 与 SPBE-K 走 PbkBombEntity。ChunkFreeWeapons 让自定义 tick 独占碰撞。低空未确认时暂停物理与引信并申请短票。需实机核对高空近似地表上方的玩家建筑、失效票、船体、涉水与每个子弹的单次 PbkBlast。连续 3600 tick 无进展时安全清除。",
            "- GhostMunitionSim 旧入口返回 false。它不能作为当前弹道已覆盖的证据。",
            "", "各类候选统计为 "+"、".join(f"{k} {n}" for k,n in sorted(counts.items()))+"。"]
    return "\n".join(lines)+"\n"


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write",action="store_true")
    args=parser.parse_args()
    report=build()
    if args.write:
        path=HERE/"weapon_audit.md"
        path.write_text(report,encoding="utf-8",newline="\n")
        print(path.name, report.splitlines()[-1])
    else:
        print(report,end="")
