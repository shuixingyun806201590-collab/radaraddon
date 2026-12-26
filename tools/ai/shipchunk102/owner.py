"""Exercise the real spawn/ownership method bodies against changing slot identities."""
import re
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess

root = Path(__file__).resolve().parents[3]
src = root / "src/main/java/com/yourname/radaraddon"
mixin = (src / "mixin/taov/MixinAIPoolOwnership.java").read_text("utf8")
ground = (src / "ai/ground/body/GroundTaovSpawn.java").read_text("utf8")
body = mixin[mixin.index("@Unique private static long"):mixin.rindex("}")]
body = re.sub(r"@Inject\(method.*?require = 0\)", "", body, flags=re.S).replace("@Unique", "")
body = body.replace("org.valkyrienskies.core.api.ships.ServerShip", "ServerShip")
body = body.replace('org.slf4j.LoggerFactory.getLogger("radaraddon")', "LOGGER")
ground = ground[ground.index("private static AISpawnResult spawnHere"):ground.rindex("}")]
ground = ground.replace("com.yourname.radaraddon.RadarAddonMod.LOGGER", "LOGGER")
ground = ground.replace("com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies", "ValkyrienSkies").replace("net.minecraft.core.BlockPos", "BlockPos")
fixture = r"""
import java.util.*;
public final class OwnerCheck {
    static final class Log {void warn(Object... a){} void error(Object... a){}}
    static final Log LOGGER = new Log();
    static class ServerLevel {}
    static ServerLevel local = new ServerLevel(), away = new ServerLevel();
    static class Vector3dc {}
    static class Vector3d extends Vector3dc {Vector3d(double... xyz){}}
    static class Quaterniondc {}
    static class Quaterniond extends Quaterniondc {}
    static class Vec3 {double x,y,z;}
    static class AIVehicleBlackboard {}
    static class SchematicKey {}
    record BlockPos(long key){ BlockPos immutable(){return this;} }
    record WorldBlockPos(BlockPos pos) {static WorldBlockPos of(ServerLevel l, BlockPos p){return new WorldBlockPos(p);}}
    static class Data { BlockPos center; Data(long id){center=new BlockPos(id);}}
    public static class ServerShip {
        long id; boolean bounds=true;
        public Object getShipAABB(){return bounds ? this : null;}
        long getId(){return id;}
        ServerShip(long id){this.id=id;}
    }
    static class AISpawnResult {
        enum Status {SUCCESS,FAIL}
        static final AISpawnResult NOT_AVAILABLE = new AISpawnResult(-1);
        long id; Status status;
        AISpawnResult(long id){this.id=id;status=id>0 ? Status.SUCCESS : Status.FAIL;}
    }
    static class ValkyrienSkies {
        static ServerShip getShipManagingBlock(ServerLevel l, BlockPos p){return AIServer.MANAGER.owners.get(p.key());}
    }
    static class TaovAISpawningUtils {static Object AI_INFO=new Object();}
    static class AIBlockNetwork {
        static ServerShip target;
        static AIBlockNetwork getOrCreate(ServerShip ship){target=ship;return new AIBlockNetwork();}
        AIBlockNetwork getAttachedData(){return this;}
        void set(Object key,Object value){assert key==TaovAISpawningUtils.AI_INFO;}
    }
    static class CallbackInfoReturnable<T> { T value; void setReturnValue(T v){value=v;} }
    static class AIServer {static AIPool MANAGER;}
    static class AIPool extends Hooks {
        Map<Long,ServerShip> ships=new HashMap<>(),owners=new HashMap<>(),at=new HashMap<>();
        Map<Long,Data> data=new HashMap<>();
        Set<Long> slots=new LinkedHashSet<>();
        int writes; boolean swap;
        void add(long id){ServerShip ship=new ServerShip(id);ships.put(id,ship);owners.put(id,ship);at.put(id,ship);data.put(id,new Data(id));slots.add(id);}
        List<Long> listAvailableAI(){return List.copyOf(slots);}
        Optional<ServerShip> getShipAt(WorldBlockPos p){return Optional.ofNullable(at.get(p.pos.key()));}
        Optional<ServerLevel> getLevelOf(long id){return Optional.of(id==9?away:local);}
        Optional<Data> getDataOf(long id){return Optional.ofNullable(data.get(id));}
        Optional<ServerShip> getShipOf(long id){return Optional.ofNullable(ships.get(id));}
        boolean isAI(long id){return ships.containsKey(id);}
        boolean isInPool(long id){return slots.contains(id);}
        AISpawnResult spawn(long id,SchematicKey k,Vector3dc p,Quaterniondc q,Vector3dc v,Vector3dc w){
            var callback=new CallbackInfoReturnable<AISpawnResult>();
            ((Hooks)this).radarOwner$validate(id,k,p,q,v,w,callback);
            if(callback.value!=null)return callback.value;
            writes++; slots.remove(id);
            if(swap)owners.put(id,new ServerShip(id+10));
            return new AISpawnResult(id);
        }
    }
    static class Hooks {
""" + body + ground + """
    }
    public static void main(String[] args) {
        var pool=AIServer.MANAGER=new AIPool();
        var c=new CallbackInfoReturnable<AISpawnResult>();
        Hooks hooks=pool;
        hooks.radarOwner$choose(null,null,null,null,null,c);
        assert c.value==null;
        for(long id=1;id<=5;id++)pool.add(id);
        pool.data.remove(1L);
        pool.at.put(2L,pool.ships.get(3L));
        pool.owners.put(3L,pool.ships.get(4L));
        pool.at.get(4L).bounds=false;
        pool.at.remove(5L);
        hooks.radarOwner$choose(null,null,null,null,null,c);
        assert c.value==AISpawnResult.NOT_AVAILABLE && pool.writes==0;
        assert pool.spawn(2,null,null,null,null,null)==AISpawnResult.NOT_AVAILABLE;
        pool.add(6);
        hooks.radarOwner$choose(null,null,null,null,null,c);
        assert c.value.id==6 && pool.writes==1 && pool.slots.size()==5;
        pool.add(9);pool.add(7);
        assert Hooks.spawnHere(local,null,new Vec3(),new AIVehicleBlackboard()).id==7;
        assert AIBlockNetwork.target.id==7 && pool.slots.contains(9L) && pool.writes==2;
        pool.add(8);pool.swap=true;
        assert Hooks.spawnHere(local,null,new Vec3(),new AIVehicleBlackboard())==AISpawnResult.NOT_AVAILABLE;
        assert AIBlockNetwork.target.id==7 && pool.writes==3;
        System.out.println("PASS empty pool, missing data, null bounds, two owner conflicts, explicit ID, fallback, dimension and changed identity");
    }
}
"""
with TemporaryDirectory() as tmp:
    source = Path(tmp) / 'OwnerCheck.java'
    source.write_text(fixture, encoding='utf8')
    subprocess.run(['javac','-proc:none','--release','17','-encoding','UTF-8',str(source)],check=True)
    subprocess.run(['java','-ea','-Xmx64m','-cp',tmp,'OwnerCheck'],check=True)
