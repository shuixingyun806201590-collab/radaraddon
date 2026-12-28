package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

public final class LandingPlanCheck {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        var cd=new CampaignCityData();
        cd.state[0]=CampaignCityData.BUILT;
        cd.radius[0]=100;
        var save=new CompoundTag();
        var plan=new CompoundTag();
        save.put("draft",plan);
        var owner=UUID.randomUUID();
        plan.putUUID("owner",owner);
        plan.putLong("site",OperationAtlas.site(cd,0));
        plan.putInt("target",0);
        plan.putInt("shoreX",-111);
        plan.putInt("shoreZ",0);
        var board=OperationBoard.load(save);
        check(board.shore(cd,0)==null);
        plan.putBoolean("active",true);
        check(!board.landing(0) && board.shore(cd,0).getInt("shoreX")==-111);
        plan.putBoolean("landing",true);
        check(board.landing(0) && board.shore(cd,0)!=null && board.shore(cd,1)==null);
        cd.seed[0]++;
        check(board.shore(cd,0)==null);
        cd.seed[0]--;
        plan.remove("shoreX");
        check(board.shore(cd,0)==null);
        var chart=cd.charts[0]=new CompoundTag();
        chart.putInt("shoreX",29);
        chart.putInt("shoreZ",41);
        check(board.shore(cd,0)==chart);
        plan.putBoolean("landing",false);
        check(board.shore(cd,0)==null);
        chart.putBoolean("port",true);
        check(board.shore(cd,0)==chart);
        plan.putBoolean("landing",true);
        check(board.remaining(owner)==15);
        board.deployed(owner,5);
        var loaded=OperationBoard.load(board.save(new CompoundTag()));
        check(loaded.remaining(owner)==10 && loaded.remaining(UUID.randomUUID())==15);
        loaded.deployed(owner,10);
        check(loaded.remaining(owner)==0);
        loaded.end(0);
        check(loaded.shore(cd,0)==null);
        System.out.println("LandingPlanCheck OK");
    }
}
