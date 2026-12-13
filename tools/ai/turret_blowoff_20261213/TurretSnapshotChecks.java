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
    public static void main(String[] args){
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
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
