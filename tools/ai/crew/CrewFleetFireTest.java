package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.crew.backend.CrewFleetShot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Real compiled group / receipt / magazine classes. Delayed weapon endpoints are explicit test doubles. */
public final class CrewFleetFireTest {
    private static int checks;
    private static void ok(boolean pass,String why) { checks++;if(!pass) throw new AssertionError(why); }
    private static final class Weapon implements CrewGunBackend {
        final int delay;
        int shots,requests,ammo=30;
        long due;
        boolean fail,alive=true;
        FleetLaunchTicket ticket;
        Weapon(int delay) { this.delay=delay; }
        public boolean present(ServerLevel l,Object s) { return alive; }
        public int owner(ServerLevel l,Object s) { return 0; }
        public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.ZERO; }
        public void aim(ServerLevel l,Object s,Vec3 p,long tick) {}
        public void he(ServerLevel l,Object s,boolean he) {}
        public boolean fire(ServerLevel l,Object s,long tick) {
            if(ticket!=null || ammo==0 || !alive) return false;
            requests++;
            if(delay==0) { if(fail) return false;shots++;ammo--;return true; }
            ticket=new FleetLaunchTicket();due=tick+delay;return false;
        }
        public boolean firePending(ServerLevel l,Object s) { return ticket!=null; }
        public boolean pollFire(ServerLevel l,Object s,long tick) {
            if(ticket==null || tick<due) return false;
            ticket.finish(alive&&!fail);
            boolean fired=ticket.state()==FleetLaunchTicket.FIRED;
            if(fired) { shots++;ammo--; }
            ticket=null;return fired;
        }
        public CrewGunReadout readout(ServerLevel l,Object s) { return new CrewGunReadout(alive&&ticket==null,ammo>0,false,ticket==null?0:CrewGunRules.R_RELOADING); }
        public void release(ServerLevel l,Object s,long tick,boolean stop) { ticket=null; }
    }
    public static void main(String[] args)throws Exception {
        for(var kind:FleetLauncherKind.values()) {
            int delay=Math.max(1,kind.openTicks);
            var a=new Weapon(delay);var b=new Weapon(0);
            var group=new CrewWeaponGroup(List.of(a,b),true);
            ok(!group.fire(null,null,0) && group.firePending(null,null),kind+": accepted is pending, not fired");
            ok(a.requests==1 && b.requests==0 && a.ammo==30,"sequential request does not spill into second member or spend ammo");
            for(int tick=0;tick<delay;tick++) {
                ok(!group.pollFire(null,null,tick),"opening lid has no shot receipt");
                ok(!group.readout(null,null).ready(),"pending group HUD not ready");
                ok(!group.fire(null,null,tick) && a.requests==1 && b.requests==0,"repeat call cannot queue extra launch");
            }
            ok(group.pollFire(null,null,delay) && a.ammo==29 && a.shots==1,"native completion advances once");
            ok(!group.pollFire(null,null,delay+1) && b.shots==0,"poll never fires next member");
            ok(group.fire(null,null,delay+2) && b.shots==1 && a.requests==1,"next separate trigger uses next member");
            a.fail=true;
            ok(!group.fire(null,null,delay+3) && group.firePending(null,null),"failed delayed spawn begins original sequence");
            ok(!group.pollFire(null,null,2*delay+3) && !group.firePending(null,null) && a.ammo==29,"failed spawn spends no round");
            ok(!group.fire(null,null,2*delay+4) && a.requests==3 && b.requests==1,"failure does not advance sequence");
            group.release(null,null,2*delay+4,true);
            ok(!group.firePending(null,null) && !group.pollFire(null,null,5*delay),"released binding carries no stale receipt");
        }
        var a=new Weapon(3);var b=new Weapon(8);var c=new Weapon(0);
        var salvo=new CrewWeaponGroup(List.of(a,b,c));
        ok(salvo.fire(null,null,0) && salvo.firePending(null,null) && c.shots==1,"mixed salvo contains immediate shot and two pending requests");
        ok(!salvo.fire(null,null,1) && c.shots==1,"waiting salvo cannot repeat immediate gun");
        ok(salvo.pollFire(null,null,3) && salvo.firePending(null,null),"first receipt does not hide slower member");
        ok(!salvo.fire(null,null,4) && a.requests==1,"no new salvo while one member opens");
        ok(salvo.pollFire(null,null,8) && !salvo.firePending(null,null),"all native receipts consumed");
        ok(a.shots==1 && b.shots==1 && c.shots==1,"one physical round per member per salvo");
        var removed=new Weapon(4);var survivor=new Weapon(0);var lost=new CrewWeaponGroup(List.of(removed,survivor),true);
        lost.fire(null,null,0);removed.alive=false;
        ok(!lost.pollFire(null,null,4) && survivor.shots==0,"destroyed launcher cannot trigger another weapon");
        ok(lost.fire(null,null,5) && survivor.shots==1,"new trigger may skip removed member");
        for(boolean fired:new boolean[]{false,true}) {
            var receipt=new FleetLaunchTicket();receipt.finish(fired);receipt.finish(!fired);
            ok(receipt.state()==(fired?FleetLaunchTicket.FIRED:FleetLaunchTicket.REJECTED),"receipt terminal result cannot flip");
        }
        // Production receipt consumer: successful ordinary rails remove their own BE and become empty racks.
        var shot=new CrewFleetShot();var field=CrewFleetShot.class.getDeclaredField("ticket");field.setAccessible(true);
        var fired=new FleetLaunchTicket();fired.finish(true);field.set(shot,fired);
        ok(shot.poll(null) && !shot.pending() && !shot.poll(null),"success survives empty-rack replacement and is consumed once");
        field.set(shot,new FleetLaunchTicket());ok(!shot.poll(null) && !shot.pending(),"missing pending source cannot create receipt");
        field.set(shot,fired);shot.clear();ok(!shot.poll(null),"weapon switch discards old confirmation");
        for(int cells:new int[]{1,2,4,8,12,16}) for(int selected=0;selected<cells;selected++) {
            int mask=(1<<cells)-1,cell=FleetMagazine.next(mask,selected,cells);
            ok(cell==selected && FleetMagazine.commit(mask,cell,false)==mask,"rejected spawn retains selected physical round");
            int next=FleetMagazine.commit(mask,cell,true);
            ok(Integer.bitCount(next)==cells-1 && (next&(1<<cell))==0,"one successful commit clears exactly one cell");
        }
        System.out.println("PASS "+checks+" production delayed fire/group/receipt/magazine checks across "+FleetLauncherKind.values().length+" launcher kinds");
    }
}
