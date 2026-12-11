package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dh.DhPoiServer;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;

/** Runs the legacy city regression, then the new native/legacy routing and exact-source retirement cases. */
public final class NativeCityRoutingChecks {
    private static int checks;
    private static void check(boolean condition,String message){checks++;if(!condition)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        CityFarChecks.main(args);
        var world=CityFarChecks.ProbeLevel.create();var other=CityFarChecks.ProbeLevel.create();UUID owner=UUID.randomUUID();
        DhGroundConfig.cities=false;DhGroundConfig.generate=false;DhPoiServer.enabled=true;DhPoiServer.observing=true;
        check(CampaignCityFarWork.allowed(world,0,0,35),"native demand does not require FarMesh switches");
        CampaignCityFarWork work=new CampaignCityFarWork(world,-17,-17,35,owner);
        check(work.nativeDh()&&work.observed(world),"complete native city footprint selects native backend");
        work.claim(world,ChunkPos.asLong(1,1));int before=DhPoiServer.releases;
        DhPoiServer.enabled=false;DhGroundConfig.cities=true;DhGroundConfig.generate=true;work.release(other);
        check(DhPoiServer.releases==before+1&&world.held.isEmpty()&&other.held.isEmpty(),"mode and caller-world change release through original native source");
        DhPoiServer.enabled=true;DhPoiServer.observing=false;
        check(CampaignCityFarWork.allowed(world,0,0,35),"legacy viewer remains eligible when a different native viewer is out of footprint range");
        work=new CampaignCityFarWork(world,-17,-17,35,owner);int claims=DhPoiServer.claims;
        check(!work.nativeDh(),"unobserved native footprint selects legacy");work.claim(world,ChunkPos.asLong(2,2));
        DhPoiServer.observing=true;work.claim(world,ChunkPos.asLong(3,3));check(DhPoiServer.claims==claims,"a native viewer appearing does not migrate an existing legacy lease");work.release(null);
        work=new CampaignCityFarWork(world,-17,-17,35,owner);work.claim(world,ChunkPos.asLong(4,4));work.claim(other,ChunkPos.asLong(5,5));
        check(world.held.isEmpty()&&other.held.size()==1,"native world switch retires first world before acquiring second");work.release(null);check(other.held.isEmpty(),"native shutdown release does not need current world");
        DhPoiServer.budget=false;check(!work.hasBudget(world)&&work.observed(world),"server pressure pauses without pretending viewer disappeared");DhPoiServer.budget=true;
        CampaignCityPondAccess pond=new CampaignCityPondAccess();pond.route(true);pond.prepare(world,ChunkPos.asLong(6,6),owner);before=DhPoiServer.releases;DhPoiServer.enabled=false;pond.release(other,ChunkPos.asLong(6,6),owner);
        check(DhPoiServer.releases==before+1&&world.held.isEmpty(),"pond dependency retires original native backend and world");
        DhPoiServer.enabled=true;pond.prepare(world,ChunkPos.asLong(7,7),owner);before=DhPoiServer.releases;check(pond.route(false),"pond notices route change");check(DhPoiServer.releases==before+1&&world.held.isEmpty(),"pond route switch retires old native tickets before reuse");
        claims=DhPoiServer.claims;pond.prepare(world,ChunkPos.asLong(8,8),owner);check(DhPoiServer.claims==claims,"pond continues selected legacy route");pond.release(null,ChunkPos.asLong(8,8),owner);check(world.held.isEmpty(),"pond legacy shutdown release");
        DhPoiServer.enabled=false;
        System.out.println("PASS NativeCityRoutingChecks "+checks+" additional native/mixed/pond lifecycle checks; no live Forge/DH claim");
        constructionRoute();
    }

    private static void constructionRoute() throws Exception {
        var level = CityFarChecks.ProbeLevel.create(); level.autoReady = true;
        com.yourname.radaraddon.dh.DhPoiServer.enabled = false;
        com.yourname.radaraddon.dhground.DhGroundConfig.cities = false;
        CampaignConstruction.active = true;
        if (!CampaignCityFarWork.allowed(level, 0, 0, 32)) throw new AssertionError("construction must not require DH viewer");
        var far = new CampaignCityFarWork(level, 0, 0, 32, java.util.UUID.randomUUID());
        far.claim(level, 0L);
        if (CampaignConstruction.claims == 0) throw new AssertionError("city did not use construction lease");
        CampaignConstruction.active = false;
        if (far.observed(level)) throw new AssertionError("disabled campaign still observed");
        far.release(level);
        if (CampaignConstruction.releases == 0) throw new AssertionError("lease changed backend on disable");
        System.out.println("PASS city construction without DH viewer and original-backend release");
    }
}
