package field92probe;

import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbTentacle;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;

/** One native deployment. A claw animation or a gun kill alone never qualifies. */
final class ClawWitness {
    private static LimbTentacle tail;
    private static UUID victim;
    private static int lastTask=-1,slams,impact=-1;
    private static long damageTick=-1;
    private static boolean deployed;
    private ClawWitness(){}

    static void watch(ServerLevel level,Vec3 place,int rec) {
        if(tail==null) {
            var core=StalkerCore.bound(Armor.s50);
            if(core==null)return;
            var pos=core.position().offset(5,2,0);
            if(!level.hasChunkAt(pos)||!(level.getBlockEntity(pos) instanceof LimbBaseBlockEntity block))return;
            tail=block.tentacleControl();
            if(tail==null)return;
            slams=tail.mobSlams();
        }
        if(!deployed && (rec==38||rec==64)) {
            // Decoration can finish after the terrain survey. Keep the recorder's 24
            // nearby slots free of stray farm animals only in this new production world.
            var field=new net.minecraft.world.phys.AABB(place,place).inflate(173,60,204);
            var herd=level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,field,
                a->!a.isPersistenceRequired() && !a.hasCustomName() && !a.isLeashed());
            for(var animal:herd)animal.discard();
            V3.note("CLAW_PREP wild animals removed="+herd.size());
        }
        if(!deployed && rec>=66) {
            var ship=VsPhysics.loadedShipById(level,Armor.s50);
            Vec3 center=ship==null?null:VsPhysics.worldPos(ship);
            if(center==null)throw new IllegalStateException("no S50");
            int x=(int)Math.floor(center.x),z=(int)Math.floor(center.z)+10;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            var err=SiegeInfantry.spawnBionic(level,new Vec3(x+.5,y,z+.5),180);
            if(err!=null)throw new IllegalStateException(err);
            V3.note("CLAW_SQUADS "+x+" "+y+" "+z);
            deployed=true;
        }
        var id=tail.heldId();
        if(id!=null && !id.equals(victim) && level.getEntity(id) instanceof SiegeSoldier s) {
            victim=id;
            String info="CLAW_HOLD tick="+level.getGameTime()+" victim="+id+" pos="+Armor.pos(((LivingEntity)s).position());
            V3.note(info);V3.report(info);
        }
        if(tail.task()!=lastTask) {
            lastTask=tail.task();
            V3.note("CLAW_PHASE tick="+level.getGameTime()+" task="+lastTask+" held="+id);
        }
        if(victim!=null && level.getEntity(victim) instanceof SiegeSoldier s && tail.grip()!=null)
            V3.note("CLAW_TRACE tick="+level.getGameTime()+" victim="+victim+" tip="+Armor.pos(tail.grip())
                +" yaw="+((LivingEntity)s).getYRot()+" pitch="+((LivingEntity)s).getXRot()
                +" vel="+Armor.pos(((LivingEntity)s).getDeltaMovement().scale(20))
                +" pos="+Armor.pos(((LivingEntity)s).position())+" hp="+((LivingEntity)s).getHealth()+" held="+victim.equals(id));
        if(tail.mobSlams()>slams) {
            slams=tail.mobSlams();
            if(victim!=null && damageTick==level.getGameTime()) {
                String info="CLAW_SLAM tick="+damageTick+" victim="+victim+" count="+slams;
                V3.note(info);V3.report(info);
                if(impact<0)impact=rec;
            }
        }
    }
    static void damage(LivingDamageEvent e) {
        if(tail==null || victim==null || !victim.equals(e.getEntity().getUUID())
                || !victim.equals(tail.heldId()) || tail.task()!=LimbTentacle.TASK_SLAM || !(e.getAmount()>0)
                || e.getSource()!=e.getEntity().level().damageSources().generic())return;
        damageTick=e.getEntity().level().getGameTime();
        V3.note("CLAW_DAMAGE tick="+damageTick+" victim="+victim+" amount="+e.getAmount()
            +" type="+e.getSource().getMsgId()+" tip="+Armor.pos(tail.grip())+" pos="+Armor.pos(e.getEntity().position()));
    }
    static boolean complete(int rec){return impact>=0 && rec>impact+45;}
    static void close(){tail=null;victim=null;}
}
