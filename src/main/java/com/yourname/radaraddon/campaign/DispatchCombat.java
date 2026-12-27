package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.combat.ShipLostEvent;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.fleet.NavalMineEntity;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.AiNukeTag;
import com.yourname.radaraddon.shipyard.InsuranceHooks;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Read-only observers. Per-flight receipts and ship samples never retain an entity, world or chunk. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class DispatchCombat {
    private static final Map<ServerLevel,DispatchCombat> WORLDS=new WeakHashMap<>();
    static final int GUIDED=1, DROP=2, BOMB=4, HIT=8, BURST=16, MINE=32;
    private final LinkedHashMap<UUID,Integer> rounds=new LinkedHashMap<>();
    private final LinkedHashMap<UUID,String> warheads=new LinkedHashMap<>();
    private final LinkedHashMap<Long,long[]> boats=new LinkedHashMap<>();

    DispatchCombat() {}

    private static DispatchCombat get(ServerLevel l) {
        if(l==null || !VsPhysics.isLiveLevel(l) || !l.getServer().isSameThread() || l!=l.getServer().overworld()) return null;
        var d=CampaignSavedData.get(l);
        if(!d.enabled || d.paused || d.foreign!=null) return null;
        return WORLDS.computeIfAbsent(l,k->new DispatchCombat());
    }

    private static <K,V> void trim(LinkedHashMap<K,V> map,int limit) {
        if(map.size()>limit) map.remove(map.keySet().iterator().next());
    }

    boolean register(UUID shot,int kind) {
        if(shot==null || kind==0 || rounds.putIfAbsent(shot,kind)!=null) return false;
        trim(rounds,4096);
        return true;
    }

    boolean mark(UUID shot,int requires,int flag) {
        int kind=rounds.getOrDefault(shot,0);
        if((kind&(requires|flag))!=requires) return false;
        rounds.put(shot,kind|flag);
        return true;
    }

    static int category(String name,boolean bomb,FleetRound fleet) {
        if(fleet==FleetRound.MK62 || name.contains("subtanshe") || name.contains("bombfire")
                || name.contains("shrapnel") || name.contains("bomblet")) return 0;
        if(fleet!=null) return fleet==FleetRound.S25O ? DROP : GUIDED;
        boolean rocket=name.contains("rocket");
        boolean guided=name.contains("missile") || name.contains("cruise") || name.contains("guided")
                || name.contains("agm") || name.contains("jdam") || name.contains("glide")
                || name.contains("earthpenetrator") || name.contains("nuclearbomb") || name.contains("pbkbomb");
        return (guided?GUIDED:0) | (bomb?BOMB|DROP:rocket?DROP:0);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launch(EntityJoinLevelEvent event) {
        if(event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel l)
                || !(event.getEntity() instanceof Projectile p) || p.tickCount>1
                || !BreadMissileVsSafety.isRadaraddonEntity(p) || AiNukeTag.ai(p)) return;
        int kind=category(p.getClass().getSimpleName().toLowerCase(Locale.ROOT),BombFallAudio.isBombClass(p),FleetRound.of(p));
        if(kind==0 || p.getPersistentData().getLong("CampaignSource")!=0) return;
        DispatchCombat c=get(l);
        if(c==null) return;
        UUID owner=CampaignCombat.owner(p);
        if(owner==null || !c.register(p.getUUID(),kind)) return;
        if(com.yourname.radaraddon.munitions.TaovNukeStrike.isNuclearWarhead(p)) {
            c.warheads.put(p.getUUID(),DispatchWire.actor(l,owner));
            trim(c.warheads,128);
        }
        if((kind&GUIDED)!=0) FieldDispatchData.hit(l,"guided");
        if((kind&DROP)!=0) FieldDispatchData.hit(l,"bombs");
        FieldDispatchData.combat(l);
    }

    static void hit(ServerLevel l,UUID shot) {
        if(shot==null) return;
        DispatchCombat c=get(l);
        if(c!=null && c.mark(shot,GUIDED,HIT)) FieldDispatchData.hit(l,"hits");
    }

    static boolean bomb(ServerLevel l,UUID shot) {
        DispatchCombat c=shot==null?null:get(l);
        return c!=null && c.mark(shot,BOMB,BURST);
    }

    // The campaign's existing blast pass has already checked virtual units, convoys and live campaign hulls.
    static void checkMiss(ServerLevel l,Vec3 at) {
        if(!CampaignIntel.inWorld(at)) return;
        var area=new AABB(at,at).inflate(64);
        for(Object ship:WeaponDestructionService.shipCandidates(l,area)) {
            long id=VsPhysics.shipId(ship);
            if(!AiCombatMass.isTaovAi(id) || TaovAllyIff.isPlayerSideAi(l,id)) continue;
            AABB b=VsPhysics.worldBounds(ship);
            if(b==null || b.distanceToSqr(at)<=64*64) return;
        }
        FieldDispatchData.hit(l,"miss");
    }

    /** Native mass events still have the exact round, unlike the coalesced damage ledger. */
    public static void hull(ServerLevel l,long id,Entity source,double fraction) {
        if(!(source instanceof Projectile) || fraction<=0 || id<=0) return;
        DispatchCombat c=get(l);
        if(c==null) return;
        UUID key=source.getUUID();
        boolean mine=source instanceof NavalMineEntity;
        if(!mine && !c.rounds.containsKey(key)) return;
        if(mine && CampaignCombat.owner(source)==null) return;
        if(TaovAllyIff.isPlayerSideAi(l,id)) {
            FieldDispatchData.hit(l,"friendly");
            return;
        }
        if(!mine) { hit(l,key); return; }
        CampaignUnit u=CampaignSavedData.get(l).byShip(id);
        String type=TaovAllyIff.aiType(l,id);
        if(u!=null ? u.kind!=CampaignKind.SHIP : KillFeed.visual(type,"")!=3) return;
        if(fraction<.20-1e-6 && (u==null || u.hp>fraction*u.kind.hp)) return;
        if(c.register(key,MINE)) {
            FieldDispatchData.hit(l,"mine");
            FieldDispatchData.combat(l);
        }
    }

    static String killType(byte visual) {
        return switch(visual) {
            case 0,1,2 -> "planes";
            case 3,5 -> "ships";
            case 6 -> "armor";
            default -> "";
        };
    }

    static void kill(ServerLevel l,byte visual,UUID top) {
        if(top==null || !VsPhysics.isLiveLevel(l) || !l.getServer().isSameThread() || l!=l.getServer().overworld()
                || CampaignSavedData.get(l).foreign!=null) return;
        String type=killType(visual);
        if(!type.isEmpty()) FieldDispatchData.hit(l,type);
        FieldDispatchData.combat(l);
        if("planes".equals(type)) return;
        ServerPlayer p=l.getServer().getPlayerList().getPlayer(top);
        if(p==null || p.serverLevel()!=l || p.isSpectator()) return;
        Object ship=CampaignPlayerShip.ship(p);
        AABB bounds=VsPhysics.worldBounds(ship);
        if(bounds==null) return;
        Vec3 pos=CampaignIntel.playerPos(p);
        if(!CampaignIntel.inWorld(pos)) return;
        BlockPos block=BlockPos.containing(pos);
        if(!CampaignChunks.loaded(l,block)) return;
        double floor=Math.max(l.getSeaLevel(),l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,block.getX(),block.getZ()));
        if(CampaignIntel.airborne(bounds.minY,floor) && bounds.minY-floor<=32)
            FieldDispatchData.hit(l,"low");
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void friendly(LivingDamageEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p) || !(e.getAmount()>0)) return;
        var source=e.getSource();
        Entity direct=source.getDirectEntity();
        if(!(direct instanceof Projectile) && !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return;
        ServerLevel l=p.serverLevel();
        if(get(l)==null) return;
        UUID owner=source.getEntity() instanceof ServerPlayer sp?sp.getUUID():CampaignCombat.owner(direct);
        if(owner==null) return;
        ServerPlayer shooter=l.getServer().getPlayerList().getPlayer(owner);
        if(p.getUUID().equals(owner) || shooter!=null && p.isAlliedTo(shooter)
                || InsuranceHooks.isFriend(ShipYardSavedData.get(l),p.getUUID(),owner))
            FieldDispatchData.hit(l,"friendly");
        FieldDispatchData.combat(l);
    }

    static void supportLost(ServerLevel l,long id) {
        for(var sortie:com.yourname.radaraddon.radionet.AirSupportOps.all())
            if(sortie.shipId==id && !sortie.selftest && sortie.dim==l.dimension()) {
                crash(l);
                return;
            }
    }

    public static void crash(ServerLevel l) {
        if(get(l)!=null) FieldDispatchData.hit(l,"crashes");
    }

    @SubscribeEvent
    public static void lost(ShipLostEvent event) {
        DispatchCombat c=get(event.level);
        if(c==null) return;
        long[] last=c.boats.remove(event.targetShipId);
        if(event.reason==ShipLostReason.SUNK && ShipYardSavedData.get(event.level).worldClaims.containsKey(event.targetShipId)) {
            crash(event.level);
            // The mass ledger also uses SUNK for ground and air hulls. Only label a confirmed boat at sea.
            if(last!=null && event.gameTime>=last[0] && event.gameTime-last[0]<=2400)
                DispatchLoss.claimedSunk(event,BlockPos.of(last[3]));
        }
    }

    // Called once every two seconds from the existing player intelligence loop. No area/chunk scan.
    static void sample(ServerLevel l,ServerPlayer p) {
        if(p.isSpectator()) return;
        long id=CampaignIntel.playerShip(p);
        if(id<=0) return;
        DispatchCombat c=get(l);
        if(c==null) return;
        Object ship=VsPhysics.loadedShipById(l,id);
        AABB box=VsPhysics.worldBounds(ship);
        if(box==null || VsPhysics.isStaticHeld(id) || VsPhysics.isStaticNow(ship)) return;
        Vec3 center=box.getCenter();
        if(!CampaignIntel.inWorld(center) || Math.max(box.getXsize(),box.getZsize())<12) return;
        int sea=l.getSeaLevel();
        BlockPos b=BlockPos.containing(center.x,sea-1,center.z);
        if(!CampaignChunks.loaded(l,b)) return;
        int floor=l.getHeight(Heightmap.Types.OCEAN_FLOOR,b.getX(),b.getZ());
        boolean afloat=box.minY<sea && box.maxY>=sea && floor<box.minY-1
                && l.getFluidState(b).is(net.minecraft.tags.FluidTags.WATER);
        if(!afloat && !c.boats.containsKey(id)) return;
        Vec3 speed=afloat?null:VsPhysics.linearVelocity(ship);
        boolean stuck=speed!=null && speed.horizontalDistanceSqr()<.25 && Math.abs(speed.y)<.5
                && floor>=sea-3 && floor<=sea+6 && Math.abs(box.minY-floor)<=2;
        if(c.aground(id,l.getGameTime(),afloat,stuck)) FieldDispatchData.hit(l,"aground");
        if(afloat) c.boats.get(id)[3]=b.asLong();
    }

    // Last afloat tick, first grounded tick (-1 once reported), last continuous sample, last afloat block.
    boolean aground(long id,long now,boolean afloat,boolean stuck) {
        long[] state=boats.get(id);
        if(afloat) {
            if(state==null) { state=new long[4]; boats.put(id,state); trim(boats,256); }
            state[0]=now; state[1]=0; state[2]=0;
            return false;
        }
        if(state==null || state[1]<0 || now-state[0]>2400) return false;
        if(!stuck || now-state[2]>80) state[1]=0;
        if(!stuck) return false;
        if(state[1]==0) state[1]=now;
        state[2]=now;
        if(now-state[1]<600) return false;
        state[1]=-1;
        return true;
    }

    /** The terminal has already been claimed by the nuke handler, and AI strikes were filtered there. */
    public static void nuclear(ServerLevel l,UUID shot,Entity source,Vec3 at,double scale) {
        if(!CampaignIntel.inWorld(at) || !VsPhysics.isLiveLevel(l) || !l.getServer().isSameThread()
                || l!=l.getServer().overworld()) return;
        DispatchCombat c=get(l);
        UUID owner=CampaignCombat.owner(source);
        if(owner==null && source!=null && source.getPersistentData().hasUUID("radaraddon_nuke_owner"))
            owner=source.getPersistentData().getUUID("radaraddon_nuke_owner");
        String name=DispatchWire.actor(l,owner);
        String launch=c==null?null:c.warheads.remove(shot);
        if(name.isBlank() && launch!=null) name=launch;
        if(name.isBlank()) name=owner==null?"发射方待核":"离线投放员";
        double radius=CampaignNuke.RUIN_RADIUS*scale;
        String impact=CampaignRuntime.enabled(l)?"引爆核弹，半径 "+Math.round(radius)+" 格进入辐射警戒"
                :"核弹起爆，战区观测到冲击波";
        if(!DispatchWire.report(l,"nuclear","nuke:"+shot,name,at,impact) || c==null
                || owner==null && !c.rounds.containsKey(shot)) return;
        boolean empty=true;
        for(CampaignNode n:CampaignSavedData.get(l).nodes.values())
            if(!n.disabled && !n.nuked && Math.hypot(n.pos.x-at.x,n.pos.z-at.z)<=radius) { empty=false;break; }
        var cities=CampaignCityData.get(l);
        var taken=CampaignSiegeData.get(l).taken;
        for(int i=0;empty && i<CampaignCityData.SLOTS;i++)
            if(cities.vertex(i) && !taken.contains(i) && Math.hypot(cities.x[i]-at.x,cities.z[i]-at.z)<=radius) empty=false;
        ServerPlayer p=owner==null?null:l.getServer().getPlayerList().getPlayer(owner);
        boolean close=p!=null && p.serverLevel()==l && CampaignIntel.playerPos(p).distanceToSqr(at)<=radius*radius;
        // Proximity to a city alone is not a confirmed guided hit.
        FieldDispatchData.combat(l);
        if(empty) FieldDispatchData.hit(l,"emptyNuke");
        if(close) FieldDispatchData.hit(l,"closeNuke");
    }
}
