package com.yourname.radaraddon.ai.ground.secondary;
import com.yourname.radaraddon.ai.ground.*;
import com.yourname.radaraddon.ai.ground.gun.GroundGunEntry;
import com.yourname.radaraddon.ai.ground.nav.*;
import com.yourname.radaraddon.ai.ground.tac.*;
import net.minecraft.server.level.ServerLevel;
public final class SecondaryEntryChecks {
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static boolean tick(GroundTacUnit u,long now){return u.tick(new ServerLevel(),now,new GroundContact[0],0,new GroundNavBudget(),new GroundSightBudget(),null,new GroundObs[0],0,null,null,0,null,new GroundTacUnit[0],0);}
    public static void main(String[] args){
        var tank=new GroundTacUnit(42,1,new GroundNavPilot(),new GroundTacRules(),new GroundGunEntry(),new GroundNavBudget());
        check(tick(tank,100),"ordinary tank tick");
        check(GroundSecondaryWeapons.calls==1,"tank tick must reach secondary weapon controller");
        check(tank.tac.calls==1&&tank.nav.calls==1,"main tactician and navigation retained");
        check(tick(tank,100)&&GroundSecondaryWeapons.calls==1,"same tick not double serviced");
        var ifv=new GroundTacUnit(43,2,new GroundNavPilot(),new GroundTacRules(),new GroundRcwsGun(),new GroundNavBudget());
        check(tick(ifv,100)&&GroundSecondaryWeapons.calls==1,"IFV primary controller not replaced");
        check(ifv.tac.calls==1&&ifv.nav.calls==1,"IFV still operates");
        GroundNavLink.ready=false;
        check(!tick(tank,101)&&GroundSecondaryWeapons.calls==1,"no driver state cannot call secondary");
        GroundNavLink.ready=true;
        var secondaryOnly=new GroundTacUnit(44,3,new GroundNavPilot(),new GroundTacRules(),(GroundGunEntry)null,new GroundNavBudget());
        check(tick(secondaryOnly,101)&&GroundSecondaryWeapons.calls==2,"installed weapon works beside no main turret");
        check(tank.status().contains("副武器"),"diagnostic status reports secondary");
        System.out.println("PASS actual GroundTacUnit entry: "+checks+" assertions");
    }
}
