"""Read-only correlation of the isolated V3 armor trial with its original director take."""
from bisect import bisect_left
from collections import defaultdict
from math import hypot, isfinite
import re

SIDES={"N1000":-1,"N54":1,"S50":1}
TANKS={"n1000","n54","n90m"}
LIFE={"PART_BREAK","PART_DETACH","TURRET_EJECT","COOKOFF","NATIVE_FX_CUE"}

def _fields(text):
    fields=dict(re.findall(r'(?:^| )([A-Za-z0-9_]+)=([^ ]+)',text.partition(" detail=")[0]))
    if " detail=" in text:fields["detail"]=text.partition(" detail=")[2]
    return fields

def _parts(detail):
    return dict(x.split("=",1) for x in detail.split(";") if "=" in x)

def _point(text):
    v=[float(a) for a in text.split(",")]
    if len(v)!=3 or not all(isfinite(a) for a in v):raise ValueError("invalid world position "+text)
    return v

def _distance(a,b):
    return hypot(b[0]-a[0],b[2]-a[2])

def audit(rows,take):
    """Rows are (server age, recording age, event name, remainder of line). Fail closed."""
    result=dict(ok=False,issues=[],moves={},fire={},hit={},volleys={},shots=[],breaks=[],cookoffs=[],ships={},
                contacts=[],sting=[],tracks={},recordedEvents={},takeId=take.get("takeId"))
    try:_check(rows,take,result)
    except (TypeError,IndexError,KeyError,ValueError,OverflowError) as err:
        result["issues"].append("装甲证据字段缺失或格式错误 "+repr(err))
    result["ok"]=not result["issues"]
    return result

def _check(rows,take,out):
    fail=out["issues"].append
    duration=int(take["durationTicks"])
    clocks=[(i,rec,*map(int,rest.split())) for i,(_,rec,kind,rest) in enumerate(rows) if kind=="CLOCK"]
    if len(clocks)<2:
        fail("缺少完整 CLOCK 录制边界")
        return
    if any(a[1]>b[1] or a[2]>=b[2] for a,b in zip(clocks,clocks[1:])) or not (0<=clocks[0][2]<clocks[-1][2]<duration):
        fail("CLOCK 乱序或超出 take 时长")
        return
    first,lo,begin,_=clocks[0]
    last,hi,end,_=clocks[-1]
    out["clock"]=dict(rec=[lo,hi],take=[begin,end])
    indices=[c[0] for c in clocks]
    data=defaultdict(list)
    for i,(_,rec,kind,rest) in enumerate(rows):
        if kind=="ARMOR_READY" and i<=last:
            f=_fields(rest)
            role=f["role"]
            if role not in SIDES:continue
            ship=int(f["ship"])
            if int(f["side"])!=SIDES[role] or ship<=0 or role in out["ships"]:
                fail(f"{role} 阵营、船号或部署批次不唯一")
            out["ships"][role]=ship
        if not (first<=i<=last and lo<=rec<=hi) or not kind.startswith(("ARMOR_","CBC_","S50_")):continue
        if kind=="CBC_FLY":continue
        f=_fields(rest)
        f["rec"]=rec
        f["t"]=clocks[bisect_left(indices,i)][2]
        data[kind].append(f)
    ships=out["ships"]
    for role in SIDES:
        if role not in ships:fail(role+" 缺少 ARMOR_READY")
    if len(set(ships.values()))!=len(ships):
        fail("主力船号重复")
        return
    by_id={v:k for k,v in ships.items()}
    actors={"ship_"+str(v):k for k,v in ships.items()}
    retired={}
    for r in data["ARMOR_LIFE"]:
        if r["kind"]=="COOKOFF":retired.setdefault(int(r["ship"]),(r["t"],int(r["tick"])))
    recorded=defaultdict(list)
    projectiles=defaultdict(list)
    for frame in take["frames"]:
        t=frame["t"]
        if begin<=t<=end:
            for obj in frame["actors"]:
                if obj["id"] in actors and obj["kind"]=="ship":
                    role=actors[obj["id"]]
                    if t<retired.get(ships[role],(duration,))[0]:recorded[role].append([t,obj["pos"]])
                if obj["kind"]=="projectile":projectiles[obj["id"]].append(t)
    for role,ship in ships.items():
        points=[[r["t"],_point(r["pos"])] for r in data["ARMOR_MOVE"] if r["role"]==role
                and int(r["ship"])==ship and r["t"]<retired.get(ship,(duration,))[0]]
        track=recorded[role]
        if len(points)<2 or len(track)<2:
            fail(f"{role} #{ship} 轨迹不足，服务端 {len(points)}，take {len(track)}")
            continue
        gap=_distance(points[0][1],points[-1][1])
        projected=(points[-1][1][2]-points[0][1][2])*SIDES[role]
        filmed=_distance(track[0][1],track[-1][1])
        # Also report first passage for shot selection. A return patrol cannot pass on peak distance alone.
        first20=next((p for p in points if _distance(points[0][1],p[1])>=20),None)
        take20=next((p for p in track if _distance(track[0][1],p[1])>=20),None)
        out["moves"][role]=round(gap,3)
        out["tracks"][role]=dict(first=points[0],last=points[-1],forward=round(projected,3),takeStart=track[0],
                takeEnd=track[-1],takeDisplacement=round(filmed,3),frames=len(track),first20=first20,takeFirst20=take20)
        if not (gap>=20 and filmed>=20):
            fail(f"{role} #{ship} 水平净位移未达 20 格，服务端 {gap:.2f}，take {filmed:.2f}，向前 {projected:.2f}")

    events=[e for e in take["events"] if begin<=e["t"]<=end]
    spawns={e["projectileId"]:e["t"] for e in events if e["type"]=="PROJECTILE_SPAWN"}
    impacts={e["projectileId"]:e["t"] for e in events if e["type"]=="PROJECTILE_HIT"}
    # Front identities are independent of the three named principals. A shot on either
    # side needs an explicit FriendlyArmor observation in the preceding sampling interval.
    front={}
    for r in data["ARMOR_FRONT"]:
        if r["model"] in TANKS and int(r["side"]) in {-1,1}:
            mark=int(r["ship"]),int(r["tick"])
            value=int(r["side"]),r["model"]
            if mark in front and front[mark]!=value:fail(f"战线坦克身份冲突 {mark}")
            front[mark]=value
    def identity(ship,tick):
        if ship in by_id:
            role=by_id[ship]
            return SIDES[role],role.lower(),None
        for when in range(tick,tick-11,-1):
            if (ship,when) in front:return (*front[ship,when],when)
        return 0,None,None
    rounds={}
    for r in data["CBC_JOIN"]:
        launch=int(r["launch"])
        side,model,observed=identity(launch,int(r["tick"]))
        if not side or r["model"].lower()!=model:continue
        # Never credit an auxiliary N54 or N1000 to the featured tank of the same model.
        role=by_id.get(launch,"FRONT")
        if launch in retired and int(r["tick"])>=retired[launch][1]:continue
        if role!="S50" and r["type"] not in {"APShotProjectile","HEShellProjectile"}:continue
        if role=="S50" and r["type"] not in {"APAutocannonProjectile","MachineGunProjectile"}:continue
        uid=r["uuid"]
        if uid in rounds:
            fail("同一炮弹重复入场 "+uid)
            continue
        key="proj_"+uid
        frames=projectiles[key]
        rounds[uid]=dict(uuid=uid,role=role,type=r["type"],launch=launch,side=side,model=model,frontTick=observed,
                         target=int(r["target"]),pos=_point(r["pos"]),v=_point(r["v"]),
                         t=r["t"],tick=int(r["tick"]),spawn=spawns.get(key),impact=impacts.get(key),
                         visible=[frames[0],frames[-1]] if frames else None)
    out["shots"]=list(rounds.values())
    raw=defaultdict(list)
    for r in data["CBC_RAW"]:
        s=rounds.get(r["uuid"])
        victim=int(r["ship"])
        if not s or s["launch"]!=int(r["launch"]) or r["paired"]!="true" or int(r["tick"])<s["tick"]:continue
        side,model,observed=identity(victim,int(r["tick"]))
        if side!=-s["side"]:continue
        if victim in retired and int(r["tick"])>retired[victim][1]:continue
        if r["before"] in {"unknown","minecraft:air","minecraft:cave_air","minecraft:void_air"}:continue
        key=(s["uuid"],victim)
        hit=dict(uuid=s["uuid"],launch=s["launch"],ship=victim,t=r["t"],tick=int(r["tick"]),
                 pos=_point(r["pos"]),before=r["before"],after=r["after"],outcome=r["outcome"],
                 side=side,model=model,frontTick=observed,launchSide=s["side"],launchModel=s["model"])
        if not raw[key]:out["contacts"].append(hit)
        raw[key].append(hit)
    for role in SIDES:
        fired=[s for s in rounds.values() if s["role"]==role]
        out["fire"][role]=len(fired)
        out["volleys"][role]=len({s["tick"] for s in fired})
        out["hit"][role]=len({uid for uid,_ in raw if rounds[uid]["role"]==role})
        # A penetrating shell can hit armor and continue in flight without a terminal take event.
        out["recordedEvents"][role]=dict(PROJECTILE_SPAWN=sum(s["spawn"] is not None for s in fired),
                PROJECTILE_HIT=sum(s["impact"] is not None for s in fired),
                pairedHostileContactRounds=out["hit"][role])
        if role!="S50" and out["fire"][role]<2:
            fail(f"{role} 仅 {out['fire'][role]} 发实弹，至少需要两发主炮弹")
        if role!="S50" and not out["hit"][role]:fail(role+" 无经敌我校验的实弹命中记录")
    if len(ships)!=3:return
    def fire_at(a,b):
        return [s for s in rounds.values() if s["role"]==a and s["target"]==ships[b]]
    duel=fire_at("N1000","S50")
    return_fire=fire_at("S50","N1000")
    ai=[r for r in data["S50_AI"] if int(r["ship"])==ships["S50"] and int(r["vs"])==ships["N1000"]]
    confirmed=max((int(r["confirmedShots"]) for r in ai),default=0)
    out["duel"]=dict(n1000=len(duel),s50=len(return_fire),confirmedShots=confirmed)
    if not duel:fail("N1000 未向指定 S50 发射主炮")
    if not return_fire or not confirmed:fail("S50 缺少对 N1000 的原生机枪实弹或弹带扣弹凭据")
    out["sting"]=[r for r in data["S50_PIERCE"] if int(r["ship"])==ships["S50"] and int(r["target"])==ships["N1000"]]

    bodies={b[0]:b for b in take["nativeBodies"]}
    life=defaultdict(list)
    server={(r["kind"],int(r["ship"]),int(r["tick"]),r["uuid"],r.get("detail","")):r for r in data["ARMOR_LIFE"]}
    for e in events:
        if e["type"] not in LIFE:continue
        key=(e["type"],e["shipId"],e["serverTick"],e.get("entity","null"),e.get("detail",""))
        if key in server:life[e["type"]].append((e,server[key]))
    def same(e,k):
        return [x for x,r in life[k] if all(x[index]==e[index] for index in ("shipId","serverTick"))]
    def body(e,kind):
        b=bodies.get(e.get("entity"))
        # The server emits both events during the same death callback. Forge may deliver
        # the matching hull entity on the next client tick even if the turret is already visible.
        return b if b and b[1]==kind and b[5] and b[-1] and e["t"]<=b[-1][0][0]<=end else None
    for e,r in life["PART_BREAK"]:
        if e["shipId"]!=ships["S50"]:continue
        d=_parts(e["detail"])
        s=rounds.get(d.get("projectile"))
        if not s or s["model"] not in TANKS or s["side"]!=-SIDES["S50"] or s["tick"]>e["serverTick"]:continue
        if not isfinite(float(d["hp"])) or float(d["hp"])>0:continue
        original=bodies.get(e.get("entity"))
        if not original or original[1]!="joint" or original[2]!=ships["S50"] or int(d["base"])!=original[3]:continue
        if not original[-1] or original[-1][-1][0]>=e["t"]:continue
        if not any(f.get("entity")==e["entity"] and f["detail"].startswith("limb_break;") for f in same(e,"NATIVE_FX_CUE")):continue
        for detached in same(e,"PART_DETACH"):
            source=_parts(detached["detail"])
            if (source.get("source")==e["entity"] and source.get("base")==d["base"]
                    and source.get("part")==d.get("part") and body(detached,"limb")):
                out["breaks"].append(dict(t=e["t"],tick=e["serverTick"],pos=e["pos"],part=e["entity"],
                                    debris=detached["entity"],debrisT=bodies[detached["entity"]][-1][0][0],
                                    launchModel=s["model"],launchSide=s["side"],frontTick=s["frontTick"],
                                    launchTick=s["tick"],launchType=s["type"],victim=e["shipId"],victimSide=SIDES["S50"],
                                    launch=s["launch"],shot=s["uuid"],fire=s["t"]))
    if not out["breaks"]:
        fail(f"S50 #{ships['S50']} 缺少敌军坦克炮弹 UUID→原关节→断裂→同刻碎件与火花证据，匹配断裂 {len(life['PART_BREAK'])} 条")

    for e,r in life["COOKOFF"]:
        side,model,observed=identity(e["shipId"],e["serverTick"])
        if side!=-SIDES["N1000"] or model not in TANKS:continue
        s=rounds.get(r["duringCBC"])
        if not s or s["role"]!="N1000" or int(r["launch"])!=s["launch"]:continue
        contacts=[h for h in raw[s["uuid"],e["shipId"]] if h["tick"]==e["serverTick"]]
        detail=_parts(e["detail"])
        if not contacts or detail.get("model")!=model or detail.get("detached")!="true":continue
        wreck=body(e,"wreck")
        if not wreck or wreck[4]<=0:continue
        fx=same(e,"NATIVE_FX_CUE")
        if not any(f["detail"]=="shellrack_blast" for f in fx):continue
        if not any(f["detail"]=="shellrack_flames" for f in fx):continue
        if not any(f["detail"]=="hull_smoke" and f.get("entity")==e["entity"] for f in fx):continue
        for turret in same(e,"TURRET_EJECT"):
            thrown=body(turret,"wreck")
            if not thrown or thrown[4]!=0 or thrown[0]==wreck[0]:continue
            proof={row["kind"]:row["uuid"] for row in data["ARMOR_DEBRIS"]
                   if int(row["ship"])==e["shipId"] and int(row["tick"])==e["serverTick"]}
            if proof.get("turret")!=thrown[0] or proof.get("hull")!=wreck[0]:continue
            out["cookoffs"].append(dict(t=e["t"],tick=e["serverTick"],pos=e["pos"],launch=s["launch"],ship=e["shipId"],
                model=model,side=side,frontTick=observed,cause=detail.get("cause"),
                turretT=thrown[-1][0][0],hullT=wreck[-1][0][0],
                turret=thrown[0],hull=wreck[0],smokeTicks=wreck[4],shot=s["uuid"],fire=s["t"],contact=contacts[-1]))
    if not out["cookoffs"]:
        fail(f"敌方坦克缺少同一发 N1000 实弹命中期间的殉爆、抛塔、烟骸及 take 对照，匹配殉爆 {len(life['COOKOFF'])} 条")
        for r in data["ARMOR_LIFE"]:
            if r["kind"]=="COOKOFF":
                fail(f"观察到殉爆 tick={r['tick']} ship={r['ship']} launch={r['launch']} projectile={r['duringCBC']} {r.get('detail','')}")
