"""Exercise the production helicopter sensor branch against moving OBBs and a clipped scene."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
root=Path(__file__).resolve().parents[3]
src=root/"src/main/java/com/yourname/radaraddon"
def code(file):return (src/file).read_text(encoding='utf8')
v=code("eo/OpticalVisibilityService.java")
v=v[v.index('        // A helicopter round'):v.index('        Vec3 point = OpticalTargets.position(level, target);')]
assert 'HeliFarSight.velocity(far)' in code('ai/tac/HeliContacts.java')
assert 'HeliFarSight.acquire(' in code('ai/tac/HeliWeapons.java')
far=code('farshell/FarTargets.java')
# Exercise the production nearest OBB code without loading Forge.
pick=far[far.index('    public static long pick'):far.index('    public static boolean hit')]
with TemporaryDirectory() as folder:
    tmp=Path(folder)
    def add(name,text):(tmp/(name+'.java')).write_text(text,encoding='utf8')
    add("Vec3",'''package net.minecraft.world.phys;
public class Vec3 {
    public final double x,y,z;
    public Vec3(double a,double b,double c){x=a;y=b;z=c;}
    public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
    public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
    public double distanceToSqr(Vec3 a){return (x-a.x)*(x-a.x)+(y-a.y)*(y-a.y)+(z-a.z)*(z-a.z);}
    public Vec3 lerp(Vec3 b,double t){return add((b.x-x)*t,(b.y-y)*t,(b.z-z)*t);}
}''')
    add('ServerLevel','''package net.minecraft.server.level;
public class ServerLevel { public ServerLevel dimension(){return this;} public String location(){return "test";} }''')
    add('CampaignRuntime','''package com.yourname.radaraddon.campaign;
public class CampaignRuntime {
    public long contact=13,shipId=0;
    public int faction=1;
    public boolean awaitingLift;
    public static CampaignRuntime unit=new CampaignRuntime();
    public static CampaignRuntime unit(Object l,long id){return unit;}
    public boolean alive(){return true;}
    public enum Kind{T72}
    public Kind kind=Kind.T72;
}''')
    add('FarTargets','''package com.yourname.radaraddon.farshell;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public class FarTargets {
    public static final Map<Long,FarContact> map=new LinkedHashMap<>();
    public static FarContact get(ServerLevel l,long id){return map.get(id);}
    public static Collection<FarContact> all(ServerLevel l){return map.values();}
''' +pick.replace('Level l','ServerLevel l')+'}')
    add('SensorTest','''package com.yourname.radaraddon.eo;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.farshell.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
enum OpticalTargetKind { WORLD_POINT }
enum OpticalChannel { LASER,TV,THERMAL }
enum OpticalVisibility { BLOCKED, UNKNOWN, CLEAR; boolean clear(){return this==CLEAR;} }
record OpticalTargetRef(String dimension, OpticalTargetKind kind,long shipId,Object entityId,Vec3 point){
    static boolean finite(Vec3 p){return p!=null && Double.isFinite(p.x+p.y+p.z);}
}
record OpticalObservation(OpticalTargetRef target,Vec3 position,Vec3 velocity,long tick,OpticalChannel channel,double quality,OpticalVisibility visibility){}
record Ray(Vec3 point,OpticalVisibility visibility,double transmission){}
class OpticalVisibilityService {
    static double MAX_RANGE=2000;
    static double stop=2000;
    static double smoke=1;
    static Ray scene(ServerLevel l,Vec3 from,Vec3 to,Object ch,long skip){
        return new Ray(stop<to.z?from.lerp(to,stop/to.z):to,OpticalVisibility.UNKNOWN,smoke);
    }
    static OpticalObservation failed(Object a,Object b,Object c,Object d,Object e,Object f){
        return new OpticalObservation(null,null,null,0,null,0,OpticalVisibility.BLOCKED);
    }
    static OpticalObservation measured(Object level,Vec3 origin,OpticalTargetRef ref,Vec3 p,OpticalChannel c,double tr,Object s){
        return new OpticalObservation(ref,p,null,1,c,tr,tr>.1?OpticalVisibility.CLEAR:OpticalVisibility.BLOCKED);
    }
    static OpticalObservation observe(ServerLevel level,Vec3 origin,OpticalTargetRef target,OpticalChannel channel,long skipShipId){
        Object spec=null;
''' +v+'''
        return null; // ordinary point never enters the privileged branch
    }
}
public class SensorTest {
    public static void main(String[] args){
        var l=new ServerLevel();var origin=new Vec3(0,0,0);
        var q=new Quaternionf();var vel=new Vec3(.25,0,-.5);
        var a=new FarContact(13,"T72",1,new Vec3(0,0,500),q,vel,4,3,6,1);
        var b=new FarContact(15,"T72",1,new Vec3(0,0,305),q,vel,15,4,5,1);
        for(var c:OpticalChannel.values()){
            a.move(new Vec3(0,0,500),q,vel,1);
            FarTargets.map.put(13L,a);
            OpticalVisibilityService.smoke=1;
            OpticalVisibilityService.stop=2000;
            var o=HeliFarSight.acquire(l,origin,a,c,22);
            assert o.velocity().x==5 && o.velocity().z==-10 && Math.abs(o.position().z-494)<.001;
            var ref=o.target();
            assert ref.shipId()==13 && o.channel()==c;
            a.move(new Vec3(5,0,490),q,vel,2);
            var moved=OpticalVisibilityService.observe(l,origin,ref,c,22);
            assert moved.position().x>4 && moved.position().z<485;
            FarTargets.map.put(15L,b);
            assert !OpticalVisibilityService.observe(l,origin,ref,c,22).visibility().clear();
            FarTargets.map.remove(15L);
            OpticalVisibilityService.stop=483;
            assert !OpticalVisibilityService.observe(l,origin,ref,c,22).visibility().clear();
            OpticalVisibilityService.stop=486;
            assert OpticalVisibilityService.observe(l,origin,ref,c,22).visibility().clear();
            OpticalVisibilityService.smoke=0;
            assert !OpticalVisibilityService.observe(l,origin,ref,c,22).visibility().clear();
            OpticalVisibilityService.smoke=1;
            CampaignRuntime.unit.faction=0;
            assert !OpticalVisibilityService.observe(l,origin,ref,c,22).visibility().clear();
            CampaignRuntime.unit.faction=1;
            assert OpticalVisibilityService.observe(l,origin,new OpticalTargetRef("test",OpticalTargetKind.WORLD_POINT,0,null,a.center),c,22)==null;
            FarTargets.map.clear();
            assert !OpticalVisibilityService.observe(l,origin,ref,c,22).visibility().clear();
            System.out.println("PASS "+c+" moving OBB, velocity, nearer contact, terrain, boundary, smoke, faction, id, removal");
        }
    }
}''')
    cp=(root/"build/director.cp").read_text(encoding="utf-8-sig")
    joml=next(p for p in cp.strip().split(';') if Path(p).name.startswith('joml-1.'))
    subprocess.run(['javac','-J-Xmx128m','-J-XX:ActiveProcessorCount=1','-proc:none','-encoding','UTF-8','-cp',joml,'-d',tmp,*tmp.glob("*.java"),src/'farshell/FarContact.java',src/'eo/HeliFarSight.java'],check=True)
    subprocess.run(['java','-Xmx64m','-XX:ActiveProcessorCount=1','-ea','-cp',str(tmp)+';'+joml,'com.yourname.radaraddon.eo.SensorTest'],check=True)
