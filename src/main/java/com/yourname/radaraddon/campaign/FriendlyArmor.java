package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierYield;
import com.yourname.radaraddon.campaign.soldier.FriendGroup;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.radionet.AirSupportIdentity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.core.api.ships.ServerShip;

/** Player-owned N90M orders. Only the ground driver writes motion and the guard core owns combat. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FriendlyArmor implements GroundIfvTargetProvider {
    private static final FriendlyArmor INDEX = new FriendlyArmor();
    private static final Map<UUID, FriendlyTank> ORDERS = new HashMap<>();
    private static final Map<Long, FriendlyTank> ACTIVE = new HashMap<>();
    private FriendlyArmor() {}

    // Personal support retains one slot per player. Each FOB vehicle has its own deployment token.
    private static long personalCount() {
        return ORDERS.values().stream().filter(t -> !t.logistics && !t.exercise).count();
    }

    static FriendlyTank logistics(ServerLevel level, UUID token) {
        var tank = ORDERS.get(token);
        return tank != null && tank.logistics && tank.level == level && token.equals(tank.token) ? tank : null;
    }

    static boolean enlist(FriendlyTank tank, FriendlyArmorPad pad, Vec3 point) {
        if (!GroundIfvTargets.register(tank.level, INDEX) || ORDERS.containsKey(tank.token)) return false;
        tank.build = GroundTankSpawner.ally(tank.level, point, tank.team, tank.model, pad.heading);
        if (tank.build == null) return false;
        tank.build.streetCheck(() -> pad.stillClear(point));
        ORDERS.put(tank.orderKey(), tank);
        return true;
    }

    static boolean bound(FriendlyTank tank) {
        return tank != null && tank.logistics && tank.build == null && ACTIVE.get(tank.ship) == tank
                && valid(tank) && ownsCore(tank);
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("tank");
        var spawn=Commands.literal("spawn").requires(c -> c.hasPermission(2))
                .executes(c -> order(c.getSource(),"spawn",null));
        for(String type:List.of("truck","ifv8","n54","n90m","z90m","n1000"))
            spawn.then(Commands.literal(type).executes(c->order(c.getSource(),"spawn-"+type,null)));
        root.then(spawn);
        for (String verb : List.of("status","repair","auto","hold","follow","escort","withdraw","cease","resume","dismiss"))
            root.then(Commands.literal(verb).executes(c -> order(c.getSource(),verb,null)));
        for (String verb : List.of("goto","attack"))
            root.then(Commands.literal(verb).then(Commands.argument("point", Vec3Argument.vec3())
                    .executes(c -> order(c.getSource(),verb,Vec3Argument.getVec3(c,"point")))));
        event.getDispatcher().register(Commands.literal("campaign").then(root));
    }

    private static int order(CommandSourceStack src, String mode, Vec3 point)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ServerLevel l = p.serverLevel();
        if (!VsPhysics.isLiveLevel(l) || l.dimension() != Level.OVERWORLD) return fail(src,"只支持主世界");
        FriendlyTank t = ORDERS.get(p.getUUID());
        if (mode.equals("spawn") || mode.startsWith("spawn-")) {
            String model=mode.equals("spawn")?"n90m":mode.substring(6);
            if (t != null || personalCount() >= 8) return fail(src,"已有支援车或支援名额已满");
            if (p.isPassenger() || p.isSpectator()) return fail(src,"请站在地面呼叫支援");
            String team = TaovFactionBridge.teamKey(p);
            if (team == null || team.isBlank() || !GroundIfvTargets.register(l, INDEX)) return fail(src,"友军身份尚未就绪");
            var bp = GroundTankSpawner.blueprint(l,model);
            if (bp == null || TaovAiBridge.schematicMissing("radaraddon-"+model)) return fail(src,"缺少 "+model+" 蓝图");
            FriendlyArmorPad pad = new FriendlyArmorPad(l, bp, p.getYRot());
            Vec3 ground = pad.find(p.position());
            if (ground == null) return fail(src, pad.reason());
            t = new FriendlyTank(l,p.getUUID(),UUID.randomUUID(),team);
            t.model=model;
            t.build = GroundTankSpawner.ally(l,ground,team,model,pad.heading);
            if (t.build == null) return fail(src,"车体队列已满或模板未加载");
            t.build.streetCheck(() -> pad.stillClear(ground));
            ORDERS.put(t.owner,t);
            p.sendSystemMessage(Component.literal("友军 "+model+" 正在生成"));
            return 1;
        }
        if (t == null || t.level != l || t.build != null) return fail(src,"没有已就绪的支援车");
        if (mode.equals("status")) {
            p.sendSystemMessage(Component.literal(t.model+" #" + t.ship + " " + t.mode + (t.cease ? " 停火" : "")
                    + " · " + driveReport(t) + " · " + GroundGuardCombat.status(l,t.ship)));
            return 1;
        }
        if (!t.team.equals(TaovFactionBridge.teamKey(p)) || !valid(t) || !ownsCore(t)
                || TaovAiBridge.availableNow().contains(t.ship) || l.getGameTime()-t.seen > 5) return fail(src,"车体未加载或归属已变化");
        if(mode.equals("repair")){
            String reply=repair(p,t);
            if(!reply.startsWith("§a"))return fail(src,reply);
            p.sendSystemMessage(Component.literal(reply));
            return 1;
        }
        if (point != null && (!Double.isFinite(point.x+point.z) || point.distanceToSqr(CampaignIntel.playerPos(p)) > 256*256
                || !l.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(point))
                || !CampaignChunks.loaded(l,net.minecraft.core.BlockPos.containing(point)))) return fail(src,"目标必须在附近已加载区域内");
        if (mode.equals("dismiss")) {
            if(t.ride!=null && !t.ride.empty())return fail(src,"请先让步兵下车");
            for (ServerPlayer rider : l.players()) if (CampaignIntel.playerShip(rider)==t.ship) return fail(src,"请先离车");
            stop(t);
            t.cease = true;
            TaovAiBridge.release(t.ship);
            if (!TaovAiBridge.availableNow().contains(t.ship) && VsPhysics.loadedShipById(l,t.ship) != null)
                return fail(src,"等待载具回池，已停火");
            forget(t.ship);
        } else if (mode.equals("cease") || mode.equals("resume")) t.cease = mode.equals("cease");
        else {
            stop(t);
            t.mode = mode;
            t.returning = false;
            t.regroup = 0;
            t.retries = 0;
            t.nextNotice = 0;
            t.driveStatus = mode.equals("hold") ? "驻守" : "等待驾驶";
            t.escort = Integer.MIN_VALUE;
            t.goal = mode.equals("withdraw") ? CampaignIntel.playerPos(p) : point;
            t.nextDrive = 0;
        }
        p.sendSystemMessage(Component.literal("N90M 已接收指令 " + mode));
        return 1;
    }

    public static String dropRefusal(ServerPlayer p,String team) {
        ServerLevel l=p.serverLevel();
        if (l.dimension()!=Level.OVERWORLD || !VsPhysics.isLiveLevel(l) || p.isSpectator() || !p.isAlive()) return "仅限主世界存活玩家";
        if (team==null || team.isBlank() || !team.equals(TaovFactionBridge.teamKey(p)) || !GroundIfvTargets.register(l,INDEX)) return "友军身份尚未就绪";
        if (ORDERS.containsKey(p.getUUID()) || personalCount()>=8) return "已有支援车或支援名额已满";
        if (GroundTankSpawner.blueprint(l,"n90m")==null || TaovAiBridge.schematicMissing("radaraddon-n90m")) return "缺少 N90M 蓝图";
        return null;
    }

    public static boolean drop(ServerPlayer p,String team,Vec3 zone,Object plane,double heading,com.yourname.radaraddon.logistics.AirliftStock load,java.util.function.Consumer<String> reason) {
        if (load == null) return false;
        Vec3 pos=VsPhysics.worldPos(plane);
        if (pos==null || Math.hypot(pos.x-zone.x,pos.z-zone.z)>80) return false;
        String issue=dropRefusal(p,team);
        if (issue!=null) { reason.accept(issue); return false; }
        ServerLevel l=p.serverLevel();
        Vec3 where=ArmorDelivery.release(l,plane,zone,heading,reason);
        if (where==null) return false;
        FriendlyTank t=new FriendlyTank(l,p.getUUID(),UUID.randomUUID(),team);
        t.airDelivery=true;
        t.airlift=load;
        t.build=GroundTankSpawner.ally(l,where,team);
        if (t.build==null) { reason.accept("载具构建队列忙"); return false; }
        ORDERS.put(t.owner,t);
        p.sendSystemMessage(Component.literal("运输机正在投放 N90M，落区 "+(int)where.x+", "+(int)where.z));
        return true;
    }

    private static int fail(CommandSourceStack src,String reason) {
        src.sendFailure(Component.literal(reason));
        return 0;
    }

    private static boolean ownsCore(FriendlyTank t) {
        if (t.custom) {
            return t.ship > 0 && t.level.getGameTime() - t.seen <= 5
                    && VsPhysics.loadedShipById(t.level, t.ship) != null;
        }
        Object ship = VsPhysics.loadedShipById(t.level,t.ship);
        if (ship == null || t.corePos == null) return false;
        Level yard = VsPhysics.shipLevel(t.level,ship);
        if (!(ExistingBlockEntities.get(yard,t.corePos) instanceof GroundCoreBlockEntity core)
                || core.isRemoved() || VsPhysics.shipId(VsPhysics.shipAt(yard,t.corePos)) != t.ship) return false;
        var data = core.getPersistentData();
        return data.hasUUID("SupportOrder") && t.token.equals(data.getUUID("SupportOrder"))
                && data.hasUUID("SupportOwner") && t.owner.equals(data.getUUID("SupportOwner"))
                && data.getLong("SupportHull") == t.ship && t.team.equals(data.getString("SupportTeam"));
    }

    private static GroundCoreBlockEntity findCore(FriendlyTank t) {
        return findCore(t.level, t.ship);
    }

    static GroundCoreBlockEntity findCore(ServerLevel level, long id) {
        Object ship = VsPhysics.loadedShipById(level,id);
        if (ship == null || !(VsPhysics.shipLevel(level,ship) instanceof ServerLevel yard)) return null;
        List<GroundCoreBlockEntity> cores = new ArrayList<>();
        CrewShipScan.forEach(yard,ship,be -> {
            if (be instanceof GroundCoreBlockEntity core && !core.isRemoved()
                    && VsPhysics.shipId(VsPhysics.shipAt(yard,core.getBlockPos())) == id) cores.add(core);
        });
        return cores.size() == 1 ? cores.get(0) : null;
    }

    static boolean valid(FriendlyTank t) {
        if (t.ship <= 0 || CampaignGroundTanks.byShip(t.ship) != null) return false;
        if (t.custom) {
            return VsPhysics.loadedShipById(t.level, t.ship) instanceof ServerShip;
        }
        // The cached pool can still contain the id immediately after a new deployment.
        if (t.build != null ? TaovAiBridge.availableNow().contains(t.ship)
                : TaovAiBridge.pooled(t.ship) && (!t.logistics || TaovAiBridge.availableNow().contains(t.ship))) return false;
        if (!(VsPhysics.loadedShipById(t.level,t.ship) instanceof ServerShip ship)) return false;
        if (t.logistics && t.build == null && !LogisticsRosterArmor.stamped(ship, t.token)) return false;
        var info = AIBlockNetwork.getOrCreate(ship).getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        return info != null && t.model.equalsIgnoreCase(info.name) && "radaraddon".equals(info.namespace)
                && AirSupportIdentity.ok(t.team,info.team,info.allies,info.hired,info.isFriendly);
    }

    // Once per server tick, after the cores have published their visible targets and
    // before the navigation system consumes its current route.
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGH)
    public static void approach(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ServerLevel l = event.getServer().overworld();
        for (FrontTank v : FRONT.values()) {
            if (v.present(l) && v.death < 0 && !v.service.busy()
                    && (!v.escorting || closeContact(l,v.id)) && (!v.home || mayPush(l, v.id, v.token))) v.approach.update(l, v.id, false);
            else v.approach.cancel(v.id);
        }
        if (!TESTS.isEmpty()) TESTS.values().removeIf(v -> {
            if (!v.live()) {
                v.approach().cancel(v.id());
                return true;
            }
            if (!FRONT.containsKey(v.id())) v.approach().update(v.level(), v.id(), false);
            return false;
        });
        for (FriendlyTank t : ORDERS.values()) {
            if (t.build != null || t.ship <= 0) continue;
            if (t.level != l || !(t.mode.equals("auto") || t.mode.equals("attack")) || t.cease || t.returning || t.ride != null || t.service.busy()
                    || t.seen < t.regroup || l.getGameTime() - t.seen > 2
                    || !mayPush(l, t.ship, t.token)) {
                t.approach.cancel(t.ship);
                continue;
            }
            if(t.mode.equals("auto") && !t.logistics && !closeContact(l,t.ship)){
                t.approach.cancel(t.ship);
                continue;
            }
            t.approach.update(l, t.ship, t.routed != null);
            if (t.approach.engaged()) {
                t.routed = t.laneOrigin = null;
                t.nextDrive = 0;
                t.driveStatus = t.approach.holding() ? "保持间距" : "接近装甲目标";
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ORDERS.isEmpty()) return;
        for (FriendlyTank t : List.copyOf(ORDERS.values())) {
            ServerLevel l = t.level;
            if (t.build == null) {
                if(t.ride!=null && !t.service.busy() && l.getGameTime()%4==0){
                    t.ride.tick();
                    if(t.ride.empty())t.ride=null;
                }
                long age = l.getGameTime()-t.seen;
                if (age > 5 && t.routed != null) {
                    if (ownsCore(t)) stop(t);
                    t.routed = null;
                    if(!t.mode.equals("auto"))t.mode = "hold";
                    t.driveStatus = "核心心跳中断";
                }
                if (age > 100 && age % 40 == 0 && (TaovAiBridge.availableNow().contains(t.ship)
                        || VsPhysics.shipById(l,t.ship) == null)) forget(t.ship);
                continue;
            }
            if (t.logistics) LogisticsRosterArmor.assembling(t);
            if (!GroundTankSpawner.done(t.build)) continue;
            t.ship = GroundTankSpawner.shipId(t.build);
            GroundCoreBlockEntity core = t.ship > 0 && GroundTankSpawner.ok(t.build) ? findCore(t) : null;
            ServerPlayer p = l.getPlayerByUUID(t.owner) instanceof ServerPlayer player ? player : null;
            boolean complete = GroundTankSpawner.ok(t.build) && core != null && valid(t)
                    && (!t.logistics || LogisticsRosterArmor.stamped(VsPhysics.loadedShipById(l,t.ship),t.token));
            net.minecraft.core.BlockPos pack = complete && t.airDelivery && p != null
                    && t.team.equals(TaovFactionBridge.teamKey(p)) ? ArmorDelivery.deliver(t,p) : null;
            if (!complete || (t.airDelivery && pack == null)) {
                if (t.airlift != null) t.airlift.cancelCargo();
                if (t.airDelivery) com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[ArmorDrop] delivery failed id={} built={} online={} reason={}",t.ship,complete,p!=null,GroundTankSpawner.result(t.build));
                ORDERS.remove(t.orderKey(),t);
                if (t.logistics) LogisticsRosterArmor.rejected(t);
                if (!t.logistics && valid(t)) {
                    GroundGuardCombat.buildFinished(l,t.ship,null,false);
                    TaovAiBridge.release(t.ship);
                }
                if (p != null) p.sendSystemMessage(Component.literal(t.airDelivery ? "N90M 投放失败，请检查伞包安装位置及基地库存" : "友军车初始化失败 " + GroundTankSpawner.result(t.build)));
                continue;
            }
            t.airlift = null;
            var data = core.getPersistentData();
            t.corePos = core.getBlockPos().immutable();
            data.remove("SupportDropPack");
            if (pack!=null) {
                data.putLong("SupportDropPack",pack.asLong());
                com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ArmorDrop] N90M {} chute opened at {}",t.ship,pack);
            }
            if (t.logistics) {
                data.putBoolean("SupportFob", true);
                LogisticsRosterArmor.equip(t);
                t.assembling.remove("building");
                t.assembling = null;
            } else data.remove("SupportFob");
            data.putString("SupportModel",t.model);
            data.putUUID("SupportOwner",t.owner);
            data.putUUID("SupportOrder",t.token);
            data.putLong("SupportHull",t.ship);
            data.putString("SupportTeam",t.team);
            core.setChanged();
            t.mode = "auto";
            t.home = VsPhysics.worldPos(VsPhysics.loadedShipById(l,t.ship));
            t.driveStatus = t.logistics ? "FOB 待命" : "等待步兵班";
            data.putBoolean("SupportAuto",true);
            t.build = null;
            t.seen = l.getGameTime();
            ACTIVE.put(t.ship,t);
            if (p != null) p.sendSystemMessage(Component.literal(t.airDelivery ? "N90M 反推伞已展开，落地后自动支援步兵"
                    : t.logistics ? t.model + " 已出营，请在战术地图下令" : t.model+" 自动支援步兵，/campaign tank hold 驻守"));
        }
    }

    private static boolean supported(String name){
        return "n1000".equalsIgnoreCase(name)||"n54".equalsIgnoreCase(name)||"n90m".equalsIgnoreCase(name)||"z90m".equalsIgnoreCase(name)||"ifv8".equalsIgnoreCase(name)||"truck".equalsIgnoreCase(name);
    }

    // A front vehicle shares target discovery with personal armor, but never enters ORDERS.
    private static final Map<Long,FrontTank> FRONT=new HashMap<>();
    public static com.yourname.radaraddon.aps.CiwsVsTargeting.Aim opposing(ServerLevel l,Vec3 origin,boolean allied,boolean air,double reach){
        long chosen=0;
        if(!air)for(var tank:FRONT.values()){
            if(tank.home==allied || !tank.present(l))continue;
            var link=com.yourname.radaraddon.vs2.VsShipCache.get(l,tank.id).orElse(null);
            if(link==null || link.pos()==null)continue;
            double gap=origin.distanceTo(link.pos());
            if(gap>=10 && gap<reach){reach=gap;chosen=tank.id;}
        }
        if(allied)for(var u:CampaignSavedData.get(l).units.values()){
            if(!u.alive() || !u.live() || u.shipId<=0 || u.shell || ACTIVE.containsKey(u.shipId))continue;
            if(air?u.kind!=CampaignKind.HELI && u.kind!=CampaignKind.FIGHTER && u.kind!=CampaignKind.BOMBER:u.kind!=CampaignKind.ARMOR)continue;
            double gap=origin.distanceTo(u.pos);
            if(gap>=10 && gap<reach){reach=gap;chosen=u.shipId;}
        }
        if(chosen<=0)return null;
        var hit=com.yourname.radaraddon.vs2.VsShipCache.get(l,chosen).orElse(null);
        if(hit==null || hit.pos()==null)return null;
        return new com.yourname.radaraddon.aps.CiwsVsTargeting.Aim(chosen,hit.pos(),
                hit.vel()==null?Vec3.ZERO:hit.vel().scale(.05),air,origin.distanceTo(hit.pos()));
    }
    public static List<com.yourname.radaraddon.aps.CiwsVsTargeting.Aim> infantryTargets(ServerLevel l,Vec3 origin,long keep,double reach){
        var contacts=new ArrayList<com.yourname.radaraddon.aps.CiwsVsTargeting.Aim>();
        var ids=new LinkedHashSet<Long>();
        for(var tank:FRONT.values())if(!tank.home && tank.present(l))ids.add(tank.id);
        for(var test:TESTS.entrySet())if(armorSide(l,test.getKey())<0)ids.add(test.getKey());
        for(var unit:CampaignSavedData.get(l).units.values())
            if(unit.kind==CampaignKind.ARMOR && unit.alive() && unit.live() && !unit.shell && unit.shipId>0 && !ACTIVE.containsKey(unit.shipId))
                ids.add(unit.shipId);
        for(long id:ids){
            var hit=com.yourname.radaraddon.vs2.VsShipCache.get(l,id).orElse(null);
            if(hit==null || hit.pos()==null)continue;
            double dist=origin.distanceTo(hit.pos());
            if(dist>=10 && dist<=reach)contacts.add(new com.yourname.radaraddon.aps.CiwsVsTargeting.Aim(
                    id,hit.pos(),hit.vel()==null?Vec3.ZERO:hit.vel().scale(.05),false,dist));
        }
        contacts.sort(Comparator.comparingDouble(a->a.shipId()==keep?-1:a.dist()));
        return contacts;
    }
    static boolean frontIndex(ServerLevel l){return GroundIfvTargets.register(l,INDEX);}
    static void frontEnter(ServerLevel l,FrontTank v,GroundCoreBlockEntity core) {
        if(FRONT.get(v.id)==v && v.core==core && (v.home?ACTIVE.containsKey(v.id):TESTS.containsKey(v.id)))return;
        FRONT.put(v.id,v);
        v.core=core;
        if(v.home){
            var t=new FriendlyTank(l,v.owner,v.token,v.team,v.service);
            t.model=v.model;t.ship=v.id;t.corePos=core.getBlockPos().immutable();
            ACTIVE.put(v.id,t);
        }else TESTS.put(v.id,new TestVehicle(l,v.id,core,v.token));
    }
    static void frontExit(FrontTank v){
        if (FRONT.remove(v.id,v)) v.approach.cancel(v.id);
        var t=ACTIVE.get(v.id);
        if(t!=null && t.token.equals(v.token))ACTIVE.remove(v.id,t);
        var hostile=TESTS.get(v.id);
        if(hostile!=null && hostile.token().equals(v.token))TESTS.remove(v.id,hostile);
        v.core=null;
    }
    public static void frontLoss(ServerLevel l,long id,GroundCoreBlockEntity core){
        var v=FRONT.get(id);
        if(v==null || v.core!=core || v.death>=0 || !core.getPersistentData().hasUUID("FrontSpawn")
                || !v.token.equals(core.getPersistentData().getUUID("FrontSpawn")))return;
        if(v.patrol){
            v.death=l.getGameTime();
            CampaignSavedData.get(l).setDirty();
            return;
        }
        if(v.drill){v.death=l.getGameTime();return;}
        var sd=CampaignSiegeData.get(l);
        v.death=sd.fronts.clock();
        sd.setDirty();
    }
    /** Explicit battlefield side only. Unregistered hulls still use TAOV team and ship IFF. */
    public static long orderedShip(ServerLevel l,long ship){
        var tank=ACTIVE.get(ship);
        return tank==null || tank.level!=l?0:RegionOrders.focusShip(l,"T"+tank.token);
    }
    public static int armorSide(ServerLevel l, long id) {
        if (id == 0L) return 0;
        FriendlyTank t = ACTIVE.get(id);
        if (t != null && t.level == l) return 1;
        var v = FRONT.get(id);
        if (v != null && v.present(l)) return v.home ? 1 : -1;
        TestVehicle test = TESTS.get(id);
        if (test != null && test.level() == l && test.live())
            return com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l, id) ? 1 : -1;
        var tank = CampaignGroundTanks.byShip(id);
        return tank != null && !TaovAiBridge.pooled(id) ? -1 : 0;
    }

    /** The observer of a city patrol can change or disconnect. Its active lease belongs to the city. */
    public static boolean patrol(ServerLevel l, long id) {
        var v = FRONT.get(id);
        if (v == null || !v.patrol || v.death >= 0 || !v.present(l)) return false;
        var tag = v.core.getPersistentData();
        return tag.hasUUID("FrontSpawn") && v.token.equals(tag.getUUID("FrontSpawn"))
                && ExistingBlockEntities.get(l,v.core.getBlockPos()) == v.core
                && VsPhysics.shipId(VsPhysics.shipAt(l,v.core.getBlockPos())) == id;
    }

    public static boolean frontAlly(ServerLevel l,long id){
        var v=FRONT.get(id);
        return v!=null && v.home && v.present(l);
    }
    public static boolean frontEnemy(ServerLevel l,long id){
        var v=FRONT.get(id);
        return v!=null && !v.home && v.present(l);
    }

    /** Retain the deployment identity even when the optional provider is absent.
     * null means a known but invalid lease, empty means no campaign lease. */
    public static String groundBinding(ServerLevel level, long id) {
        if (ACTIVE.containsKey(id)) {
            UUID token = campaignToken(level, id);
            return token == null ? null : token.toString();
        }
        if (TESTS.containsKey(id) || CampaignGroundTanks.byShip(id) != null) return INDEX.campaignKey(level, id);
        return "";
    }

    public static UUID groundOwner(ServerLevel level, long id) {
        return INDEX.ownerOfShip(level, id);
    }

    /** Independent units use normal IFF. A broken support or front lease must never turn into one. */
    public static boolean ready(ServerLevel l,long id,GroundCoreBlockEntity core) {
        var tag = core.getPersistentData();
        FriendlyTank t = ACTIVE.get(id);
        if(tag.hasUUID("FrontSpawn")){
            var v=FRONT.get(id);
            if(v==null || v.core!=core || !v.present(l) || !v.token.equals(tag.getUUID("FrontSpawn")))return false;
            var campaign=CampaignSavedData.get(l);
            if(!v.drill && (!campaign.enabled || campaign.paused || !v.patrol && !CampaignCitySiege.enabled(campaign)))return false;
            if(!v.service.canFire())return false;
            if(!v.home)return !tag.hasUUID("SupportOwner");
            if(t==null || !t.token.equals(v.token))return false;
            if(v.patrol) {
                if (!valid(t) || !ownsCore(t)) return false;
                t.seen=l.getGameTime();
                return !t.cease;
            }
        }
        if (!tag.hasUUID("SupportOwner")) {
            if (t != null) return false;
            for (FriendlyTank pending : ORDERS.values())
                if (pending.build != null && GroundTankSpawner.shipId(pending.build)==id) return false;
            if (VsPhysics.loadedShipById(l,id) instanceof ServerShip hull) {
                if(hull.getSlug()!=null && (hull.getSlug().startsWith("ai_front_") || hull.getSlug().startsWith("ai_lift_") || hull.getSlug().startsWith("ai_fob_")))return false;
            }
            return !tag.contains("SupportOwner") && !tag.contains("SupportOrder")
                    && !tag.contains("SupportHull") && !tag.contains("FrontSpawn");
        }
        if (tag.getLong("SupportHull") != id || !tag.hasUUID("SupportOrder")) return false;
        UUID owner = tag.getUUID("SupportOwner");
        if (t == null) {
            // A test hull has no persistent order. Never rebind it as the owner's personal vehicle.
            if(tag.getBoolean("SupportExercise"))return false;
            boolean logistics = tag.getBoolean("SupportFob");
            UUID orderKey = logistics ? tag.getUUID("SupportOrder") : owner;
            if (logistics && !LogisticsRosterArmor.stamped(VsPhysics.loadedShipById(l,id), orderKey)) return false;
            if (ORDERS.containsKey(orderKey) || !GroundIfvTargets.register(l, INDEX)) return false;
            t = new FriendlyTank(l, owner, tag.getUUID("SupportOrder"),tag.getString("SupportTeam"));
            t.ship = id;
            t.logistics = logistics;
            if(tag.contains("SupportModel"))t.model=tag.getString("SupportModel");
            if(!supported(t.model))return false;
            t.corePos = core.getBlockPos().immutable();
            if (!valid(t)) return false;
            t.cease = tag.getBoolean("SupportCease");
            if (tag.getBoolean("SupportAuto")) t.mode = "auto";
            t.home = VsPhysics.worldPos(VsPhysics.loadedShipById(l,id));
            ACTIVE.put(id,t);
            ORDERS.put(t.orderKey(),t);
        }
        if (t.level != l || !t.corePos.equals(core.getBlockPos()) || !t.team.equals(tag.getString("SupportTeam")) || !t.token.equals(tag.getUUID("SupportOrder")) || !t.owner.equals(owner) || !valid(t)) return false;
        t.seen = l.getGameTime();
        if (tag.contains("SupportDropPack")) {
            t.driveStatus = "空降中";
            net.minecraft.core.BlockPos pack = net.minecraft.core.BlockPos.of(tag.getLong("SupportDropPack"));
            Object hull = VsPhysics.loadedShipById(l,id);
            if(!ArmorDelivery.landed(l,hull,pack))return false;
            tag.remove("SupportDropPack");
            core.setChanged();
            t.home=VsPhysics.worldPos(hull);
            t.driveStatus="搜索支援目标";
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ArmorDrop] N90M {} landed at {}",id,t.home);
            if (l.getPlayerByUUID(owner) instanceof ServerPlayer caller) caller.sendSystemMessage(Component.literal("N90M 已着陆，开始支援"));
        }
        boolean supportReady=tag.hasUUID("FrontSpawn") || t.service.support(l,t,core);
        // A disabled turret cannot fire, but the driver can still follow orders.
        if(!supportReady && (t.service.busy() || t.service.loss()>=1))return false;
        if (tag.getBoolean("SupportAuto") != t.mode.equals("auto")) {
            tag.putBoolean("SupportAuto",t.mode.equals("auto"));
            core.setChanged();
        }
        if (tag.getBoolean("SupportCease") != t.cease) {
            tag.putBoolean("SupportCease",t.cease);
            core.setChanged();
        }
        if (!(l.getPlayerByUUID(owner) instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !t.team.equals(TaovFactionBridge.teamKey(player))) {
            if (t.routed != null) stop(t);
            if (!t.mode.equals("auto")) t.mode = "hold";
            t.driveStatus = "指挥员不可用";
            return false;
        }
        if(t.ride!=null && t.ride.busy()){
            t.driveStatus=t.ride.status();stop(t);
        }else if (!t.approach.engaged() && t.seen >= t.nextDrive && !t.mode.equals("hold")) drive(t,player);
        return supportReady && !t.cease && !t.mode.equals("goto");
    }

    /** Player-built VS tank crewed via tank_command_seat: joins ACTIVE + Tactical Radio RTS without a GroundCore. */
    public static boolean readyCustom(ServerLevel l, long shipId, net.minecraft.core.BlockPos seatPos,
                                      UUID token, UUID owner, String team) {
        if (!VsPhysics.isLiveLevel(l) || shipId <= 0 || token == null || owner == null || team == null || team.isBlank()) return false;
        if (!GroundIfvTargets.register(l, INDEX)) return false;
        FriendlyTank t = ACTIVE.get(shipId);
        if (t != null && !t.custom) return false;
        if (t == null || t.level != l || !token.equals(t.token) || !owner.equals(t.owner) || !team.equals(t.team)) {
            if (t != null) stop(t);
            t = new FriendlyTank(l, owner, token, team);
            t.custom = true;
            t.ship = shipId;
            t.corePos = seatPos.immutable();
            t.model = "自制坦克";
            t.mode = "auto";
            t.driveStatus = "待命，请在战术地图下令";
            t.home = VsPhysics.worldPos(VsPhysics.loadedShipById(l, shipId));
            ACTIVE.put(shipId, t);
            if (l == l.getServer().overworld()) RegionOrders.get(l).urgent = true;
        }
        t.seen = l.getGameTime();
        t.corePos = seatPos.immutable();
        if (!(l.getPlayerByUUID(owner) instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !t.team.equals(RegionOrders.team(player))) {
            if (t.routed != null) stop(t);
            t.driveStatus = "指挥员不可用";
            return false;
        }
        if (t.seen >= t.nextDrive && !t.mode.equals("hold")) drive(t, player);
        return !t.cease && !t.mode.equals("goto");
    }

    public static void releaseCustom(ServerLevel l, long shipId, UUID token) {
        FriendlyTank t = ACTIVE.get(shipId);
        if (t == null || !t.custom || t.level != l) return;
        if (token != null && !token.equals(t.token)) return;
        stop(t);
        ACTIVE.remove(shipId, t);
        if (l != null && l == l.getServer().overworld()) RegionOrders.get(l).urgent = true;
    }

    static boolean riding(FriendlySoldier soldier){
        for(var t:ACTIVE.values())if(t.ride!=null && t.ride.contains(soldier.getUUID()))return true;
        return false;
    }
    static void exit(ServerLevel l,java.util.Set<String> keys){
        for(var t:ACTIVE.values())if(t.level==l && t.ride!=null && !keys.contains("T"+t.token))t.ride.unload(keys);
    }
    static void remoteFront(ServerLevel l,java.util.function.Consumer<FrontTank> sink){
        for(var v:FRONT.values())if(!v.home && !v.drill && v.death<0 && v.present(l)
                && v.core.getPersistentData().hasUUID("FrontSpawn")
                && v.token.equals(v.core.getPersistentData().getUUID("FrontSpawn")))sink.accept(v);
    }
    static void remoteTanks(ServerLevel l,java.util.function.Consumer<FriendlyTank> sink){
        for(var t:ACTIVE.values()){
            if(t.level!=l || t.build!=null || t.returning || t.ship<=0 || t.token==null)continue;
            var front=FRONT.get(t.ship);
            if(front!=null){
                if(!front.home || front.drill || front.patrol || front.death>=0 || !front.present(l) || !t.token.equals(front.token))continue;
            }else if(!t.token.equals(campaignToken(l,t.ship)))continue;
            sink.accept(t);
        }
    }
    static FriendlyTank transport(ServerLevel l,String key,UUID owner) {
        for(FriendlyTank t:ACTIVE.values())
            if(t.level==l && java.util.Objects.equals(owner,t.owner) && t.mode.equals("auto") && !t.returning && key.equals("T"+t.token))return t;
        return null;
    }

    private static boolean mayPush(ServerLevel level, long ship, UUID token) {
        if (RegionOrders.armorMayPush(level, "T"+token)) return true;
        GroundGuardCombat.yieldToOrder(level, ship);
        return false;
    }

    static void stop(FriendlyTank t) {
        t.approach.cancel(t.ship);
        GroundNavGoto.stop(t.ship);
        GroundPilots.post(t.ship, GroundDriveIntent.STOP,t.level.getGameTime());
        t.routed = null;
        t.laneOrigin = null;
    }

    public static double[] aside(FriendlySoldier soldier) {
        if (!(soldier.level() instanceof ServerLevel level) || soldier.owner() == null) return null;
        for (var t : ORDERS.values()) {
            if (!t.owner.equals(soldier.owner()) || t.level != level || t.laneOrigin == null || level.getGameTime() > t.laneUntil
                    || Math.abs(soldier.getY()-t.laneOrigin.y) > 3) continue;
            double x=soldier.getX(), z=soldier.getZ(), tx=t.laneOrigin.x, tz=t.laneOrigin.z;
            double dx=t.laneDirection.x, dz=t.laneDirection.z;
            if (SoldierYield.inWay(x,z,tx,tz,dx,dz)) return SoldierYield.aside(x,z,tx,tz,dx,dz);
        }
        return null;
    }

    static String repair(ServerPlayer player,FriendlyTank tank) {
        UUID owner=player.getUUID();
        if(tank==null || ORDERS.get(owner)!=tank || tank.level!=player.serverLevel()
                || !tank.team.equals(TaovFactionBridge.teamKey(player)) || player.isSpectator() || !player.isAlive()
                || tank.level.getGameTime()-tank.seen>5 || !valid(tank) || !ownsCore(tank))
            return "车辆已离线或归属已变化";
        if(tank.ride!=null && !tank.ride.empty())return "请先结束接送";
        if(!tank.service.request())return tank.service.busy()?"救援进行中":"当前无需维修或仍在冷却";
        stop(tank);
        return "§a已请求战地维修";
    }

    static String condition(FriendlyTank t) {
        String work=t.service.status();
        if(t.service.busy())return work;
        var pilot=GroundPilots.pilot(t.ship);
        String drive=pilot!=null && pilot.waitingForTraffic(t.level.getGameTime())?"队列避让":t.driveStatus;
        return work.isEmpty()?drive:work+" · "+drive;
    }

    private static String driveReport(FriendlyTank t) {
        var pilot = GroundPilots.pilot(t.ship);
        String route = GroundNavGoto.describe(t.ship);
        return (t.level.getGameTime()-t.seen > 5 ? "核心未更新" : condition(t))
                + (route == null ? "" : " · " + route)
                + (pilot == null ? " · 等待驾驶核心" : " · " + pilot.describe(t.level.getGameTime()));
    }

    private static void pause(FriendlyTank t, ServerPlayer p, String reason) {
        if (t.routed != null) stop(t);
        t.driveStatus = reason;
        if (t.seen >= t.nextNotice) {
            t.nextNotice = t.seen + 200;
            p.sendSystemMessage(Component.literal("N90M 暂停，" + reason));
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ArmorDrive] #{} {} {}",t.ship,t.mode,reason);
        }
    }

    static void collectRegion(ServerLevel l,java.util.function.Consumer<com.yourname.radaraddon.ai.coordination.Participant> sink) {
        for(FriendlyTank t:ACTIVE.values()) {
            if(t.level!=l || t.build!=null || !t.mode.equals("auto") || l.getGameTime()-t.seen>5)continue;
            Vec3 here=VsPhysics.worldPos(VsPhysics.loadedShipById(l,t.ship));
            if(!CampaignIntel.inWorld(here))continue;
            sink.accept(new com.yourname.radaraddon.ai.coordination.Participant("T"+t.token,t.owner,-1,2,
                    here.x,here.z,1,!t.returning && t.seen>=t.regroup,true));
        }
    }

    static void refreshRegion(UUID owner) {
        for(FriendlyTank t:ACTIVE.values())if(owner.equals(t.owner) && t.mode.equals("auto"))t.nextDrive=0;
    }

    static boolean closeContact(ServerLevel l,long id){
        return GroundGuardCombat.closeContact(l,id)
                || com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat.closeContact(l,id);
    }

    static Vec3 station(Vec3 here,Vec3 anchor,Vec3 toward,long id){
        Vec3 axis=toward.subtract(anchor).multiply(1,0,1);
        if(axis.lengthSqr()<1)axis=anchor.subtract(here).multiply(1,0,1);
        if(axis.lengthSqr()<1)return here;
        Vec3 dir=axis.normalize();
        double flank=(id&1)==0?10:-10;
        return anchor.subtract(dir.scale(22)).add(-dir.z*flank,0,dir.x*flank);
    }

    static Vec3 standOff(Vec3 here,Vec3 target){
        Vec3 delta=target.subtract(here).multiply(1,0,1);
        if(delta.lengthSqr()<=55*55)return here;
        return here.add(delta).subtract(delta.normalize().scale(45));
    }

    private static Vec3 supportLine(ServerLevel l,long id,Vec3 here,Vec3 target){
        Vec3 at=standOff(here,target);
        if(at!=here)return at;
        Vec3 to=target.subtract(here).multiply(1,0,1);
        if(to.lengthSqr()<1)return here;
        // A nearby report behind a wall is not a direct fire solution. Seek a clear oblique lane.
        var dir=to.normalize();
        for(int side:new int[]{0,1,-1}){
            var d=dir.yRot((float)((id%2==0?.52:-.52)*side));
            var pos=side==0?here:here.add(to).subtract(d.scale(45));
            var eye=pos.add(0,2,0);
            if(!com.yourname.radaraddon.campaign.soldier.SoldierGrenadeWorld.loaded(l,eye,target,1))continue;
            var hit=com.yourname.radaraddon.vs2.WorldShipRayClip.clip(l,eye,target,id);
            if(hit!=null && (hit.miss() || hit.shipId()>0))return pos;
        }
        return here;
    }

    static Vec3 support(ServerLevel l,long id,UUID owner,Vec3 here,FriendlyTank order,Vec3 focus){
        if(closeContact(l,id))return here;
        var squad=FriendGroup.autoEscort(l,owner,order==null?Integer.MIN_VALUE:order.escort,here);
        if(order!=null)order.escort=squad==null?Integer.MIN_VALUE:squad.squad();
        long now=l.getGameTime();
        if(squad!=null){
            Vec3 center=FriendGroup.escortCenter(l,squad);
            if(center==null)center=squad.position();
            Vec3 forward=squad.threat()!=null && now-squad.threatAt()<=100?squad.threat()
                    :squad.hasGoal()?new Vec3(squad.goalX(),center.y,squad.goalZ())
                    :focus!=null?focus:center.add(squad.getLookAngle());
            return station(here,center,forward,id);
        }
        var mark=SquadThreatMemory.of(l,true).best(here,now,320,false);
        if(mark!=null)return supportLine(l,id,here,mark.position());
        var vehicles=infantryTargets(l,here,0,384);
        if(!vehicles.isEmpty())return supportLine(l,id,here,vehicles.get(0).pos());
        return focus;
    }

    private static void drive(FriendlyTank t, ServerPlayer p) {
        t.nextDrive = t.seen + 10;
        Object ship = VsPhysics.loadedShipById(t.level,t.ship);
        Vec3 here = VsPhysics.worldPos(ship);
        boolean follow = t.mode.equals("follow");
        if(follow && FilmMode.hidden(p)){
            if(t.routed!=null)stop(t);
            t.driveStatus="拍摄中，暂停跟随";
            return;
        }
        Vec3 goal = follow ? CampaignIntel.playerPos(p) : t.goal;
        boolean auto = t.mode.equals("auto");
        boolean supporting=auto && !t.logistics && t.ride==null;
        Vec3 shared=auto && CampaignIntel.inWorld(here) ? RegionOrders.location(t.level,"T"+t.token,here.y) : null;
        if(auto && t.ride!=null && shared==null){
            t.driveStatus=t.ride.status();stop(t);return;
        }
        if(shared!=null) {
            goal=shared;
            if (t.logistics || t.custom) t.goal = null;
            t.escort=Integer.MIN_VALUE;
            t.returning=false;
        } else if (auto && (t.logistics || t.custom)) {
            if (goal == null) {
                if (t.routed != null) stop(t);
                t.driveStatus = t.custom ? "待命，请在战术地图下令" : "FOB 待命";
                return;
            }
        } else if (auto && CampaignIntel.inWorld(here)) {
            if (t.seen < t.regroup) return;
            t.returning=false;
            goal=support(t.level,t.ship,t.owner,here,t,CampaignSiegeTanks.focus(t.level,here));
            if(goal==null){
                if(t.routed!=null)stop(t);
                t.driveStatus="警戒，搜索支援目标";
                return;
            }
            // Offer only a short loaded leg. Never request chunks for an automatic order.
            Vec3 leg=goal.subtract(here).multiply(1,0,1);
            if(leg.lengthSqr()>48*48)goal=here.add(leg.normalize().scale(48));
            while(!CampaignChunks.loaded(t.level,net.minecraft.core.BlockPos.containing(goal)) && goal.distanceToSqr(here)>64)
                goal=here.lerp(goal,.5);
        }
        if (here != null && t.mode.equals("escort")) {
            FriendlySoldier leader = FriendGroup.escortLeader(t.level, t.owner, t.escort, here);
            if (leader == null) {
                stop(t);
                t.mode = "hold";
                t.driveStatus = "无护送对象";
                p.sendSystemMessage(Component.literal("附近没有可护送的步兵班，已驻守"));
                return;
            }
            t.escort = leader.squad();
            goal = FriendGroup.escortCenter(t.level,leader);
            follow = true;
        }
        if (!CampaignIntel.inWorld(here) || !CampaignIntel.inWorld(goal)
                || !CampaignChunks.loaded(t.level,net.minecraft.core.BlockPos.containing(goal))) {
            pause(t,p,"等待目标区域加载");
            return;
        }
        Vec3 delta = goal.subtract(here).multiply(1,0,1);
        if (delta.length() < (follow || t.mode.equals("withdraw") ? 14 : t.returning ? 10 : 4)) {
            stop(t);
            t.driveStatus = follow ? "已在跟随范围内" : "已到达";
            t.retries = 0;
            if (auto && t.returning) {
                t.returning = false;
                t.regroup = t.seen + 100;
                t.driveStatus = "已回防";
            } else if (auto && (t.logistics || t.custom) && shared == null) t.goal = null;
            else if (t.mode.equals("goto") || t.mode.equals("attack")) {
                t.mode = "auto";
                t.goal = null;
            } else if (!auto && !follow && shared==null) t.mode = "hold";
            return;
        }
        Vec3 aim = follow ? goal.subtract(delta.normalize().scale(10)) : goal;
        Vec3 dir = delta.normalize();
        // Tracks do not damage pedestrians. Keep squad yielding independent of the navigation command.
        t.laneOrigin = here;
        t.laneDirection = dir;
        t.laneUntil = t.seen + 12;
        // Navigation consumes the previous physics sample. A sleeping vehicle may never have produced one.
        if (!VsPhysics.wake(ship) || VsPhysics.isStaticNow(ship)) {
            pause(t,p,"车体仍被固定");
            return;
        }
        var pilot = GroundPilots.pilot(t.ship);
        if (pilot == null || pilot.lastState() == null) {
            pause(t,p,"等待履带物理更新");
            return;
        }
        if (t.routed != null && t.routed.distanceToSqr(aim)<16 && GroundNavGoto.active(t.ship)) {
            if (!GroundNavGoto.needsRetry(t.ship)) return;
            stop(t);
            if (++t.retries > 2) {
                if(shared!=null || supporting){t.retries=0;t.nextDrive=t.seen+20;t.driveStatus="重算路段";return;}
                t.mode = "hold";
                t.driveStatus = "无法到达，已驻守";
                p.sendSystemMessage(Component.literal("N90M " + t.driveStatus));
                return;
            }
            t.driveStatus = "路线中断，等待重试 " + t.retries + "/2";
            t.nextDrive = t.seen + 20;
            return;
        }
        String error = shared!=null || (!follow && !t.returning)
                ? GroundNavGoto.travel(t.level,t.ship,aim.x,aim.z,5)
                : GroundNavGoto.start(t.level,t.ship,aim.x,aim.z,5);
        if (error == null) {
            t.routed = aim;
            t.driveStatus = shared!=null ? "区域协同" : auto ? (t.escort==Integer.MIN_VALUE ? "前压支援" : "自动护送班 " + t.escort) : "导航中";
        }
        else {
            stop(t);
            if(shared!=null || supporting){t.nextDrive=t.seen+20;t.driveStatus=error;return;}
            t.mode = "hold";
            t.driveStatus = error;
            p.sendSystemMessage(Component.literal("N90M 已停下，"+error));
        }
    }

    public static void lost(long id, GroundCoreBlockEntity core) {
        FriendlyTank t = ACTIVE.get(id);
        if (t != null && t.corePos.equals(core.getBlockPos())
                && t.token.equals(core.getPersistentData().getUUID("SupportOrder"))) forget(id);
    }

    /** Offer only same-team, loaded observers. The radio still tests terrain, ships and weather. */
    public static void radioEyes(ServerPlayer viewer,java.util.function.BiConsumer<Long,Vec3> sink){
        if(ACTIVE.isEmpty())return;
        ServerLevel l=viewer.serverLevel();
        String team=TaovFactionBridge.teamKey(viewer);
        String customTeam=team==null || team.isBlank()?viewer.getUUID().toString():team;
        for(var t:ACTIVE.values()){
            if(t.level!=l || !t.team.equals(t.custom ? customTeam : team) || t.build!=null)continue;
            var field=FRONT.get(t.ship);
            if(field!=null){
                if(!field.home || !field.present(l) || !field.token.equals(t.token))continue;
            }else if(!t.token.equals(campaignToken(l,t.ship)))continue;
            var link=com.yourname.radaraddon.vs2.VsShipCache.get(l,t.ship).orElse(null);
            if(link==null || !CampaignIntel.inWorld(link.pos()))continue;
            var eye=link.pos().add(0,Math.min(2,Math.max(0,link.dy()*.4)),0);
            if(l.getChunkSource().getChunkNow(((int)Math.floor(eye.x))>>4,((int)Math.floor(eye.z))>>4)!=null)
                sink.accept(t.ship,eye);
        }
    }

    /** Current spawn identity for campaign NPCs. Never classify a hull just by its model or recycled ship id. */
    public static UUID campaignToken(ServerLevel level, long id) {
        FriendlyTank t = ACTIVE.get(id);
        var front = FRONT.get(id);
        if (front != null && front.patrol) {
            return t != null && t.level == level && front.home && front.token.equals(t.token)
                    && front.present(level) && valid(t) && ownsCore(t) ? t.token : null;
        }
        if (t == null || t.level != level || t.build != null || level.getGameTime() < t.seen
                || level.getGameTime()-t.seen > 5 || !valid(t) || !ownsCore(t)) return null;
        if (!(level.getPlayerByUUID(t.owner) instanceof ServerPlayer owner) || !owner.isAlive()
                || owner.isSpectator() || !(t.custom ? t.team.equals(RegionOrders.team(owner)) : t.team.equals(TaovFactionBridge.teamKey(owner)))) return null;
        return t.token;
    }

    public static void forget(long id) {
        FriendlyTank t = ACTIVE.remove(id);
        if (t != null) {
            t.approach.cancel(id);
            ORDERS.remove(t.orderKey(),t);
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel l) {
            FRONT.values().removeIf(v -> v.core==null || v.core.getLevel()==l);
            TESTS.values().removeIf(v -> v.level() == l);
            ACTIVE.values().removeIf(t -> t.level == l);
            ORDERS.values().removeIf(t -> t.level == l);
        }
    }

    // Test spawns are separate NPCs. They must never enter the campaign's save, reward or respawn ledger.
    private static final Map<Long, TestVehicle> TESTS = new HashMap<>();

    public static boolean exercise(com.yourname.radaraddon.ai.ground.body.GroundTankBuild build,
                                   UUID owner,String team){
        var l=GroundTankSpawner.level(build);
        long id=GroundTankSpawner.shipId(build);
        if(id<=0 || ACTIVE.containsKey(id) || CampaignGroundTanks.byShip(id)!=null)return false;
        var core=findCore(l,id);
        if(core==null)return false;
        var token=UUID.randomUUID();
        if(owner==null){
            var test=new TestVehicle(l,id,core,token);
            if(!test.live())return false;
            TESTS.put(id,test);
            return true;
        }
        var t=new FriendlyTank(l,owner,token,team);
        t.model=GroundTankSpawner.blueprintOf(build).name;
        t.ship=id;
        if(!valid(t) || !frontIndex(l))return false;
        var data=core.getPersistentData();
        data.putString("SupportModel",t.model);
        data.putUUID("SupportOwner",owner);
        data.putUUID("SupportOrder",token);
        data.putLong("SupportHull",id);
        data.putString("SupportTeam",team);
        data.putBoolean("SupportAuto",true);
        data.putBoolean("SupportExercise",true);
        core.setChanged();
        t.corePos=core.getBlockPos().immutable();
        t.home=VsPhysics.worldPos(VsPhysics.loadedShipById(l,id));
        t.mode="auto";
        t.seen=l.getGameTime();
        t.exercise=true;
        ACTIVE.put(id,t);
        ORDERS.put(t.orderKey(),t);
        return true;
    }

    public static void forgetExercise(long id){
        var v=TESTS.remove(id);
        if(v!=null)v.approach().cancel(id);
        FriendlyTank t=ACTIVE.get(id);
        if(t!=null && t.exercise){
            if(t.routed!=null && ownsCore(t))stop(t);
            forget(id);
        }
    }


    public static void registerTestVehicle(com.yourname.radaraddon.ai.ground.body.GroundTankBuild build) {
        if (!GroundTankSpawner.ok(build) || !GroundTankSpawner.blueprintOf(build).guardTank()) return;
        ServerLevel level = GroundTankSpawner.level(build);
        long id = GroundTankSpawner.shipId(build);
        if (id <= 0 || ACTIVE.containsKey(id) || CampaignGroundTanks.byShip(id) != null) return;
        GroundCoreBlockEntity core = findCore(level,id);
        if (core == null) return;
        TestVehicle v = new TestVehicle(level,id,core,UUID.randomUUID());
        if (v.live()) TESTS.put(id,v);
    }

    // Campaign T-72s share a platoon picture. A support vehicle still goes through normal
    // perception and sight checks; sharing a hull does not grant a firing solution.
    static int observeForPlatoon(ServerLevel l, long own, double x, double z, double reach,
            com.yourname.radaraddon.ai.ground.tac.GroundObs[] obs, int n) {
        for (FriendlyTank tank : ACTIVE.values()) {
            if (n >= obs.length) break;
            if (tank.level != l || tank.ship <= 0 || l.getGameTime() - tank.seen > 5) continue;
            boolean duplicate = false;
            for (int i = 0; i < n; i++) if (obs[i].id == tank.ship) { duplicate = true; break; }
            if (duplicate) continue;
            var contact = GroundIfvTargets.supportContact(l, own,
                    GroundIfvTargetRef.ship(tank.token.toString(), tank.owner, tank.ship), x, z, reach);
            if (contact == null) continue;
            Vec3 at = contact.position(), v = contact.velocity();
            if (Math.hypot(at.x - x, at.z - z) > reach) continue;
            obs[n++].set(tank.ship, com.yourname.radaraddon.ai.ground.tac.GroundTrack.VEHICLE,
                    at.x, at.y, at.z, v.x, v.y, v.z, contact.radius(), 3.0, 0);
        }
        return n;
    }

    @Override public long[] campaignHulls(ServerLevel l) {
        var campaign = CampaignGroundTanks.deployedTanks().stream().filter(t -> t.shipId > 0 && t.build == null)
                .mapToLong(t -> t.shipId);
        if (TESTS.isEmpty()) return campaign.toArray();
        return java.util.stream.LongStream.concat(campaign, TESTS.values().stream()
                .filter(v -> v.level() == l && !ACTIVE.containsKey(v.id()) && CampaignGroundTanks.byShip(v.id()) == null)
                .mapToLong(TestVehicle::id)).toArray();
    }

    @Override public String campaignKey(ServerLevel l,long id) {
        CampaignGroundTank tank = CampaignGroundTanks.byShip(id);
        if (tank != null) return tank.stalker || tank.build != null || TaovAiBridge.pooled(id) ? null : tank.unit.toString();
        TestVehicle test = TESTS.get(id);
        return test != null && test.level() == l && !ACTIVE.containsKey(id) && test.live() ? test.token().toString() : null;
    }

    @Override public String id() { return "radaraddon:armor_support"; }
    @Override public UUID ownerOfShip(ServerLevel l,long id) {
        FriendlyTank t = ACTIVE.get(id);
        return t == null || t.level != l ? null : t.owner;
    }
    @Override public int collect(ServerLevel l,Vec3 center,double reach,GroundIfvTargetRef[] out) {
        int n = 0;
        for (FriendlyTank t : ACTIVE.values()) {
            if (t.level != l || l.getGameTime()-t.seen > 5 || patrol(l,t.ship)) continue;
            var ship = VsPhysics.loadedShipById(l,t.ship);
            var box = VsPhysics.worldBounds(ship);
            if (ship == null || (box == null ? VsPhysics.worldPos(ship).distanceToSqr(center) > reach*reach
                    : box.distanceToSqr(center) > reach*reach)) continue;
            if (n == out.length) return -1;
            out[n++] = GroundIfvTargetRef.ship(t.token.toString(),t.owner,t.ship);
        }
        return n;
    }
    @Override public GroundIfvTargetRef resolve(ServerLevel l,String key) {
        for (FriendlyTank t : ACTIVE.values())
            if (t.level == l && t.token.toString().equals(key) && l.getGameTime()-t.seen <= 5 && valid(t))
                return GroundIfvTargetRef.ship(key,t.owner,t.ship);
        return null;
    }
}
