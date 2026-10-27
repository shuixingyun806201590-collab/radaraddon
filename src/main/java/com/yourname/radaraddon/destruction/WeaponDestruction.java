package com.yourname.radaraddon.destruction;

import java.util.UUID;
import java.nio.charset.StandardCharsets;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.munitions.TaovNukeStrike;

/** Thin migration boundary. Explicit child events get their own UUID, never position-based dedupe. */
public final class WeaponDestruction {
    private WeaponDestruction(){}
    public static boolean highExplosive(LevelAccessor world,Entity source,double x,double y,double z,double power){
        if(!Double.isFinite(power)||power<=0)return false;
        return submit(world,source,new Vec3(x,y,z),Vec3.ZERO,WarheadDestructionProfile.he(power),null);
    }
    /** For entries whose old primary explosion was the only source of living damage. */
    public static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power){
        return withEntityDamage(world,source,x,y,z,power,null);
    }
    /** childTag names an extra event of the same munition (e.g. AP shatter before its cabin burst):
     * it gets its own event id and living-damage flag, so it neither blocks nor is blocked by the main blast. */
    public static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power,String childTag){
        if(!Double.isFinite(power)||power<=0)return false;
        if(WeaponFxGate.skipForeign(source)||source!=null&&TaovNukeStrike.isNuclearWarhead(source))return false;
        if(!(world instanceof ServerLevel server)||!allowStart(server,source,new Vec3(x,y,z),power))return false;
        UUID child=childTag==null||source==null?null:UUID.nameUUIDFromBytes((source.getUUID()+":"+childTag).getBytes(StandardCharsets.UTF_8));
        submitChecked(world,source,new Vec3(x,y,z),Vec3.ZERO,WarheadDestructionProfile.he(power),child,true);
        if(source!=null){
            String living=child==null?"radaraddon_destruction_living":"radaraddon_destruction_living_"+childTag;
            if(source.getPersistentData().getBoolean(living))return false;
            source.getPersistentData().putBoolean(living,true);
        }
        WeaponEntityBlast.apply(server,source,new Vec3(x,y,z),(float)power);
        return true;
    }
    public static boolean directed(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,double power){
        return submit(world,source,center,direction,WarheadDestructionProfile.he(power).directed(),null);
    }
    public static void atStorage(net.minecraft.world.level.Level level,Entity source,double x,double y,double z,double power){
        if(level.isClientSide())return;
        Vec3 at=BlastWorldPoint.worldOrNull(level,new Vec3(x,y,z));
        if(at==null)return;
        withEntityDamage(level,source,at.x,at.y,at.z,power);
    }
    public static boolean submit(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,WarheadDestructionProfile profile,UUID childEvent){
        return submitChecked(world,source,center,direction,profile,childEvent,false);
    }
    private static boolean submitChecked(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,WarheadDestructionProfile profile,UUID childEvent,boolean startChecked){
        if(!(world instanceof ServerLevel level)||WeaponFxGate.skipForeign(source))return false;
        if(source!=null&&TaovNukeStrike.isNuclearWarhead(source))return false;
        boolean blocksAllowed=source==null||com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreak(source);
        if(!Double.isFinite(center.x)||!Double.isFinite(center.y)||!Double.isFinite(center.z))return false;
        if(!startChecked&&!allowStart(level,source,center,profile.power()))return false;
        UUID sourceId=source==null?null:source.getUUID();
        boolean randomId=childEvent==null&&sourceId==null;
        UUID id=childEvent!=null?childEvent:randomId?UUID.randomUUID():UUID.nameUUIDFromBytes((sourceId+":main-blast").getBytes(StandardCharsets.UTF_8));
        UUID owner=source instanceof Projectile projectile&&projectile.getOwner()!=null?projectile.getOwner().getUUID():null;
        long seed=DestructionMath.mix(id.getMostSignificantBits()^id.getLeastSignificantBits());
        return WeaponDestructionService.get(level).submit(level,new DestructionRequest(id,sourceId,owner,seed,center,direction,profile),true,blocksAllowed,randomId);
    }
    /** Call only after safe-drop/fuse checks. Protects all effects of a terminal event, not just blocks. */
    public static boolean beginTerminal(Entity source){
        return beginTerminal(source,source==null?Vec3.ZERO:source.position(),1);
    }
    public static boolean beginTerminal(Entity source,Vec3 center,double power){
        if(source==null||source.level().isClientSide()||WeaponFxGate.skipForeign(source))return false;
        // No world point (ship transform gone): end the munition rather than blast a guessed spot.
        if(center==null){source.discard();return false;}
        var tag=source.getPersistentData();
        if(tag.getBoolean("radaraddon_destruction_terminal"))return false;
        tag.putBoolean("radaraddon_destruction_terminal",true);
        if(!(source.level() instanceof ServerLevel level)||!allowStart(level,source,center,power)){
            source.discard();return false;
        }
        return true;
    }
    private static boolean allowStart(ServerLevel level,Entity source,Vec3 center,double power){
        if(source!=null&&source.getPersistentData().contains("radaraddon_destruction_start"))return source.getPersistentData().getBoolean("radaraddon_destruction_start");
        boolean allowed=!net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.ExplosionEvent.Start(level,new DestructionExplosion(level,source,center,(float)power)));
        if(source!=null)source.getPersistentData().putBoolean("radaraddon_destruction_start",allowed);
        return allowed;
    }
}
