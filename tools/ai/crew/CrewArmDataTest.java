package com.yourname.radaraddon.crew;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.util.UUID;
/** Actual shipping cue, actual NbtUtils/CompoundTag and compressed native pending save roundtrips. No stubs. */
public final class CrewArmDataTest {
    private static int checks;
    private static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
    public static void main(String[]args)throws Exception {
        for(int i=0;i<128;i++){
            var cue=new CrewArmCue("minecraft:overworld",new BlockPos(28000000+i,64,-28000000),123,UUID.randomUUID(),
                new CrewArmContact(new BlockPos(i,2,3),new BlockPos(i,3,4),i==0?0:12345,i%4,new Vec3(i==0?0:-.5*i,5.25,300)),1000,new Vec3(0,0,1));
            var forge=new CompoundTag();forge.put(CrewArmCue.KEY,cue.save());var pending=new CompoundTag();pending.put("ForgeData",forge);pending.putUUID("UUID",cue.body());
            var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(pending,bytes);var restored=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
            var copy=CrewArmCue.read(restored.getCompound("ForgeData").getCompound(CrewArmCue.KEY));ok(cue.equals(copy),"real pending compression preserves exact measured cue");
            ok(copy.body().equals(restored.getUUID("UUID"))&&copy.valid("minecraft:overworld",cue.source(),copy.body(),1100),"actual factory UUID and last permitted tick");
            ok(!copy.valid("minecraft:overworld",cue.source(),copy.body(),1101)&&!copy.valid("minecraft:overworld",cue.source(),copy.body(),999),"age bounds cannot wrap");
            ok(!copy.valid("minecraft:the_nether",cue.source(),copy.body(),1000)&&!copy.valid("minecraft:overworld",BlockPos.ZERO,copy.body(),1000),"wrong world/source rejected");
            var overflow=cue.save();overflow.putLong("Seen",Long.MIN_VALUE);ok(!CrewArmCue.read(overflow).valid(cue.dimension(),cue.source(),cue.body(),1000),"negative persisted timestamp cannot overflow expiry check");
            for(String k:new String[]{"Version","Dimension","Source","Vehicle","Body","Emitter","Rf","Ship","Kind","Seen","X","Y","Z","Dx","Dy","Dz"}){
                var bad=cue.save();bad.remove(k);ok(CrewArmCue.read(bad)==null,"missing required field "+k);
            }
        }
        System.out.println("PASS "+checks+" actual ARM cue/NbtUtils/compressed pending serialization checks (no world doubles)");
    }
}
