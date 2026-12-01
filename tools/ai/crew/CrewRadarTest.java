import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.sensor.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Real production memory, cue identity, math and wire classes. No simulated observation is claimed as a world scan. */
public final class CrewRadarTest {
    static int checks;
    static void ok(boolean condition,String why) { checks++;if(!condition) throw new AssertionError(why); }
    static RadarSpan hit(long id,boolean friend,boolean pass,float pd,double x,double velocity) {
        return new RadarSpan(id,0,1,100,110,1,1,x,70,100,velocity,0,0,10,10,10,1000,"test",friend,pass,false,pd);
    }
    static void reject(Runnable operation,String why) {
        boolean refused=false;try { operation.run(); } catch(IllegalArgumentException expected) { refused=true; }
        ok(refused,why);
    }
    static void settle(CrewRadarMemory m,long id,long from) {
        m.observe(hit(id,false,true,1,100,20),10,from,false);
        ok(m.select(id,from)&&m.lock(from),"actual fresh contact selected and acquisition requested");
        for(int i=0;i<=20;i+=2) m.observe(hit(id,false,true,1,100+i,20),10,from+i,true);
        ok(m.fireContact(from+20)!=null,"20 ticks of real STT returns settle");
    }
    static void memory() {
        var m=new CrewRadarMemory();
        ok(!m.select(999,100)&&!m.lock(100),"arbitrary target ids cannot create tracks");
        m.observe(hit(0,false,true,1,100,0),10,100,false);
        m.observe(hit(10,false,true,1,100,0),10,100,false);
        m.observe(hit(11,false,false,.1f,100,0),10,100,false);
        m.observe(hit(12,false,true,1,Double.NaN,0),10,100,false);
        m.observe(hit(13,false,true,1,100,Double.POSITIVE_INFINITY),10,100,false);
        ok(m.contacts(100).isEmpty(),"self, invalid and undetected spans cannot be selected");
        m.observe(hit(1,true,true,1,100,0),10,100,false);
        ok(m.select(1,100)&&!m.lock(100),"IFF contact display is distinct from hostile launch permission");
        m.observe(hit(2,false,true,1,100,20),10,100,false);
        ok(m.select(2,100)&&m.lock(100),"search return may request STT");
        for(int t=100;t<=120;t+=2) {
            m.observe(hit(2,false,true,1,100,20),10,t,false);
            ok(m.fireContact(t)==null,"search returns alone never settle a lock");
        }
        for(int t=122;t<142;t+=2) {
            m.observe(hit(2,false,true,1,100,20),10,t,true);
            ok(m.fireContact(t)==null,"STT has an acquisition period");
        }
        m.observe(hit(2,false,true,1,100,20),10,142,true);
        ok(m.fireContact(142)!=null&&m.fireContact(146)!=null&&m.fireContact(147)==null,"freshness gate is narrower than display retention");
        ok(m.phase(147)==CrewRadarMemory.COASTING,"loss visible while target coasts");
        m.observe(hit(2,false,true,1,100,20),10,148,true);
        ok(m.fireContact(148)==null,"reacquisition after a gap must settle again");
        m.expire(189);ok(m.locked()==0,"unobserved lock drops after loss window");
        ok(m.contact(2).predict(1000).equals(new Vec3(120,70,100)),"prediction stops at one second; never reads world target position");
        m.expire(269);ok(m.contacts(269).isEmpty(),"stale picture fully expires");
        settle(m,2,300);
        m.observe(hit(2,true,true,1,100,20),10,322,true);
        ok(m.locked()==0&&m.fireContact(322)==null,"new IFF invalidates old lock");
        settle(m,2,400);m.expire(1);ok(m.locked()==0&&m.contacts(1).isEmpty(),"clock rewind invalidates measurements");
        m.clear();
        for(int i=1;i<=5000;i++) m.observe(hit(i,false,true,1,100+i,20),-1,500,false);
        ok(m.contacts(500).size()==5000,"pagination must not limit total targets");
        for(int i=1;i<=5001;i++) { ok(m.next(500),"next exists");ok(m.selected()==(i-1)%5000+1,"deterministic cycling includes every contact"); }
        ok(!m.select(1,581),"displayed stale return cannot acquire");
    }
    static void cues() {
        var s=new CrewRadarSession(null);s.epoch=77;settle(s.memory,2,100);
        var tag=new CompoundTag();tag.putUUID("Session",s.identity);tag.putLong("Epoch",77);tag.putLong("Target",2);tag.putLong("Generation",s.memory.lockGeneration());
        ok(CrewRadarLaunch.matches(s,tag,2,120),"live exact source cue");
        s.memory.observe(hit(3,false,true,1,100,20),10,120,false);s.memory.select(3,120);
        ok(CrewRadarLaunch.matches(s,tag,2,120),"browsing a different contact does not redirect an existing missile");
        ok(!CrewRadarLaunch.matches(s,tag,3,120),"cannot substitute another target");
        ok(!CrewRadarLaunch.matches(s,tag,2,125),"lost contact forbids delayed launch");
        var other=new CrewRadarSession(null);other.epoch=77;settle(other.memory,2,100);
        ok(!CrewRadarLaunch.matches(other,tag,2,120),"new server session cannot replay old serialized cue even with identical counters");
        s.epoch++;ok(!CrewRadarLaunch.matches(s,tag,2,120),"antenna generation rejects old lid");s.epoch--;
        s.memory.unlock();settle(s.memory,2,120);
        ok(!CrewRadarLaunch.matches(s,tag,2,140),"release and relock same target invalidates the accepted old cue");
        ok(!CrewRadarLaunch.matches(s,new CompoundTag(),2,140),"malformed cue is rejected");
        for(var round:FleetRound.values()) ok(CrewRadarLaunch.usesRadar(round)==round.airDefense(),"IR/EO/laser/ARM/GPS/APS are not rewritten: "+round);
    }
    static void wire() {
        for(int total:new int[]{0,1,7,8,15,5000,Integer.MAX_VALUE}) {
            int last=CrewRadarFramePacket.page(Integer.MAX_VALUE,total);
            for(int page:new int[]{0,last}) for(int state=0;state<=7;state++) for(int phase=0;phase<=3;phase++) {
                var rows=new ArrayList<CrewRadarOption>();
                for(int i=0;i<Math.min(7,total-(long)page*7);i++) rows.add(new CrewRadarOption(11+i,100+i,12,70,20,i*10,i%2==0));
                var p=new CrewRadarFramePacket(44,55,66,state,"天线 α",999,12345,phase,11,12,total,page,rows);
                var b=new FriendlyByteBuf(Unpooled.buffer());
                try { CrewRadarFramePacket.encode(p,b);ok(p.equals(CrewRadarFramePacket.decode(b)),"all bounded radar fields round trip");ok(!b.isReadable(),"no omitted page trailer"); }
                finally { b.release(); }
            }
        }
        for(int action=0;action<=255;action++) {
            var p=new CrewRadarActionPacket(Long.MAX_VALUE,Long.MIN_VALUE,887,action,-443,Integer.MAX_VALUE);
            var b=new FriendlyByteBuf(Unpooled.buffer());
            try { CrewRadarActionPacket.encode(p,b);ok(p.equals(CrewRadarActionPacket.decode(b)),"action preserves intent for server validation");ok(!b.isReadable(),"no action trailer"); }
            finally { b.release(); }
        }
        reject(()->new CrewRadarOption(1,Float.NaN,0,0,0,0,false),"NaN distance rejected");
        reject(()->new CrewRadarOption(1,1,0,0,0,121,false),"expired display age rejected");
        reject(()->new CrewRadarFramePacket(1,1,1,0,"",0,0,0,0,0,0,-1,List.of()),"negative page rejected");
        var p=new CrewRadarFramePacket(1,1,1,0,"",0,0,0,0,0,0,0,List.of());
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try { CrewRadarFramePacket.encode(p,b);b.setByte(b.writerIndex()-1,8);reject(()->CrewRadarFramePacket.decode(b),"oversized count rejected before allocation/row reads"); }
        finally { b.release(); }
    }
    static void actualBeam() {
        var q=new RadarQuery();q.headingDeg=0;q.halfAzDeg=4;q.prevHeadingDeg=-10;q.dwellPaint=false;q.mode=RadarQueryMode.STT;q.focusId=123;
        ok(SensorMath.inDwell(3,q)&&!SensorMath.inDwell(20,q)&&!SensorMath.inDwell(180,q),"focused id does not bypass real antenna beam");
        q.mode=RadarQueryMode.RWS;q.dwellPaint=true;
        ok(SensorMath.inDwell(-9,q)&&!SensorMath.inDwell(180,q),"search sweeps only actual heading arc");
        q.prevHeadingDeg=Double.NaN;ok(!SensorMath.inDwell(90,q),"new antenna has no fictional full sweep");
    }
    public static void main(String[] args) { memory();cues();wire();actualBeam();System.out.println("PASS "+checks+" real crew radar memory/cue/packet/math checks; live world/antenna/flight NOT RUN"); }
}
