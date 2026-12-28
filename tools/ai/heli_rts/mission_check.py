"""Run the actual mission, navigation and kinematics on a flat map with an instrumented supply port."""
import subprocess,tempfile
from pathlib import Path

here=Path(__file__).resolve().parent
root=here.parents[2]/"src/main/java/com/yourname/radaraddon"
tac=root/"ai/tac"
stubs={
"net.minecraft.world.phys.Vec3":'''public class Vec3 {
    public final double x,y,z;
    public Vec3(double a,double b,double c){x=a;y=b;z=c;}
    public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
    public double distanceToSqr(Vec3 a){return (x-a.x)*(x-a.x)+(y-a.y)*(y-a.y)+(z-a.z)*(z-a.z);}
}''',
"net.minecraft.server.level.ServerLevel":'''public class ServerLevel {
    public ServerLevel getServer(){return this;}
    public ServerLevel getPlayerList(){return this;}
    public ServerLevel getPlayer(java.util.UUID u){return null;}
    public void displayClientMessage(Object s,boolean b){}
}''',
"net.minecraft.network.chat.Component":"public class Component {public static String literal(String s){return s;}}",
"com.yourname.radaraddon.vs2.VsPhysics":"public class VsPhysics {public static Object shipById(Object l,long id){return id;}}",
"com.yourname.radaraddon.radionet.AirSupportOps":'''public class AirSupportOps {
    public static boolean crew;
    public static boolean clearOfCrew(Object l,Object s){return !crew;}
}''',
"com.yourname.radaraddon.radionet.AirSupportSortie":'''public class AirSupportSortie {
    public java.util.UUID owner=java.util.UUID.randomUUID();
    public long shipId=13;
    public boolean rebuildPark,rebuildHold;
    public net.minecraft.world.phys.Vec3 exit,rebuildAt;
}'''
}
with tempfile.TemporaryDirectory() as path:
    tmp=Path(path)
    for key,source in stubs.items():
        package,clazz=key.rsplit(".",1)
        (tmp/(clazz+".java")).write_text("package "+package+";"+source,encoding="utf8")
    (tmp/'MissionChecks.java').write_bytes((here/'MissionChecks.java.txt').read_bytes())
    files=[tac/(name+'.java') for name in "HeliMission HeliRules HeliBody HeliOrder HeliFlight HeliNode HeliRoute HeliTerrain HeliPicture HeliCommand HeliMode TacV".split()]
    files.append(root/'logistics/SupplyBaseEndpoint.java')
    subprocess.run(["javac","-J-Xmx120m","-J-XX:ActiveProcessorCount=1","-proc:none","-encoding","UTF-8","-d",tmp,*files,*tmp.glob("*.java")],check=True)
    subprocess.run(["java","-Xmx64m","-XX:ActiveProcessorCount=1","-ea","-cp",tmp,"com.yourname.radaraddon.ai.tac.MissionChecks"],check=True)
