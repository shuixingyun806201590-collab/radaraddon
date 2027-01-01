package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.radar.SensorPlatform;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import java.util.*;
import java.util.function.BiFunction;

public final class CampaignIntel {

    private static final Map<UUID,CompoundTag> SENT=new HashMap<>();
    private CampaignIntel(){}
    public static void reset(UUID player){SENT.remove(player);}
    public static void clear(ServerLevel l){SENT.clear();}
    /** 世界坐标：只有玩家坐标落在船坞（脚下就是船）时才需要变换；坐在座位上时 VS 已给出世界坐标。 */
    /**
     * Player position in world space. A seated player rides in the shipyard (the seat lives there): convert it, and never hand out shipyard
     * coordinates (user 10-20: the simulation inverse came back unconverted, the node read 31,145,747 blocks away, nothing was placed and no
     * aircraft came). Tries the simulation inverse, the forward ship-to-world transform, then the hull centre; first one inside the world wins.
     */
    public static Vec3 playerPos(ServerPlayer p){
        Vec3 raw=p.position();Object ship=VsPhysics.shipAt(p.level(),p.blockPosition());
        if(ship==null){if(inWorld(raw))return raw;ship=CampaignPlayerShip.ship(p);if(ship==null)return raw;}
        Vec3 w=VsPhysics.pointToWorld(ship,raw,false);if(inWorld(w))return w;
        w=VsPhysics.pointToWorld(ship,raw,true);
        if(!inWorld(w))w=VsPhysics.worldPos(ship);
        if(!SHIPYARD_WARNED){SHIPYARD_WARNED=true;com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign: shipyard position of {} not converted by the simulation inverse (ship {}), using {}",p.getGameProfile().getName(),ship.getClass().getSimpleName(),w);}
        return inWorld(w)?w:raw;
    }
    /** /campaign debug: raw entity position, each conversion attempt and which one playerPos uses. */
    public static String playerPosReport(ServerPlayer p){
        Vec3 raw=p.position();Object at=VsPhysics.shipAt(p.level(),p.blockPosition()),ship=at!=null?at:CampaignPlayerShip.ship(p);
        StringBuilder b=new StringBuilder("坐标 原始 ").append(xz(raw)).append(inWorld(raw)?"（世界）":"（船坞）");
        if(ship!=null){b.append(" · 船").append(at!=null?"(脚下)":"(载具)").append(" 逆变换 ").append(xz(VsPhysics.pointToWorld(ship,raw,false)))
            .append(" 正变换 ").append(xz(VsPhysics.pointToWorld(ship,raw,true))).append(" 船心 ").append(xz(VsPhysics.worldPos(ship)));}
        return b.append(" → 采用 ").append(xz(playerPos(p))).toString();
    }
    private static String xz(Vec3 v){return v==null?"无":"("+Math.round(v.x)+","+Math.round(v.z)+")";}
    /** Inside the playable world (VS shipyards start around 28.7 million blocks out). */
    static boolean inWorld(Vec3 v){return v!=null&&Double.isFinite(v.x)&&Double.isFinite(v.z)&&Math.abs(v.x)<SHIPYARD_EDGE&&Math.abs(v.z)<SHIPYARD_EDGE;}
    static final double SHIPYARD_EDGE=27_000_000;private static boolean SHIPYARD_WARNED;
    public static long playerShip(ServerPlayer p){return CampaignPlayerShip.of(p);}
    public static final double MIN_TARGET_SPAN=4;

    /** A deck can support a pedestrian without identifying a target vehicle. Never trust the moving hull's lag margin alone. */
    public static boolean deckPlayer(ServerLevel l,ServerPlayer p){
        if(p==null||p.serverLevel()!=l||!p.onGround()||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying
                ||!VsPhysics.isLiveLevel(l))return false;
        long id=playerShip(p);
        if(id<=0||airTargetShip(l,p)!=0)return false;
        long contact=VsPhysics.shipId(VsPhysics.entityShip(p));
        if(contact>0)return contact==id;
        var bounds=VsPhysics.worldBounds(VsPhysics.loadedShipById(l,id));
        return bounds!=null&&bounds.inflate(.25).contains(playerPos(p));
    }
    /** A tight physical deck contact may identify a helicopter target even without a seat or claim. */
    public static long heliTargetShip(ServerLevel l,ServerPlayer p){
        long id=airTargetShip(l,p);
        if(id>0 || !deckPlayer(l,p))return id;
        id=playerShip(p);
        if(VsPhysics.shipId(VsPhysics.entityShip(p))==id)return id;
        Vec3 feet=playerPos(p);
        return com.yourname.radaraddon.vs2.WorldShipRayClip.clipShipBlock(l,id,
                feet.add(0,.25,0),feet.add(0,-.55,0))!=null?id:0;
    }

    /** Keep playerShip intact for ownership, radar and seating. Only the attack target changes on an unclaimed deck. */
    public static long airTargetShip(ServerLevel l,ServerPlayer p){
        long id=playerShip(p);
        if(id<=0||p.isPassenger())return id;
        var box=VsPhysics.localBounds(VsPhysics.loadedShipById(l,id));
        if(box==null||Math.max(box.getXsize(),Math.max(box.getYsize(),box.getZsize()))<MIN_TARGET_SPAN)return 0;
        if(AiCombatMass.isTaovAi(id)||FriendlyArmor.armorSide(l,id)!=0||GroundIfvTargets.sourceOwner(l,id)!=null)return id;
        for(ServerPlayer rider:l.players())
            if(rider.isPassenger()&&VsPhysics.shipId(VsPhysics.seatedShip(rider))==id)return id;
        return 0;
    }
    public static boolean person(ServerLevel l,CampaignSavedData d,ServerPlayer p){
        return p!=null&&p.isAlive()&&!(p instanceof net.minecraftforge.common.util.FakePlayer)&&!exempt(d,p)
                &&(playerShip(p)==0?!airborne(l,p):deckPlayer(l,p));
    }
    /** 玩家是不是在飞：所乘载具船体底部离海面/地表超过 AIR_CLEARANCE 格算飞机，否则算水面/地面目标（船）；未乘载具按人离地高度。 */
    public static final double AIR_CLEARANCE=6;
    public static boolean airborne(ServerLevel l,ServerPlayer p){
        Object ship=CampaignPlayerShip.ship(p);
        // On foot and standing on something (or swimming): not in the air. The height test below ignores leaves, so a player on a tall
        // tree canopy was "in the air" and helicopters left them alone (10-24 debug: "你在空中" standing on tree tops at a node).
        if(ship==null&&(p.onGround()||p.isInWater())||ship!=null&&deckPlayer(l,p))return false;
        Vec3 pos=playerPos(p);var bounds=ship==null?null:VsPhysics.worldBounds(ship);
        double bottom=bounds!=null&&Double.isFinite(bounds.minY)?bounds.minY:pos.y-(ship==null?8:0);
        double floor=l.getSeaLevel();BlockPos b=BlockPos.containing(pos);
        if(CampaignChunks.loaded(l,b))floor=Math.max(floor,l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,b.getX(),b.getZ()));
        return airborne(bottom,floor);
    }
    public static boolean airborne(double bottom,double floor){return bottom-floor>AIR_CLEARANCE;}
    public static List<SensorBody> bodies(ServerLevel l,Vec3 origin,double range){
        List<SensorBody> result=new ArrayList<>();
        for(var p:com.yourname.radaraddon.farshell.FarTargets.all(l)){
            if(p.center.distanceToSqr(origin)>range*range)continue;
            var v=p.velocity.scale(20);
            result.add(new SensorBody(p.id,p.center.x,p.center.y,p.center.z,v.x,v.y,v.z,2*p.hx,2*p.hy,2*p.hz,l.getGameTime(),null,false,false,true,p.kind));
        }
        if(CampaignRuntime.enabled(l))for(CampaignUnit u:CampaignSavedData.get(l).units.values())
            if(u.alive()&&!u.awaitingLift&&!u.live()&&u.pos.distanceToSqr(origin)<=range*range&&com.yourname.radaraddon.farshell.FarTargets.get(l,u.contact)==null)
                result.add(body(u,l.getGameTime()));
        return result;
    }
    public static SensorBody body(CampaignUnit u,long now){return new SensorBody(u.contact,u.pos.x,u.pos.y,u.pos.z,u.vel.x,u.vel.y,u.vel.z,u.kind.dx,u.kind.dy,u.kind.dz,now,null,false,false,true,u.kind.name());}
    public static void observe(ServerLevel l,Vec3 origin,long ownShip,RadarFrame frame){
        if(frame==null||frame.spans.isEmpty()||!CampaignRuntime.enabled(l)||l.players().isEmpty())return;
        // Don't query ships or datalinks for scans without an eligible campaign return.
        int first=0;
        while(first<frame.spans.size()){
            RadarSpan span=frame.spans.get(first);
            if((span.pdPass||!(span.pd<.28))&&CampaignRuntime.unit(l,span.shipId)!=null)break;
            first++;
        }
        if(first==frame.spans.size())return;
        BiFunction<BlockPos,Long,Set<Long>> links=null;
        for(ServerPlayer p:l.players()){
            // Ship radars feed only the crew aboard; a fixed station (no ship) feeds players standing at it. Others need a datalink.
            long ship=playerShip(p);boolean local=ownShip!=0?ship!=0&&ship==ownShip:ship==0&&playerPos(p).distanceToSqr(origin)<96*96;
            Set<Long> shared=Set.of();
            if(!local){
                if(ship==0)continue;
                if(links==null)links=DataLinkRegistry.campaignLinks(l,ownShip,origin);
                shared=links.apply(p.blockPosition(),ship);
                if(shared.isEmpty())continue;
            }
            for(int i=first;i<frame.spans.size();i++){
                RadarSpan span=frame.spans.get(i);
                if((!local&&!shared.contains(span.shipId))||(!span.pdPass&&span.pd<.28))continue;
                CampaignUnit u=CampaignRuntime.unit(l,span.shipId);if(u==null)continue;
                double error=(1-Math.min(1,span.pd))*30,phase=(u.contact^l.getGameTime()/20)*.7;
                remember(l,p,u,new Vec3(span.cx+Math.cos(phase)*error,span.cy,span.cz+Math.sin(phase)*error),new Vec3(span.vx,span.vy,span.vz),span.pd);
            }
        }
    }
    private static void remember(ServerLevel l,ServerPlayer p,CampaignUnit u,Vec3 pos,Vec3 vel,float quality){
        var known=CampaignSavedData.get(l).intel.computeIfAbsent(p.getUUID(),k->new LinkedHashMap<>());
        CompoundTag c=new CompoundTag();c.putLong("id",u.contact);c.putString("kind",u.kind.name());c.putInt("faction",u.faction);c.putLong("seen",CampaignSavedData.get(l).clock);c.putFloat("quality",quality);CampaignUnit.vector(c,"p",pos);CampaignUnit.vector(c,"v",vel);c.putBoolean("destroyed",!u.alive());known.put(u.contact,c);if(known.size()>1024){Long oldest=known.entrySet().stream().filter(row->!row.getValue().getString("kind").matches("RADAR|PAC2|PAC3|COMMAND|SUPPLY|ASM|CIWS|TOR|GEPARD|ARMOR|T72")).min(java.util.Comparator.comparingLong(row->row.getValue().getLong("seen"))).map(Map.Entry::getKey).orElse(null);if(oldest!=null)known.remove(oldest);}CampaignSavedData.get(l).setDirty();
    }
    static final int VISUAL_TICKS=10;
    public static void tick(ServerLevel l,CampaignSavedData d){
        for(ServerPlayer p:l.players()){
            if(Math.floorMod(d.clock+p.getId(),40)==0) DispatchCombat.sample(l,p);
            // Visual sighting: twice a second per player (staggered); intel ages are 40/100 ticks, so nothing downstream goes stale.
            // spark 10-19: every unit within 256 blocks, every tick, through VS's ship-aware clip was 22% of the server tick.
            if(Math.floorMod(d.clock+p.getId(),VISUAL_TICKS)==0)
            for(CampaignUnit u:d.units.values())if(u.alive()&&u.pos.distanceToSqr(playerPos(p))<256*256&&CampaignChunks.loaded(l,BlockPos.containing(u.pos))){
                if(CampaignSight.clear(l,p,u,playerPos(p).add(0,p.getEyeHeight(),0),u.pos,d.clock))remember(l,p,u,u.pos,u.vel,1); // terrain screen first, clip answers held 1 s
            }
            send(l,d,p,false);
        }
    }
    public static void send(ServerLevel l,CampaignSavedData d,ServerPlayer p,boolean open){
        if(d.venue!=null)return;
        CompoundTag data=new CompoundTag();data.putString("dimension",l.dimension().location().toString());data.putLong("clock",d.clock);ListTag regions=new ListTag();var cities=CampaignCityData.get(l);
        var owned=CampaignSiegeData.get(l).taken;
        for(CampaignRegion region:d.regions){
            CompoundTag row=region.save();
            int[] coords=new int[CampaignCityData.PER_ZONE*3];int n=0;
            for(int i=region.id;i<CampaignCityData.SLOTS;i+=CampaignCityData.ZONES)if(cities.vertex(i)){
                coords[n++]=cities.x[i];coords[n++]=cities.z[i];coords[n++]=owned.contains(i)?1:0;
            }
            row.putIntArray("districtSites",java.util.Arrays.copyOf(coords,n));
            row.put("control92",CampaignSiegeData.get(l).territory.snapshot(region.id));
            regions.add(row);
        }
        data.put("regions",regions);
        data.put("signals92",CampaignSiegeData.get(l).territory.signals.visible(l.getGameTime()));
        ListTag contacts=new ListTag();var known=CampaignSavedData.get(l).intel.computeIfAbsent(p.getUUID(),k->new LinkedHashMap<>());
        // Fog of war: non-op players get only their own radar contacts as a size class (no type on the wire);
        // node components are represented by the public node icons instead.
        boolean admin=p.hasPermissions(2);
        known.values().stream().sorted(java.util.Comparator.comparingLong((CompoundTag a)->a.getLong("seen")).reversed()).limit(256).forEach(row->{
            CompoundTag c=row.copy();String kind=c.getString("kind");boolean mobile=kind.equals("FIGHTER")||kind.equals("BOMBER")||kind.equals("SHIP")||kind.equals("HELI");
            // Once a unit is a real VS vehicle the map stops drawing its campaign marker: the hull is on the normal radar/map (the old virtual blip lingered).
            CampaignUnit cu=d.contacts.get(c.getLong("id"));if(mobile&&cu!=null&&cu.live())return;
            // Operators keep the type, and still get the size class so their own radar picture is drawn under the admin layer.
            if(admin){if(mobile)c.putByte("size",(byte)(kind.equals("SHIP")?2:kind.equals("BOMBER")?1:0));contacts.add(c);return;}
            if(!mobile)return;
            c.remove("kind");c.remove("faction");c.putByte("size",(byte)(kind.equals("SHIP")?2:kind.equals("BOMBER")?1:0));contacts.add(c);});
        data.put("contacts",contacts);
        ListTag nodes=new ListTag();for(CampaignNode n:d.nodes.values()){if(CampaignPacTest.active(d)&&n.id!=d.pacTestNode)continue;CompoundTag a=new CompoundTag();a.putInt("id",n.id);a.putDouble("x",n.pos.x);a.putDouble("z",n.pos.z);a.putBoolean("off",n.disabled||n.radarOffline||CampaignPacCycle.manages(n)&&CampaignPacCycle.state(n)==CampaignPacCycle.DESTROYED);a.putBoolean("reload",CampaignPacCycle.manages(n)&&CampaignPacCycle.state(n)==CampaignPacCycle.RELOADING);a.putString("type",n.type);a.putBoolean("asm",!n.disabled&&n.coastal()&&d.units.values().stream().anyMatch(u->u.node==n.id&&u.kind==CampaignKind.ASM&&u.alive()));a.putInt("zone",n.zone);
            a.putBoolean("pac",!n.disabled&&(!CampaignPacCycle.manages(n)||CampaignPacCycle.state(n)==CampaignPacCycle.READY)&&(CampaignRuntime.componentAlive(d,n,CampaignKind.PAC2)||CampaignRuntime.componentAlive(d,n,CampaignKind.PAC3)));if(n.invulnUntil>d.clock)a.putLong("inv",n.invulnUntil-d.clock);nodes.add(a);}
        AirDisplay.snapshot(l,d,p,data,open);
        data.put("nodes",nodes);data.put("convoys",CampaignConvoys.markers(l));
        // 据点（CampaignFront）：公开信息，所有人都看得到（控制区收缩动画、坚守进度、夺回状态）。
        ListTag front=new ListTag();int queue=0;for(CampaignSite s:d.sites){if(CampaignPacTest.active(d))continue;if(front.size()>=64)break;front.add(CampaignSiegeView.site(l,d,s,p,s.state==CampaignSite.QUEUED?++queue:0));}
        data.put("sites",front);data.putDouble("captureRadius",d.config.get("capture_radius"));
        // PL-016 S3: the town under siege (sectors, holders, progress; outlines once per player) for the S2 HUD and the Xaero overlay.
        CompoundTag siege=CampaignCitySiege.view(l,d,p);if(siege!=null)data.put("siege",siege);
        // 核污染区（CampaignNuke）：公开信息，地图上画灰色虚线圈。
        ListTag fallout=new ListTag();
        for(var r:d.grayZones){
            CompoundTag a=new CompoundTag();
            a.putDouble("x",r.x);a.putDouble("z",r.z);a.putDouble("r",r.y);
            a.putBoolean("active",d.ruins.contains(r));
            fallout.add(a);
        }
        data.put("ruins",fallout);
        data.putDouble("pacRange",d.config.get("threat_pac"));data.putDouble("asmRange",d.config.get("asm_range"));
        if(admin){ListTag all=new ListTag();for(CampaignUnit u:d.units.values()){if(all.size()>=256)break;if(!u.alive()||u.retired||!u.kind.mobile()||u.live())continue;   // fixed components: the node icon stands in
            
            CompoundTag a=new CompoundTag();a.putLong("id",u.contact);a.putString("kind",u.kind.name());CampaignUnit.vector(a,"p",u.pos);a.putBoolean("live",u.live());all.add(a);}data.put("admin",all);}
        // Near silhouettes use the recipient's own (noisy) observation, never the true position.
        ListTag visible=new ListTag();Vec3 viewer=playerPos(p);for(CompoundTag k:known.values()){if(visible.size()>=48)break;if(d.clock-k.getLong("seen")>40)continue;CampaignUnit u=d.contacts.get(k.getLong("id"));if(u==null||!u.alive()||!u.kind.mobile()||u.live())continue;Vec3 seen=CampaignUnit.vector(k,"p");if(seen.distanceToSqr(viewer)>=512*512)continue;
            CompoundTag v=new CompoundTag();v.putLong("id",u.contact);v.putString("kind",u.kind.name());CampaignUnit.vector(v,"p",seen);CampaignUnit.vector(v,"v",CampaignUnit.vector(k,"v"));v.putLong("generation",u.generation);visible.add(v);
        }data.put("visible",visible);
        ListTag shots=new ListTag();for(CampaignShot shot:CampaignCombat.shots(l))if(!shot.ended&&shot.pos.distanceToSqr(viewer)<SHOT_VIEW*SHOT_VIEW&&shots.size()<64){CompoundTag s=new CompoundTag();s.putUUID("id",shot.id);s.putString("type",shot.entityData.getString("id"));s.putLong("age",shot.age);var round=com.yourname.radaraddon.fleet.FleetRound.of(shot.shell);if(round!=null)s.putString("round",round.name());CampaignUnit.vector(s,"p",shot.pos);CampaignUnit.vector(s,"v",shot.vel);shots.add(s);}data.put("shots",shots);
        // Per-recipient deltas: public geometry once; contact removals and changed observations only.
        CompoundTag previous=SENT.get(p.getUUID()),packet=data.copy();
        if(!open&&previous!=null&&d.clock%200!=0){
            packet.putBoolean("delta",true);if(Objects.equals(previous.get("ruins"),fallout))packet.remove("ruins");if(Objects.equals(previous.get("regions"),data.get("regions")))packet.remove("regions");
            Map<Long,CompoundTag> old=new HashMap<>();for(Tag item:previous.getList("contacts",10)){CompoundTag c=(CompoundTag)item;old.put(c.getLong("id"),c);}
            ListTag changed=new ListTag();for(Tag item:contacts){CompoundTag c=(CompoundTag)item;if(!c.equals(old.remove(c.getLong("id"))))changed.add(c.copy());}
            packet.put("contacts",changed);packet.putLongArray("removed",old.keySet().stream().mapToLong(Long::longValue).toArray());
        }
        SENT.put(p.getUUID(),data);CampaignNetwork.send(p,new CampaignSnapshotPacket(packet,open));
    }
    public static Vec3 observedAim(ServerLevel l,UUID owner,long contact){
        if(owner==null)return null;var known=CampaignSavedData.get(l).intel.get(owner);if(known==null)return null;CompoundTag c=known.get(contact);if(c==null)return null;
        long age=CampaignSavedData.get(l).clock-c.getLong("seen");if(age>100)return null;return CampaignUnit.vector(c,"p").add(CampaignUnit.vector(c,"v").scale(Math.min(40,age)/20d));
    }
    public static Vec3 observedVelocity(ServerLevel l,UUID owner,long contact){
        if(owner==null)return Vec3.ZERO;var known=CampaignSavedData.get(l).intel.get(owner);var c=known==null?null:known.get(contact);
        return c==null||CampaignSavedData.get(l).clock-c.getLong("seen")>100?Vec3.ZERO:CampaignUnit.vector(c,"v");
    }
    /** Freshest observation of a virtual unit by any player within 100 ticks, or null. */
    private static CompoundTag freshest(ServerLevel l,long contact){
        CampaignSavedData d=CampaignSavedData.get(l);CompoundTag best=null;
        for(var known:d.intel.values()){CompoundTag c=known.get(contact);if(c!=null&&!c.getBoolean("destroyed")&&(best==null||c.getLong("seen")>best.getLong("seen")))best=c;}
        return best==null||d.clock-best.getLong("seen")>100?null:best;
    }
    /** Shared lookups without requester context: a live hull is an ordinary VS ship; a virtual unit only exposes observed intel. Null when undetected. */
    public static Vec3 sharedPos(ServerLevel l,CampaignUnit u){
        if(u.live())return u.pos;CompoundTag c=freshest(l,u.contact);if(c==null)return null;
        long age=CampaignSavedData.get(l).clock-c.getLong("seen");return CampaignUnit.vector(c,"p").add(CampaignUnit.vector(c,"v").scale(Math.min(40,age)/20d));
    }
    public static Vec3 sharedVel(ServerLevel l,CampaignUnit u){if(u.live())return u.vel;CompoundTag c=freshest(l,u.contact);return c==null?Vec3.ZERO:CampaignUnit.vector(c,"v");}
    /** Combat vehicle: the player is aboard a ship with a loaded, non-smoke weapon slot. On foot or unarmed never counts. */
    public static boolean armed(ServerLevel l,ServerPlayer p){long ship=playerShip(p);return ship>0&&com.yourname.radaraddon.deadlystrike.DsHooks.loadout(l,ship).slots.stream().anyMatch(s->s.loaded&&!s.smoke());}
    public static boolean engageCreative(ServerLevel level){return VsPhysics.isLiveLevel(level)&&CampaignSavedData.get(level).config.get("engage_creative")>0;}
    /** 战役不理会的玩家：旁观者；创造模式除非 /campaign config engage_creative 1。 */
    public static boolean exempt(CampaignSavedData d,ServerPlayer p){return FilmMode.hidden(p)||p.isSpectator()||p.isCreative()&&d.config.get("engage_creative")<=0;}
    /** 不在 VS 载具里的玩家：空中（鞘翅/飞行）2500 格、地面 900 格内有视线即被发现。 */
    public static final double PERSON_AIR_RANGE=2500,PERSON_GROUND_RANGE=900;
    /** 跟踪保持：上次看到目标后这么多 tick 内雷达指向目标（搜索扇区 130°/周期 200 tick，原来每圈丢 48 tick 航迹）。 */
    public static final long TRACK_HOLD=100;
    /** 逻辑导弹画给 2048 格内的玩家（原 512：岸舰导弹从 7000 格外飞来只在最后几秒可见）。 */
    public static final double SHOT_VIEW=2048;
    public static boolean enemySees(ServerLevel l,CampaignUnit sensor,ServerPlayer p,double range){return enemySees(l,sensor,p,range,true);}
    /** 水面/地面载具的搜索距离：机载雷达 6000、舰载 3000、固定雷达按调用方 range（视线 + 不受低速杂波门限影响）。 */
    public static final double SURFACE_AIR=6000,SURFACE_SHIP=3000;
    /**
     * @param report false = 只查不记（/campaign debug 用）：不触发 DET 警告。
     * 空中载具走完整雷达模型；水面/地面载具（慢速、贴海）走"视线 + 距离"的对海搜索：原来低速船被 MTI 杂波门限压掉，单位一直看不见船就永远不交战（10-19）。
     */
    public static boolean enemySees(ServerLevel l,CampaignUnit sensor,ServerPlayer p,double range,boolean report){
        if(!sensor.alive()||!sensor.radiating)return false;Vec3 target=playerPos(p);if(sensor.pos.distanceToSqr(target)>range*range)return false; // detection is physics only; whether to shoot is the caller's rule
        Vec3 origin=sensor.pos.add(0,6,0);
        if(sensor.live()){Object own=VsPhysics.shipById(l,sensor.shipId);var ob=own==null?null:VsPhysics.worldBounds(own);if(ob!=null)origin=new Vec3(origin.x,Math.max(origin.y,ob.maxY+2),origin.z);} // look over its own hull
        long ship=CampaignRuntime.targetShip(l,sensor,p);
        if(ship==0){ // a person (on foot, elytra, non-VS vehicle): tiny return, seen at short range with a clear line of sight
            double r=Math.min(range,airborne(l,p)?PERSON_AIR_RANGE:PERSON_GROUND_RANGE);
            if(sensor.pos.distanceToSqr(target)>r*r||!com.yourname.radaraddon.radar.SensorScanOps.irClear(l,origin,target.add(0,1,0)))return false;
            if(report)CampaignThreats.detected(p,l.getGameTime());return true;
        }
        Object hull=VsPhysics.shipById(l,ship);var wb=hull==null?null:VsPhysics.worldBounds(hull);
        if(!airborne(l,p)){
            double r=Math.min(range,!sensor.kind.mobile()?range:sensor.kind==CampaignKind.SHIP?SURFACE_SHIP:SURFACE_AIR);
            Vec3 mast=wb==null?target.add(0,2,0):new Vec3(target.x,Math.max(target.y,wb.maxY-1),target.z);
            if(sensor.pos.distanceToSqr(target)>r*r)return false;SensorPlatform.ingest(l,sensor.pos,r);
            if(!com.yourname.radaraddon.radar.SensorScanOps.irClear(l,origin,mast))return false;
            if(report)CampaignThreats.detected(p,l.getGameTime());return true;
        }
        RadarQuery q=new RadarQuery();q.dimKey=SensorPlatform.dimKey(l);q.ox=origin.x;q.oy=origin.y;q.oz=origin.z;q.maxRange=range;q.worldTick=l.getGameTime();q.worldSeed=l.getSeed();q.seaLevel=l.getSeaLevel();
        if(sensor.live())q.ownId=sensor.shipId; // never mask with its own hull
        // Search sweeps (1.8°/tick); once this sensor holds a fresh track on the player it stays on it (track mode) instead of losing it every rotation.
        boolean tracking=p.getUUID().equals(sensor.hostile)&&CampaignSavedData.get(l).clock-sensor.trackSeen<=TRACK_HOLD;
        boolean tor = sensor.kind==CampaignKind.TOR;
        boolean station = tor || sensor.kind==CampaignKind.RADAR;
        CampaignSavedData data = CampaignSavedData.get(l);
        CampaignSamRadar.Channel contact = null;
        if (station) {
            contact = report ? CampaignSamRadar.channel(sensor,ship) : new CampaignSamRadar.Channel();
            if (data.clock-contact.checked < CampaignSamRules.SAMPLE) return contact.fresh(data.clock);
            tracking = CampaignSamRules.coast(data.clock,contact.measured,data.config.ticks("sam_coast_seconds"));
        }
        boolean aircraft=sensor.kind==CampaignKind.FIGHTER||sensor.kind==CampaignKind.BOMBER||sensor.kind==CampaignKind.HELI;
        q.headingDeg=tracking?Math.toDegrees(Math.atan2(target.z-sensor.pos.z,target.x-sensor.pos.x)):(l.getGameTime()*1.8)%360;q.halfAzDeg=65;q.halfElDeg=70;q.elBelowDeg=aircraft?80:25;q.peakPower=com.yourname.radaraddon.radar.RadarAperture.peakPower(sensor.kind.mobile()?16:60);q.gain=com.yourname.radaraddon.radar.RadarAperture.gainDb(sensor.kind.mobile()?16:60);q.lambda=.1;q.minRange=0;q.rayBudget=24;
        if (station && tracking) {
            Vec3 predicted = contact.position.add(contact.velocity.scale((data.clock-contact.measured)/20d));
            q.headingDeg=Math.toDegrees(Math.atan2(predicted.z-origin.z,predicted.x-origin.x));
        }
        if (hull == null) return false;
        var box=VsPhysics.localBounds(hull);Vec3 vel=VsPhysics.pointVelocity(hull,target);
        if (station) q.receiverJamScale=com.yourname.radaraddon.ew.EwBurnThrough.radarNoise(
                origin,target,vel,CampaignSamRules.burn(data.config,tor));
        q.overlay=new SensorBody[]{new SensorBody(ship,target.x,target.y,target.z,vel.x,vel.y,vel.z,box==null?12:box.getXsize(),box==null?5:box.getYsize(),box==null?15:box.getZsize(),l.getGameTime(),null,false,false,false,"PLAYER")};
        SensorPlatform.ingest(l,sensor.pos,range);RadarFrame f=SensorCore.query(q);
        if (station) {
            boolean seen = CampaignSamRadar.receive(l,data,contact,sensor.contact,sensor.shipId,ship,ship,origin,f,
                    range,q.receiverJamScale,tor,false);
            if (seen && report) CampaignThreats.detected(p,l.getGameTime());
            return seen;
        }
        for(RadarSpan s:f.spans)if(s.shipId==ship&&(s.pdPass||s.pd>=.28)){if(report)CampaignThreats.detected(p,l.getGameTime());return true;}return false;
    }
}
