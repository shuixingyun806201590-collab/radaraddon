package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

public class CityTailCheck {
    public static void main(String[] args) throws Exception {
        CampaignCityData d = new CampaignCityData();
        d.state[0] = CampaignCityData.BUILDING;
        d.planner[0] = 52;
        d.radius[0] = 481;
        d.heights[0] = new CityHeights(0,0,16,63);
        for (long i=0;i<2531;i++) d.doneChunks[0].add(i);
        d.shapeCursor[0] = 2026;
        d.shapeTotal[0] = 2531;
        var saved = CampaignCityData.load(d.save(new CompoundTag()));
        if (saved.planner[0]!=52 || saved.shapeCursor[0]!=2026 || saved.shapeTotal[0]!=2531 ||
                saved.doneChunks[0].size()!=2531) throw new AssertionError();
        var tail = CampaignCityFarWork.loadedShapes(new UUID(0,1));
        tail.resumeShapes(saved.shapeCursor[0],2531);
        if(tail.completedShapes()!=2026) throw new AssertionError();
        saved.unsite(0);
        if(saved.shapeCursor[0]!=0 || saved.shapeTotal[0]!=0) throw new AssertionError();
        var w = new CampaignCityWork();
        var plan = new CityPlan(0,0,481);
        plan.name="Slootezijl";
        var set=CityPlan.class.getDeclaredMethod("set",int.class,int.class,int.class,String.class);
        set.setAccessible(true);
        set.invoke(plan,15,64,0,"minecraft:stone");
        set.invoke(plan,16,64,0,"minecraft:stone");
        plan.railCurves.add(new double[16]);
        w.unpack(plan);
        w.beginShapes();
        if (!w.finishing || w.oid!=null || w.plan==plan || !plan.name.equals(w.plan.name)
                || w.plan.railCurves.size()!=1 || w.byChunk.size()!=2 || w.finalBlocks!=2 || w.ox.length!=2) throw new AssertionError();
        System.out.println("PASS v52 checkpoint, resume, reset and compact shape data");
    }
}
