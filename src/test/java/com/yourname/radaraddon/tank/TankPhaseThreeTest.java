package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.turret.PitchGroup;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class TankPhaseThreeTest {
    @Test public void partialOverlapIsNeverDoubleAssembled() {
        var cell=new BlockPos(0,1,-1);
        var axis=new Vec3(0.5,1,0);
        var a=new PitchGroup("A",false,Set.of(cell,cell.north(3)),axis,-10,22,Direction.NORTH);
        var b=new PitchGroup("B",true,Set.of(cell),axis,-10,85,Direction.NORTH);
        var c=new PitchGroup("C",true,Set.of(cell.east()),axis,-10,85,Direction.NORTH);
        for(int i=0;i<60;i++)a.slew(80);
        assertEquals(22,a.angle,0);
        assertEquals(0,c.angle,0);
        assertEquals(axis,a.turn(axis));
        assertTrue(a.turn(axis.add(0,0,-2)).y>axis.y);
        CompoundTag tag=new CompoundTag();
        tag.put("PitchGroups",PitchGroup.save(List.of(a,b,c),true));
        var read=PitchGroup.read(tag,Rotation.CLOCKWISE_90);
        assertEquals(2,read.size());
        assertEquals(Direction.EAST,read.get(0).facing);
        assertTrue(read.get(0).cells.contains(cell.rotate(Rotation.CLOCKWISE_90)));
        assertTrue(read.get(1).lower);
        assertEquals(new Vec3(0,1,.5),read.get(1).pivot);
    }

    @Test public void twoIndependentMasksRoundTrip(){
        var input=new TankInputPacket(1,TankInputPacket.FIRE | TankInputPacket.TRACK,20,10,15,-5,3,1,14,33,5678);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            TankInputPacket.encode(input,buf);
            var decoded=TankInputPacket.decode(buf);
            assertEquals(input,decoded);
            assertTrue(decoded.valid());
            assertEquals(1,TankSelection.first(decoded.primaryMask()));
            assertEquals(-1,TankSelection.first(0));
        }finally{buf.release();}
    }

    @Test public void cycleSkipsBusyAndNeverReclaimsCurrent(){
        var stations=List.of("a","b","c");
        assertEquals("a",TankSelection.next(stations,null,s->true));
        assertEquals("c",TankSelection.next(stations,"a",s->!s.equals("b")));
        assertEquals("a",TankSelection.next(stations,"c",s->true));
        assertNull(TankSelection.next(stations,"a","a"::equals));
    }

    @Test public void rangeLimit(){
        assertTrue(GrenadeArc.beyond(10000,0));
        assertEquals(45,GrenadeArc.elevation(10000,0),.01);
        assertTrue(GrenadeArc.elevation(50,0)>45);
    }
}
