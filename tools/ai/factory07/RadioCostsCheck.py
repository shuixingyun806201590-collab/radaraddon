"""JDK 17 isolated economics checks. Replace Minecraft, currency and entity spawning,
but exercise the production catalogue, job, reserve/cancel/tick, and client poll.
Pass a scratch directory as the only argument. Does not launch the game.
"""
from pathlib import Path
import re
import subprocess
import sys
import tempfile

src = Path(__file__).resolve().parents[3] / "src/main/java/com/yourname/radaraddon"


def source(name):
    return (src / (name + ".java")).read_text(encoding="utf-8")


def unit(name):
    body = re.sub(r"(?m)^(package |import ).*\n", "", source(name))
    return (body.replace("public final class", "final class")
            .replace("public record", "record").replace("@Nullable", "")
            .replace("net.minecraft.world.entity.EntityType", "EntityType"))


def method(code, signature):
    start = code.index(signature)
    return code[start:code.index("\n    }", start) + 6]


catalog = unit("radionet/MiluStrikeCatalog")
catalog = re.sub(r"MianbaosModernwarfareModEntities\.\w+|MiluStrikeCannon::cbcHe|"
                 r"com\.yourname\.radaraddon\.RadarAddonMod\.NAVAL_HE_SHELL_ENTITY", "() -> null", catalog)
ops = unit("radionet/MiluStrikeOps")
snapshot = unit("network/RadioStockSnapshot")
snapshot = snapshot.replace(method(snapshot, "    static void handle("), "")
test = """
import java.util.*;
import java.util.function.Supplier;
import java.lang.ref.WeakReference;
class Harness{public static void main(String[] a){PriceChecks.main(a);}}
class EntityType<T>{}
class Level{}
class ResourceKey<T>{}
class Vec3{static Vec3 ZERO = new Vec3();}
class BlockPos{static BlockPos ZERO = new BlockPos();BlockPos immutable(){return this;}}
class ServerLevel extends Level{
    ServerPlayer owner;
    ServerLevel getServer(){return this;}
    ServerLevel getPlayerList(){return this;}
    ServerPlayer getPlayer(UUID id){return owner;}
    Random getRandom(){return new Random(1);}
    long getGameTime(){return 0;}
    ResourceKey<Level> dimension(){return null;}
}
class ServerPlayer{
    UUID id=UUID.randomUUID();
    UUID getUUID(){return id;}
    ServerLevel sl=new ServerLevel();
    int balance;
    ServerPlayer(){sl.owner=this;}
    Level level(){return sl;}
    Vec3 position(){return Vec3.ZERO;}
    ServerPlayer getInventory(){return this;}
}
class RadioStationSnap{int iff=1;BlockPos pos=new BlockPos();}
class RadioNetOps{
    static RadioStationSnap findNear(ServerPlayer p){return new RadioStationSnap();}
    static boolean nearRadio(ServerPlayer p,BlockPos b){return true;}
}
class RadioNetIndex{static RadioStationSnap get(ServerLevel l,BlockPos b){return new RadioStationSnap();}}
class Mth{static int clamp(int n,int lo,int hi){return Math.min(hi,Math.max(lo,n));}}
class MiluStrikePacket{BlockPos radio;byte kind,ammo,volleys,scatter;boolean grief;}
class VS2ReflectionHelper{static boolean isLiveMinecraftLevel(ServerLevel l){return true;}}
class RadioServerConfig{static boolean miluAllowGrief(){return false;}}
class MiluHoldSnapPacket{static int HOLD=1,IDLE=0;}
class ChequeCurrency{
    static boolean itemsPresent(){return true;}
    static int balanceInInventory(ServerPlayer p){return p.balance;}
    static boolean tryTake(ServerPlayer p,int n){
        if(n<=0)throw new AssertionError("Nonpositive debit");
        if(p.balance<n)return false;
        p.balance-=n; return true;
    }
    static void giveChequePoints(ServerPlayer p,int n){p.balance+=n;}
}
class FriendlyByteBuf{
    Queue<Integer> data = new ArrayDeque<>();
    FriendlyByteBuf writeInt(int x){data.add(x);return this;}
    FriendlyByteBuf writeVarInt(int x){return writeInt(x);}
    FriendlyByteBuf writeByte(int x){return writeInt(x);}
    int readInt(){return data.remove();}
    int readVarInt(){return readInt();}
    byte readByte(){return (byte)readInt();}
}
class LocalPlayer{int tickCount;}
class Minecraft{
    static Minecraft instance=new Minecraft();
    static Minecraft getInstance(){return instance;}
    LocalPlayer player=new LocalPlayer();
}
record RadioStockRequest(int session){}
class RadioNetChannel{
    static int polls;
    static RadioStockRequest last;
    static void sendToServer(RadioStockRequest q){polls++;last=q;}
}
""" + catalog + unit("radionet/MiluStrikeAmmo") + unit("radionet/MiluStrikeJob") + snapshot \
    + unit("client/RadioStockView") + unit("radionet/AirSupportCatalog") + """
public class PriceChecks {
    static final Map<UUID,MiluStrikeJob> JOBS=new HashMap<>();
    static final int VOLLEY_GAP=56;
    static int fired,checks,types;
    static boolean jam;
    static boolean fireOne(ServerLevel l,MiluStrikeJob j){
        if(jam)return false;
        fired++;return true;
    }
    static void tell(ServerLevel l,MiluStrikeJob j,String text){}
    static void pushHold(ServerPlayer p,int flag){}
""" + "\n".join(method(ops, sig) for sig in [
    "public static byte activeAmmo(", "private static boolean refundable(",
    "public static String call(", "public static String cancel(",
    "private static void tickJob(", "private static void finish("
]) + """
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+checks);checks++;}
    static void test(int first,int... prices){
        for(int i=0;i<prices.length;i++){
            int price=prices[i];
            var ammo=MiluStrikeCatalog.byId((byte)(first+i));
            check(ammo!=null&&MiluStrikeCatalog.costPerVolley(ammo)==price);
            types++;
            int rounds=MiluStrikeCatalog.roundsPerVolley(ammo.kind);
            var p=new ServerPlayer();
            var packet=new MiluStrikePacket();
            packet.kind=ammo.kind;packet.ammo=ammo.id;
            p.balance=price-1;
            call(p,packet);
            check(p.balance==price-1&&JOBS.isEmpty());
            p.balance=price;
            call(p,packet);
            check(activeAmmo(p)==ammo.id&&p.balance==0);
            cancel(p);cancel(p);
            check(p.balance==price&&JOBS.isEmpty());
            for(byte count=1;count<=6;count++){
                packet.volleys=count;
                p.balance=price*count;
                call(p,packet);call(p,packet);
                check(p.balance==price*(count-1));
                var j=JOBS.get(p.id);
                j.holding=false;j.waitingInbound=true;
                fired=0;
                for(int n=1;n<=count*rounds;n++){
                    tickJob(p.sl,j);
                    check(p.balance==price*(count-1-(n-1)/rounds)&&fired==n);
                }
                check(JOBS.isEmpty()&&p.balance==0);
            }
            p.balance=price;packet.volleys=2;
            call(p,packet);
            var j=JOBS.get(p.id);j.holding=false;
            fired=0;
            for(int n=0;n<=rounds;n++)tickJob(p.sl,j);
            check(fired==rounds&&JOBS.isEmpty()&&p.balance==0);
            p.balance=price*2;call(p,packet);
            j=JOBS.get(p.id);j.holding=false;
            for(int n=0;n<rounds;n++)tickJob(p.sl,j);
            jam=true;
            tickJob(p.sl,j);tickJob(p.sl,j);
            check(p.balance==0);
            cancel(p);cancel(p);
            check(p.balance==price&&JOBS.isEmpty());
            jam=false;
        }
    }
    static void stocks(){
        var mc=Minecraft.getInstance();
        RadioStockView.tick();
        var s=new RadioStockSnapshot(RadioNetChannel.last.session(),9,8,7,6,5,4,3,(byte)26);
        var buf=new FriendlyByteBuf();
        RadioStockSnapshot.encode(s,buf);
        check(s.equals(RadioStockSnapshot.decode(buf))&&buf.data.isEmpty());
        RadioStockView.receive(s);
        check(RadioStockView.quote().contains("5000"));
        check(s.available("jh17")==9&&s.available("jh17-cbu")==9&&s.available("noxes-jdam")==9);
        check(s.available("noxes-FOX2")==8&&s.available("rseji-AGM")==7&&s.available("ch53-lift")==6);
        check(RadioStockView.infantry().equals("5")&&RadioStockView.armor().equals("4")
                && RadioStockView.transport().equals("3")&&s.available("unknown")==0);
        for(int t=0;t<=61;t++){
            mc.player.tickCount=t; RadioStockView.tick(); RadioStockView.tick();
        }
        check(RadioNetChannel.polls==4&&RadioStockView.infantry().equals("–"));
        mc.player=new LocalPlayer();
        RadioStockView.tick(); RadioStockView.receive(s);
        check(RadioStockView.infantry().equals("–"));
    }
    public static void main(String[] args){
        test(1,200,300,300,150,300,400);
        test(10,450,550,700,900,1100,1200,1200,1200,1500,800);
        test(20,800,1200,800,1200,1600,2000,5000,3500);
        test(30,300,450,600,800,900);
        test(40,450,700);
        int found=0;
        for(byte k=0;k<=4;k++)found+=MiluStrikeCatalog.ofKind(k).size();
        check(found==types);
        stocks();
        System.out.println("PASS "+types+" prices, 1-6 volleys, failed spawn, refunds, stock and session "+checks);
    }
}
"""

with tempfile.TemporaryDirectory(dir=sys.argv[1]) as d:
    (Path(d) / "PriceChecks.java").write_text(test, encoding="utf-8")
    subprocess.run(["java", "-Xmx224m", "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=1",
                    "-Dfile.encoding=UTF-8", "-Djava.io.tmpdir=" + d, "PriceChecks.java"], cwd=d, check=True)
