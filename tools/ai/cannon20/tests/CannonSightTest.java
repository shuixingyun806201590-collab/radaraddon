package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.RackSeekerTile;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.testflight.craft.CraftAim;
import com.yourname.radaraddon.testflight.craft.CraftInputPacket;
import com.yourname.radaraddon.LaserPodRackScan;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;

public final class CannonSightTest {
    private static void require(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var gate = RackSeekerTile.class.getDeclaredMethod("followsInput", LaserPodRackEntry.class, boolean.class);
        gate.setAccessible(true);
        require(!(boolean)gate.invoke(null, null, false));
        require((boolean)gate.invoke(null, null, true));
        int rockets=0, optical=0;
        for (int i=0; i<=255; i++) {
            byte k=(byte)i;
            var slot = new LaserPodRackEntry(BlockPos.ZERO, true, 1, k);
            boolean old = LaserPodRackScan.isRocketKind(k) || LaserPodRackScan.isDumbBombKind(k);
            for (boolean guns : new boolean[]{false,true})
                require((boolean)gate.invoke(null,slot,guns) == old);
            if (LaserPodRackScan.isRocketKind(k)) rockets++;
            if (LaserPodRackScan.isOpticalSeekerKind(k) && !old) optical++;
        }
        require(rockets>0 && optical>0);
        var motion=new FlightPhotoMotion();
        long t=1_000_000_000L;
        motion.input(true,true,t);
        require(!motion.input(false,false,t+FlightPhotoMotion.HOLD-1) && motion.selected);
        var view=new CraftAim();
        var cursor=new FlightPhotoGimbal();
        cursor.begin(view);
        cursor.mouse(8,-4,1,0,2_000_000_000L);
        var aim=new CraftAim();
        var target=new CraftAim();
        target.set(cursor.inputYaw(),cursor.inputPitch());
        if (motion.selected && (boolean)gate.invoke(null,null,true)) aim.follow(target);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        CraftInputPacket.encode(new CraftInputPacket(1,0,0,(float)aim.yaw(),(float)aim.pitch()),buf);
        var result=CraftInputPacket.decode(buf);
        buf.release();
        require(result.aimYaw()>0 && result.aimPitch()<0);
        Vec3 origin=new Vec3(21,95,-37);
        var point=origin.add(Vec3.directionFromRotation(result.aimPitch(),result.aimYaw()).scale(400));
        require(point.x<origin.x && point.y>origin.y && Math.abs(origin.distanceTo(point)-400)<.01);
        t+=2_000_000_000L;
        motion.input(true,true,t);
        require(motion.input(false,true,t+FlightPhotoMotion.HOLD) && !motion.selected);
        System.out.println("CannonSightTest PASS short T mouse -> aim packet yaw="+result.aimYaw()+" pitch="+result.aimPitch()
                +" 400m point moves left/up, long T exits, 256 station kinds unchanged with/without guns, rockets="+rockets+" optical="+optical);
    }
}
