package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One tactical controller regardless of chunk residency. Loaded launchers provide animation only. */
public final class CampaignBases {
    private CampaignBases(){}
    public static CampaignUnit at(Level world,BlockPos p){if(!(world instanceof ServerLevel l)||l.dimension()!=Level.OVERWORLD)return null;var d=CampaignSavedData.get(l);for(CampaignNode n:d.nodes.values()){UUID id=n.blocks.get(p);if(id!=null)return d.units.get(id);}return null;}
    public static CampaignUnit emitter(ServerLevel l,BlockPos p){if(l.dimension()!=Level.OVERWORLD)return null;for(CampaignUnit u:CampaignSavedData.get(l).units.values())if(u.kind==CampaignKind.RADAR&&!u.retired&&BlockPos.containing(u.pos).equals(p))return u;return null;}
    public static void tick(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.placing){n.diagnostic="placement_interrupted";for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()&&l.hasChunkAt(BlockPos.containing(u.pos))&&l.getBlockState(BlockPos.containing(u.pos)).isAir())CampaignCombat.damage(l,u,u.hp,null);n.placing=false;n.placed=true;d.setDirty();}
        if(!n.placed&&!n.disabled&&nearFlat(l,n.pos)<=Math.max(PLACE_DISTANCE,d.config.get("base_distance")))place(l,d,n);
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!u.retired){
            BlockPos root=BlockPos.containing(u.pos);
            if(n.placed&&l.hasChunkAt(root)&&u.alive()&&n.blocks.containsKey(root)&&state(u)!=null&&!l.getBlockState(root).is(state(u).getBlock()))CampaignCombat.damage(l,u,u.hp,null);
            if(!u.alive()){destroy(l,d,u);continue;}
            if(u.kind==CampaignKind.PAC2||u.kind==CampaignKind.PAC3||u.kind==CampaignKind.ASM){if(l.hasChunkAt(root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be)be.campaignAmmo(u.ammo);}
        }
        CampaignUnit radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);if(radar==null||!radar.alive()||n.disabled){for(CampaignUnit u:d.units.values())if(u.node==n.id)u.pending=new CompoundTag();return;}
        // Emission control only reacts to anti-radiation missiles this radar has actually detected (CampaignEmcon).
        CampaignEmcon.tick(l,d,n,radar);
        BlockPos radarRoot=BlockPos.containing(radar.pos);if(l.hasChunkAt(radarRoot)&&l.getBlockEntity(radarRoot) instanceof com.yourname.radaraddon.array.ArrayCoreEntity be){var a=be.pose();float yaw=net.minecraft.util.Mth.wrapDegrees((float)(-90-(l.getGameTime()*1.8)%360));be.configure(new com.yourname.radaraddon.array.ArrayPose(a.yaw(),a.pitch(),a.roll(),a.x(),a.y(),a.z(),a.width(),a.height(),yaw,15),true);}
        double detect=n.coastal()?Math.max(FleetRound.PAC2.range,d.config.get("asm_range")):FleetRound.PAC2.range;
        if(radar.radiating)for(ServerPlayer p:l.players()){
            if(CampaignIntel.exempt(d,p))continue;
            boolean hostile=d.units.values().stream().anyMatch(u->u.node==n.id&&p.getUUID().equals(u.hostile));
            // In the zone, or inside this node's own weapon envelope (where the HUD already warns; user 10-19).
            Vec3 pp=CampaignIntel.playerPos(p);CampaignRegion zone=CampaignRuntime.region(d,n);if(!hostile&&(zone==null||!zone.contains(pp.x,pp.z))&&!inEnvelope(l,d,n,p,pp))continue;
            if(CampaignIntel.enemySees(l,radar,p,detect)){
                CampaignRuntime.engage(l,d,radar,p,true);
                for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.alive())CampaignRuntime.engage(l,d,u,p,true);
            }
        }
        lock(l,d,n,radar);
        boolean guiding=CampaignCombat.shots(l).stream().anyMatch(s->s.source!=0&&CampaignRuntime.unit(l,s.source)!=null&&CampaignRuntime.unit(l,s.source).node==n.id&&!s.ended);
        RadiatingEmitterIndex.upsert(l,BlockPos.containing(radar.pos),radar.contact,n.lockShip!=0||guiding?RadiatingEmitterKind.TRACKING:RadiatingEmitterKind.SEARCH,radar.radiating);
        EmitterWatch.invalidate(l,BlockPos.containing(radar.pos));
        for(CampaignKind kind:new CampaignKind[]{CampaignKind.PAC3,CampaignKind.PAC2}){
            CampaignUnit launcher=CampaignRuntime.component(d,n,kind);if(launcher==null||!launcher.alive())continue;
            if(!launcher.pending.isEmpty()){advance(l,d,launcher);continue;}
            if(launcher.ammo<=0||d.clock<launcher.restartAfter||!radar.radiating)continue;
            long active=CampaignCombat.shots(l).stream().filter(s->s.source==launcher.contact&&!s.ended).count();if(active>=2)continue;
            UUID incoming=null;long ship=0;
            // PAC-3 engages one incoming missile at a time (user 10-19): no new intercept while one is in flight; take the soonest arrival.
            boolean intercepting=CampaignCombat.shots(l).stream().anyMatch(s->s.source==launcher.contact&&!s.ended&&s.intercept!=null);
            double soonest=Double.POSITIVE_INFINITY;
            if(kind==CampaignKind.PAC3&&!intercepting)for(var contact:ActiveMissileIndex.query(l,radar.pos,3000)){
                Entity e=ActiveMissileIndex.resolve(l,contact.id());if(e==null||e.getPersistentData().getLong("CampaignSource")!=0)continue;
                Vec3 pos=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e),velocity=com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(e);
                double speed=velocity.lengthSqr();if(speed<1e-6)continue;double eta=radar.pos.subtract(pos).dot(velocity)/speed;if(eta<=0||eta>600||eta>=soonest||pos.add(velocity.scale(eta)).distanceToSqr(radar.pos)>600*600)continue;if(!CampaignCombat.canDetectMissile(l,radar,e))continue;incoming=e.getUUID();soonest=eta;
            }
            // Missiles lock VS vehicles only, never a person; a launch at one waits until the lock has shown on its RWR for LOCK_LEAD (user 10-19).
            if(incoming==null&&fireReady(d,n,n.lockShip))ship=n.lockShip;
            if(ship==0&&incoming==null)continue;
            Projectile arrow=FleetLaunch.create(l,kind==CampaignKind.PAC3?FleetRound.PAC3_MSE:FleetRound.PAC2);if(arrow==null)continue;
            arrow.getPersistentData().putLong("CampaignSource",launcher.contact);arrow.getPersistentData().putLong("target_ship",ship);if(incoming!=null)arrow.getPersistentData().putUUID("CampaignIntercept",incoming);
            launcher.pending=new CompoundTag();arrow.save(launcher.pending);launcher.restartAfter=d.clock+(kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2).openTicks;
            BlockPos root=BlockPos.containing(launcher.pos);
            if(n.placed&&l.hasChunkAt(root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be){if(!be.requestCampaign(arrow)){launcher.pending=new CompoundTag();launcher.restartAfter=d.clock+40;}}
        }
        coastal(l,d,n,radar);
    }
    /** 岸舰导弹：火控锁定满 LOCK_LEAD、目标载具在水面/地面且在射程内 → 每车一次一发，间隔 ASM_GAP。 */
    static final long ASM_GAP=200;
    static final double ASM_LAUNCH_SPEED=1.2;
    /** ONIKS_TWIN 发射筒结构顶（FleetFootprint maxY 9 → 方块顶 +10）。 */
    static final int ASM_STRUCTURE_TOP=10;
    private static void coastal(ServerLevel l,CampaignSavedData d,CampaignNode n,CampaignUnit radar){
        if(!n.coastal()||!fireReady(d,n,n.lockShip))return;
        long ship=n.lockShip;Vec3 aim=track(l,d,n,ship);if(aim==null)return;double range=d.config.get("asm_range");
        for(CampaignUnit u:d.units.values()){
            if(u.node!=n.id||u.kind!=CampaignKind.ASM||!u.alive()||u.ammo<=0||d.clock<u.restartAfter)continue;
            if(u.pos.distanceToSqr(aim)>range*range)continue;
            if(CampaignCombat.shots(l).stream().anyMatch(s->s.source==u.contact&&!s.ended))continue;
            Projectile arrow=FleetLaunch.create(l,FleetRound.ONIKS);if(arrow==null)continue;
            Vec3 to=aim.subtract(u.pos),flat=new Vec3(to.x,0,to.z);flat=flat.lengthSqr()<1?new Vec3(0,0,1):flat.normalize();
            Vec3 dir=new Vec3(flat.x*.35,1,flat.z*.35).normalize(); // near-vertical canister launch, then pitch over toward the sea
            arrow.setPos(launchPoint(l,u));arrow.setDeltaMovement(dir.scale(ASM_LAUNCH_SPEED));FleetFlight.initialize(arrow,dir);
            arrow.getPersistentData().putDouble("fadongji",com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
            arrow.getPersistentData().putLong("CampaignSource",u.contact);arrow.getPersistentData().putLong("target_ship",ship);
            if(!CampaignCombat.adopt(l,arrow)){u.restartAfter=d.clock+40;continue;}
            u.ammo=Math.max(0,u.ammo-1);u.restartAfter=d.clock+ASM_GAP;n.fireWhy="已发射";d.setDirty();
            com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(l,u.pos.x,u.pos.y+ASM_STRUCTURE_TOP,u.pos.z,com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL,2f);
        }
    }
    /** 发射点在发射筒口正上方、整枚弹体离开结构：原来生成在 5 格高处（结构 10 格高），第一步就撞上自己的发射架（10-19）。 */
    static Vec3 launchPoint(ServerLevel l,CampaignUnit u){
        BlockPos root=BlockPos.containing(u.pos);int cell=Math.floorMod(u.ammo,2);
        Vec3 mouth=Vec3.atBottomCenterOf(root).add(FleetLaunchGeometry.rotate(FleetLaunchGeometry.offset(FleetLauncherKind.ONIKS_TWIN,cell),launcherFacing(l,root)));
        return new Vec3(mouth.x,root.getY()+ASM_STRUCTURE_TOP+FleetRound.ONIKS.halfLength()+1.5,mouth.z);
    }
    /** 火控锁定提前量（用户 10-19）：锁定在目标 RWR 上至少亮 5 秒才发射；航迹超过 TRACK_FRESH 没更新就算丢。 */
    public static final long LOCK_LEAD=100,TRACK_FRESH=80;
    public static boolean fireReady(CampaignSavedData d,CampaignNode n,long ship){return ship!=0&&n.lockShip==ship&&n.lockSince>=0&&d.clock-n.lockSince>=LOCK_LEAD;}
    /** 本节点武器包线：岸舰 = 任一发射车 asm_range 内且目标在水面/地面；防空 = 任一 PAC 发射架 threat_pac 内。 */
    static boolean inEnvelope(ServerLevel l,CampaignSavedData d,CampaignNode n,ServerPlayer p,Vec3 pp){
        if(CampaignIntel.playerShip(p)==0)return false;
        if(n.coastal()){if(CampaignIntel.airborne(l,p))return false;double r=d.config.get("asm_range");
            for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.kind==CampaignKind.ASM&&u.alive()&&u.pos.distanceToSqr(pp)<=r*r)return true;return false;}
        double r=d.config.get("threat_pac");
        for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){CampaignUnit u=CampaignRuntime.component(d,n,k);if(u!=null&&u.alive()&&u.pos.distanceToSqr(pp)<=r*r)return true;}
        return false;
    }
    /**
     * 目标载具的最新航迹：本节点雷达；岸舰阵地另外接收同控制区任何正在跟踪它的单位（数据链，雷达被海岸地形挡住也能打）。
     * 没有新鲜航迹返回 null。
     */
    static Vec3 track(ServerLevel l,CampaignSavedData d,CampaignNode n,long ship){
        if(n==null||ship==0)return null;CampaignUnit best=null;
        for(CampaignUnit u:d.units.values()){
            if(!u.alive()||!u.radiating||u.hostile==null||d.clock-u.lastSeen>=TRACK_FRESH)continue;
            if(!(u.node==n.id&&u.kind==CampaignKind.RADAR)&&!(n.coastal()&&CampaignRuntime.zoneOf(d,u.node)==n.zone))continue;
            ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);if(p==null||p.serverLevel()!=l||CampaignIntel.playerShip(p)!=ship)continue;
            if(best==null||u.lastSeen>best.lastSeen)best=u;
        }
        return best==null?null:best.lastKnown;
    }
    /** 每节点 tick（20 tick）：选锁定目标并向目标载具发 TRACK 照射（RWR 显示被锁），不满足时记下原因。 */
    private static void lock(ServerLevel l,CampaignSavedData d,CampaignNode n,CampaignUnit radar){
        long ship=0;Vec3 at=null;String why=radar.radiating?"无目标":"雷达关机（躲反辐射）";double best=Double.MAX_VALUE;
        if(radar.radiating&&(n.coastal()||CampaignRuntime.componentAlive(d,n,CampaignKind.PAC2)||CampaignRuntime.componentAlive(d,n,CampaignKind.PAC3)))for(ServerPlayer p:l.players()){
            if(CampaignIntel.exempt(d,p))continue;long target=CampaignIntel.playerShip(p);Vec3 pp=CampaignIntel.playerPos(p);double dist=pp.distanceToSqr(radar.pos);
            String reason;Vec3 seen=null;
            if(target==0)reason="目标不在 VS 载具里（导弹只锁载具）";
            else if((seen=track(l,d,n,target))==null)reason="雷达没有你的航迹";
            else if(n.coastal()&&CampaignIntel.airborne(l,p))reason="目标在空中（岸舰导弹只打水面/地面）";
            else if(!n.coastal()&&pp.y<=l.getSeaLevel()+12)reason="目标贴海（PAC 只打离海面 12 格以上）";
            else if(!inEnvelope(l,d,n,p,pp))reason="目标在射程外";
            else reason=null;
            if(reason==null){if(dist<best||ship==0){best=dist;ship=target;at=seen;}}
            else if(ship==0&&dist<best){best=dist;why=reason;}
        }
        if(ship==0){n.lockShip=0;n.lockSince=-1;n.fireWhy=why;return;}
        if(n.lockShip!=ship){n.lockShip=ship;n.lockSince=d.clock;}
        long held=d.clock-n.lockSince;n.fireWhy=held<LOCK_LEAD?"锁定中 "+held/20+"/"+LOCK_LEAD/20+" 秒":"已锁定，可发射";
        Vec3 to=at.subtract(radar.pos);
        com.yourname.radaraddon.radar.SensorIlluminateIndex.publish(l,ship,radar.contact,com.yourname.radaraddon.sensor.IlluminateKind.TRACK,Math.toDegrees(Math.atan2(to.z,to.x)),1f);
    }
    private static void advance(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        BlockPos root=BlockPos.containing(u.pos);
        if(l.hasChunkAt(root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be&&be.busy())return;
        if(d.clock<u.restartAfter)return;
        Entity entity=EntityType.loadEntityRecursive(u.pending,l,e->e);if(!(entity instanceof Projectile p)){u.pending=new CompoundTag();u.diagnostic="invalid_pending_shot";return;}
        CampaignUnit radar=CampaignRuntime.component(d,d.nodes.get(u.node),CampaignKind.RADAR);
        if(radar==null||!radar.alive()||!radar.radiating){u.pending=new CompoundTag();return;}
        var kind=u.kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2;var spec=SamCatalog.get(kind);int cell=Math.floorMod(kind.cells-u.ammo,kind.cells);
        Direction facing=launcherFacing(l,root);
        Vec3 dir=FleetLaunchGeometry.rotate(spec.direction(cell),facing);p.setPos(u.pos.add(.5,0,.5).add(FleetLaunchGeometry.rotate(spec.center(cell),facing)));p.setDeltaMovement(dir.scale(spec.speed(cell)));FleetFlight.initialize((net.minecraft.world.entity.projectile.AbstractArrow)p,dir);
        p.getPersistentData().putDouble("fadongji",com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
        if(authorized(l,p)&&CampaignCombat.adopt(l,p))confirmed(l,p);
    }
    public static boolean authorized(ServerLevel l, CompoundTag arrow){
        var pd=arrow.getCompound("ForgeData");CampaignUnit u=CampaignRuntime.unit(l,pd.getLong("CampaignSource"));
        if(u==null||!u.alive()||u.ammo<=0||u.pending.isEmpty()||!arrow.hasUUID("UUID")||!u.pending.hasUUID("UUID"))return false;
        CampaignSavedData d=CampaignSavedData.get(l);CampaignUnit radar=CampaignRuntime.component(d,d.nodes.get(u.node),CampaignKind.RADAR);
        return !d.paused && radar!=null && radar.alive() && radar.radiating && arrow.getUUID("UUID").equals(u.pending.getUUID("UUID"));
    }
    public static boolean authorized(ServerLevel l,Entity missile){CompoundTag t=new CompoundTag();missile.save(t);return authorized(l,t);}
    public static void confirmed(ServerLevel l,Entity missile){var d=CampaignSavedData.get(l);CampaignUnit u=CampaignRuntime.unit(l,missile.getPersistentData().getLong("CampaignSource"));if(u==null||u.pending.isEmpty()||!u.pending.hasUUID("UUID")||!u.pending.getUUID("UUID").equals(missile.getUUID()))return;
        u.ammo=Math.max(0,u.ammo-1);u.pending=new CompoundTag();u.restartAfter=d.clock+100;d.setDirty();}
    /** 发射架朝向：四个水平方向里，前方 48 格内地形最低（最开阔）的那个；区块没加载的方向不选。 */
    static Direction openFacing(ServerLevel l,BlockPos root){
        Direction best=Direction.SOUTH;double bestRise=Double.MAX_VALUE;
        for(Direction dir:new Direction[]{Direction.SOUTH,Direction.EAST,Direction.NORTH,Direction.WEST}){
            double rise=0;boolean known=true;
            for(int k=8;k<=48;k+=8){BlockPos c=root.relative(dir,k);if(!l.hasChunkAt(c)){known=false;break;}
                rise=Math.max(rise,(l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,c.getX(),c.getZ())-root.getY())/(double)k);}
            if(known&&rise<bestRise){bestRise=rise;best=dir;}
        }
        return best;
    }
    /** 已放置发射架的实际朝向（发射几何跟着它转）；没放置/未加载时按南。 */
    static Direction launcherFacing(ServerLevel l,BlockPos root){
        if(l.hasChunkAt(root)){BlockState s=l.getBlockState(root);if(s.getBlock() instanceof FleetLauncherBlock&&s.hasProperty(FleetLauncherBlock.FACING))return s.getValue(FleetLauncherBlock.FACING);}
        return Direction.SOUTH;
    }
    /** 布置距离（水平）：飞机在节点上空高处也算到了；旧档 base_distance 更大时取大的。 */
    static final double PLACE_DISTANCE=1000;
    /** 地基最多往下填多深。 */
    static final int FOUNDATION_DEPTH=8;
    static double nearFlat(ServerLevel l,Vec3 p){double best=Double.POSITIVE_INFINITY;for(ServerPlayer pl:l.players())if(!pl.isSpectator()){Vec3 q=CampaignIntel.playerPos(pl);best=Math.min(best,Math.hypot(q.x-p.x,q.z-p.z));}return best;}
    /** 场地上可以清掉的自然方块（树、草、雪、土石）；带方块实体或其他方块一律视为玩家的东西，不动。 */
    static boolean clearable(BlockState s){
        if(s.isAir()||s.canBeReplaced())return true;
        if(s.is(Blocks.BEE_NEST))return true;                       // natural, though it carries a block entity
        if(s.hasBlockEntity()||s.is(Blocks.BEDROCK)||s.is(Blocks.BARRIER))return false; // containers/machines, unbreakables
        if(s.is(net.minecraft.tags.BlockTags.LOGS)||s.is(net.minecraft.tags.BlockTags.LEAVES))return true;
        // Typical building blocks are left alone even this far from players' homes.
        if(s.is(net.minecraft.tags.BlockTags.PLANKS)||s.is(net.minecraft.tags.BlockTags.WOOL)||s.is(net.minecraft.tags.BlockTags.STAIRS)||s.is(net.minecraft.tags.BlockTags.SLABS)
            ||s.is(net.minecraft.tags.BlockTags.WALLS)||s.is(net.minecraft.tags.BlockTags.FENCES)||s.is(net.minecraft.tags.BlockTags.DOORS)||s.is(net.minecraft.tags.BlockTags.TRAPDOORS)
            ||s.is(net.minecraftforge.common.Tags.Blocks.GLASS)||s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES))return false;
        var key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if(key==null||!"minecraft".equals(key.getNamespace()))return false;  // other mods' blocks are someone's build
        String id=key.getPath();
        return !(id.contains("concrete")||id.contains("brick")||id.contains("glass")||id.contains("polished")||id.contains("smooth")||id.contains("cut_")||id.contains("chiseled")||id.contains("lamp")||id.contains("lantern")||id.contains("rail"));
    }
    /** 真实地表：从无叶高度图往下穿过树干/树叶/草，落到地面上一格。 */
    static int ground(ServerLevel l,int x,int z){
        int y=l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        while(y>l.getMinBuildHeight()+1){BlockState b=l.getBlockState(new BlockPos(x,y-1,z));
            if(b.is(net.minecraft.tags.BlockTags.LOGS)||b.is(net.minecraft.tags.BlockTags.LEAVES)||(b.canBeReplaced()&&b.getFluidState().isEmpty()))y--;else break;}
        return y;
    }
    /** 部件落位搜索：步长 4 格、最多 5 圈（±20 格）；整轮失败后 SEAT_RETRY tick 再试（扫描不便宜）。 */
    static final int SEAT_STEP=4,SEAT_RINGS=5;static final long SEAT_RETRY=100;
    /** 7×7 地基下或根格有水 → site_water；场地内有不可清的方块 → site_obstructed@坐标 方块ID；可用返回 null。 */
    static String siteProblem(ServerLevel l,BlockPos root,int radius){
        for(int x=-3;x<=3;x+=3)for(int z=-3;z<=3;z+=3)if(!l.getFluidState(root.offset(x,-1,z)).isEmpty()||!l.getFluidState(root.offset(x,0,z)).isEmpty())return "site_water";
        for(BlockPos p:BlockPos.betweenClosed(root.offset(-radius,0,-radius),root.offset(radius,9,radius)))
            if(!clearable(l.getBlockState(p)))return "site_obstructed@"+p.toShortString()+" "+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock());
        return null;
    }
    /** 7×7 地基之间至少隔一格（清场范围可以重叠：先全部清场再打地基）。 */
    static final int PAD_SPACING=8;
    private static boolean overlaps(BlockPos r,int radius,Map<CampaignUnit,BlockPos> roots){
        for(BlockPos o:roots.values())if(Math.max(Math.abs(o.getX()-r.getX()),Math.abs(o.getZ()-r.getZ()))<PAD_SPACING)return true;
        return false;
    }
    private static void place(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(d.clock<n.seatRetryAt)return;
        if(CampaignTerrain.protectedArea(l,n.pos.x,n.pos.z)){n.diagnostic="player_site_conflict";return;}
        // Pass 1: real surface per component, chunk readiness and player blocks (never destroyed).
        LinkedHashMap<CampaignUnit,BlockPos> roots=new LinkedHashMap<>();
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()){
            BlockState state=state(u);if(state==null){n.diagnostic="missing_registered_component";return;}
            int radius=u.kind==CampaignKind.RADAR?8:6;BlockPos col=BlockPos.containing(u.pos);
            for(int x=-radius;x<=radius+15;x+=16)for(int z=-radius;z<=radius+15;z+=16){BlockPos c=col.offset(Math.min(x,radius),0,Math.min(z,radius));
                if(!l.hasChunkAt(c)){com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,new net.minecraft.world.level.ChunkPos(c),com.yourname.radaraddon.munition.terrain.LeasePurpose.PREPARATION,3);n.diagnostic="site_chunks_not_ready";return;}}
            // A lake or a house on the planned column no longer blocks the whole node (new worlds stayed on site_water, 10-19):
            // try columns around it, nearest ring first, without overlapping pads already chosen.
            BlockPos root=null;String why=null;
            for(int ring=0;ring<=SEAT_RINGS&&root==null;ring++)for(int dx=-ring;dx<=ring&&root==null;dx++)for(int dz=-ring;dz<=ring&&root==null;dz++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=ring)continue;BlockPos c=col.offset(dx*SEAT_STEP,0,dz*SEAT_STEP);
                if(!l.hasChunkAt(c.offset(-radius,0,-radius))||!l.hasChunkAt(c.offset(radius,0,radius))||!l.hasChunkAt(c.offset(-radius,0,radius))||!l.hasChunkAt(c.offset(radius,0,-radius)))continue;
                BlockPos r=new BlockPos(c.getX(),ground(l,c.getX(),c.getZ()),c.getZ());
                if(overlaps(r,radius,roots))continue;
                String bad=siteProblem(l,r,radius);if(bad==null)root=r;else if(why==null)why=bad;
            }
            if(root==null){n.diagnostic=why==null?"site_crowded":why;n.seatRetryAt=d.clock+SEAT_RETRY;return;}
            roots.put(u,root);
        }
        // Pass 2: clear vegetation/terrain above the pads, lay a stone-brick foundation under each 7x7 pad, re-seat the units.
        BlockState foundation=Blocks.STONE_BRICKS.defaultBlockState(),air=Blocks.AIR.defaultBlockState();
        // All clearing first, then all foundations: one pad's clearing must not undercut a neighbour's foundation.
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();int radius=u.kind==CampaignKind.RADAR?8:6;
            for(BlockPos p:BlockPos.betweenClosed(root.offset(-radius,0,-radius),root.offset(radius,9,radius)))if(!l.getBlockState(p).isAir())l.setBlock(p,air,2);}
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)for(int dy=1;dy<=FOUNDATION_DEPTH;dy++){BlockPos f=root.offset(x,-dy,z);if(l.getBlockState(f).isSolidRender(l,f))break;l.setBlock(f,foundation,2);}
            BlockPos old=BlockPos.containing(u.pos);
            if(!old.equals(root)){if(u.kind==CampaignKind.RADAR)RadiatingEmitterIndex.remove(l,old);u.pos=new Vec3(root.getX(),root.getY(),root.getZ());}
        }
        LinkedHashMap<BlockPos,BlockState> writes=new LinkedHashMap<>();LinkedHashMap<BlockPos,UUID> ownership=new LinkedHashMap<>();
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();BlockState state=state(u);
            if(state.hasProperty(FleetLauncherBlock.FACING))state=state.setValue(FleetLauncherBlock.FACING,openFacing(l,root)); // never aim the canisters into a hill
            writes.put(root,state);ownership.put(root,u.id);
            if(state.getBlock() instanceof FleetLauncherBlock)for(BlockPos off:FleetStructure.cells(state))ownership.put(root.offset(off),u.id);
        }
        // Root ownership is installed before setBlock callbacks, so no normal radar controller takes over.
        n.blocks.putAll(ownership);n.placing=true;d.setDirty(); // the placing marker is reconciled by tick(); no forced save
        List<BlockPos> made=new ArrayList<>();
        for(var entry:writes.entrySet()){
            if(!l.setBlock(entry.getKey(),entry.getValue(),3)){n.diagnostic="placement_failed";rollback(l,n,made);return;}made.add(entry.getKey());
            if(entry.getValue().getBlock() instanceof FleetLauncherBlock&&!FleetStructure.fill(l,entry.getKey(),entry.getValue(),null)){n.diagnostic="structure_failed";rollback(l,n,made);return;}
        }
        n.placing=false;n.placed=true;n.diagnostic="";d.setDirty();
    }
    private static void rollback(ServerLevel l,CampaignNode n,List<BlockPos> made){for(BlockPos p:made)l.removeBlock(p,false);n.blocks.clear();n.placing=false;}
    private static BlockState state(CampaignUnit u){return switch(u.kind){
        case RADAR->com.yourname.radaraddon.array.ArrayContent.PATRIOT.defaultBlockState();
        case PAC2->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.PATRIOT_PAC2).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,u.ammo);
        case PAC3->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.PATRIOT_PAC3_MSE).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,u.ammo);
        case ASM->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.ONIKS_TWIN).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,Math.min(FleetLauncherKind.ONIKS_TWIN.cells,u.ammo));
        case COMMAND->Blocks.LODESTONE.defaultBlockState();case SUPPLY->Blocks.IRON_BLOCK.defaultBlockState();default->null;};}
    public static void destroy(ServerLevel l,CampaignSavedData d,CampaignUnit u){CampaignNode n=d.nodes.get(u.node);if(n==null)return;
        if(n.blocks.containsValue(u.id))com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,new net.minecraft.world.level.ChunkPos(BlockPos.containing(u.pos)),com.yourname.radaraddon.munition.terrain.LeasePurpose.EVENT,2);
        for(var row:new ArrayList<>(n.blocks.entrySet()))if(row.getValue().equals(u.id)&&l.hasChunkAt(row.getKey())){BlockPos root=BlockPos.containing(u.pos);BlockState expected=state(u);if((row.getKey().equals(root)&&expected!=null&&l.getBlockState(root).is(expected.getBlock()))||FleetStructure.owns(l,row.getKey(),root))l.removeBlock(row.getKey(),false);n.blocks.remove(row.getKey());}
        if(u.kind==CampaignKind.RADAR){RadiatingEmitterIndex.remove(l,BlockPos.containing(u.pos));CampaignEmcon.forget(u.id);}
    }
}
