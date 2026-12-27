package field92probe;

import com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** Passive evidence from the integrated server. One entry per projectile, multiple block contacts allowed. */
public final class ArmorEvidence {
    private ArmorEvidence() {}
    private static final Map<UUID,Entity> rounds=new HashMap<>();
    private static volatile ServerLevel world;
    private static RuntimeException failure;
    private static Entity penetrating;
    private static long entered,aim;
    private static int joins,blocks;
    private static MethodHandle lock,shots,sting;
    private static long lastLock=-1,lastSting;
    private static int priorShots;

    static void start(ServerLevel l) {
        try {
            var ai=Class.forName("com.yourname.radaraddon.limb.StalkerUnit");
            var lookup=MethodHandles.privateLookupIn(ai,MethodHandles.lookup());
            lock=lookup.findStatic(ai,"lockedHull",MethodType.methodType(long.class,long.class));
            shots=lookup.findStatic(ai,"hullShots",MethodType.methodType(int.class,long.class,long.class));
            sting=lookup.findStatic(ai,"lastSting",MethodType.methodType(long.class,long.class));
            check("sfx.hit.HitSfxBridge","field92$before","field92$after");
            check("director.NativeBreaks","field92$life");
            check("limb.S50ArmorCombat","field92$pierce");
            check("bread.block.BreadHmgFire","field92$gunEnd");
        } catch(ReflectiveOperationException err){throw new IllegalStateException("Armor observer linkage",err);}
        world=l;
        MinecraftForge.EVENT_BUS.register(ArmorEvidence.class);
    }
    private static void check(String name,String... expected) throws ClassNotFoundException {
        var methods=Class.forName("com.yourname.radaraddon."+name,false,ArmorEvidence.class.getClassLoader()).getDeclaredMethods();
        for(String token:expected) {
            boolean ok=false;
            for(Method m:methods)if(m.getName().contains(token)){ok=true;break;}
            V3.note("ARMOR_OBSERVER class="+name+" callback="+token+" installed="+ok);
            if(!ok)throw new IllegalStateException("Missing observer "+name+" "+token);
        }
    }
    private static void note(String text) {
        try { V3.note(text); }
        catch(RuntimeException err) { failure=err; } // Propagate at the next crew tick, never inside a gun or block update.
    }
    static void sample(ServerLevel l) {
        if(failure!=null)throw failure;
        long w=Armor.s50,t=Armor.n1000;
        if(w>0 && t>0)try {
            long target=(long)lock.invokeExact(w),strike=(long)sting.invokeExact(w);
            int amount=(int)shots.invokeExact(w,t);
            if(target!=lastLock || amount!=priorShots || strike!=lastSting) {
                note("S50_AI tick="+l.getGameTime()+" ship="+w+" lock="+target+" vs="+t
                        +" confirmedShots="+amount+" lastSting="+strike);
                lastLock=target;lastSting=strike;priorShots=amount;
            }
        } catch(Throwable err) { throw new IllegalStateException("S50 observation",err); }
        for(var it=rounds.values().iterator();it.hasNext();) {
            Entity e=it.next();
            if(e.isRemoved())it.remove();
            else if(e instanceof AbstractBigCannonProjectile && e.tickCount<120)
                note("CBC_FLY tick="+l.getGameTime()+" uuid="+e.getUUID()+" pos="+Armor.pos(e.position()));
        }
        penetrating=null;
        aim=0;
    }
    static void close(ServerLevel l) {
        if(l!=world)return;
        ClawWitness.close();
        world=null;
        MinecraftForge.EVENT_BUS.unregister(ArmorEvidence.class);
        rounds.clear();
        penetrating=null;
        V3.note("ARMOR_END joins="+joins+" blockContacts="+blocks);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent e) {
        ServerLevel l=world;
        if(l==null || e.getLevel()!=l || e.loadedFromDisk() || !l.getServer().isSameThread())return;
        Entity p=e.getEntity();
        if(p instanceof ThrownTurretEntity debris) {
            note("ARMOR_DEBRIS tick="+l.getGameTime()+" ship="+debris.sourceShipId()+" uuid="+p.getUUID()
                    +" kind="+(debris.sourceGunId()!=null?"turret":debris.hullSmokeUntil()>0?"hull":"other")
                    +" smokeUntil="+debris.hullSmokeUntil()+" pos="+Armor.pos(p.position()));
            return;
        }
        if(!(p instanceof AbstractBigCannonProjectile || p instanceof AbstractAutocannonProjectile))return;
        long id=ShipDamageEvents.launchShipOf(p);
        if(id<=0)return;
        boolean walker=id==Armor.s50 && p instanceof AbstractAutocannonProjectile;
        if(!walker && (!(p instanceof AbstractBigCannonProjectile) || GroundGuardCombat.model(l,id).isEmpty()))return;
        rounds.put(p.getUUID(),p);
        joins++;
        note("CBC_JOIN tick="+l.getGameTime()+" launch="+id+" uuid="+p.getUUID()
                +" type="+p.getClass().getSimpleName()+" registry="+net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(p.getType())
                +" model="+(walker?"s50":GroundGuardCombat.model(l,id))
                +" target="+(walker?aim:GroundGuardCombat.approachTarget(l,id))
                +" pos="+Armor.pos(p.position())+" v="+Armor.pos(p.getDeltaMovement()));
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void claw(net.minecraftforge.event.entity.living.LivingDamageEvent event) {
        if(world!=null && event.getEntity().level()==world)ClawWitness.damage(event);
    }
    @SubscribeEvent public static void damage(ShipDamageEvent e) {
        if(world==null || e.level!=world)return;
        long launch=ShipDamageEvents.launchAtHit(e.level,e.targetShipId,e.gameTime);
        note("ARMOR_DAMAGE tick="+e.gameTime+" launch="+launch+" ship="+e.targetShipId
                +" attacker="+e.attackerShipId+" kind="+e.kind+" amount="+e.amount+" source="+e.sourceEntityType);
    }
    public static void aim(ServerLevel l,long target) {
        if(l==world && l!=null && l.getServer().isSameThread())aim=target;
    }
    public static void sting(long owner,long target) {
        var l=world;
        if(l!=null && l.getServer().isSameThread())
            note("S50_PIERCE tick="+l.getGameTime()+" ship="+owner+" target="+target);
    }
    public static void begin(Object p) {
        ServerLevel l=world;
        if(l==null || !(p instanceof Entity projectile) || projectile.level()!=l || !l.getServer().isSameThread())return;
        penetrating=rounds.get(projectile.getUUID())==projectile?projectile:null;
        entered=l.getGameTime();
    }
    public static void contact(Object projectile,Object state,Object result,String outcome,Object before) {
        ServerLevel l=world;
        if(l==null || !(projectile instanceof Entity p) || p.level()!=l || !l.getServer().isSameThread())return;
        boolean paired=p==penetrating && entered==l.getGameTime();
        penetrating=null;
        if(rounds.get(p.getUUID())!=p || !(result instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK)return;
        try {
            var cell=hit.getBlockPos();
            var ship=VsPhysics.shipAt(l,cell);
            long id=VsPhysics.shipId(ship), launch=ShipDamageEvents.launchShipOf(p);
            if(id<=0 || id==launch)return;
            Vec3 at=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(cell),false);
            var after=l.isLoaded(cell)?l.getBlockState(cell):null;
            blocks++;
            note("CBC_RAW tick="+l.getGameTime()+" launch="+launch+" uuid="+p.getUUID()+" ship="+id
                    +" state="+block(state)+" outcome="+outcome+" pos="+Armor.pos(at)
                    +" cell="+cell.asLong()+" before="+block(before)+" after="+block(after)+" paired="+paired
                    +" hardness="+(before instanceof BlockState material?material.getDestroySpeed(l,cell):"unknown"));
        } catch(RuntimeException err) { failure=err; }
    }
    private static String block(Object state) {
        return state instanceof BlockState b?BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString():"unknown";
    }

    public static void life(ServerLevel l,String kind,long ship,double x,double y,double z,String detail,UUID entity) {
        if(l==null || l!=world || !l.getServer().isSameThread())return;
        Entity shell=entered==l.getGameTime()?penetrating:null;
        note("ARMOR_LIFE tick="+l.getGameTime()+" kind="+kind+" ship="+ship+" uuid="+entity
                +" pos="+Armor.pos(new Vec3(x,y,z))+" duringCBC="+(shell==null?"none":shell.getUUID())
                +" launch="+ShipDamageEvents.launchShipOf(shell)+" detail="+detail);
    }
}
