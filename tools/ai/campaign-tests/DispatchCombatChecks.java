package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.fleet.FleetRound;
import java.util.UUID;

import static com.yourname.radaraddon.campaign.DispatchCombat.*;

/** Pure dispatch checks, without a server or a game save. */
public final class DispatchCombatChecks {
    static void check(boolean condition,String why) {
        if(!condition) throw new AssertionError(why);
    }
    public static void main(String[] args) {
        int guidedBomb=category("jdam1tansheentity",true,null);
        check(guidedBomb==(GUIDED|BOMB|DROP),"guided bomb has both accounts");
        check(category("bombtansheentity",true,null)==(BOMB|DROP),"iron bomb");
        check(category("rocketstanshewuentity",false,null)==DROP,"rocket");
        check(category("farrocketlaserguidedtansheentity",false,null)==(GUIDED|DROP),"guided rocket");
        check(category("s25rocketentity",false,FleetRound.S25O)==DROP,"unguided S25");
        check(category("fleetcruisemissileentity",false,FleetRound.HARPOON)==GUIDED,"guided ASM");
        check(category("nuclearcruisemissiletansheentity",false,null)==GUIDED,"cruise is not a dropped bomb");
        check(category("firebombfiretansheentity",true,null)==0,"secondary incendiary");
        check(category("farrocketwpsubtansheentity",false,null)==0,"child rocket");
        check(category("navalmineentity",false,FleetRound.MK62)==0,"mine not launched as missile");
        var c=new DispatchCombat();
        UUID a=new UUID(1,0),b=new UUID(1,1);
        check(c.register(a,guidedBomb) && !c.register(a,guidedBomb),"one launch across representations");
        check(c.mark(a,BOMB,BURST) && !c.mark(a,BOMB,BURST),"one terminal impact");
        check(c.mark(a,GUIDED,HIT) && !c.mark(a,GUIDED,HIT),"one hit across live and virtual damage");
        check(!c.mark(b,GUIDED,HIT),"no launch receipt");
        check(c.register(b,DROP) && !c.mark(b,GUIDED,HIT) && !c.mark(b,BOMB,BURST),"unguided rocket excluded");
        check(c.register(new UUID(1,2),MINE) && !c.register(new UUID(1,2),MINE),"one mine event");
        for(int i=0;i<4096;i++) c.register(new UUID(3,i),GUIDED);
        check(!c.mark(new UUID(3,4096),GUIDED,HIT) && c.register(a,guidedBomb),"bounded receipts");
        for(byte i=0;i<7;i++) check(killType(i).equals(
                new String[]{"planes","planes","planes","ships","","ships","armor"}[i]),"kill visual "+i);
        for(String name:new String[]{"s50","radaraddon:n1000","N90M","n54","z90m","T72","ifv8","IFVW"}) {
            byte board=KillFeed.visual("taov_core:ship",name);
            check(killType(DispatchLoss.nativeVisual(board,name,false)).equals("armor"),"land hull "+name);
        }
        check(DispatchLoss.nativeVisual((byte)3,"truck",false)==4,"truck is not a ship or armored kill");
        check(DispatchLoss.nativeVisual((byte)3,"xgetl",false)==3,"ordinary surface ship");
        check(DispatchLoss.nativeVisual((byte)5,"battleship",false)==5,"battleship stays naval");
        check(DispatchLoss.nativeVisual((byte)3,"",true)==0,"flight controller overrides generic hull");
        check(DispatchLoss.nativeVisual((byte)2,"rseji",true)==2,"known helicopter stays a helicopter");
        check(DispatchLoss.armor("radaraddon:s50").contains("S50"),"campaign walker model");
        check(DispatchLoss.armor("n1000").contains("N1000"),"native tank model");
        check(DispatchLoss.campaignRack("t72",4),"legacy tank ammo event");
        check(DispatchLoss.campaignRack("n90m",0),"virtual tank ammo event");
        check(!DispatchLoss.campaignRack("n1000",4),"live N1000 uses the actual rack only");
        check(!DispatchLoss.campaignRack("s50",0),"walker is not a T72 ammo rack");
        check(!DispatchLoss.campaignRack("ifv8",4),"IFV is not a T72 ammo rack");
        for(boolean rackFirst:new boolean[]{false,true}) {
            var desk=new DispatchDesk();
            var rack=new DispatchEvent(rackFirst?20:21,10,"cookoff","hull:52","",32,14,"东岸","N1000 坦克弹药架殉爆");
            var kill=new DispatchEvent(rackFirst?21:20,10,"armor","hull:52","甲",33,15,"东岸","N1000 坦克被摧毁");
            check(desk.accept(rackFirst?rack:kill),"first tank terminal");
            check(!desk.accept(rackFirst?kill:rack),"same tank terminal in reverse order");
            var report=desk.lead(21);
            check(desk.items.size()==1 && report!=null && report.kind().equals("cookoff")
                    && report.actor().equals("甲") && report.x()==32,"prefer rack location and kill credit");
            check(!desk.accept(kill) && !desk.accept(rack) && desk.items.size()==1,"replayed callbacks");
        }
        check(!c.aground(1,100,false,true),"ground vehicles are not stranded ships");
        check(!c.aground(1,120,true,false),"establish afloat");
        for(int t=160;t<760;t+=40) check(!c.aground(1,t,false,true),"under 30 seconds");
        check(c.aground(1,760,false,true),"30 seconds stranded");
        check(!c.aground(1,800,false,true),"report once until refloated");
        check(!c.aground(1,840,true,false) && !c.aground(1,880,false,true),"refloated");
        check(!c.aground(1,1480,false,true),"gap interrupts timeout");
        for(int t=1520;t<=2000;t+=40) check(!c.aground(1,t,false,true),"continuous after gap");
        check(!c.aground(1,2040,false,false) && !c.aground(1,2080,false,true),"movement interrupts timeout");
        check(!c.aground(1,3500,false,true),"stale naval sample");
        System.out.println("DispatchCombatChecks OK");
    }
}
