"""Offline client: real rack selection, device lookup, optical tip math and beam endpoints."""
from pathlib import Path
import os
import subprocess
import tempfile
from test_flight_photo_recognition import classpath, BASE, MOD

REAL = ["client/eo/FlightPhotoWeapons", "client/eo/FlightPhotoBeam", "network/LaserPodRackEntry",
        "eo/WeaponSeekerMode", "eo/OpticalChannel", "EoOptics"]

IMPORTS = """
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.block.*;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
"""

STUBS = {
    "@.MissileFlightProfiles": "public class MissileFlightProfiles { public static final MissileFlightProfiles LMUR_305=new MissileFlightProfiles(); public double maxSpeed(){return 2.8;} }",
    "@.flight.MissileFlightScale": "public enum MissileFlightScale { WORLD_DEFAULT; public double speed(){return 2.5;} }",
    "org.jetbrains.annotations.Nullable": "public @interface Nullable {}",
    "net.minecraft.client.Minecraft": """
public class Minecraft {
    private static final Minecraft mc=new Minecraft();
    public static Minecraft getInstance(){return mc;}
    public Minecraft player=this,level=this;
    public Object seat=new Object();
    public int tickCount,reads;
    public boolean alive=true;
    public Object getVehicle(){return seat;}
    public boolean isAlive(){return alive;}
    public Minecraft getChunkSource(){return this;}
    public Minecraft getChunkNow(int x,int z){reads++;return x==0 && z==0 ? this:null;}
    public final Map<BlockPos,Object> entries=new LinkedHashMap<>();
    public Map<BlockPos,Object> getBlockEntities(){return entries;}
}""",
    "net.minecraft.world.level.block.state.BlockState": """
public record BlockState(Object block) {
    public Object getBlock(){return block;}
    public Direction getValue(Object property){return Direction.SOUTH;}
}""",
    "@.block.LaserTargetingPodBlock": "public class LaserTargetingPodBlock {public static Object FACING;}",
    "@.block.ElectroOpticalPod2Block": "public class ElectroOpticalPod2Block extends LaserTargetingPodBlock {}",
    "@.block.entity.LaserTargetingPodBlockEntity": """
public class LaserTargetingPodBlockEntity {
    public static final double MAX_LASE_RANGE=5000, TIP_OUT=.95, TIP_OUT_EO2_HEAD=1.5, TIP_OUT_EO2_LOOK=.45;
    public UUID id=UUID.randomUUID();
    public BlockPos pos;
    public Object type=new LaserTargetingPodBlock();
    public boolean removed;
    public LaserTargetingPodBlockEntity(int x){pos=new BlockPos(x,0,1);}
    public LaserTargetingPodBlockEntity eo(){return this;}
    public UUID sourceId(){return id;}
    public boolean isRemoved(){return removed;}
    public BlockPos getBlockPos(){return pos;}
    public BlockState getBlockState(){return new BlockState(type);}
    public int getShiftX(){return 8;}
    public int getShiftY(){return 0;}
    public int getShiftZ(){return 0;}
}""",
    "@.vs2.VsPhysics": """
public class VsPhysics {
    public record Carrier(long getId) {}
    public static Carrier clientCarrier(Object player){return new Carrier(seat);}
    public static long seat=3;
    public static Object seatedShip(Object player){return seat;}
    public static long shipId(Object ship){return (long)ship;}
    public static boolean isLiveLevel(Object level){return level!=null;}
    public static Object shipAt(Object w,BlockPos pos){return pos.getX()==12?7L:3L;}
    public static AABB localBounds(Object ship){return new AABB(0,0,0,16,1,16);}
    public static Vec3 pointToWorld(Object ship,Vec3 p,boolean render){return p.add(shipId(ship)==7?200:100,0,0);}
}""",
    "@.vs2.VS2ReflectionHelper": """
public class VS2ReflectionHelper {
    public static Vec3 transformDirectionToWorld(Object ship,Vec3 v){return v;}
}""",
    "@.fleet.FleetLauncherKind": """
public enum FleetLauncherKind { VIKHR_APU6; public final int cells=6; }""",
    "@.LaserPodRackScan": """
public class LaserPodRackScan {
    public static final byte KIND_KH38MT=46,KIND_VIKHR=47,KIND_S25O=51;
    public static boolean isLmurKind(byte k){return k==85 || k==86;}
    public static boolean isLaserSeekerKind(byte k){return k==1 || k==KIND_VIKHR;}
    public static boolean isDualModeBombKind(byte k){return k==4;}
    public static boolean isOpticalSeekerKind(byte k){return k==46 || isLmurKind(k) || k==9 || k==1 || k==4 || k==KIND_VIKHR;}
    public static boolean supportsOpticalMode(byte k,Object mode){return k==9;}
""" + "".join("public static boolean is"+name+"Kind(byte k){return false;}" for name in
               ("PgWeapon", "RadarSeeker", "Rocket", "Cruise", "Glide", "Jdam", "Bomb", "Decoy",
                "DumbBomb", "Ordinance", "LineCharge", "AtgmDual")) + "}",
    "@.client.LaserPodClientController": """
public class LaserPodClientController {
    public static List<LaserPodRackEntry> slots=List.of();
    public static List<LaserPodRackEntry> getRackSlots(){return slots;}
    public static int getSelectedRack(){return 0;}
}""",
    "@.eo.OpticalTargetRef": """
public class OpticalTargetRef {public static boolean finite(Vec3 p){return p!=null && Double.isFinite(p.lengthSqr());}}""",
    "@.eo.net.EoStatePacket": """
public class EoStatePacket {
    public BlockPos pos=BlockPos.ZERO;
    public UUID selectedSource,session=UUID.randomUUID();
    public long tick=42;
    public int seekerMode;
    public Vec3 aim,laserHold;
}""",
    "@.eo.net.EoPosePacket": """
public record EoPosePacket(BlockPos pos, long tick, Vec3 aim, double range, boolean laser) {}""",
    "@.client.eo.RackSeekerTile": """
class RackSeekerTile {
    static boolean shortControl(){return false;}
    static record Pylon(BlockPos pos,boolean loaded,byte count,byte kind){}
    static Pylon active;
    static Pylon selectedPylon(){return active;}
}""",
    "@.client.eo.FlightPhotoSource": "class FlightPhotoSource {static BlockPos turret(Minecraft m){return null;}}",
    "@.bread.entity.Seat2Entity": "public class Seat2Entity {}",
    "@.cannon.client.CannonRadarClient": """public class CannonRadarClient {
        public static CannonRadarClient forShip(long id){return null;} public List<?> cannons(){return List.of();}}""",
    "@.client.eo.EoClientSession": """
class EoClientSession {
    static EoStatePacket data=new EoStatePacket();
    static EoStatePacket state(){return data;}
    static BlockPos position(){return data.pos;}
}""",
    "@.client.eo.FlightPhotoOptics": """
class FlightPhotoOptics {static boolean physicalSight(){return false;} static boolean on=true; static boolean illuminating(){return on;}}""",
    "@.client.eo.BeamCheck": """
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.vs2.VsPhysics;
public class BeamCheck {
    static Minecraft mc=Minecraft.getInstance();
    static EoStatePacket s=EoClientSession.data;
    static void rack(int k){RackSeekerTile.active=new RackSeekerTile.Pylon(BlockPos.ZERO,true,(byte)3,(byte)k);}
    static FlightPhotoBeam read(){return FlightPhotoBeam.current(mc);}
    static void update(){FlightPhotoBeam.tick(mc,s,3,true);}
    public static void main(String[] args){
        LaserPodClientController.slots=List.of(new LaserPodRackEntry(BlockPos.ZERO,true,1,(byte)46));
        assert FlightPhotoWeapons.imageSelected();
        assert FlightPhotoWeapons.ammoText(FlightPhotoWeapons.display()).equals("1");
        for(int n:new int[]{6,5,4,3,2,1,0,1}){
            RackSeekerTile.active=new RackSeekerTile.Pylon(BlockPos.ZERO,n>0,(byte)n,(byte)47);
            assert FlightPhotoWeapons.ammoText(FlightPhotoWeapons.display()).equals(n+"/6");
            assert (FlightPhotoWeapons.selected()!=null)==(n>0);
            assert !FlightPhotoWeapons.imageSelected();
        }
        RackSeekerTile.active=new RackSeekerTile.Pylon(BlockPos.ZERO,false,(byte)0,(byte)46);
        assert FlightPhotoWeapons.display()==null && FlightPhotoWeapons.selected()==null;
        RackSeekerTile.active=new RackSeekerTile.Pylon(new BlockPos(12,0,1),false,(byte)0,(byte)47);
        assert FlightPhotoWeapons.display()==null && FlightPhotoWeapons.selected()==null;
        RackSeekerTile.active=null;
        for(boolean loaded:new boolean[]{false,true}){
            LaserPodClientController.slots=List.of(new LaserPodRackEntry(BlockPos.ZERO,loaded,0,(byte)47));
            assert FlightPhotoWeapons.ammoText(FlightPhotoWeapons.display()).equals("0/6");
            assert FlightPhotoWeapons.selected()==null;
        }
        for(int k:new int[]{46,85,86})for(int mode:new int[]{0,1,2,3,4}){
            rack(k);s.seekerMode=mode;assert FlightPhotoWeapons.imageSelected();
        }
        s.seekerMode=0;
        rack(9);assert FlightPhotoWeapons.imageSelected();
        s.seekerMode=2;assert !FlightPhotoWeapons.imageSelected();
        RackSeekerTile.active=new RackSeekerTile.Pylon(new BlockPos(12,0,1),true,(byte)1,(byte)1);
        assert FlightPhotoWeapons.selected()==null;
        rack(1);assert !FlightPhotoWeapons.imageSelected();
        mc.seat=null;assert FlightPhotoWeapons.selected()==null;
        mc.seat=new Object();
        var wrong=new LaserTargetingPodBlockEntity(1);
        var pod=new LaserTargetingPodBlockEntity(4);
        mc.entries.put(wrong.pos,wrong);mc.entries.put(pod.pos,pod);
        s.selectedSource=pod.id;
        Vec3 aim=new Vec3(105,.5,100);s.aim=aim;
        update();assert read().tip().distanceTo(new Vec3(105,.5,2.45))<1e-5;
        pod.type=new ElectroOpticalPod2Block();
        assert read().tip().distanceTo(new Vec3(105,.5,3.45))<1e-5;
        Vec3 spot=new Vec3(110,.5,80);
        FlightPhotoBeam.observe(new EoPosePacket(wrong.pos,42,spot,80,true),wrong);
        assert read().aim()==aim;
        FlightPhotoBeam.observe(new EoPosePacket(pod.pos,42,spot,80,true),pod);
        assert read().aim()==spot;
        s.laserHold=aim;assert read().aim()==aim;
        s.laserHold=null;s.tick=51;assert read().aim()==aim;
        VsPhysics.seat=5;assert read()==null;VsPhysics.seat=3;
        pod.removed=true;assert read()==null;pod.removed=false;
        FlightPhotoOptics.on=false;assert read()==null;FlightPhotoOptics.on=true;
        rack(4);update();assert read()!=null;
        rack(46);update();assert read()==null;
        rack(1);s.selectedSource=UUID.randomUUID();mc.reads=0;
        for(int i=0;i<10;i++)update();
        assert read()==null && mc.reads==25;
        var extra=new LaserTargetingPodBlockEntity(8);
        extra.id=s.selectedSource;
        mc.entries.put(extra.pos,extra);
        FlightPhotoBeam.observe(new EoPosePacket(extra.pos,51,spot,80,true),extra);
        assert read().aim()==spot;
        FlightPhotoBeam.observe(new EoPosePacket(extra.pos,48,aim,80,true),extra);
        assert read().aim()==spot;
        s.pos=pod.pos;FlightPhotoBeam.tick(mc,s,3,false);assert read()!=null;
        s.aim=new Vec3(0,0,6000);assert read()==null;
        s.aim=aim;s.session=UUID.randomUUID();assert read()==null;
        var child=new LaserTargetingPodBlockEntity(12);mc.entries.put(child.pos,child);
        s.pos=child.pos;s.aim=new Vec3(213,.5,90);
        RackSeekerTile.active=null;LaserPodClientController.slots=List.of();
        FlightPhotoBeam.tick(mc,s,3,false);
        assert read().tip().distanceTo(new Vec3(213,.5,2.45))<1e-5 : "child hull transform without pylon";
        rack(0);FlightPhotoBeam.tick(mc,s,3,false);assert read()!=null : "native emitter with non-optical store";
        VsPhysics.seat=4;assert read()==null;VsPhysics.seat=3;
        child.removed=true;assert read()==null;
        FlightPhotoBeam.clear();assert read()==null;
        System.out.println("PASS pylon, fallback, range, selection, two real tip geometries, lease, pose and scan budget");
    }
}"""
}


def test_beam():
    with tempfile.TemporaryDirectory(prefix="flight-beam-") as folder:
        work = Path(folder)
        for key, body in STUBS.items():
            package, name = key.replace("@", MOD).rsplit(".", 1)
            file = work / package.replace(".", "/") / (name + ".java")
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text("package " + package + ";\n" + IMPORTS + body, encoding="utf8")
        cp = classpath()
        subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-d", work, "-cp", cp,
                        *(BASE / (s + ".java") for s in REAL), *work.rglob("*.java")], check=True)
        subprocess.run(["java", "-ea", "-cp", str(work) + os.pathsep + cp,
                        MOD + ".client.eo.BeamCheck"], check=True)


if __name__ == "__main__":
    test_beam()
