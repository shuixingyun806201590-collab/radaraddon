"""Independent numeric checks for the production game coverage/displacement class."""
from pathlib import Path
import subprocess
import tempfile
from fixtures.heli_ircm_effect_guidance import STUBS

PATH = 'src/main/java/com/yourname/radaraddon/heliircm/HeliIrcmMath.java'
HARNESS = r'''import com.yourname.radaraddon.heliircm.HeliIrcmMath;import net.minecraft.world.phys.Vec3;import java.util.UUID;
public class IrcmMathChecks {static int count;static void ok(boolean b,String why){count++;if(!b)throw new AssertionError(why);}static Vec3 v(double x,double y,double z){return new Vec3(x,y,z);}
public static void main(String[] args){Vec3 p=v(1000000,-20,3000000);ok(HeliIrcmMath.RANGE==300,"300 block configured world range");ok(HeliIrcmMath.OFFSET==48,"48 block game offset");
for(double y:new double[]{-100,-1,-1e-8,0,1e-8,1,100})ok(HeliIrcmMath.covers(0,p,p.add(123,y,456),null)==(y<=0),"pod lower hemisphere y="+y);
double slope=Math.tan(Math.toRadians(40));for(Vec3 out:new Vec3[]{v(1,0,0),v(-1,0,0),v(0,0,1),v(0,0,-1),v(100,0,0)}){
Vec3 n=out.normalize(),side=v(-n.z,0,n.x);for(double y:new double[]{-slope-1e-8,-slope,0,slope,slope+1e-8})ok(HeliIrcmMath.covers(1,Vec3.ZERO,n.add(0,y,0),out)==(Math.abs(y)<=slope),"wing elevation boundary "+y);
ok(!HeliIrcmMath.covers(1,Vec3.ZERO,n.scale(-1),out),"wing inward excluded");ok(HeliIrcmMath.covers(1,Vec3.ZERO,side,out),"wing azimuth boundary included");ok(!HeliIrcmMath.covers(1,Vec3.ZERO,side.subtract(n.scale(1e-8)),out),"wing just inward excluded");}
ok(!HeliIrcmMath.covers(1,Vec3.ZERO,v(0,1,0),v(1,0,0)),"up blind zone");ok(!HeliIrcmMath.covers(1,Vec3.ZERO,v(0,-1,0),v(1,0,0)),"down blind zone");
ok(!HeliIrcmMath.covers(9,Vec3.ZERO,v(1,0,0),v(1,0,0)),"unknown device kind");ok(!HeliIrcmMath.covers(1,Vec3.ZERO,v(1,0,0),Vec3.ZERO),"zero outward");
for(Vec3 bad:new Vec3[]{null,v(Double.NaN,0,0),v(0,Double.POSITIVE_INFINITY,0),v(0,0,Double.NEGATIVE_INFINITY)}){
ok(!HeliIrcmMath.covers(0,bad,p,null),"invalid pod position");ok(!HeliIrcmMath.covers(0,p,bad,null),"invalid object position");ok(!HeliIrcmMath.covers(1,p,p,bad),"invalid outward");}
UUID even=new UUID(0,2),odd=new UUID(0,3);java.util.Random random=new java.util.Random(41105);
for(int i=0;i<500;i++){Vec3 pos=v(random.nextDouble()*1000,random.nextDouble()*1000,random.nextDouble()*1000),aim=v(random.nextDouble()*1000,random.nextDouble()*1000,random.nextDouble()*1000);Vec3 a=HeliIrcmMath.offsetAim(even,pos,aim),b=HeliIrcmMath.offsetAim(odd,pos,aim),d=a.subtract(aim),los=aim.subtract(pos);
ok(Math.abs(d.length()-48)<1e-9,"exact game displacement");ok(Math.abs(d.dot(los))<1e-8,"offset perpendicular to sightline");ok(d.y==0,"horizontal offset");ok(a.equals(HeliIrcmMath.offsetAim(even,pos,aim)),"same UUID repeat stable");ok(a.add(b).distanceTo(aim.scale(2))<1e-9,"opposite UUID side without stacking");}
Vec3 aim=v(2,3,4);ok(HeliIrcmMath.offsetAim(null,Vec3.ZERO,aim)==aim,"null UUID no invented direction");ok(HeliIrcmMath.offsetAim(even,aim,aim)==aim,"zero line of sight retains object");
ok(HeliIrcmMath.offsetAim(even,v(2,-10,4),aim).equals(aim.add(48,0,0)),"vertical sightline finite fallback");
for(Vec3 bad:new Vec3[]{null,v(Double.NaN,0,0),v(0,Double.POSITIVE_INFINITY,0)}){ok(HeliIrcmMath.offsetAim(even,bad,aim)==aim,"invalid source no bias");ok(HeliIrcmMath.offsetAim(even,Vec3.ZERO,bad)==bad,"invalid aim returned unchanged");}
System.out.println("PASS "+count+" actual coverage/offset assertions");}}
'''


def run(root, java, javac, source_overrides=None):
    root, overrides = Path(root), source_overrides or {}
    with tempfile.TemporaryDirectory(prefix='heli-ircm-math-') as folder:
        temp = Path(folder)
        sources = {
            'net/minecraft/world/phys/Vec3.java': STUBS['net/minecraft/world/phys/Vec3.java'],
            'com/yourname/radaraddon/heliircm/HeliIrcmMath.java': overrides.get(PATH, (root / PATH).read_text(encoding='utf-8')),
            'IrcmMathChecks.java': HARNESS,
        }
        for relative, source in sources.items():
            path = temp / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding='utf-8')
        result = subprocess.run([javac, '-d', str(temp / 'out'), *map(str, temp.rglob('*.java'))], capture_output=True, text=True)
        if result.returncode:
            raise RuntimeError('MATH_COMPILE\n' + result.stderr)
        result = subprocess.run([java, '-cp', str(temp / 'out'), 'IrcmMathChecks'], capture_output=True, text=True)
        if result.returncode:
            raise AssertionError('MATH_BEHAVIOR\n' + result.stdout + result.stderr)
        return {'output': result.stdout.strip()}
