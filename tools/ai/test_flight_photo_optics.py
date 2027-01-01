"""Run the production T-view controller, state machine and EO client transport against input/scene doubles."""
from pathlib import Path
import subprocess
import tempfile
from test_eo_client_session import session_stubs, JAVA, P, jdk_tools


def main():
    src = session_stubs()
    client = P + 'client/eo/'
    craft = P + 'testflight/craft/client/'

    def stub(path, body):
        package = path.rsplit('/', 1)[0].replace('/', '.')
        src[path + '.java'] = 'package ' + package + ';\n' + body

    def extend(name, code):
        src[name + '.java'] = src[name + '.java'].rstrip()[:-1] + code + '}'

    stub('net/minecraft/network/chat/Component', 'public class Component { public static String literal(String text){return text;} }')
    extend('net/minecraft/client/Minecraft', '''public Object screen,level=new Object();public Player player=new Player();
        public static class Player{public String message;public void displayClientMessage(String text,boolean bar){message=text;}}
        public boolean isWindowActive(){return true;} public float getFrameTime(){return .5f;}''')
    extend('net/minecraft/world/phys/Vec3', 'public static Vec3 directionFromRotation(float p,float y){return new Vec3(0,0,1);}')
    extend(P+'eo/net/EoStatePacket', '''public boolean laserEnabled,laser; public net.minecraft.world.phys.Vec3 laserHold,aim;
        public String trackState; public com.yourname.radaraddon.eo.OpticalTargetRef target;''')
    extend(P+'eo/net/EoIntentPacket', 'public static final int ENTER_FLIGHT_SUBVIEW=2, TRACK_TURRET=0x100;')
    stub(P+'eo/OpticalTargetRef', '''public record OpticalTargetRef(long shipId){
        public static boolean finite(net.minecraft.world.phys.Vec3 v){return v!=null&&Double.isFinite(v.lengthSqr());}}''')
    stub('net/minecraft/client/KeyMapping', 'public class KeyMapping {public Object getKey(){return this;}}')
    stub(P+'vs2/WorldShipRayHit', '''import net.minecraft.world.phys.Vec3;
        public record WorldShipRayHit(Vec3 location,boolean miss) {}''')
    stub(P+'vs2/WorldShipRayClip', '''import net.minecraft.world.phys.Vec3;
        public class WorldShipRayClip {
        public static Vec3 hit;public static int calls;
        public static WorldShipRayHit clipWorld(Object level,Vec3 eye,Vec3 end){
            calls++;return new WorldShipRayHit(hit==null?end:hit,hit==null);}}''')
    stub(client+'EoKeys', '''import net.minecraft.client.KeyMapping; class EoKeys {
        static KeyMapping TRACK=new KeyMapping(),UNTRACK=new KeyMapping(),LASER=new KeyMapping();
        static boolean down(KeyMapping k){return false;}}''')
    stub(client+'EoKeyLatch', '''import net.minecraft.client.KeyMapping; class EoKeyLatch {
        static KeyMapping press;static void clear(){press=null;}
        static boolean consume(KeyMapping k){if(k!=press)return false;clear();return true;}}''')
    stub(client+'RackSeekerTile', 'class RackSeekerTile {static void preparePhoto(){}static boolean shortControl(){return com.yourname.radaraddon.testflight.craft.client.FlightPhotoView.selected();}}')
    stub(craft+'FlightPhotoView', '''public class FlightPhotoView {
        public static boolean selected=true;public static boolean selected(){return selected;}
        public static boolean high;public static boolean highPower(){return selected&&high;}
        public static double blend(){return 1;} public static double zoom(){return highPower()?10:2;}}''')
    stub(craft+'CraftClient', '''import net.minecraft.world.phys.Vec3;public class CraftClient {
        public static boolean slewing;public static Vec3 eye=Vec3.ZERO;public static Vec3 photoPosition(){return eye;}
        public static boolean photoSlewing(){return slewing;}
        public static float photoYaw(){return 23;}public static float photoPitch(){return 30;}}''')
    stub(client+'FlightPhotoBeam', '''class FlightPhotoBeam {
        static boolean live;
        static net.minecraft.world.phys.Vec3 endpoint(com.yourname.radaraddon.eo.net.EoStatePacket s){ return s.aim; }
        static void tick(Object mc,Object s,long id,boolean rack){live=true;}
        static void clear(){live=false;}}''')
    stub(client+'FlightPhotoRecognition', '''class FlightPhotoRecognition {
        static int scans;static boolean visible;
        static void tick(Object mc,long id){scans++;visible=true;}static void clear(){visible=false;}}''')
    stub(P+'LaserPodRackScan', 'public class LaserPodRackScan {public static final byte KIND_VIKHR=47;}')
    stub(client+'FlightPhotoWeapons', '''import net.minecraft.core.BlockPos;class FlightPhotoWeapons {
        static boolean direct; static boolean cannonDirect(){return direct && !FlightPhotoOptics.physicalSight();}
        static BlockPos rack=BlockPos.ZERO;BlockPos rackPos(){return rack;}
        static byte current=47;static FlightPhotoWeapons selected(){return new FlightPhotoWeapons();}
        byte kind(){return current;}
        static boolean image;static boolean imageSelected(){return image;}}''')
    stub(client+'CannonSoftTrack', '''class CannonSoftTrack {
        static void clear(){} static void tick(Object mc){if(!FlightPhotoWeapons.cannonDirect())throw new AssertionError();}
        static String code(){return null;} static double progress(){return 0;}
        static net.minecraft.world.phys.Vec3 displayPoint(){return null;}}''')
    stub(client+'FlightPhotoSource', '''import net.minecraft.core.BlockPos;import net.minecraft.client.Minecraft;
        class FlightPhotoSource {
        static Object turret(Minecraft mc){return turret?BlockPos.ZERO:null;} boolean integral(){return local;}
        static boolean device=true,valid=true,change,turret,expired;
        boolean local,pending;
        boolean waiting(){return pending;}
        boolean timedOut(Minecraft m,long n){return expired;}
        void requestLaser(Minecraft m){pending=true;local=false;EoClientSession.requestFlightEnter();}
        void resumeTurret(Minecraft m){if(turret){local=true;EoClientSession.beginSubview(BlockPos.ZERO,true);}}
        static BlockPos selectedRack(){return device?BlockPos.ZERO:null;}
        boolean reselect(Minecraft m){boolean flag=change;change=false;return flag;}
        void open(Minecraft m){if(device)EoClientSession.beginSubview(BlockPos.ZERO,true);else resumeTurret(m);}
        boolean owns(){return EoClientSession.sessionId()!=null;}boolean ready(){return EoClientSession.ready();}boolean active(){return pending||owns();}
        long ship(){return 1;}boolean rack(){return device;}boolean at(BlockPos p){return p.equals(EoClientSession.position());}
        boolean acceptPod(Minecraft m,BlockPos p){if(!pending)return false;pending=false;EoClientSession.begin(p);return true;}
        boolean valid(Minecraft m,long n){return valid&&!expired;}
        void forgetGrant(){}void close(boolean l){pending=local=false;EoClientSession.end();}}''')
    stub(client+'FlightPhotoPick', '''import java.util.UUID;import net.minecraft.client.Minecraft;
        import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.eo.OpticalTargetRef;
        record FlightPhotoPick(long shipId,UUID entityId,int entityNumber,Vec3 point){
        static FlightPhotoPick next;static int picks;
        static FlightPhotoPick pick(Minecraft mc,Vec3 eye,Vec3 dir,long own,double zoom){picks++;return next;}
        FlightPhotoPick sample(Minecraft mc,Vec3 eye,long own){return next;}
        boolean covers(Minecraft m,Vec3 v){return v!=null&&point.distanceToSqr(v)<4;}Vec3 localAnchor(){return null;}boolean area(){return shipId==0&&entityId==null;}boolean same(FlightPhotoPick p){return p!=null&&shipId==p.shipId;}
        boolean matches(OpticalTargetRef ref){return ref!=null&&shipId==ref.shipId();}
        static boolean rejected(Minecraft m,long own,OpticalTargetRef r){return r.shipId()==own||r.shipId()==44;}}''')
    stub(client+'EoTrackFollow', '''import net.minecraft.client.Minecraft;import net.minecraft.world.phys.Vec3;
        import com.yourname.radaraddon.eo.net.EoStatePacket;
        class EoTrackFollow {static int live;static void reset(){}
        static Vec3 flightPoint(Minecraft m,EoStatePacket s,boolean fresh,float f,int id,boolean centre){if(fresh)live++;return s.aim;}}''')
    stub(client+'PhotoSessionProbe', PROBE)
    files = [JAVA/client/(name+'.java') for name in
             ('FlightPhotoTracker','FlightPhotoOptics','EoClientSession','EoLaserCommandState')]
    files += [JAVA/P/('eo/'+name+'.java') for name in ('OpticalTuning','OpticalTargetKind','net/EoAction')]
    javac, java = jdk_tools()
    with tempfile.TemporaryDirectory(prefix='photo-session-') as folder:
        work = Path(folder)
        for name, text in src.items():
            path = work/name
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text(text,encoding='utf-8')
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files,*work.rglob('*.java')],check=True)
        subprocess.run([java,'-ea','-cp',str(work/'out'),(client+'PhotoSessionProbe').replace('/','.')],check=True)


PROBE = '''
import static com.yourname.radaraddon.client.eo.FlightPhotoOptics.*;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.eo.OpticalTargetRef;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import java.util.*;
public class PhotoSessionProbe {
    static int time,n;
    static Vec3 p=new Vec3(0,0,100);
    static void ok(boolean b,String s){n++; if(!b)throw new AssertionError(s);}
    static void step(){tick(Minecraft.MC);}
    static long count(EoAction a){return EoNetwork.sent.stream().filter(e->e instanceof EoIntentPacket i&&i.action()==a).count();}
    static void state(String phase,long id,long seq,boolean pin,boolean live){
        var packet=new EoStatePacket(BlockPos.ZERO,EoClientSession.sessionId(),seq,++time);
        packet.trackState=phase; packet.target=id<0?null:new OpticalTargetRef(id);packet.aim=p;
        packet.laserEnabled=pin;packet.laserHold=pin?p:null;packet.laser=live;EoClientSession.receive(packet);
    }
    static void reply(String phase,long id){state(phase,id,EoClientSession.lastSentSequence(),false,false);step();}
    static void start(long id){
        stop();FlightPhotoView.selected=true;FlightPhotoPick.next=new FlightPhotoPick(id,null,-1,p);
        EoNetwork.sent.clear();show();reply("SEARCHING",-1);
    }
    static void closeLens(){FlightPhotoView.selected=false;hide();}
    static void request(){
        for(int i=0;i<16&&count(EoAction.TRACK)==0;i++){
            reply("SEARCHING",-1);
        }
        ok(count(EoAction.TRACK)==1,"single track request");
        ok("ACQ".equals(code()),"waiting for server");
    }
    static void groundStability(){
        FlightPhotoView.high=true;WorldShipRayClip.hit=p;
        step();step();step();
        ok(stabilized()==null&&WorldShipRayClip.calls==0,"settle before measuring a new rack");
        step();ok(stabilized()==p&&WorldShipRayClip.calls==1,"high power acquires one ground anchor");
        step();step();step();ok(WorldShipRayClip.calls==1,"ground anchor is reused");
        CraftClient.slewing=true;step();ok(stabilized()==null,"manual slew releases the anchor");
        CraftClient.slewing=false;WorldShipRayClip.hit=null;
        step();step();step();ok(stabilized()==null&&WorldShipRayClip.calls==2,"a miss cannot pin the ray end");
        WorldShipRayClip.hit=p;step();step();step();ok(stabilized()==p,"fresh return restores stabilization");
        FlightPhotoWeapons.rack=new BlockPos(4,5,6);step();ok(stabilized()==null,"switching racks releases the old ground point");
        FlightPhotoWeapons.rack=BlockPos.ZERO;FlightPhotoView.high=false;step();
        ok(stabilized()==null&&!active()&&EoNetwork.sent.isEmpty(),"local stabilization grants no session or lock");
    }
    public static void main(String[] args){
        groundStability();
        var t=new FlightPhotoTracker();t.sent(1);ok(!t.aimDue(100000000)&&t.aimDue(100000001),"10 Hz");
        FlightPhotoSource.device=false;show();step();ok(!active()&&code()==null&&EoNetwork.sent.isEmpty(),"camera alone");
        FlightPhotoSource.device=true;step();ok(active(),"late rack connects");
        FlightPhotoWeapons.image=true;start(7);
        ok("ACQ".equals(code())&&count(EoAction.TRACK)==0&&FlightPhotoRecognition.visible,"image immediately enters ACQ, no invented lock");
        ok(aimPoint()==null,"pending suggestion isn't measured aim");
        request();reply("TRACKING",7);ok(aimPoint()==p,"measured PT");
        closeLens();int scans=FlightPhotoRecognition.scans;step();
        ok(!FlightPhotoRecognition.visible&&FlightPhotoRecognition.scans==scans&&badge(),"hide clears image work and keeps lock");
        FlightPhotoView.selected=true;show();EoKeyLatch.press=EoKeys.TRACK;step();
        for(int i=0;i<10;i++)reply("SEARCHING",-1);
        ok(count(EoAction.TRACK)==1,"manual release inhibits auto reacquire");
        FlightPhotoSource.change=true;var prior=EoClientSession.sessionId();step();
        ok(!prior.equals(EoClientSession.sessionId())&&count(EoAction.EXIT)==1,"new lease after rack change");
        EoKeyLatch.press=EoKeys.UNTRACK;step();step();ok(!active(),"G stays off");
        start(7);FlightPhotoSource.change=true;EoKeyLatch.press=EoKeys.UNTRACK;step();
        ok(!active()&&count(EoAction.BEGIN)==1,"G wins concurrent rack change");FlightPhotoSource.change=false;
        FlightPhotoWeapons.image=false;start(7);
        ok(EoNetwork.sent.get(1) instanceof EoIntentPacket a&&a.action()==EoAction.AIM_WORLD&&a.point()==p
            &&a.yaw()==23&&a.pitch()==30&&a.zoom()==.5f,"rendered camera input");
        closeLens();ok(!active()&&!badge(),"no lock exit");
        start(7);request();long seq=EoClientSession.lastSentSequence();
        state("TRACKING",7,seq-1,false,false);step();ok(!"PT".equals(code()),"stale ACK");
        reply("TRACKING",7);ok("PT".equals(code())&&trackPoint()==p,"confirmed PT");
        var session=EoClientSession.sessionId();int rays=FlightPhotoPick.picks;long sent=count(EoAction.AIM_WORLD);
        for(int i=-10;i<=10;i++){
            CraftClient.eye=new Vec3(i,6,-20);
            reply("TRACKING",7);
            ok(session.equals(EoClientSession.sessionId())&&trackPoint()==p&&aimPoint()==p&&displayPoint()==p,
                "moving camera must not replace an acknowledged world point");
        }
        CraftClient.eye=Vec3.ZERO;
        ok(count(EoAction.TRACK)==1&&count(EoAction.AIM_WORLD)==sent&&FlightPhotoPick.picks==rays,
            "no new pick, aim or track during side change");
        closeLens();step();ok(active()&&badge()&&!ownsBinding(EoKeys.TRACK)&&ownsBinding(EoKeys.UNTRACK),"background input");
        ok(FlightPhotoPick.picks==rays&&count(EoAction.AIM_WORLD)==sent,"no background search or steering");
        FlightPhotoView.selected=true;show();ok(session.equals(EoClientSession.sessionId())&&trackPoint()==p,"no re-open");
        closeLens();reply("MEMORY",7);int live=EoTrackFollow.live;displayPoint();
        ok("MEM".equals(code())&&live==EoTrackFollow.live,"no hidden live data");
        reply("TRACKING",7);ok("PT".equals(code()),"recover visible");
        reply("LOST",7);ok("SRCH".equals(code())&&!active()&&badge(),"loss releases");
        for(int i=0;i<31;i++)step();ok(!badge(),"badge timeout");
        start(7);request();reply("TRACKING",8);ok(trackPoint()==null&&count(EoAction.UNTRACK)==1,"wrong body");
        start(44);request();reply("TRACKING",44);ok(trackPoint()==null,"friendly rejected");
        start(0);for(int i=0;i<16;i++)step();ok(count(EoAction.TRACK)==0,"ground needs confirmation");
        EoKeyLatch.press=EoKeys.TRACK;step();ok(count(EoAction.TRACK)==0,"wait for measured axis");request();reply("TRACKING",0);ok("AREA".equals(code()),"ground accepted");
        breakTrack();ok(trackPoint()==null,"instant mouse override");step();ok(count(EoAction.UNTRACK)==1,"single release");
        start(7);request();reply("TRACKING",7);closeLens();EoKeyLatch.press=EoKeys.UNTRACK;step();
        ok(!active()&&!badge()&&count(EoAction.EXIT)==1,"manual clear while hidden");
        start(0);state("TRACKING",0,EoClientSession.lastSentSequence(),true,true);step();closeLens();
        ok("AREA".equals(code())&&badge(),"persistent marker");
        ok(FlightPhotoBeam.live,"live laser remains after short T");
        ok(controlsRack(),"background Vikhr keeps exact pod fire route");
        FlightPhotoWeapons.current=46;ok(!controlsRack(),"no other background fire takeover");FlightPhotoWeapons.current=47;
        state("TRACKING",0,EoClientSession.lastSentSequence(),true,false);step();ok("MEM".equals(code())&&!FlightPhotoBeam.live&&aimPoint()==null,"pin shadow");
        for(int i=0;i<60;i++)step();ok(!active()&&"SRCH".equals(code()),"no indefinite pin memory");
        start(0);EoKeyLatch.press=EoKeys.TRACK;step();var old=p;p=new Vec3(36,0,64);
        reply("SEARCHING",-1);reply("SEARCHING",-1);reply("SEARCHING",-1);
        ok(count(EoAction.TRACK)==0,"never capture previous gimbal axis");
        p=old;reply("SEARCHING",-1);ok(count(EoAction.TRACK)==1,"capture after alignment");
        start(7);FlightPhotoSource.valid=false;step();ok(!active()&&!badge(),"lease lost");
        ok(count(EoAction.FIRE)==0,"no firing from gesture");
        FlightPhotoSource.valid=FlightPhotoSource.turret=true;FlightPhotoSource.device=false;
        EoNetwork.sent.clear();show();ok(integral(),"turret sight");
        EoKeyLatch.press=EoKeys.LASER;step();step();
        ok(count(EoAction.ENTER)==1 && count(EoAction.LASER)==0,"L requests a real pod first");
        ok(acceptPod(BlockPos.ZERO),"accept server grant");step();
        ok(count(EoAction.LASER)==0,"wait for nonce confirmation");
        reply("SEARCHING",-1);step();ok(count(EoAction.LASER)==1,"one deferred L after confirmation");
        stop();show();EoKeyLatch.press=EoKeys.LASER;step();
        ok(onExit(BlockPos.ZERO) && integral(),"denied request restores turret sight");
        reply("SEARCHING",-1);ok(count(EoAction.LASER)==1,"no toggle after refusal");
        EoKeyLatch.press=EoKeys.LASER;step();FlightPhotoSource.expired=true;step();
        ok(Minecraft.MC.player.message!=null && integral(),"timeout alerts and restores turret");
        FlightPhotoSource.expired=false;stop();
        FlightPhotoSource.turret=false;FlightPhotoWeapons.direct=true;EoNetwork.sent.clear();
        show();step();ok(!active(),"gun sight remains direct until L");
        EoKeyLatch.press=EoKeys.LASER;step();step();
        ok(count(EoAction.ENTER)==1 && active(),"direct gun sight transfers L to pod");
        ok(acceptPod(BlockPos.ZERO),"no rack pod granted");
        reply("SEARCHING",-1);step();ok(count(EoAction.LASER)==1,"single toggle in gun sight");
        EoKeyLatch.press=EoKeys.UNTRACK;step();ok(!active()&&FlightPhotoWeapons.cannonDirect(),"G restores direct sight");
        System.out.println("Flight optics: "+n+" passed");
    }
}'''

if __name__ == '__main__':
    main()
