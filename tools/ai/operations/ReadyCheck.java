package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.nbt.*;
import java.io.File;

public final class ReadyCheck {
    static void require(boolean ok,String where){if(!ok)throw new AssertionError(where);}
    static void sample(String file)throws Exception{
        CampaignCityData cd=CampaignCityData.load(NbtIo.readCompressed(new File(file)).getCompound("data"));
        var atlas=new OperationAtlas();
        for(int i:new int[]{0,4,32,56})
            System.out.println(i+" "+CampaignCityBuild.mapStage(cd,i,0)+" ready="+CampaignCityBuild.operational(cd,i));
        require(CampaignCityBuild.operational(cd,32) && CampaignCityBuild.operational(cd,0),"sample bodies");
        require(!CampaignCityBuild.operational(cd,4) && !CampaignCityBuild.operational(cd,56),"sample queue");
        long start=System.nanoTime();
        atlas.charts(cd,0);
        require(atlas.chartStatus(cd,32,0).equals("正在出图"),"ready ordinary city first");
        for(int i=1;cd.charts[0]==null && i<2400;i++){
            Thread.sleep(50);
            atlas.charts(cd,i/20);
        }
        require(cd.charts[32]!=null && cd.charts[0]!=null && cd.charts[4]==null,"legacy recovery");
        var restored=CampaignCityData.load(cd.save(new CompoundTag()));
        for(int i:new int[]{0,32}){
            require(cd.charts[i].equals(restored.charts[i]),"legacy cache reload");
            System.out.println("city "+i+" houses="+cd.charts[i].getInt("buildings")+" bytes="+cd.charts[i].getByteArray("tile").length);
        }
        System.out.println("Read-only recovery (no live server climate/province) ms="+(System.nanoTime()-start)/1000000);
    }
    public static void main(String[] args)throws Exception{
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        CampaignCityData cd=new CampaignCityData();
        int i=4;
        cd.state[i]=CampaignCityData.SITED;
        cd.radius[i]=96;
        require(!CampaignCityBuild.operational(cd,i) && CampaignCityBuild.mapStage(cd,i,0).equals("排队待建"),"no work");
        cd.state[i]=CampaignCityData.BUILDING;
        cd.heights[i]=new CityHeights(0,0,8,63);
        cd.planner[i]=CityPlanner.VERSION;
        cd.shapeTotal[i]=2;
        cd.doneChunks[i].add(0L);
        require(!CampaignCityBuild.operational(cd,i),"one missing");
        cd.doneChunks[i].add(1L);
        require(CampaignCityBuild.operational(cd,i)&&cd.state[i]==CampaignCityData.BUILDING,"body only");
        var plan=new CityPlan(0,0,96);
        plan.name="sample";
        plan.street.put(CityPlan.cell(2,3),1);
        cd.charts[i]=OperationAtlas.tile(plan,null);
        var saved=cd.save(new CompoundTag());
        var copy=CampaignCityData.load(saved);
        require(CampaignCityBuild.operational(copy,i)&&cd.charts[i].equals(copy.charts[i]),"cache round trip");
        var c=saved.getCompound("zone4");
        c.putLong("seed",9);
        require(CampaignCityData.load(saved).charts[i]==null,"site mismatch");
        c.putLong("seed",0);
        c.getCompound("chart").getByteArray("tile")[1]=-1;
        require(CampaignCityData.load(saved).charts[i]==null,"bad pixel");
        c.remove("chart");
        require(CampaignCityBuild.operational(CampaignCityData.load(saved),i),"no cache");
        var bad=new OperationAtlas();
        var pending=OperationAtlas.class.getDeclaredField("pending");
        pending.setAccessible(true);
        var slot=OperationAtlas.class.getDeclaredField("pendingSlot");
        slot.setAccessible(true);
        slot.setInt(bad,i);
        pending.set(bad,java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("injected")));
        copy.charts[i]=null;
        bad.charts(copy,5);
        require(bad.chartStatus(copy,i,6).contains("重试")&&!bad.chartStatus(copy,i,605).contains("重试"),"failure cooldown");
        cd.unsite(i);
        require(cd.charts[i]==null && !CampaignCityBuild.operational(cd,i),"reset");
        System.out.println("PASS city readiness, cache and retry");
        if(args.length>0)sample(args[0]);
    }
}
