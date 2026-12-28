"""Compile the real contact filters against small world / IFF fixtures. No Minecraft process."""
from pathlib import Path
import subprocess
import tempfile

SRC = Path(__file__).resolve().parents[3] / "src/main/java/com/yourname/radaraddon"
MOD = "com.yourname.radaraddon."
STUBS = {
    "net.minecraft.world.phys.Vec3": "public class Vec3 {}",
    "net.minecraft.world.phys.AABB": """
public class AABB {
    public double minX=4, maxX=12, minZ=4, maxZ=12, minY=60, maxY=69;
    public double getXsize(){return maxX-minX;}
    public double getZsize(){return maxZ-minZ;}
}""",
    "net.minecraft.core.BlockPos": """
public record BlockPos(int x,int y,int z){
    public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos(8,64,8);}
}""",
    "net.minecraft.world.entity.Entity": "public class Entity {public long launcher=1; public int code; public boolean naval=true;}",
    "net.minecraft.tags.FluidTags": "public class FluidTags {public static final int WATER=1;}",
    "net.minecraft.world.level.levelgen.Heightmap": "public class Heightmap {public enum Types { WORLD_SURFACE }}",
    "net.minecraft.util.Mth": """public class Mth {
    public static int floor(double n){return (int)Math.floor(n);}
    public static double clamp(double n,double a,double b){return Math.max(a,Math.min(n,b));}
}""",
    "net.minecraft.server.level.ServerLevel": """
public class ServerLevel {
    public int getMinBuildHeight(){return -64;}
    public boolean cold, dry, beach, logged;
    boolean water;
    public ServerLevel getChunkSource(){return this;}
    public ServerLevel getChunkNow(int x,int z){return cold?null:this;}
    public int getHeight(Object type,int x,int z){return 62;}
    public ServerLevel getBlockState(net.minecraft.core.BlockPos p){
        water=!dry && (!beach || p.x()>8);return this;
    }
    public ServerLevel getFluidState(){return this;}
    public boolean is(int tag){return tag==1&&water;}
    public boolean blocksMotion(){return logged;}
}""",
    MOD+"IffRegistry": """public class IffRegistry {
    public static int get(ServerLevel l,long id){return id==1||id==2?37:0;}
    public static boolean isFriend(ServerLevel l,long shooter,long id){return shooter==1&&id==2;}
}""",
    MOD+"compat.taov.TaovAllyIff": """public class TaovAllyIff {
    public static boolean isSameTeamOrAlly(ServerLevel l,long shooter,long id){return shooter==1&&id==3;}
    public static boolean isAircraft(ServerLevel l,long id){return id==5;}
}""",
    MOD+"vs2.VsPhysics": """public class VsPhysics {
    public static Object shipAt(ServerLevel l,Object pos){return null;}
    public static long shipId(Object ship){return 0;}
    public static Object shipById(ServerLevel l,long id){return id==6?null:id;}
    public static AABB worldBounds(Object ship){return ship==null?null:new AABB();}
}""",
    MOD+"combat.IncomingMunitionFilter": """public class IncomingMunitionFilter {
    public static long resolveLaunchShip(ServerLevel l,Entity e){return e.launcher;}
    public static int defenderCode(ServerLevel l,long hull,Object origin,int own){return 37;}
}""",
    MOD+"combat.LaunchIdentity": """public class LaunchIdentity {
    public static int stampCode(Entity e){return e.code;}
    public static long hostShip(Entity e){return 0;}
    public static long fromShip(Entity e){return 0;}
    public static MunitionIffFacts facts(ServerLevel l,long id,int c,Entity e){return new MunitionIffFacts();}
}""",
    MOD+"campaign.CampaignKind": "public enum CampaignKind { SHIP }",
    MOD+"campaign.CampaignRuntime": """public class CampaignRuntime {
    public static CampaignRuntime unit(ServerLevel l,long id){return null;}
    public CampaignKind kind;
    public long shipId;
    public boolean alive(){return true;}
    public boolean live(){return true;}
}""",
    MOD+"fleet.FleetRound": """public class FleetRound {
    public int rackKind(){return 1;}
    public static FleetRound of(Entity e){return e.naval?new FleetRound():null;}
}""",
    MOD+"fleet.FleetRackKinds": "public class FleetRackKinds {public static boolean isAntiShip(int rack){return rack==1;}}",
    MOD+"combat.ContactCases": """
public class ContactCases {
    public static void main(String[] args) {
        ServerLevel l=new ServerLevel();
        Entity e=new Entity();
        TargetIff gun=TargetIff.at(l,1,null);
        assert gun.friendly(l,2) && gun.friendly(l,3) && !gun.friendly(l,4);
        assert TargetIff.at(l,0,null).friendly(l,2);
        assert !new TargetIff(0,0).friendly(l,4);
        for(int id:new int[]{1,2,3,5,6}) {
            assert !NavalTargets.allowedArh(l,e,id);
            assert NavalTargets.reject(l,e,id);
        }
        assert NavalTargets.allowedArh(l,e,4);
        assert !NavalTargets.reject(l,e,4);
        l.beach=true; assert !NavalTargets.allowedArh(l,e,4);
        l.beach=false; l.cold=true; assert !NavalTargets.allowedArh(l,e,4);
        l.cold=false; l.logged=true; assert !NavalTargets.allowedArh(l,e,4);
        l.logged=false; l.dry=true; assert NavalTargets.reject(l,e,4);
        e.naval=false; assert NavalTargets.allowedArh(l,e,4);
        assert NavalTargets.allowedArh(l,e,5);
        assert !NavalTargets.allowedArh(l,e,2);
        assert !NavalTargets.allowedArh(l,e,3);
        e.launcher=0; e.code=37; assert !NavalTargets.allowedArh(l,e,2);
        System.out.println("ContactCases OK");
    }
}""",
}

def test_contacts():
    with tempfile.TemporaryDirectory() as temp:
        out = Path(temp)
        files = [SRC / "combat" / (c + ".java") for c in ("TargetIff","NavalTargets","MunitionIffRule","MunitionIffFacts")]
        for cls, body in STUBS.items():
            package, _, name = cls.rpartition(".")
            dst = out / (name + ".java")
            imports = ("import net.minecraft.server.level.ServerLevel; import net.minecraft.world.entity.Entity;"
                       "import net.minecraft.world.phys.AABB;") if cls.startswith(MOD) else ""
            dst.write_text(f"package {package}; {imports}\n{body}\n", encoding="utf-8")
            files.append(dst)
        subprocess.run(["javac","-encoding","UTF-8","-proc:none","-d",out,*files], check=True)
        subprocess.run(["java","-ea","-cp",out,MOD+"combat.ContactCases"], check=True)

if __name__=="__main__":
    test_contacts()
