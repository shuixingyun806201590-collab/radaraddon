package com.yourname.radaraddon.turret;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class TurretTransferTest {
    private static final Direction[] HEADINGS = {Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};

    @Test public void cellsGlueAndHalfStepAxesUseOneFrame() {
        BlockPos p = new BlockPos(-2,3,5);
        Vec3 pivot = new Vec3(-1.5,2.5,4);
        PitchGroup group = new PitchGroup("aux",true,Set.of(p,p.north()),pivot,-9,65,Direction.NORTH);
        group.slewDps=51;
        group.angle=25;
        CompoundTag t = new CompoundTag();
        t.put("PitchGroups",PitchGroup.save(List.of(group),false));
        for (int n=2;n<=5;n++) for (Direction from:HEADINGS) for (Direction to:HEADINGS) {
            var frame = new TurretTransfer(n,from,to);
            assertEquals(to,frame.rotation.rotate(from));
            var q=frame.cell(p);
            var g=PitchGroup.read(t,frame).get(0);
            assertEquals(new AABB(q),frame.box(new AABB(p)));
            assertEquals(Set.of(q,q.relative(g.facing)),g.cells);
            assertEquals(frame.pivot(pivot),g.pivot);
            assertEquals(51,g.slewDps,0);
            assertEquals("aux",g.name);
            assertTrue(g.lower);
            assertEquals(0,g.angle,0);
            assertEquals(-9,g.min,0);
            assertEquals(65,g.max,0);
            assertNull(g.partId);
            var back=new TurretTransfer(n,to,from);
            assertEquals(p,back.cell(q));
            assertEquals(pivot,back.pivot(g.pivot));
            assertEquals(new AABB(p),back.box(frame.box(new AABB(p))));
        }
    }

    @Test public void quarterAndHalfTurnKeepSeparatedGlueBoxes() {
        var t=new CompoundTag();
        ListTag glue=new ListTag();
        for(int x:new int[]{-2,2}){
            CompoundTag b=new CompoundTag();
            b.putDouble("x0",x); b.putDouble("x1",x+1);
            b.putDouble("z0",0); b.putDouble("z1",4);
            b.putDouble("y0",1); b.putDouble("y1",3);
            glue.add(b);
        }
        t.put("Glue",glue);
        var boxes=TurretSoftLift.readGlue(t);
        assertEquals(2,boxes.size());
        var right=new TurretTransfer(4,Direction.NORTH,Direction.EAST);
        var back=new TurretTransfer(4,Direction.NORTH,Direction.SOUTH);
        assertEquals(new AABB(-3,1,-2,1,3,-1),right.box(boxes.get(0)));
        assertEquals(new AABB(-2,1,-3,-1,3,1),back.box(boxes.get(1)));
        assertFalse(right.box(boxes.get(0)).intersects(right.box(boxes.get(1))));
        assertEquals(new Vec3(-4,2.5,-1.5),right.pivot(new Vec3(-1.5,2.5,4)));
    }

    @Test public void connectionsWeldsAndFacingTurnWithoutTouchingAmmo(){
        var t=new CompoundTag();
        t.putString("Facing","north");
        t.putString("Direction","up");
        var directions=new ListTag();
        for(String s:List.of("north","south","up")) directions.add(StringTag.valueOf(s));
        t.put("Connections",directions.copy());
        t.put("Welds",directions.copy());
        var nested=new CompoundTag();
        nested.put("Connected",directions.copy());
        t.put("CannonBehavior",nested);
        var payload=t.copy();
        t.put("Ammo",payload.copy());
        var turn=new TurretTransfer(2,Direction.NORTH,Direction.EAST);
        turn.rotateNbt(t);
        assertEquals("east",t.getString("Facing"));
        assertEquals("up",t.getString("Direction"));
        for (ListTag faces : List.of(t.getList("Connections",8),t.getList("Welds",8),nested.getList("Connected",8))) {
            assertEquals("east",faces.getString(0));
            assertEquals("west",faces.getString(1));
            assertEquals("up",faces.getString(2));
        }
        assertEquals(payload,t.getCompound("Ammo"));
    }
}
