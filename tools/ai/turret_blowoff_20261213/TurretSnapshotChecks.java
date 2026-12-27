import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.ai.ground.debris.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Real MC block states/NBT/registry serialization, with ordinary stone standing in for installed mod palettes. */
public final class TurretSnapshotChecks {
    private static int checks;
    private static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    private static TurretDebrisPart part(List<TurretDebrisCell> cells){return new TurretDebrisPart(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1),cells);}
    private static void rejects(Runnable action,String why){boolean rejected=false;try{action.run();}catch(IllegalArgumentException expected){rejected=true;}ok(rejected,why);}
    // Match the reported hull distribution. Each painted block contains only visual material data.
    private static List<TurretDebrisCell> hull(boolean unique){
        var cells=new ArrayList<TurretDebrisCell>();
        for(int i=0;i<168;i++){
            var visual=new CompoundTag();
            var material=new CompoundTag();
            material.putString("Name","railways:light_gray_flat_riveted_locometal");
            if(i<28)visual.put("Material",material);
            else if(i<94){
                var slots=new CompoundTag();
                for(int j=0;j<8;j++){
                    var layer=new CompoundTag();
                    layer.put("material",material.copy());
                    layer.putBoolean("enableCT",true);
                    slots.put("layer_"+j,layer);
                }
                visual.put("material_data",slots);
                if(unique)visual.putFloat("HmgYaw",i);
            }
            cells.add(new TurretDebrisCell(new BlockPos(i%12-6,0,i/12-7), Blocks.STONE.defaultBlockState(),visual));
        }
        return cells;
    }
    private static void hullChecks(){
        for(boolean unique:new boolean[]{false,true}){
            var cells=hull(unique);
            int expanded=cells.stream().mapToInt(c->c.visual().sizeInBytes()).sum();
            ok(expanded>TurretDebrisSnapshot.MAX_BYTES,"V1 cannot fit visuals alone");
            var snapshot=new TurretDebrisSnapshot(List.of(part(cells)));
            var tag=snapshot.save();
            ok(tag.getInt("Version")==2,"168-cell oversize V1 must retry the palette");
            tag.putLong("HullSmokeUntil",1234L);
            ok(tag.sizeInBytes()<=TurretDebrisSnapshot.MAX_BYTES,"reserve smoke timestamp");
            var restored=TurretDebrisSnapshot.read(tag);
            var actual=restored.parts().get(0).cells();
            var respawn=restored.save();
            respawn.putLong("HullSmokeUntil",tag.getLong("HullSmokeUntil"));
            ok(tag.equals(respawn),"stable V2 on resave with entity smoke timestamp");
            ok(TurretDebrisSnapshot.read(respawn).parts().equals(restored.parts()),"read re-sent smoky hull");
            ok(snapshot.parts().equals(restored.parts()),"server and restored wreck have the same visual cells");
            ok(actual.size()==168,"never trim hull geometry");
            for(int i=0;i<cells.size();i++){
                var expected=cells.get(i);var cell=actual.get(i);
                ok(expected.pos().equals(cell.pos())&&expected.state()==cell.state(),"preserve position and block state");
                if(!unique || i<28)ok(expected.visual().equals(cell.visual()),"preserve repeated material slots");
            }
            ok(java.util.Arrays.equals(snapshot.points(),restored.points()),"unchanged collision body");
            System.out.println("Hull unique="+unique+" expanded="+expanded+" tagged="+tag.sizeInBytes());
            tag.putByteArray("extra",new byte[TurretDebrisSnapshot.MAX_BYTES]);
            rejects(()->TurretDebrisSnapshot.read(tag),"reject oversized external payload even if built-in fields could fit");
        }
        var tag=new TurretDebrisSnapshot(List.of(part(hull(false)))).save();
        var part=tag.getList("Parts",10).getCompound(0);
        long[] words=part.getLongArray("Blocks");
        var expanded=new long[1024];
        java.util.Arrays.fill(expanded,words[28]);
        part.putLongArray("Blocks",expanded);
        rejects(()->TurretDebrisSnapshot.read(tag),"reject externally supplied palette expanding beyond 2 MiB");
        var repeated=new ArrayList<TurretDebrisCell>(java.util.Collections.nCopies(1024,hull(false).get(28)));
        var oversized=new TurretDebrisSnapshot(List.of(part(repeated)));
        ok(TurretDebrisSnapshot.read(oversized.save()).parts().get(0).cells().size()==1024,
            "trusted wreck retaining geometry always fits the reader expansion bound");
        words[0]=Long.MAX_VALUE;
        part.putLongArray("Blocks",words);
        rejects(()->TurretDebrisSnapshot.read(tag),"invalid palette reference rejected");
    }
    public static void main(String[] args){
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        hullChecks();
        CompoundTag tag=new CompoundTag();tag.putString("id","copycats:copycat_material");tag.putFloat("HmgYaw",32);tag.putFloat("HmgPitch",12);
        tag.putString("Items","live ammo");tag.putString("ForgeCaps","powered storage");tag.putBoolean("FIRING FLASH",true);
        CompoundTag material=new CompoundTag();material.putString("Name","railways:light_gray_flat_riveted_locometal");tag.put("Material",material.copy());
        CompoundTag face=new CompoundTag();face.put("material",material.copy());face.putBoolean("enableCT",true);face.putString("consumedItem","inventory item");
        CompoundTag materials=new CompoundTag();materials.put("positive_layers",face);tag.put("material_data",materials);
        var cell=new TurretDebrisCell(BlockPos.ZERO,Blocks.STONE.defaultBlockState(),tag);
        ok(cell.visual().contains("Material"),"copycat skin retained");ok(cell.visual().getFloat("HmgYaw")==32,"fitting yaw retained");
        ok(!cell.visual().contains("Items")&&!cell.visual().contains("ForgeCaps")&&!cell.visual().contains("FIRING FLASH"),"active state excluded");
        ok(!cell.visual().getCompound("material_data").getCompound("positive_layers").contains("consumedItem"),"nested copycat inventory excluded");
        ok(cell.visual().getCompound("material_data").getCompound("positive_layers").getCompound("material").equals(material),"multi-material skin retained");
        tag.putFloat("HmgYaw",99);ok(cell.visual().getFloat("HmgYaw")==32,"snapshot does not alias live NBT");
        TurretDebrisSnapshot original=new TurretDebrisSnapshot(List.of(part(List.of(cell))));
        TurretDebrisSnapshot loaded=TurretDebrisSnapshot.read(original.save());
        ok(original.save().equals(loaded.save()),"actual NBT state/pose round trip");ok(loaded.parts().get(0).cells().get(0).state()==Blocks.STONE.defaultBlockState(),"native block state registry round trip");
        var detached=original.save();detached.putInt("Version",500);ok(original.save().getInt("Version")==1,"saved data not mutable alias");
        rejects(()->TurretDebrisSnapshot.read(detached),"unknown saved format rejected");
        // Independent gun elevation plus parent yaw, then a hull-world rotation and origin: no reset to construction axes.
        double a=Math.toRadians(31),yaw=Math.toRadians(77);
        Vec3 x=new Vec3(Math.cos(yaw),0,-Math.sin(yaw));
        Vec3 y=new Vec3(Math.sin(yaw)*Math.sin(a),Math.cos(a),Math.cos(yaw)*Math.sin(a));
        Vec3 z=x.cross(y);
        var posed=new TurretDebrisPart(new Vec3(3,2,-4),x,y,z,List.of(cell));
        var at=new TurretDebrisSnapshot(List.of(posed));var roundTrip=TurretDebrisSnapshot.read(at.save());
        Vec3 probe=new Vec3(.2,.4,.8);
        ok(posed.point(probe).distanceTo(roundTrip.parts().get(0).point(probe))<1e-12,"current world-oriented frame persists");
        double[] points=at.points();points[0]=1000000;ok(at.points()[0]!=1000000,"support geometry copied");
        rejects(()->new TurretDebrisSnapshot(List.of()),"empty geometry rejected");
        rejects(()->new TurretDebrisSnapshot(List.of(part(List.of(new TurretDebrisCell(BlockPos.ZERO,Blocks.AIR.defaultBlockState(),null))))),"air-only geometry rejected");
        rejects(()->new TurretDebrisSnapshot(List.of(new TurretDebrisPart(new Vec3(40,0,0),x,y,z,List.of(cell)))),"unbounded visual radius rejected");
        rejects(()->new TurretDebrisSnapshot(List.of(new TurretDebrisPart(Vec3.ZERO,new Vec3(Double.NaN,0,0),y,z,List.of(cell)))),"non-finite matrix rejected");
        rejects(()->new TurretDebrisSnapshot(List.of(new TurretDebrisPart(Vec3.ZERO,x,x,z,List.of(cell)))),"singular/sheared matrix rejected");
        List<TurretDebrisCell> many=new ArrayList<>();for(int i=0;i<513;i++)many.add(cell);
        ok(TurretDebrisSnapshot.read(new TurretDebrisSnapshot(List.of(part(many))).save()).parts().get(0).cells().size()==513,"legacy limit no longer rejects larger hulls");
        while(many.size()<=TurretDebrisSnapshot.MAX_BLOCKS)many.add(cell);
        rejects(()->new TurretDebrisSnapshot(List.of(part(many))),"too many blocks rejected");
        CompoundTag huge=new CompoundTag();huge.putString("Material","x".repeat(270000));
        rejects(()->new TurretDebrisSnapshot(List.of(part(List.of(new TurretDebrisCell(BlockPos.ZERO,Blocks.STONE.defaultBlockState(),huge))))),"oversized spawn/persistence payload rejected");
        if(args.length>0)try{
            CompoundTag nativeSkin=net.minecraft.nbt.NbtIo.readCompressed(java.nio.file.Files.newInputStream(java.nio.file.Path.of(args[0])));
            ok(nativeSkin.sizeInBytes()<=TurretDebrisSnapshot.MAX_BYTES,"complete bundled N90M gun and skin NBT fits memory/payload bound");
            System.out.println("Bundled N90M snapshot native NBT accounting bytes: "+nativeSkin.sizeInBytes());
        }catch(java.io.IOException error){throw new AssertionError(error);}
        System.out.println("TurretSnapshotChecks: "+checks+" assertions passed");
    }
}
