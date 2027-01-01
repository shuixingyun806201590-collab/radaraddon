"""Compile the seat separation and reserve against a small server, rider and canopy fixture."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

sys.path.insert(0, str(Path(__file__).resolve().parent / 'airborne_reliability_regression'))
from contact_adapter_probe import java_block

SRC = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon'
PACK = SRC / 'parachute'

JAVA = """
import java.util.*;
import java.util.function.*;
import com.yourname.radaraddon.testflight.craft.EscapeMotion;

class ServerLevel {
    long now;
    long getGameTime(){return now;}
    ServerLevel getChunkSource(){return this;}
    void broadcast(Object seat,Object packet){}
}
record ClientboundSetPassengersPacket(EscapeSeat seat){}
class FlightEffect { static int SEPARATE; static void send(Object... args){} }
class Vec3 { static Vec3 ZERO=new Vec3(); Vec3 scale(double f){return this;} }
class EscapeSeat {
    int age=EscapeMotion.RELEASE,empty=-1,id;
    Object originHull;
    boolean insideAirframe(){return false;}
    void positionRider(ServerPlayer p){}
    int getId(){return id;}
    double getYRot(){return 0;}
    void setDeltaMovement(double x,double y,double z){}
    Vec3 position(){return Vec3.ZERO;}
    void release(ServerPlayer rider,int seatId){
        ServerLevel l=rider.serverLevel(); Vec3 v=position();
        id=seatId; rider.vehicle=this;
        @separate@
    }
}
class ServerPlayer {
    ServerLevel world=new ServerLevel();
    Object vehicle; int uses;
    boolean ground,dead,water,lava,flying,wings,spectator,removed;
    int hint;
    void setOnGround(boolean state){ground=state;}
    ServerLevel serverLevel(){return world;}
    ServerLevel level(){return world;}
    boolean isAlive(){return !dead;}
    boolean onGround(){return ground;}
    boolean isPassenger(){return vehicle!=null;}
    boolean isInWater(){return water;}
    boolean isInLava(){return lava;}
    boolean isFallFlying(){return wings;}
    boolean isSpectator(){return spectator;}
    boolean isRemoved(){return removed;}
    ServerPlayer getAbilities(){return this;}
    Object getVehicle(){return vehicle;}
    void removeVehicle(){vehicle=null;}
    void setDeltaMovement(Vec3 v){}
    void resetFallDistance(){}
    ItemStack getItemBySlot(EquipmentSlot slot){return new ItemStack(uses);}
    ServerPlayer getCooldowns(){return this;}
    boolean isOnCooldown(Object item){return false;}
    void addCooldown(Object item,int ticks){}
    boolean isShiftKeyDown(){return false;}
    void broadcastBreakEvent(EquipmentSlot slot){}
}
enum EquipmentSlot {CHEST}
record ItemStack(int uses){
    Object getItem(){return uses>0?new ParachuteItem():null;}
    void hurtAndBreak(int n,ServerPlayer p,Consumer<ServerPlayer> action){p.uses-=n;}
}
class ParachuteItem {
    static int COOLDOWN=20;
    int kind(){return ParachuteEntity.ROUND;}
    int getColor(ItemStack s){return 0;}
    @can@
}
class ParachutePacks { @packs@ }
record Context(ServerPlayer getSender){
    void enqueueWork(Runnable r){r.run();}
    void setPacketHandled(boolean done){assert done;}
}
record ParachutePullPacket(int seatId){ @handler@ }
record EntityMountEvent(Object getEntityMounting){boolean isMounting(){return true;}}
class EjectionReservePacket {static void send(ServerPlayer p,int seat){p.hint=seat;}}
class EndEvent {
    static final int END=1;
    int phase=END;
    Object player;
    EndEvent(ServerPlayer p){player=p;}
    Object getEntity(){return player;}
}
class StaticLineHooks {
    static void tick(ServerPlayer p){throw new AssertionError("unexpected static line");}
    static void tickFall(ServerPlayer p){throw new AssertionError("unexpected automatic opening");}
    static void clear(){}
    static void unhook(ServerPlayer p,Object why){}
    static void disarm(ServerPlayer p){}
}
class ParachuteEntity {
    static final int DEFAULT_COLOR=0,ROUND=1;
    static int failure,deployed,discarded,marked;
    ServerPlayer rider;
    static ParachuteEntity deploy(ServerLevel l,ServerPlayer p,int color,int kind){
        assert !p.isPassenger() && kind==ROUND;
        var chute=new ParachuteEntity();
        Check.onBoard(new EntityMountEvent(p));
        deployed++; chute.rider=p;
        if(failure!=2)p.vehicle=chute;
        return chute;
    }
    boolean isAddedToWorld(){return failure!=1;}
    void holdCutUntilReleased(){}
    void discard(){discarded++; if(rider.vehicle==this)rider.removeVehicle();}
    void markEjection(ServerPlayer p){
        assert isAddedToWorld() && p.vehicle==this && rider==p;
        marked++;
    }
}
@reserve@
class Check {
    @board@
    @lifecycle@
    static void request(ServerPlayer p,int seat){
        ParachutePullPacket.handle(new ParachutePullPacket(seat),()->new Context(p));
    }
    static void drop(ServerPlayer p,int seat){
        int count=ParachuteEntity.deployed; p.ground=true;
        new EscapeSeat().release(p,seat);
        assert !p.isPassenger() && !p.ground && p.hint==seat && EjectionReserve.ready(p);
        for(int i=0;i<30;i++){
            p.world.now++;
            onPlayerTick(new EndEvent(p));
            assert EjectionReserve.ready(p);
        }
        assert ParachuteEntity.deployed==count;
    }
    static void open(int uses){
        var p=new ServerPlayer(); p.uses=uses;
        int start=ParachuteEntity.deployed,done=ParachuteEntity.marked;
        drop(p,21);
        request(p,0); request(p,20);
        assert ParachuteEntity.deployed==start && EjectionReserve.ready(p);
        request(p,21);
        assert p.hint==0 && p.vehicle instanceof ParachuteEntity && ParachuteEntity.marked==done+1;
        p.removeVehicle();
        request(p,21);
        assert !EjectionReserve.ready(p) && ParachuteEntity.deployed==start+1 && p.uses==uses;
        if(uses>0){request(p,0); assert p.uses==uses-1 && p.isPassenger();}
    }
    static void retry(int failure){
        var p=new ServerPlayer(); drop(p,30);
        int done=ParachuteEntity.marked,removed=ParachuteEntity.discarded;
        ParachuteEntity.failure=failure; request(p,30);
        assert ParachuteEntity.marked==done && ParachuteEntity.discarded==removed+1;
        assert !p.isPassenger() && EjectionReserve.ready(p);
        ParachuteEntity.failure=0; p.world.now+=10; request(p,30);
        assert p.isPassenger() && ParachuteEntity.marked==done+1;
    }
    static void expire(Consumer<ServerPlayer> action){
        var p=new ServerPlayer(); drop(p,31); var level=p.world;
        int n=ParachuteEntity.deployed;
        action.accept(p);
        assert !EjectionReserve.ready(p);
        p.dead=p.ground=p.water=p.lava=p.flying=p.wings=p.removed=p.spectator=false;
        p.world=level; p.vehicle=null;
        request(p,31);
        assert !EjectionReserve.ready(p) && ParachuteEntity.deployed==n;
    }
    public static void main(String[] a){
        open(0); open(7);
        retry(1); retry(2);
        expire(p->p.ground=true); expire(p->p.dead=true); expire(p->p.water=true);
        expire(p->p.vehicle=new Object()); expire(p->p.flying=true); expire(p->p.wings=true);
        expire(p->p.world=new ServerLevel()); expire(p->p.removed=true);
        expire(p->onBoard(new EntityMountEvent(p)));
        expire(p->onDeath(new EndEvent(p))); expire(p->onDimension(new EndEvent(p)));
        expire(p->onLogout(new EndEvent(p))); expire(p->onStopping(new EndEvent(p)));
        System.out.println("PASS separation, manual pull, duplicate and stale requests, retry, air/ground transitions");
    }
}
"""


def main():
    seat = (SRC / 'testflight/craft/EscapeSeat.java').read_text('utf8')
    sep = java_block(seat, 'if(age>=EscapeMotion.RELEASE){')
    code = JAVA.replace('@separate@', sep.replace('net.minecraft.network.protocol.game.', ''))
    can = java_block((PACK / 'ParachuteItem.java').read_text('utf8'), 'public static boolean canDeploy(Player ')
    code = code.replace('@can@', can.replace('(Player ', '(ServerPlayer '))
    for tag, file, start in [('packs', 'ParachutePacks', 'public static ParachuteEntity pull('),
                             ('handler', 'ParachutePullPacket', 'public static void handle('),
                             ('board', 'ParachuteEvents', 'public static void onBoard(')]:
        method = java_block((PACK / (file + '.java')).read_text('utf8'), start)
        code = code.replace('@' + tag + '@', method.replace('NetworkEvent.Context', 'Context'))
    reserve = (PACK / 'EjectionReserve.java').read_text('utf8')
    code = code.replace('@reserve@', java_block(reserve, 'public final class EjectionReserve'))
    events = (PACK / 'StaticLineEvents.java').read_text('utf8')
    methods = []
    for name in ['PlayerTick', 'Death', 'Dimension', 'Logout', 'Stopping']:
        header = 'public static void on' + name + '('
        body = java_block(events, header).split(')', 1)[1]
        methods.append(header + 'EndEvent e)' + body.replace('TickEvent.Phase.END', 'EndEvent.END'))
    code = code.replace('@lifecycle@', '\n'.join(methods))
    with TemporaryDirectory() as out:
        test = Path(out) / 'EjectionReserve.java'
        test.write_text(code, encoding='utf8')
        subprocess.run(['javac', '-proc:none', '-encoding', 'UTF-8', '-d', out,
                        test, SRC / 'testflight/craft/EscapeMotion.java'], check=True)
        subprocess.run(['java', '-ea', '-cp', out, 'Check'], check=True)


if __name__ == '__main__':
    main()
