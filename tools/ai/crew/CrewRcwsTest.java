import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.rcws.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import io.netty.buffer.Unpooled;
import java.util.*;

/** Real crew servo/tool capabilities/router and wire codecs. No claim of a Forge world or real projectile run. */
public final class CrewRcwsTest {
    private static int checks;
    private static void ok(boolean good,String why) { checks++;if(!good) throw new AssertionError(why); }
    private static final class Weapon implements CrewGunBackend {
        int commands;
        public boolean present(ServerLevel l,Object s) { return true; }
        public int owner(ServerLevel l,Object s) { return 0; }
        public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.ZERO; }
        public void aim(ServerLevel l,Object s,Vec3 p,long tick) {}
        public boolean fire(ServerLevel l,Object s,long tick) { throw new AssertionError("tool operation fired a weapon"); }
        public void he(ServerLevel l,Object s,boolean he) {}
        public CrewGunReadout readout(ServerLevel l,Object s) { return new CrewGunReadout(true,true,false,0); }
        public void release(ServerLevel l,Object s,long tick,boolean stop) {}
        public CrewWeaponTools tools(ServerLevel l,Object s) { return new CrewWeaponTools(CrewWeaponTools.ALL,commands==0?0:CrewWeaponTools.LASER); }
        public void tool(ServerLevel l,Object s,int action) { commands++; }
    }
    public static void main(String[] args) {
        for(int supported=0;supported<16;supported++) for(int enabled=0;enabled<16;enabled++) {
            var tools=new CrewWeaponTools(supported,enabled);
            for(int action=0;action<32;action++) {
                boolean single=Set.of(1,2,4,8).contains(action),allowed=single && (supported&action)!=0;
                ok(tools.supports(action)==allowed,"only one advertised operation accepted");
                ok(tools.on(action)==(allowed && (enabled&action)!=0),"unadvertised state never displayed enabled");
            }
            var page=new CrewWeaponListPacket(9123,1,0,"rcws_gun/19",Component.literal("RCWS"),false,0,
                List.of(new CrewWeaponOption("rcws_gun/19",Component.literal("RCWS"),BlockPos.ZERO,true,false)),CrewWeaponGroupInfo.EMPTY,Long.MAX_VALUE,tools);
            var b=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponListPacket.encode(page,b);
            ok(CrewWeaponListPacket.decode(b).equals(page) && !b.isReadable(),"actual tool capabilities/state/epoch page roundtrip");b.release();
        }
        ok(new CrewWeaponTools(-1,-1).equals(new CrewWeaponTools(511,511)),"unknown capability bits masked; crew19 adds ARM bit 256");
        ok(new CrewWeaponTools(64,0).supports(64)&&new CrewWeaponTools(128,128).on(128)&&new CrewWeaponTools(256,0).supports(256)&&!new CrewWeaponTools(-1,-1).supports(512),"optical/IR advertised; unknown future action refused");
        for(int mask:new int[]{64,128,192,255,256,384,511}) {
            var page=new CrewWeaponListPacket(9123,0,0,"",Component.literal("rack"),false,0,List.of(),CrewWeaponGroupInfo.EMPTY,7,new CrewWeaponTools(mask,mask));
            var b=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponListPacket.encode(page,b);
            ok(CrewWeaponListPacket.decode(b).equals(page)&&!b.isReadable(),"real list codec preserves unsigned IR/high capability bit");b.release();
        }
        for(long epoch:new long[]{0,1,Long.MAX_VALUE})for(boolean on:new boolean[]{false,true})for(int code=0;code<=11;code++) {
            var p=new CrewIrStatePacket(9123,epoch,on,code,.625f,on?Vec3.ZERO:null,on?new Vec3(.5,.25,-.75):null);
            var b=new FriendlyByteBuf(Unpooled.buffer());CrewIrStatePacket.encode(p,b);
            ok(CrewIrStatePacket.decode(b).equals(p)&&!b.isReadable(),"real IR state/axis codec with world ZERO and absent axis");b.release();
        }
        for(int count=0;count<=8;count++)for(int state=0;state<3;state++) {
            var contacts=new java.util.ArrayList<CrewArmBearing>();for(int i=0;i<count;i++)contacts.add(new CrewArmBearing(new Vec3(.1*i,0,1),i%4));
            var p=new CrewArmStatePacket(9123,Long.MAX_VALUE,count==8,state,3,Vec3.ZERO,new Vec3(0,0,1),state==0?null:new Vec3(1,0,1),contacts);
            var buf=new FriendlyByteBuf(Unpooled.buffer());CrewArmStatePacket.encode(p,buf);
            ok(CrewArmStatePacket.decode(buf).equals(p)&&!buf.isReadable(),"real ARM bearing-only codec, zero origin and absent lock");buf.release();
        }
        for(int action:new int[]{0,1,2,256,Integer.MAX_VALUE,-1}) {
            var p=new CrewArmActionPacket(9123,Long.MAX_VALUE,action);var buf=new FriendlyByteBuf(Unpooled.buffer());CrewArmActionPacket.encode(p,buf);
            ok(CrewArmActionPacket.decode(buf).equals(p)&&!buf.isReadable(),"real ARM action codec");buf.release();
        }
        for(int entity:new int[]{0,7,Integer.MAX_VALUE}) {
            var p=new CrewOpticalEnterPacket(456,Long.MAX_VALUE,new BlockPos(28000000,64,-28000000),entity,BlockPos.ZERO);
            var b=new FriendlyByteBuf(Unpooled.buffer());CrewOpticalEnterPacket.encode(p,b);
            ok(CrewOpticalEnterPacket.decode(b).equals(p)&&!b.isReadable(),"real optical source codec including local ZERO");b.release();
        }
        for(int action=0;action<512;action++) for(long epoch:new long[]{0,1,Long.MAX_VALUE}) {
            var p=new CrewWeaponToolPacket(0x123456789ABCL,epoch,action);var b=new FriendlyByteBuf(Unpooled.buffer());
            CrewWeaponToolPacket.encode(p,b);ok(CrewWeaponToolPacket.decode(b).equals(p) && !b.isReadable(),"real operation request codec");b.release();
        }
        var a=new Weapon();var b=new Weapon();var group=new CrewWeaponGroup(List.of(a,b),true);
        group.tool(null,null,CrewWeaponTools.LASER);
        ok(a.commands==1 && b.commands==0 && group.tools(null,null).on(CrewWeaponTools.LASER),"group operates only actual primary, never all members or fire");
        var servo=new RcwsCrewServo();
        for(long tick=0;tick<200;tick++) {
            ok(servo.claim(tick),"first weapon channel may steer");
            for(int duplicate=0;duplicate<4;duplicate++) ok(!servo.claim(tick),"same physical station cannot turn faster through more selected channels");
        }
        servo.reset();ok(servo.claim(199),"new ownership can seed servo after reset");
        for(float startYaw:new float[]{-179,-90,0,90,179}) for(float targetYaw:new float[]{-179,-90,0,90,179})
            for(float targetPitch:new float[]{-90,-60,0,60,90}) {
            float yaw=startYaw,pitch=0;
            for(int tick=0;tick<160;tick++) {
                var next=RcwsCrewServo.step(yaw,pitch,targetYaw,targetPitch,-60,60);
                ok(next!=null && Math.abs(RcwsAimSolver.wrap(next[0]-yaw))<=RcwsCrewServo.YAW_PER_TICK+.001f
                    && Math.abs(next[1]-pitch)<=RcwsCrewServo.PITCH_PER_TICK+.001f,"per-tick traverse/elevation bounded");
                ok(next[1]>=-60 && next[1]<=60,"physical pitch bounds respected");yaw=next[0];pitch=next[1];
            }
            ok(Math.abs(RcwsAimSolver.wrap(yaw-targetYaw))<.001 && Math.abs(pitch-Math.max(-60,Math.min(60,targetPitch)))<.001,
                "shortest wrapped yaw reaches target and unreachable elevation stops at limit");
        }
        var wrap=RcwsCrewServo.step(179,0,-179,0,-85,60);
        ok(wrap!=null && Math.abs(wrap[0]+179)<.01,"crossing +/-180 takes two degrees, not full revolution");
        for(float bad:new float[]{Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY}) {
            ok(RcwsCrewServo.step(0,0,bad,0,-60,60)==null,"bad yaw rejected");
            ok(RcwsCrewServo.step(0,0,0,bad,-60,60)==null,"bad pitch rejected");
        }
        ok(RcwsCrewServo.step(0,0,0,0,60,-60)==null,"inverted limits rejected");
        var extreme=RcwsCrewServo.step(-Float.MAX_VALUE,0,Float.MAX_VALUE,0,-60,60);
        ok(extreme!=null && Float.isFinite(extreme[0]),"finite extreme NBT yaw cannot overflow subtraction into NaN");
        System.out.println("PASS "+checks+" production RCWS servo, shared-channel, tool routing and wire checks");
    }
}
