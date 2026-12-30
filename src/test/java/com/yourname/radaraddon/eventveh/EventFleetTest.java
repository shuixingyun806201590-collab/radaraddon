package com.yourname.radaraddon.eventveh;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class EventFleetTest {
    @Test public void copyStripsNestedCargoAndAllWeaponCountsWithoutChangingSource() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ammo",19);
        tag.putInt("convergenceMeters",400);
        tag.putByteArray("belt",new byte[]{1,2,3});
        tag.putString("LootTable","example");
        var storage=new CompoundTag();
        storage.putDouble("rockets",15);
        storage.putDouble("missileammo",4);
        storage.putByteArray("aa_ammo_kinds",new byte[]{1,2});
        storage.putDouble("angle",12.5);
        var item=new CompoundTag();
        item.putString("id","minecraft:stone");
        item.putByte("Count",(byte)20);
        storage.put("hidden",item);
        var list=new ListTag();
        list.add(storage);
        tag.put("parts",list);
        var copy=EventLoadout.clean(tag);
        var contents=copy.getList("parts",10).getCompound(0);
        assertEquals(19,tag.getInt("ammo"));
        assertTrue(storage.contains("hidden"));
        assertTrue(copy.contains("ammo"));
        assertEquals(0,copy.getInt("ammo"));
        assertFalse(copy.contains("belt"));
        assertFalse(copy.contains("LootTable"));
        assertFalse(contents.contains("hidden"));
        assertFalse(contents.contains("aa_ammo_kinds"));
        assertEquals(0,contents.getDouble("rockets"),0);
        assertEquals(0,contents.getDouble("missileammo"),0);
        assertEquals(400,copy.getInt("convergenceMeters"));
        assertEquals(12.5,contents.getDouble("angle"),0);
        assertEquals(copy,EventLoadout.clean(copy));
    }

    @Test public void emptyBoreRetainsThePhysicalConnections() {
        var barrel=new CompoundTag();
        barrel.putLong("Pos",376);
        barrel.put("State",new CompoundTag());
        barrel.put("Data",new CompoundTag());
        barrel.put("Connections",new ListTag());
        barrel.putInt("missile1ammo",2);
        var clean=EventLoadout.clean(barrel);
        assertTrue(clean.contains("Connections"));
        assertFalse(clean.contains("State"));
        assertFalse(clean.contains("Pos"));
        assertFalse(clean.contains("Data"));
        assertEquals(0,clean.getInt("missile1ammo"));
    }

    @Test public void requiresClearanceAndChecksAudienceOnEveryDeployment() {
        var row=new CompoundTag();
        var owner=UUID.randomUUID();
        var other=UUID.randomUUID();
        row.putString("owner",owner.toString());
        row.putBoolean("enabled",true);
        row.putString("scope","all");
        assertFalse(EventFleet.eligible(row,owner,"red"));
        row.putBoolean("clean",true);
        row.putBoolean("pending",true);
        assertFalse(EventFleet.eligible(row,owner,"red"));
        row.putBoolean("pending",false);
        assertFalse(EventFleet.eligible(row,other,""));
        assertTrue(EventFleet.eligible(row,other,"blue"));
        row.putString("scope","team");
        row.putString("team","blue");
        assertTrue(EventFleet.eligible(row,other,"blue"));
        assertFalse(EventFleet.eligible(row,owner,"red"));
        row.putString("scope","self");
        assertTrue(EventFleet.eligible(row,owner,"red"));
        assertFalse(EventFleet.eligible(row,other,"blue"));
        row.putBoolean("enabled",false);
        assertFalse(EventFleet.eligible(row,owner,"red"));
    }

    @Test public void rotationChecksTheWholeWingSpan() {
        assertEquals(15,EventFleetPlacement.extent(15,2,0),1e-8);
        assertEquals(2,EventFleetPlacement.extent(15,2,Math.PI*.5),1e-8);
        assertEquals(17/Math.sqrt(2),EventFleetPlacement.extent(15,2,-Math.PI*.25),1e-8);
    }

    @Test public void interruptionResetsBothStationaryAndServiceTimers() {
        var clock=new EventStopwatch();
        for (int i=1;i<=20;i++) assertEquals(0,clock.advance(true));
        for (int i=1;i<200;i++) assertEquals(i,clock.advance(true));
        assertEquals(0,clock.advance(false));
        for (int i=1;i<220;i++) assertTrue(clock.advance(true)<200);
        assertEquals(200,clock.advance(true));
        assertEquals(200,clock.advance(true));
        assertEquals(0,clock.advance(false));
    }

    @Test public void previewIsQuantizedAndSamplesTheWholeAssembly() {
        var preview=new EventBlueprint();
        for (int i=0;i<40000;i++) preview.sample(i,-1.5,2.25);
        var points=preview.points();
        assertTrue(points.length<=3*8192);
        assertEquals(0,points[0]);
        assertEquals(-24,points[1]);
        assertEquals(36,points[2]);
        assertTrue(points[points.length-3]>39980*16);
        for (int i=3; i<points.length; i+=3) assertTrue(points[i]>points[i-3]);
    }
}
