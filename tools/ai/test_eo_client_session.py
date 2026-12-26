"""Production client handshake/reordering/lifecycle against a recording transport."""
from pathlib import Path
import sys, tempfile, subprocess
sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_eo_environment import jdk_tools
from test_eo_weapons import S, JAVA, P


def session_stubs():
    sources = {k:S[k] for k in ('net/minecraft/core/BlockPos.java','net/minecraft/world/phys/Vec3.java')}
    sources['net/minecraft/core/BlockPos.java']=sources['net/minecraft/core/BlockPos.java'].replace('public BlockPos immutable()', 'public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos immutable()')

    def stub(path, body):
        package, _ = path.rsplit('/',1)
        sources[path+'.java']='package '+package.replace('/','.')+';\n'+body

    stub('net/minecraft/client/Minecraft', '''public class Minecraft {
      public static final Minecraft MC=new Minecraft();public Object connection=new Object();
      public static Minecraft getInstance(){return MC;}public Object getConnection(){return connection;}
    }''')
    stub(P+'eo/net/EoNetwork','''public class EoNetwork {public static final java.util.List<Object> sent=new java.util.ArrayList<>();public static void send(Object packet){sent.add(packet);}}''')
    stub(P+'eo/net/EoIntentPacket','''public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
      float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source,net.minecraft.world.phys.Vec3 point){
      public static final int BEGIN_SUBVIEW=1,BEGIN_FLIGHT_SUBVIEW=2,AIM_SLEWING=1;
      public EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
        float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source){this(pos,session,sequence,action,yaw,pitch,zoom,mode,code,group,source,null);}}''')
    stub(P+'eo/net/EoTvIntentPacket','''public record EoTvIntentPacket(java.util.UUID missile,java.util.UUID session,long sequence,boolean begin,boolean clear,net.minecraft.world.phys.Vec3 direction){}''')
    stub(P+'eo/net/EoFlightPacket','public record EoFlightPacket(java.util.UUID missile,int mode){}')
    stub(P+'eo/net/EoStatePacket','''public class EoStatePacket {
      public net.minecraft.core.BlockPos pos;public java.util.UUID session,selectedSource;public long ackSeq,tick;
      public int seekerMode,laserCode=1688,group;
      public EoStatePacket(net.minecraft.core.BlockPos p,java.util.UUID s,long ack,long tick){pos=p;session=s;ackSeq=ack;this.tick=tick;}
    }''')
    return sources


def main():
    sources = session_stubs()
    sources['SessionProbe.java']='''import java.util.*;import com.yourname.radaraddon.client.eo.EoClientSession;
      import com.yourname.radaraddon.eo.net.*;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
      public class SessionProbe {
        static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
        static Object last(){return EoNetwork.sent.get(EoNetwork.sent.size()-1);}
        public static void main(String[] args){
          var a=new BlockPos(1,2,3);var b=new BlockPos(4,5,6);
          EoClientSession.requestEnter();ok(last() instanceof EoIntentPacket p&&p.action()==EoAction.ENTER,"entry action doesn't reserve the world's origin block");
          EoClientSession.begin(a);UUID first=EoClientSession.sessionId();ok(!EoClientSession.ready(),"begin is pending");
          EoClientSession.end();ok(last() instanceof EoIntentPacket p&&p.action()==EoAction.EXIT&&p.session().equals(first),"pending exit releases server ownership before ack");
          EoClientSession.receive(new EoStatePacket(a,first,-1,2));ok(!EoClientSession.ready(),"late ack cannot revive closed view");
          EoClientSession.begin(a);UUID second=EoClientSession.sessionId();
          EoClientSession.receive(new EoStatePacket(a,first,-1,3));ok(!EoClientSession.ready(),"old nonce rejected");
          EoClientSession.receive(new EoStatePacket(a,second,-1,3));ok(EoClientSession.ready(),"own ack confirms");
          EoClientSession.action(EoAction.TRACK);ok(last() instanceof EoIntentPacket p&&p.sequence()==0,"first confirmed intent zero");
          var fresh=new EoStatePacket(a,second,0,4);EoClientSession.receive(fresh);
          EoClientSession.receive(new EoStatePacket(a,second,-1,5));ok(EoClientSession.state()==fresh,"old ack cannot override latest command");
          EoClientSession.receive(new EoStatePacket(a,second,1,2));ok(EoClientSession.state()==fresh,"old tick rejected");
          var sameTick=new EoStatePacket(a,second,1,4);EoClientSession.receive(sameTick);ok(EoClientSession.state()==sameTick,"new ack accepted within same tick");
          int count=EoNetwork.sent.size();EoClientSession.begin(b);
          ok(EoNetwork.sent.size()==count+2,"switch releases old and starts new");
          ok(EoNetwork.sent.get(count) instanceof EoIntentPacket p&&p.pos().equals(a)&&p.action()==EoAction.EXIT,"old device receives explicit exit");
          var missile=UUID.randomUUID();EoClientSession.flight(new EoFlightPacket(missile,3));ok(EoClientSession.flightMode(missile)==3,"known tv ownership metadata");
          EoClientSession.television(missile,new Vec3(0,0,1),false);var tv=(EoTvIntentPacket)last();ok(tv.begin()&&tv.sequence()==0,"tv own epoch");
          EoClientSession.television(missile,new Vec3(0,0,1),false);ok(last() instanceof EoTvIntentPacket p&&!p.begin()&&p.sequence()==1,"tv monotonic sequence");
          EoClientSession.resetLocal();ok(EoClientSession.sessionId()==null&&EoClientSession.flightMode(missile)==-1,"logout clears world ownership cache");
          EoClientSession.television(missile,new Vec3(0,0,1),false);ok(last() instanceof EoTvIntentPacket p&&p.begin()&&!p.session().equals(tv.session()),"tv nonce never inherited across world");
          EoClientSession.beginSubview(a,true);
          ok(last() instanceof EoIntentPacket p&&p.mode()==2,"short T announces an existing flight subview");
          EoClientSession.receive(new EoStatePacket(a,EoClientSession.sessionId(),-1,1));
          Vec3 point=new Vec3(50,30,10);
          EoClientSession.sendAimWorld(40,-20,.25f,false,point);
          ok(last() instanceof EoIntentPacket p&&p.action()==EoAction.AIM_WORLD&&p.point()==point
                &&p.yaw()==40&&p.pitch()==-20&&p.zoom()==.25f&&p.mode()==0,"world pose, reference point and idle gimbal");
          EoClientSession.begin(a);count=EoNetwork.sent.size();net.minecraft.client.Minecraft.MC.connection=null;EoClientSession.end();
          ok(EoNetwork.sent.size()==count&&!EoClientSession.ready(),"disconnect clears locally without failed network send");
          System.out.println("EO production client-session assertions: "+n+" passed");
        }
      }'''
    javac, runner = jdk_tools()
    with tempfile.TemporaryDirectory(prefix='eo-client-session-') as tmp:
        work=Path(tmp)
        for name,source in sources.items():
            path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source,encoding='utf-8')
        files=[str(JAVA/P/'client/eo/EoClientSession.java'),str(JAVA/P/'eo/net/EoAction.java')]+[str(p) for p in work.rglob('*.java')]
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
        subprocess.run([runner,'-cp',str(work/'out'),'SessionProbe'],check=True)


if __name__=='__main__':main()
