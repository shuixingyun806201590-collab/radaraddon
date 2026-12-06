"""Exercise actual weather send methods, including the old null-channel failure."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'src/main/java/com/yourname/radaraddon/weather/server/RegionalWeatherServer.java').read_text(encoding='utf8')
def method(name):
 start=s.rfind('    private static ',0,s.index(name))
 brace=s.index('{',start);depth=1;i=brace+1
 while depth:
  depth += (s[i]=='{')-(s[i]=='}');i+=1
 return s[start:i]
methods=method('boolean canReceive(')+'\n'+method('void send(')
stubs={
'net/minecraft/server/level/ServerPlayer.java':'''package net.minecraft.server.level;public class ServerPlayer{public Listener connection=new Listener();public static class Listener{public Connection connection=new Connection();}public static class Connection{public Object ch=new Object();public boolean open=true;public Object channel(){return ch;}public boolean isConnected(){return open;}}}''',
'net/minecraftforge/common/util/FakePlayer.java':'package net.minecraftforge.common.util;public class FakePlayer extends net.minecraft.server.level.ServerPlayer{}',
'Probe.java':'''import net.minecraft.server.level.ServerPlayer;import net.minecraftforge.common.util.FakePlayer;import java.util.function.Supplier;
public class Probe {
static class WeatherSnapshotPacket{} static class PacketDistributor{static final PacketDistributor PLAYER=new PacketDistributor();Object with(Supplier<ServerPlayer> p){return p.get();}}
static class WeatherNetwork{static final Channel CHANNEL=new Channel();}static class Channel{int checks,sends;boolean supported=true;boolean isRemotePresent(ServerPlayer.Connection c){checks++;if(c.channel()==null)throw new NullPointerException("channel.attr");return supported;}void send(Object target,WeatherSnapshotPacket p){sends++;}}
METHODS
static int n;static void verify(boolean b){n++;if(!b)throw new AssertionError("case "+n);}static void skip(ServerPlayer p){int checks=WeatherNetwork.CHANNEL.checks,sends=WeatherNetwork.CHANNEL.sends;send(p,new WeatherSnapshotPacket());verify(checks==WeatherNetwork.CHANNEL.checks&&sends==WeatherNetwork.CHANNEL.sends);}
public static void main(String[] args){FakePlayer f=new FakePlayer();f.connection.connection.ch=null;skip(f);skip(null);f.connection.connection.ch=new Object();skip(f);ServerPlayer p=new ServerPlayer();p.connection=null;skip(p);p=new ServerPlayer();p.connection.connection=null;skip(p);p=new ServerPlayer();p.connection.connection.ch=null;skip(p);p=new ServerPlayer();p.connection.connection.open=false;skip(p);p=new ServerPlayer();send(p,new WeatherSnapshotPacket());verify(WeatherNetwork.CHANNEL.sends==1);WeatherNetwork.CHANNEL.supported=false;send(p,new WeatherSnapshotPacket());verify(WeatherNetwork.CHANNEL.sends==1&&WeatherNetwork.CHANNEL.checks==2);System.out.println("PASS weather recipient cases="+n);}}
'''.replace('METHODS',methods)}
def run(changed=False):
 with tempfile.TemporaryDirectory(prefix='weather-recipients-') as t:
  root=Path(t);files=[]
  for name,body in stubs.items():
   if changed and name=='Probe.java':body=body.replace('if(!canReceive(player))return;','')
   p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf8');files.append(str(p))
  subprocess.run(['javac','-J-Xmx128m','--release','17','-d',str(root/'out'),*files],check=True,capture_output=True)
  return subprocess.run(['java','-Xmx128m','-cp',str(root/'out'),'Probe'],capture_output=True,text=True)
r=run();print(r.stdout,end='');assert r.returncode==0,r.stderr
r=run(True);assert r.returncode!=0 and 'channel.attr' in r.stderr,(r.stdout,r.stderr);print('PASS old null-channel crash reproduced without guard')
