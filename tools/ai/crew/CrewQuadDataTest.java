import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.quad.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Actual production wire, NBT, slot geometry, wing clearance and primary-weapon GPS dispatch. No world/runtime claim. */
public final class CrewQuadDataTest {
    static int checks;
    static void ok(boolean condition,String why) { checks++;if(!condition) throw new AssertionError(why); }
    static final class Weapon implements CrewGunBackend {
        Vec3 point;int writes;
        public boolean present(ServerLevel l,Object s) { return true; }
        public int owner(ServerLevel l,Object s) { return CrewGunRules.OWNER_FREE; }
        public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.ZERO; }
        public void aim(ServerLevel l,Object s,Vec3 p,long t) {}
        public boolean fire(ServerLevel l,Object s,long t) { return false; }
        public void he(ServerLevel l,Object s,boolean he) {}
        public CrewGunReadout readout(ServerLevel l,Object s) { return CrewGunReadout.NONE; }
        public void release(ServerLevel l,Object s,long t,boolean stop) {}
        public CrewWeaponTarget target(ServerLevel l,Object s) { return new CrewWeaponTarget(true,point); }
        public void target(ServerLevel l,Object s,Vec3 p) { writes++;point=p; }
    }
    public static void main(String[] args) throws Exception {
        for(int i=0;i<4096;i++) {
            Vec3 point=i%3==0?null:new Vec3(i-1000.125,-i*.5,i*777.75);
            var in=new CrewWeaponTargetPacket(100+i,70000000L+i,i%3,point);
            var buf=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponTargetPacket.encode(in,buf);
            ok(CrewWeaponTargetPacket.decode(buf).equals(in)&&!buf.isReadable(),"bounded coordinate request exact wire");buf.release();
            var state=new CrewWeaponTargetStatePacket(in.ship(),in.epoch(),new CrewWeaponTarget(i%2==0,point,i%3==0));
            buf=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponTargetStatePacket.encode(state,buf);
            ok(CrewWeaponTargetStatePacket.decode(buf).equals(state)&&!buf.isReadable(),"confirmed capability and coordinate wire");buf.release();
        }
        ok(CrewWeaponTarget.valid(Vec3.ZERO),"world origin is an explicit valid GPS target");
        for(Vec3 p:new Vec3[]{null,new Vec3(Double.NaN,0,0),new Vec3(0,Double.POSITIVE_INFINITY,0),new Vec3(30_000_001,0,0),new Vec3(0,0,-30_000_001)})
            ok(!CrewWeaponTarget.valid(p),"invalid target rejected");
        var a=new Weapon();var b=new Weapon();var group=new CrewWeaponGroup(List.of(a,b),false);
        var point=new Vec3(100,80,200);group.target(null,null,point);
        ok(a.writes==1&&b.writes==0&&group.target(null,null).point().equals(point),"GPS writes only to primary group member");
        group.target(null,null,null);ok(a.writes==2&&a.point==null&&b.writes==0,"clear only primary target");
        var frame=new CrewWeaponFrame(new BlockPos(100,80,100),Direction.EAST);
        var other=new CrewWeaponFrame(new BlockPos(-400,100,500),Direction.WEST);
        Set<String> ids=new HashSet<>();
        for(int slot=0;slot<4;slot++) {
            var mount=new CrewWeaponMount(CrewWeaponMount.id("quad_lane_"+slot,new BlockPos(102,82,99)),Component.literal("quad"),new BlockPos(102,82,99),a);
            var ref=CrewWeaponRef.of(mount,frame);var restored=CrewWeaponRef.read(ref.save());
            ok(restored!=null && restored.resolve(frame).equals(mount.id()),"lane address roundtrip");
            ok(ids.add(restored.resolve(other)),"relocated lanes remain distinct");
        }
        for(Direction facing:Direction.values())for(int slot=0;slot<4;slot++) {
            Vec3 center=QuadSlots.center(new BlockPos(7,8,9),facing,slot);
            ok(QuadSlots.slot(facing,new BlockPos(7,8,9),center)==slot,"real MC six-face hit/model geometry");
            for(int length=5;length<=16;length++) {
                var axis=QuadSlots.vector(facing);
                ok(!QuadWingClearance.clear(axis.scale((length-1)*.5),axis,length),"folded in frame at birth");
                ok(!QuadWingClearance.clear(axis.scale(1.5*length-.500001),axis,length),"still folded before complete clearance");
                ok(QuadWingClearance.clear(axis.scale(1.5*length-.5),axis,length),"open only after full travel clearance");
                ok(QuadWingClearance.clear(QuadSlots.vector(QuadSlots.right(facing)).scale(2*length+2),axis,length),"slewed source cannot permanently trap wings");
            }
        }
        ok(!QuadWingClearance.clear(new Vec3(Double.NaN,0,0),new Vec3(0,0,1),6),"bad pose never opens wings");
        var nbt=new CompoundTag();nbt.putByteArray("Parts",new byte[]{1,0,4,6});nbt.putBoolean("Launcher",true);
        var gps=new CompoundTag();gps.putDouble("X",0);gps.putDouble("Y",0);gps.putDouble("Z",0);nbt.put("GPS2",gps);
        var sync=new QuadSyncPacket(17,UUID.randomUUID(),new BlockPos(-4,7,3),nbt);
        var buffer=new FriendlyByteBuf(Unpooled.buffer());QuadSyncPacket.encode(sync,buffer);var decoded=QuadSyncPacket.decode(buffer);
        ok(decoded.equals(sync)&&!buffer.isReadable(),"actual NBT and source UUID update wire");buffer.release();
        ok(new CrewWeaponTools(-1,-1).equals(new CrewWeaponTools(255,255)),"tool wire supports GPS/profile/optical and masks future bits");
        ok(CrewGunRules.R_NO_TARGET==14&&CrewGunRules.R_INCOMPLETE==15,"appended reason meanings");
        System.out.println("PASS "+checks+" production quad wire/geometry/GPS dispatch checks");
    }
}
