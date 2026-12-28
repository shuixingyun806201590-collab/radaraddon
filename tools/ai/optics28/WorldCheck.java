package com.yourname.radaraddon.opticsprobe;

import com.yourname.radaraddon.bombsight.RocketPrediction;
import com.yourname.radaraddon.bread.block.RocketpodBlock;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.eo.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Disposable TK-017 world only. The two seeker hosts never join the level. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WorldCheck {
    private static final UUID SOURCE=UUID.randomUUID();
    static volatile int locks;
    static volatile boolean start;
    private static int ticks;
    private static BlockPos p, wall;
    private static Arrow a,b;
    private static boolean placed,done,confirmed;

    private static Arrow receiver(ServerLevel level, Vec3 origin, WeaponLaunchContext c) {
        Arrow shot=new Arrow(level,origin.x,origin.y,origin.z);
        shot.setDeltaMovement(0,0,1);
        shot.getPersistentData().put(OpticalWeaponService.NBT_CONTEXT,c.save());
        OpticalWeaponService.rememberBombLaser(shot,(byte)3,c,5);
        return shot;
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e) {
        if(!start||done||e.phase!=TickEvent.Phase.END || e.getServer().getPlayerList().getPlayers().isEmpty())return;
        var sp=e.getServer().getPlayerList().getPlayers().get(0);
        ServerLevel level=sp.serverLevel();
        try {
            if(++ticks==1) {
                var f=com.yourname.radaraddon.eo.net.LaserLockNetwork.class.getDeclaredField("CHANNEL");
                f.setAccessible(true);
                var channel=(net.minecraftforge.network.simple.SimpleChannel)f.get(null);
                var connection=sp.connection.connection;
                System.out.println("OPTICS_TRANSPORT memory="+connection.isMemoryConnection()+" advertised="+channel.isRemotePresent(connection));
                p=sp.blockPosition().above(24);
                wall=p.south(18).below(10);
                if(!level.hasChunkAt(p)||!level.hasChunkAt(wall)||!level.isEmptyBlock(p))throw new IllegalStateException("fixture busy");
                for(int i=0;i<15;i++)if(!level.isEmptyBlock(wall.above(i)))throw new IllegalStateException("wall unavailable");
                placed=true;
                level.setBlock(p,MianbaosModernwarfareModBlocks.ROCKETPOD.get().defaultBlockState().setValue(RocketpodBlock.FACING,Direction.SOUTH),2);
                for(int i=0;i<15;i++)level.setBlock(wall.above(i),Blocks.STONE.defaultBlockState(),2);
                var predictor=new RocketPrediction();
                Vec3 logical=predictor.solve(level,p,(byte)31,true);
                Vec3 nativeShot=predictor.solve(level,p,(byte)31,false);
                if(logical==null || nativeShot==null || Math.abs(logical.z-wall.getZ())>.001 || Math.abs(nativeShot.z-wall.getZ())>.001)
                    System.out.println("OPTICS_WORLD FAIL wall="+wall+" logical="+logical+" native="+nativeShot);
                else System.out.println("OPTICS_WORLD PASS wall="+wall+" logical="+logical+" native="+nativeShot);
            }
            if((ticks>=46 && locks==2)||ticks>=180) {
                OpticalLaserSources.remove(level,SOURCE);
                LaserLockLedger.status(level,sp.getUUID(),SOURCE,2311,5,false,null,"");
                if(OpticalSeekerAdapter.observedAim(a)!=null || OpticalSeekerAdapter.observedAim(b)!=null || !confirmed)
                    throw new AssertionError("lock pair or instant off");
                System.out.println("OPTICS_WORLD PASS instant off");
                done=true;
                return;
            }
            Vec3 point=Vec3.atCenterOf(wall.above(8)).add(0,0,-.499);
            Vec3 origin=point.add(0,0,-14);
            var ref=OpticalTargetRef.world(level.dimension().location(),point);
            long now=level.getGameTime();
            OpticalLaserSources.publish(level,new OpticalLaserSpot(SOURCE,2311,5,origin,point,ref,now,sp.getUUID(),0,true));
            if(ticks==1) {
                var c=new WeaponLaunchContext(sp.getUUID(),p,WeaponSeekerMode.LASER,ref,point,Vec3.ZERO,now,SOURCE,2311,1);
                a=receiver(level,origin,c);
                b=receiver(level,origin.add(.1,0,0),c);
            }
            Vec3 left=OpticalSeekerAdapter.observedAim(a),right=OpticalSeekerAdapter.observedAim(b);
            if(!confirmed && left!=null && right!=null && LaserLockLedger.find(level,sp.getUUID()).locks()==2) {
                confirmed=true;
                System.out.println("OPTICS_WORLD PASS detected pair "+left+" "+right);
            }
        } catch(Throwable ex) {
            done=true;
            System.out.println("OPTICS_WORLD FAIL "+ex);
            ex.printStackTrace();
        } finally {
            if(placed&&done) {
                OpticalLaserSources.remove(level,SOURCE);
                level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
                for(int i=0;i<15;i++)level.setBlock(wall.above(i),Blocks.AIR.defaultBlockState(),2);
                placed=false;a=null;b=null;
            }
        }
    }
}
