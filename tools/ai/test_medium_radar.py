"""JDK 17 unit probe for the native radar rounds. No MC bootstrap or world.
Compile unmodified tables and dispatch code, plus the exact projectile type,
burnout and seeker-query methods. MC registries, NBT and Fleet are boundaries.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
SOURCES = (
    'guidance/aam/AamKind', 'guidance/aam/MediumAamSource', 'guidance/aam/AamProfile',
    'guidance/SeekerArchetype', 'guidance/AgmFamily', 'guidance/ir/IrSeekerSpec',
    'MissileFlightProfiles', 'MissileFlightProfile', 'flight/FlightAeroCoeff',
    'combat/CombatRangeConfig', 'fleet/FleetRackKinds', 'sensor/RadarQuery',
    'sensor/RadarQueryMode', 'sensor/AirframeGraph', 'sensor/RadarDetectionTrace',
    'ai/acm/AcmKinds', 'ai/acm/AcmSpecs', 'ai/acm/AcmMissileSpec',
)


def block(file, signature):
    source = (J / (file + '.java')).read_text(encoding='utf8')
    start = source.index(signature)
    depth = 0
    for pos in range(source.index('{', start), len(source)):
        depth += (source[pos] == '{') - (source[pos] == '}')
        if depth == 0:
            return source[start:pos + 1]
    raise ValueError(signature)


STUBS = {
    'bread.entity.Lmur305TvguidedtansheEntity':
        'public class Lmur305TvguidedtansheEntity extends net.minecraft.world.entity.Entity {}',
    'net.minecraft.world.entity.Entity': '''public class Entity {
        private final java.util.Map<String,String> tags = new java.util.HashMap<>();
        public Entity getPersistentData(){return this;}
        public boolean getBoolean(String key){return false;}
        public String getString(String key){return tags.getOrDefault(key,"");}
        public void putString(String key,String value){tags.put(key,value);}
        public void remove(String key){tags.remove(key);}
    }''',
    'org.jetbrains.annotations.Nullable': 'public @interface Nullable {}',
    'sensor.SensorBody': 'public class SensorBody {}',
    'LaserPodRackScan': 'public class LaserPodRackScan { public static String zhName(byte k,int n){return "";} }',
    'ordnance.OrdinanceKind': 'public enum OrdinanceKind {GUIDE_SARH, GUIDE_ARH, GUIDE_LASER}',
    'fleet.FleetCruisemissileEntity': '''public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity {
        public FleetRound round(){return new FleetRound();}
    }''',
    'fleet.FleetRound': '''public class FleetRound {
        public double range;
        public boolean airToAir(){return true;}
        public boolean sam(){return false;}
        public static FleetRound of(net.minecraft.world.entity.Entity e){return null;}
        public com.yourname.radaraddon.MissileFlightProfile profile(){throw new AssertionError("unexpected fleet");}
    }''',
}

PROBE = """package com.yourname.radaraddon;
import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.guidance.SeekerArchetype;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.ai.acm.*;
import net.minecraft.world.entity.Entity;
import static com.yourname.radaraddon.guidance.aam.AamKind.*;

class MianbaosModernwarfareModEntities {
    static final Object SEMI = new Object();
    static final java.util.function.Supplier<Object> MEDIUM_RADAR_A = () -> AamKind.ARH_FOX3_MED;
    static final java.util.function.Supplier<Object> MEDIUM_RADAR_D = () -> AamKind.ARH_FOX3_MED_2;
}
class Missile2tansheEntity extends Entity implements MediumAamSource {
    final Object type;
    Missile2tansheEntity(Object t){type=t;}
    Object getType(){return type;}
    __TYPE__
}
class Farmissile1tansheEntity extends Entity {}
class Groundmissile2tansheEntity extends Entity {}
class Groundmissile3tansheEntity extends Entity {}
class Closemissile2tansheEntity extends Entity {}
class VlsFlight {static double maxFly(Entity e){throw new AssertionError("unexpected VLS");}}

public class MediumRadarProbe {
    static int checks;
    static void check(boolean ok, String message) { checks++; if(!ok) throw new AssertionError(message); }
    static void equal(double a,double b,String key){check(Math.abs(a-b)<1e-6,key+" expected "+b+" got "+a);}
    static String typeName(Entity e){return e.getClass().getName();}
    __ENVELOPE__
    static RadarQuery receiver(Entity missile) {
        RadarQuery q = new RadarQuery();
        q.mode = RadarQueryMode.PITBULL;
        __RF__
        return q.copy();
    }
    static void verify(Entity e,AamKind expected,String path,int rack,SeekerArchetype label,
            double cone,double rail,double lock,double pit,double notch,double ecm,boolean illumination,
            double gimbal,double slew,int hold,int lost,double warhead,double turn,double maxSpeed,double thrust,
            int boost,int burn,double mid,double terminal,double induced,double loss,double range) {
        check(fromEntity(e)==expected,path+" fromEntity");
        check(expected.isRadar() && expected.isArh()!=illumination,path+" radar mode");
        check(SeekerArchetype.ofAam(expected)==label && SeekerArchetype.ofRack((byte)rack)==label,path+" label");
        var a = AamProfile.of(fromEntity(e));
        check(a.kind()==expected && a.requiresIllumination()==illumination,path+" illumination");
        equal(a.seekerHalfConeDeg(),cone,path+" cone"); equal(a.railHalfConeDeg(),rail,path+" rail");
        equal(a.seekerRange(),lock,path+" lock"); equal(a.pitbullRange(),pit,path+" pitbull");
        equal(a.notchLoseChance(),notch,path+" notch"); equal(a.ecmLoseChance(),ecm,path+" ECM");
        equal(a.gimbalLimitDeg(),gimbal,path+" gimbal"); equal(a.gimbalSlewDeg(),slew,path+" slew");
        equal(a.memoryHoldTicks(),hold,path+" hold"); equal(a.memoryLostTicks(),lost,path+" lost");
        equal(a.warheadScale(),warhead,path+" warhead");
        if (rack==83 || rack==87) {
            check(!a.mediumSeekerReady(pit+1,true,false), path+" no early switch");
            check(!a.mediumSeekerReady(pit-1,false,false), path+" delayed salvo");
            check(a.mediumSeekerReady(pit,true,false), path+" activation boundary");
            check(a.mediumSeekerReady(pit+1,true,true), path+" retained after activation");
        } else check(!a.mediumActive(), path+" original activation rule");
        var p = MissileFlightProfiles.forEntity(e);
        check(p.equals(MissileFlightProfiles.forClass(path)),path+" preview");
        equal(p.maxTurnDegPerTick(),turn,path+" turn"); equal(p.maxSpeed(),maxSpeed,path+" speed");
        equal(p.thrustPerTick(),thrust,path+" thrust"); equal(p.boostTicks(),boost,path+" boost");
        equal(p.burnTicks(),burn,path+" burn"); equal(p.structGMid(),mid,path+" gMid");
        equal(p.structGTerminal(),terminal,path+" gTerminal"); equal(p.inducedCoeff(),induced,path+" induced");
        equal(p.turnEnergyLoss(),loss,path+" turnLoss"); equal(p.dragCoeff(),thrust/maxSpeed/maxSpeed,path+" drag");
        equal(p.thrustAt(burn),0,path+" exhaustion"); equal(envelope(e),range,path+" fly");
        int ai=AcmSpecs.ofAam(expected);
        check(ai!=AcmKinds.NONE && AcmKinds.ofRack(rack)==ai && AcmKinds.radar(ai),path+" AI rack");
        var spec=AcmSpecs.all()[ai];
        equal(spec.maxSpeed,maxSpeed,path+" AI speed"); equal(spec.maxFly,range,path+" AI fly");
        equal(spec.pitbullRange,pit,path+" AI pitbull");
        var q=receiver(e);
        equal(q.seekerNoise(1),ecm/.07,path+" noise");
        equal(q.seekerMti(.5),.5/(.5+.5*notch/.12),path+" notch scaling");
        equal(q.seekerMti(1),1,path+" clear"); equal(q.seekerMti(0),0,path+" null");
        q.mode=RadarQueryMode.STT;
        equal(q.seekerNoise(1),1,path+" platform unchanged"); equal(q.seekerMti(.4),.4,path+" STT unchanged");
        System.out.println("PASS "+path+" "+expected+" rack="+rack+" pitbull="+pit+" range="+range);
    }
    public static void main(String[] args) {
        var semi = new Missile2tansheEntity(MianbaosModernwarfareModEntities.SEMI);
        var a = new Missile2tansheEntity(MianbaosModernwarfareModEntities.MEDIUM_RADAR_A.get());
        var d = new Missile2tansheEntity(MianbaosModernwarfareModEntities.MEDIUM_RADAR_D.get());
        verify(semi,SARH_FOX1,"medium_missile",20,SeekerArchetype.SARH_MID,
            18,62,5000,0,.12,.07,true,32,5.5,10,20,1.45,6.8,6,.10,45,420,260,330,.0024,.120,5000);
        verify(a,ARH_FOX3_MED,"medium_radar_a",83,SeekerArchetype.ARH_MID,
            18,62,5000,2600,.11,.06,false,35,6,12,24,1.15,7.5,7.2,.12,45,460,250,315,.0023,.115,5200);
        verify(d,ARH_FOX3_MED_2,"medium_radar_d_missile",87,SeekerArchetype.ARH_MID_2,
            22,68,7000,3600,.07,.035,false,42,7.5,16,32,1.25,9,8.2,.15,55,620,300,380,.0019,.100,7200);
        verify(new Farmissile1tansheEntity(),ARH_FOX3_FAR,"farmissile_1tanshe",14,SeekerArchetype.ARH_FAR,
            16,58,8000,5000,.10,.05,false,30,5,14,26,1.25,6.5,8,.18,50,900,250,320,.0015,.100,8000);
        check(ARH_FOX3_FAR.ordinal()==6,"legacy ordinal");
        check(fromEntity(null)==NONE && fromEntity(new Closemissile2tansheEntity())==IR_FOX2,"null and IR");
        check(fromEntity(new Groundmissile3tansheEntity())==VLS_SAM,"VLS SAM");
        var vls=new Groundmissile2tansheEntity(); ARH_FOX3_MED.tag(vls);
        check(fromEntity(vls)==NONE && vls.getString(NBT_KIND).isEmpty(),"VLS must not inherit radar tag");
        for(AamKind kind:new AamKind[]{ARH_FOX3_MED,ARH_FOX3_MED_2}){
            var generic=new Entity(); kind.tag(generic);
            check(fromEntity(generic)==kind,"persisted tag "+kind);
        }
        SARH_FOX1.tag(a); SARH_FOX1.tag(d);
        check(fromEntity(a)==ARH_FOX3_MED && fromEntity(d)==ARH_FOX3_MED_2,"stale SARH tag");
        check(MissileFlightProfiles.forClass("radaraddon:medium_radar_d").equals(MissileFlightProfiles.forEntity(d)),"D item id");
        check(AamProfile.of(fromEntity(a))!=AamProfile.of(fromEntity(d)),"different profiles");
        check(AcmKinds.ofRack(85)==0 && AcmKinds.ofRack(86)==0,"reserved rack neighbours");
        System.out.println("PASS "+checks+" medium radar checks");
    }
}
"""


def main():
    code = PROBE.replace('__TYPE__', block('bread/entity/Missile2tansheEntity', 'public AamKind mediumKind()'))
    code = code.replace('__ENVELOPE__', block('munition/MissileBurnout', 'public static double envelope(Entity e)'))
    code = code.replace('__RF__', block('radar/SensorScanOps', 'if (missile instanceof com.yourname.radaraddon.guidance.aam.MediumAamSource'))
    with tempfile.TemporaryDirectory(prefix='medium-radar-') as temp:
        output = Path(temp)
        files = [J / (name + '.java') for name in SOURCES]
        for name, body in STUBS.items():
            package, _, simple = name.rpartition('.')
            if not package.startswith(('net.', 'org.')):
                package = 'com.yourname.radaraddon' + ('.' + package if package else '')
            file = output / (simple + '.java')
            file.write_text(f'package {package};\n{body}\n', encoding='utf8')
            files.append(file)
        probe = output / 'MediumRadarProbe.java'
        probe.write_text(code, encoding='utf8')
        subprocess.run(['javac', '-encoding', 'UTF-8', '-d', temp, *map(str, files), str(probe)], check=True)
        subprocess.run(['java', '-cp', temp, 'com.yourname.radaraddon.MediumRadarProbe'], check=True)


if __name__ == '__main__':
    main()
