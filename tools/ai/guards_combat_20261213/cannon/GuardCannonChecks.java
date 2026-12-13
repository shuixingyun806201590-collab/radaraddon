package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.crew.CrewGun;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Real N90M entry and whole GroundGunnery/FireControlSolver. Only its external native turret port is controlled. */
public final class GuardCannonChecks {
    private static int checks;
    private static final String START="GuardCannonReloadStart", UNTIL="GuardCannonReloadUntil";
    private static final GroundIfvTarget TARGET=new GroundIfvTarget("player:test",UUID.randomUUID(),0,UUID.randomUUID(),null,null,new Vec3(-100,1,0),Vec3.ZERO,1.0);
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    private static final class CannonBlock extends BlockEntity implements ICannonAccess {
        CannonBlock(BlockPos p){super(p,"createbigcannons:cannon_mount");}
        public boolean taov$isAssembled(){return true;}
    }
    private static final class Rig {
        final ServerLevel level=new ServerLevel();
        BlockEntity core=new BlockEntity(new BlockPos(30000001,64,30000001),"radaraddon:ground_ai_core");
        final CannonBlock mount=new CannonBlock(new BlockPos(30000002,65,30000004));
        GroundGuardCannon gun; GroundTurretMount port;
        Rig(){GroundGunHold.clear();CrewGun.owns=false;GroundTurretMount.nativeSuccess=true;level.time=1000;level.blocks.put(core.getBlockPos(),core);level.blocks.put(mount.getBlockPos(),mount);attach();}
        void attach(){gun=GroundGuardCannon.find(level,42,core);port=GroundTurretMount.last;check(gun!=null,"actual N90M finder attaches exact registered cannon");}
        void aim(){gun.aim(TARGET);}
        void tick(){level.time++;aim();}
        void acquire(){for(int i=0;i<80&&!gun.ready();i++)tick();check(gun.hasSolution()&&gun.ready(),"actual ballistic solver and stabilization obtain a ready shot: "+gun.status());}
        long shoot(){acquire();long now=level.time;check(gun.fire(),"native shot succeeds");return now;}
        void reloadCore() throws Exception {
            ByteArrayOutputStream out=new ByteArrayOutputStream();NbtIo.writeCompressed(core.data,out);
            CompoundTag saved=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
            BlockEntity next=new BlockEntity(core.getBlockPos(),"radaraddon:ground_ai_core");next.data=saved;core=next;
            level.blocks.put(core.getBlockPos(),core);attach();
        }
    }
    public static void main(String[] args) throws Exception {
        Rig r=new Rig();long fired=r.shoot();
        check(r.core.data.getLong(START)==fired&&r.core.data.getLong(UNTIL)==fired+110,"native successful shot persists exact 110-tick window");
        for(int elapsed=1;elapsed<110;elapsed++){r.tick();check(!r.gun.ready()&&!r.gun.fire(),"main cannon cannot fire before 110 ticks: "+elapsed);}
        check(r.port.fires==1,"no extra native shot during reload");r.tick();
        check(r.level.time==fired+110&&r.gun.ready()&&r.gun.fire(),"main cannon can fire at the exact 110-tick boundary");
        check(r.port.fires==2,"second successful shot reaches native fire once");

        r=new Rig();fired=r.shoot();for(int i=0;i<30;i++)r.tick();r.reloadCore();
        check(r.core.data.getLong(START)==fired&&r.core.data.getLong(UNTIL)==fired+110,"compressed native NBT keeps in-flight reload window");
        for(int elapsed=31;elapsed<110;elapsed++){r.tick();check(!r.gun.ready()&&!r.gun.fire(),"reattached gun cannot bypass persisted reload: "+elapsed);}
        r.tick();check(r.gun.ready()&&r.gun.fire(),"new controller resumes exactly when saved cooldown expires");

        r=new Rig();r.acquire();int commands=r.port.commands,inserts=r.port.inserts,idles=r.port.idles;
        for(int i=0;i<8;i++){GroundGunHold.hold(42,r.level.time);r.gun.aim(TARGET);r.gun.idle();r.gun.release();check(r.gun.manual()&&!r.gun.ready()&&!r.gun.fire(),"leased player gun blocks AI fire");r.level.time++;}
        check(r.port.commands==commands&&r.port.inserts==inserts&&r.port.idles==idles&&r.port.fires==0,"manual lease prevents all native aim/reload/idle/fire writes");
        GroundGunHold.release(42);CrewGun.owns=true;r.gun.aim(TARGET);r.gun.idle();r.gun.release();
        check(r.gun.manual()&&!r.gun.fire()&&r.port.commands==commands&&r.port.inserts==inserts&&r.port.idles==idles,"crew mount authority also yields every write");
        CrewGun.owns=false;r.acquire();check(r.gun.fire(),"AI can resume after manual ownership is released");

        r=new Rig();fired=r.shoot();r.reloadCore();r.level.time=fired-10;
        check(!r.gun.ready(),"clock rollback cannot expire persisted reload");
        long restart=r.level.time;check(r.core.data.getLong(START)==restart&&r.core.data.getLong(UNTIL)==restart+110,"rollback restarts a complete 110-tick window");
        for(int elapsed=1;elapsed<110;elapsed++){r.tick();check(!r.gun.ready(),"rollback cycle stays blocked before its boundary: "+elapsed);}
        r.tick();check(r.gun.ready()&&r.gun.fire(),"rollback cycle safely recovers after a full interval");

        r=new Rig();r.acquire();GroundTurretMount.nativeSuccess=false;
        check(!r.gun.fire()&&!r.core.data.contains(START)&&!r.core.data.contains(UNTIL),"failed native shot does not consume persistent reload cycle");
        GroundTurretMount.nativeSuccess=true;check(r.gun.ready()&&r.gun.fire(),"native failure can retry without a fabricated 110-tick delay");
        System.out.println("GuardCannonChecks: "+checks+" assertions PASS (complete cannon/gunnery/solver; native NBT; controlled external turret port)");
    }
}
