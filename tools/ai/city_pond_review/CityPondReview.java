package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPondSafety;
import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

import java.util.*;

/** Production component algorithm with an in-memory boundary; real Minecraft BlockState/FluidState and adapter methods. */
public final class CityPondReview {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    static CityPondPos pos(int x,int y,int z) { return new CityPondPos(x,y,z); }

    static final class World implements CityPondWorld {
        final Map<CityPondPos,BlockState> blocks=new HashMap<>();
        final Set<CityPondPos> protectedCells=new HashSet<>(),unloaded=new HashSet<>(),unknown=new HashSet<>();
        Set<CityPondPos> mustSeal=Set.of();
        int maxX=1000,reads,writes,seals,waters,failSeal=-1,failWater=-1;
        BlockState block(CityPondPos p) { return blocks.getOrDefault(p,Blocks.AIR.defaultBlockState()); }
        void lava(int x,int y,int z) { blocks.put(pos(x,y,z),Blocks.LAVA.defaultBlockState()); }
        @Override public boolean loaded(CityPondPos p) { return !unloaded.contains(p); }
        @Override public boolean inside(CityPondPos p) { return p.x()<=maxX && p.y()>=-64 && p.y()<320; }
        @Override public boolean editable(CityPondPos p) { return !protectedCells.contains(p); }
        @Override public int fluid(CityPondPos p) { reads++; return unknown.contains(p)?CityPondSafety.OTHER:CampaignCityPonds.kind(block(p).getFluidState()); }
        @Override public boolean seal(CityPondPos p) {
            if(seals++==failSeal)return false;
            check(waters==0,"all lava removed before any water");
            blocks.put(p,Blocks.DIRT.defaultBlockState());writes++;return true;
        }
        @Override public boolean water(CityPondPos p) {
            for(CityPondPos q:mustSeal)check(!block(q).getFluidState().is(FluidTags.LAVA),"no remaining bottom/side lava at first water");
            if(waters++==failWater)return false;
            blocks.put(p,Blocks.WATER.defaultBlockState());writes++;return true;
        }
    }

    static void tags(boolean water) {
        List<net.minecraft.core.Holder<net.minecraft.world.level.material.Fluid>> lava=List.of(Fluids.LAVA.builtInRegistryHolder(),Fluids.FLOWING_LAVA.builtInRegistryHolder());
        List<net.minecraft.core.Holder<net.minecraft.world.level.material.Fluid>> waters=List.of(Fluids.WATER.builtInRegistryHolder(),Fluids.FLOWING_WATER.builtInRegistryHolder());
        BuiltInRegistries.FLUID.bindTags(water?Map.of(FluidTags.LAVA,lava,FluidTags.WATER,waters):Map.of(FluidTags.LAVA,lava,FluidTags.WATER,List.of()));
    }

    static World layered() {
        World w=new World();
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)for(int y=63;y<=65;y++)w.lava(x,y,z);
        for(int x=3;x<=7;x++)w.blocks.put(pos(x,63,0),Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL,4));
        w.lava(20,65,20); // unrelated pool remains outside the selected component
        return w;
    }

    static void refused(World w,CityPondStatus expected,CityPondPos seed) {
        CityPond p=CityPondSafety.inspect(w,seed);
        check(p.status()==expected,"refuse "+expected+" got "+p.status());
        check(p.blocks().isEmpty(),"no partial component exposed");
        CityPondApplied a=CityPondSafety.apply(w,p);
        check(a.writes()==0 && w.writes==0,"refused pool made no writes");
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();tags(true);
        check(CampaignCityPonds.landscapeFluid(Fluids.WATER.defaultFluidState()),"actual source water accepted");
        check(CampaignCityPonds.landscapeFluid(Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL,4).getFluidState()),"actual flowing water accepted");
        check(CampaignCityPonds.kind(Fluids.LAVA.defaultFluidState())==CityPondSafety.LAVA,"actual source lava classified");
        check(CampaignCityPonds.kind(Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL,4).getFluidState())==CityPondSafety.LAVA,"actual flowing lava classified");
        check(!CampaignCityPonds.landscapeFluid(Fluids.EMPTY.defaultFluidState()),"empty is not water");
        tags(false);
        check(CampaignCityPonds.kind(Fluids.WATER.defaultFluidState())==CityPondSafety.OTHER,"untagged nonempty fluid is OTHER, not a generic pond");
        check(!CampaignCityPonds.landscapeFluid(Fluids.WATER.defaultFluidState()),"unknown fluid cannot enter landscape snapshot");
        tags(true);

        World w=layered();CityPond p=CityPondSafety.inspect(w,pos(0,65,0));
        check(p.status()==CityPondStatus.READY && p.blocks().size()==80,"whole three-deep basin and flowing lower side inlet");
        w.mustSeal=new HashSet<>(p.blocks());CityPondApplied a=CityPondSafety.apply(w,p);
        check(a.status()==CityPondStatus.READY && a.watered()==80 && a.writes()==160,"whole component committed in two passes");
        for(CityPondPos q:p.blocks())check(w.block(q).is(Blocks.WATER),"bottom and flowing cells converted to source water");
        check(w.block(pos(20,65,20)).is(Blocks.LAVA),"unrelated pool untouched");
        check(CityPondSafety.inspect(w,pos(0,65,0)).status()==CityPondStatus.NO_LAVA,"repeat operation idempotent");

        check(CampaignCityPonds.automaticDecision(64,128,128)==1,"64-block conversion fits actual default 128-write budget");
        check(CampaignCityPonds.automaticDecision(64,127,128)==0,"remaining budget cannot be exceeded by an atomic conversion");
        check(CampaignCityPonds.automaticDecision(65,4000,4000)==-1,"larger automatic pond uses fill-only path");
        check(CampaignCityPonds.automaticDecision(16,31,31)==-1,"low configured budget uses fill-only, not permanent waiting");
        CampaignCityPonds controller=new CampaignCityPonds();
        CampaignCityPondStep omitted=controller.omitScenery(7,"test protected pond",0);
        check(omitted.ready(),"permanent refusal cannot stall whole chunk");
        check(controller.skipScenery(7,true,false,Blocks.OAK_LOG.defaultBlockState()),"unsafe nature omitted");
        check(controller.skipScenery(7,false,true,Blocks.STONE_BRICKS.defaultBlockState()),"unsafe embankment omitted");
        check(!controller.skipScenery(7,false,false,Blocks.STONE_BRICKS.defaultBlockState()),"roads/building stone still builds");
        check(!controller.skipScenery(8,true,false,Blocks.OAK_LOG.defaultBlockState()),"unaffected chunk scenery stays");
        World fill=layered();CityPond component=CityPondSafety.inspect(fill,pos(0,65,0));
        CampaignCityPondFill job=new CampaignCityPondFill(0,component);int slices=0,total=0;
        while(job.next<job.pond.blocks().size()) {
            CityPondFillResult part=CityPondSafety.fill(fill,job.pond,job.next,17);
            check(part.writes()<=17,"fill slice obeys remaining tick budget");
            check(part.status()==CityPondStatus.READY,"ordinary larger pool fill succeeds");
            for(int i=0;i<part.next();i++)for(int j=part.next();j<job.pond.blocks().size();j++)
                check(job.pond.blocks().get(i).y()<=job.pond.blocks().get(j).y(),"bottom filled before top, including restart prefix");
            job.next=part.next();total+=part.writes();slices++;
        }
        check(total==80 && slices==5 && fill.waters==0,"larger basin becomes land in bounded slices, without mixing water and remaining lava");
        for(CityPondPos cell:component.blocks())check(fill.block(cell).is(Blocks.DIRT),"whole larger pool filled");
        check(fill.block(pos(20,65,20)).is(Blocks.LAVA),"fill does not reach unrelated pool");

        World unloaded=layered();unloaded.unloaded.add(pos(8,63,0));refused(unloaded,CityPondStatus.UNLOADED,pos(0,65,0));
        World protectedPool=layered();protectedPool.protectedCells.add(pos(7,63,0));refused(protectedPool,CityPondStatus.PROTECTED,pos(0,65,0));
        World outside=layered();outside.maxX=4;refused(outside,CityPondStatus.OUTSIDE,pos(0,65,0));
        World unknown=layered();unknown.unknown.add(pos(-3,65,0));refused(unknown,CityPondStatus.OTHER_FLUID,pos(0,65,0));
        World deep=new World();for(int y=0;y<=17;y++)deep.lava(0,y,0);refused(deep,CityPondStatus.OUTSIDE,pos(0,17,0));
        World big=new World();for(int x=0;x<=32;x++)for(int z=0;z<=32;z++)big.lava(x,64,z);
        refused(big,CityPondStatus.TOO_LARGE,pos(0,64,0));check(big.reads<=7*CityPondSafety.MAX_BLOCKS+1,"oversized search is bounded");
        World changed=layered();CityPond q=CityPondSafety.inspect(changed,pos(0,65,0));changed.blocks.put(pos(0,65,0),Blocks.DIRT.defaultBlockState());
        check(CityPondSafety.apply(changed,q).status()==CityPondStatus.CHANGED && changed.writes==0,"changed preflight causes no writes");
        World failing=layered();q=CityPondSafety.inspect(failing,pos(0,65,0));failing.failSeal=3;a=CityPondSafety.apply(failing,q);
        check(a.status()==CityPondStatus.WRITE_FAILED && failing.waters==0,"failed isolation never starts water pass");
        World failedWater=layered();q=CityPondSafety.inspect(failedWater,pos(0,65,0));failedWater.mustSeal=new HashSet<>(q.blocks());failedWater.failWater=2;
        a=CityPondSafety.apply(failedWater,q);check(a.status()==CityPondStatus.WRITE_FAILED,"water failure reported");
        for(CityPondPos cell:q.blocks())check(!failedWater.block(cell).is(Blocks.LAVA),"water failure leaves only water/dirt in selected pond");

        CampaignRoadJournal journal=new CampaignRoadJournal();long k=BlockPos.asLong(0,64,0);
        journal.prior.put(k,Block.getId(Blocks.LAVA.defaultBlockState()));journal.placed.put(k,Block.getId(Blocks.WATER.defaultBlockState()));
        check(CampaignCityPonds.preparedPondBlock(journal,k,Blocks.WATER.defaultBlockState()),"planned underwater decoration can follow conversion");
        check(!CampaignCityPonds.preparedPondBlock(journal,k,Blocks.AIR.defaultBlockState()),"later mined water not revived");
        journal.placed.put(k,Block.getId(Blocks.SEAGRASS.defaultBlockState()));
        check(!CampaignCityPonds.preparedPondBlock(journal,k,Blocks.WATER.defaultBlockState()),"finished or mined seagrass not replayed");
        journal.prior.put(k,Block.getId(Blocks.STONE.defaultBlockState()));journal.placed.put(k,Block.getId(Blocks.WATER.defaultBlockState()));
        check(!CampaignCityPonds.preparedPondBlock(journal,k,Blocks.WATER.defaultBlockState()),"unrelated journaled water retains written-once protection");
        journal.prior.put(k,Block.getId(Blocks.LAVA.defaultBlockState()));journal.placed.put(k,Block.getId(Blocks.DIRT.defaultBlockState()));
        check(CampaignCityPonds.preparedPondBlock(journal,k,Blocks.DIRT.defaultBlockState()),"filled pond can receive planned paving without a journal conflict");
        System.out.println("PASS checks="+checks+" actualProduction=CityPondSafety,CampaignCityPonds,CampaignCityWork actualMC=BlockState,FluidState,BlockIDs commandAdapterCompile=true liveServerLevel=false");
        System.out.println("BOUNDARIES campaign services/data in compile fixtures; no Forge startup, actual chunk writes, undo disk IO or client fluid-tick observation claimed.");
    }
}
