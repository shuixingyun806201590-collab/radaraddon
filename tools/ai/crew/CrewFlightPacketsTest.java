import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.network.MissileChaseStatePacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.util.*;

/** Real compiled production serializers, Netty and compressed NBT; no Minecraft world or registry fixture. */
public final class CrewFlightPacketsTest {
    private static int checks;
    private static void ok(boolean b,String reason){checks++;if(!b)throw new AssertionError(reason);}
    private static void reject(Runnable f){boolean failed=false;try{f.run();}catch(IllegalArgumentException expected){failed=true;}ok(failed,"invalid packet accepted");}
    private static FriendlyByteBuf buffer(){return new FriendlyByteBuf(Unpooled.buffer());}
    public static void main(String[]args)throws Exception {
        UUID id=UUID.fromString("30000000-0000-0000-0000-000000000017");
        for(long ship:new long[]{1,9876543210L})for(long token:new long[]{1,Long.MAX_VALUE})for(int action=0;action<=5;action++)for(int page:new int[]{0,4,Integer.MAX_VALUE}) {
            var p=new CrewFlightPacket(ship,token,action,page,id);var b=buffer();
            try{CrewFlightPacket.encode(p,b);ok(p.equals(CrewFlightPacket.decode(b))&&!b.isReadable(),"request round trip");}finally{b.release();}
        }
        for(int total:new int[]{0,1,6,7,25,1024,Integer.MAX_VALUE}) {
            for(int page:new int[]{0,CrewFlightPagePacket.lastPage(total)}) {
                int size=Math.min(6,total-page*6);var rows=new ArrayList<CrewFlightOption>();
                for(int i=0;i<size;i++)rows.add(new CrewFlightOption(new UUID(0,i+1),Component.literal("空射巡航导弹 🚀 "+i),10000.25+i,230.5,i%3));
                var p=new CrewFlightPagePacket(9876543210L,Long.MAX_VALUE,page,total,rows);var b=buffer();
                try{CrewFlightPagePacket.encode(p,b);ok(p.equals(CrewFlightPagePacket.decode(b))&&!b.isReadable(),"page round trip");}finally{b.release();}
            }
        }
        for(int entity:new int[]{0,1,Integer.MAX_VALUE}) {
            var p=new CrewFlightEnterPacket(18,24,id,entity,Component.literal("重型高爆弹"),new Vec3(-512.25,100,1e6),-170,45);var b=buffer();
            try{CrewFlightEnterPacket.encode(p,b);ok(p.equals(CrewFlightEnterPacket.decode(b))&&!b.isReadable(),"entry round trip");}finally{b.release();}
            for(boolean alive:new boolean[]{false,true}) {
                var pose=alive?MissileChaseStatePacket.alive(entity,1,2,3,-170,45):MissileChaseStatePacket.dead();var q=new CrewFlightPosePacket(18,24,id,pose);b=buffer();
                try{CrewFlightPosePacket.encode(q,b);var v=CrewFlightPosePacket.decode(b);ok(v.ship()==18&&v.request()==24&&v.id().equals(id)&&v.pose().alive==alive&&(!alive||v.pose().entityId==entity&&v.pose().x==1&&v.pose().yaw==-170)&&!b.isReadable(),"correlated pose round trip");}finally{b.release();}
            }
        }
        for(int count:new int[]{-1,7,Integer.MAX_VALUE}) {var b=buffer();try{b.writeLong(1).writeLong(1);b.writeVarInt(0).writeVarInt(25).writeVarInt(count);reject(()->CrewFlightPagePacket.decode(b));}finally{b.release();}}
        var row=new CrewFlightOption(id,Component.literal("test"),1,2,0);
        reject(()->new CrewFlightPagePacket(1,1,4,25,List.of(row,row)));
        reject(()->new CrewFlightPagePacket(1,1,Integer.MAX_VALUE,25,List.of()));
        reject(()->new CrewFlightPagePacket(1,1,0,-1,List.of()));
        reject(()->new CrewFlightOption(id,Component.literal("test"),Double.NaN,1,0));
        reject(()->new CrewFlightOption(id,Component.literal("test"),1,-1,0));
        reject(()->new CrewFlightOption(id,Component.literal("test"),1,1,3));
        reject(()->new CrewFlightEnterPacket(1,1,id,1,Component.literal("test"),new Vec3(0,0,Double.POSITIVE_INFINITY),0,0));
        reject(()->new CrewFlightPosePacket(1,1,id,MissileChaseStatePacket.alive(1,1,2,3,Float.NaN,0)));
        var root=new CompoundTag();var retired=new ListTag();var expected=new HashMap<Long,UUID>();
        for(int i=1;i<=257;i++){var tag=new CompoundTag();long ship=9876543210L+i;UUID gen=new UUID(17,i);tag.putLong("Ship",ship);tag.putUUID("Generation",gen);retired.add(tag);expected.put(ship,gen);}
        var bad=new CompoundTag();bad.putLong("Ship",0);bad.putUUID("Generation",id);retired.add(bad);bad=new CompoundTag();bad.putLong("Ship",99);retired.add(bad);root.put("Retired",retired);
        var saved=CrewFlightOrigins.load(root).save(new CompoundTag());var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(saved,bytes);
        var restored=CrewFlightOrigins.load(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()))).save(new CompoundTag()).getList("Retired",10);
        ok(restored.size()==expected.size(),"invalid retirement rows omitted without truncating valid ships");
        for(int i=0;i<restored.size();i++){var tag=restored.getCompound(i);ok(tag.getUUID("Generation").equals(expected.remove(tag.getLong("Ship"))),"exact ship generation survives compressed NBT");}
        ok(expected.isEmpty(),"all retirement generations persisted");
        System.out.println("PASS "+checks+" production packet/real compressed NBT checks");
    }
}
