package com.yourname.radaraddon.crew;

import com.simibubi.create.content.contraptions.StructureTransform;
import io.netty.buffer.Unpooled;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.util.*;

/** Actual shipping config, NBT, Create transforms and target packet codecs. No world/seat simulation here. */
public final class CrewRackGpsDataTest {
    private static int checks;
    private static void ok(boolean value,String reason) { checks++;if(!value)throw new AssertionError(reason); }
    public static void main(String[] args) throws Exception {
        var config=new CrewWeaponConfig();config.ensureGroup();config.revision=128;
        var selected=new CrewWeaponRef("fixed_rack",new BlockPos(3,0,8),true);config.selected=selected;config.current().members.add(selected);
        for(int i=0;i<2049;i++) config.rackCoordinates.put(new CrewWeaponRef("rack_gps",new BlockPos(i,-2,-i),true),
            new CrewRackCoordinate(i%2==0?"minecraft:overworld":"minecraft:the_nether",new Vec3(i,0,-i)));
        var saved=config.save();var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(saved,bytes);
        var copy=CrewWeaponConfig.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        ok(copy.save().equals(saved)&&copy.rackCoordinates.size()==2049,"actual compressed NBT preserves every source and dimension without weapon count limit");
        copy.rackCoordinates.clear();ok(config.rackCoordinates.size()==2049,"independent copied program table");
        var old=saved.copy();old.putInt("Version",1);old.remove("RackCoordinates");
        var migrated=CrewWeaponConfig.read(old);
        ok(migrated.selected.equals(config.selected)&&migrated.revision==128&&migrated.rackCoordinates.isEmpty()&&migrated.save().getInt("Version")==2,"v1 selection/groups migrate without inventing targets");
        var unknown=saved.copy();unknown.putInt("Version",99);unknown.putString("Forward","north");
        ok(CrewArmamentTransform.apply(unknown,new StructureTransform(BlockPos.ZERO,Direction.Axis.Y,Rotation.CLOCKWISE_90,Mirror.NONE),Direction.EAST).equals(unknown),"unknown future schema transform preserves bytes");
        for(var facing:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}) {
            var from=new CrewWeaponFrame(new BlockPos(29000000,-32,28000000),Direction.NORTH);
            var to=new CrewWeaponFrame(new BlockPos(29000100,6,28000200),facing);
            var rebased=config.rebase(from,to);var values=rebased.rackCoordinates.entrySet().iterator();
            for(var entry:config.rackCoordinates.entrySet()) {
                var at=values.next();ok(from.absolute(entry.getKey().offset()).equals(to.absolute(at.getKey().offset())),"seat replica addresses same physical rack");
                ok(entry.getValue().equals(at.getValue()),"world GPS is not rebased with vehicle-relative mount address");
            }
            ok(rebased.rebase(to,from).save().equals(saved),"all coordinates rebase roundtrip");
        }
        for(var axis:Direction.Axis.values()) for(var rotation:Rotation.values()) for(var mirror:Mirror.values()) {
            var transform=new StructureTransform(new BlockPos(700,80,900),axis,rotation,mirror);
            var facing=transform.rotateFacing(transform.mirrorFacing(Direction.NORTH));if(facing.getAxis().isVertical())facing=Direction.NORTH;
            var from=new CrewWeaponFrame(BlockPos.ZERO,Direction.NORTH);var to=new CrewWeaponFrame(BlockPos.ZERO,facing);
            var sample=new CrewWeaponConfig();sample.ensureGroup();var ref=new CrewWeaponRef("rack_gps",new BlockPos(2,3,-4),true);
            var coordinate=new CrewRackCoordinate("minecraft:overworld",new Vec3(0,64,0));sample.rackCoordinates.put(ref,coordinate);
            var tag=sample.save();tag.putString("Forward","north");var transformed=CrewWeaponConfig.read(CrewArmamentTransform.apply(tag,transform,facing));
            var world=transform.applyWithoutOffsetUncentered(Vec3.atLowerCornerOf(from.absolute(ref.offset())));
            var key=transformed.rackCoordinates.keySet().iterator().next();
            ok(to.absolute(key.offset()).equals(new BlockPos((int)Math.round(world.x),(int)Math.round(world.y),(int)Math.round(world.z))),"native Create rotation/mirror transforms rack address");
            ok(transformed.rackCoordinates.get(key).equals(coordinate),"native Create transform leaves world coordinate unchanged");
        }
        for(var point:new Vec3[]{Vec3.ZERO,new Vec3(-1,-1,-1),new Vec3(30_000_000,-30_000_000,30_000_000)}) {
            var value=new CrewRackCoordinate("test:dimension",point);ok(CrewRackCoordinate.read(value.save()).equals(value),"explicit origin/negative/world boundary coordinate valid");
        }
        var bad=new CompoundTag();bad.putString("Dimension","minecraft:overworld");bad.putDouble("X",0);bad.putDouble("Y",0);
        ok(CrewRackCoordinate.read(bad)==null,"missing Z cannot become implicit origin");bad.putDouble("Z",Double.NaN);ok(CrewRackCoordinate.read(bad)==null,"nonfinite saved point rejected");
        bad.putDouble("Z",0);bad.putString("Dimension","BAD DIMENSION");ok(CrewRackCoordinate.read(bad)==null,"invalid dimension rejected");
        for(boolean supported:new boolean[]{false,true}) for(boolean locked:new boolean[]{false,true}) for(Vec3 point:new Vec3[]{null,Vec3.ZERO,new Vec3(-17,8,61)}) {
            var packet=new CrewWeaponTargetStatePacket(Long.MAX_VALUE,1234,new CrewWeaponTarget(supported,point,locked));
            var buffer=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponTargetStatePacket.encode(packet,buffer);
            ok(CrewWeaponTargetStatePacket.decode(buffer).equals(packet)&&!buffer.isReadable(),"real target S2C keeps supported/point/lock independently");buffer.release();
        }
        System.out.println("PASS "+checks+" production rack GPS config/NBT/migration/Create transform/locked-wire checks");
    }
}
