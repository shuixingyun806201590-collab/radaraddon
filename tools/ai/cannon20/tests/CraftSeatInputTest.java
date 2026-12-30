package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.testflight.craft.CraftStatePacket;
import com.yourname.radaraddon.testflight.craft.PropellerEngine;
import net.minecraft.nbt.CompoundTag;

/** Exercises the actual pilot packet merge and cold input paths without a game client. */
public final class CraftSeatInputTest {
    static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    static void packet(int type,int mode,boolean full,boolean on,int phase){
        var tag=new CompoundTag();
        if(full){
            tag.putIntArray("parts",new int[]{type});
            tag.putBoolean("rotary",type==2);
            tag.putBoolean("propeller",type!=0);
        }
        tag.putBoolean("engineOn",on);
        tag.putInt("enginePhase",phase);
        var packet=new CraftStatePacket(101+type,mode,0,0,false,1,1,23,-7,tag);
        check(CraftClient.updateState(packet)==full,"snapshot type");
        check(CraftClient.layout.getIntArray("parts")[0]==type,"snapshot lost");
        check(CraftClient.layout.getInt("enginePhase")==phase,"phase lost");
        check(CraftClient.flightControlActive()==on && CraftClient.coldSeat()!=on,"power gate");
        check(CraftClient.coldInput(false)==null,"unexpected cold heartbeat");
        if(on)return;
        var command=CraftClient.coldInput(true);
        check(command.token()==packet.token() && command.keys()==PropellerEngine.TOGGLE && command.wheel()==0,
                "cold seat may only toggle ignition");
        check(command.aimYaw()==23 && command.aimPitch()==-7,"cold seat changed aim");
        check(!CraftClient.ownsView() && !CraftClient.canPhoto() && !CraftClient.mouse(10,15),"camera capture");
        check(CraftClient.turretMode()==0 && CraftClient.aimDirection()==null,"turret aim");
        CraftClient.scroll(null); // The event must remain untouched.
    }
    public static void main(String[] args){
        for(int type=0;type<3;type++)for(int mode=1;mode<=2;mode++){
            packet(type,mode,true,false,0);
            CraftClient.state=null; // Seat mount can arrive after the full layout.
            packet(type,mode,false,true,0);
            packet(type,mode,false,true,PropellerEngine.DURATION);
            packet(type,mode,false,false,PropellerEngine.DURATION);
            packet(type,mode,false,false,0);
            CraftClient.updateState(new CraftStatePacket(0,0,0,0));
            check(!CraftClient.coldSeat() && !CraftClient.flightControlActive() && CraftClient.coldInput(true)==null,"dismounted");
            packet(type,mode,true,true,PropellerEngine.DURATION);
        }
        System.out.println("CraftSeatInputTest PASS 3 airframes x 2 modes, cold camera/wheel, I only, incremental phase, shutdown, dismount, hot restore");
    }
}
