package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.city.CityHeights;
import net.minecraft.nbt.CompoundTag;

public class CityDispatchCheck {
    public static void main(String[] args) throws Exception {
        if(!CityDispatch.covered(3959,3959)||CityDispatch.covered(3958,3959)||CityDispatch.covered(0,0))
            throw new AssertionError("shape checkpoint admission");
        if (args.length>0) {
            var tag=net.minecraft.nbt.NbtIo.readCompressed(new java.io.File(args[0])).getCompound("data");
            var cd=CampaignCityData.load(tag);
            int best=-1;
            double score=Double.POSITIVE_INFINITY;
            for(int k=0;k<cd.state.length;k++) if(cd.state[k]==CampaignCityData.SITED) {
                double rank=CityDispatch.rank(Math.hypot(cd.x[k]+3425.679,cd.z[k]-15135.944),cd.radius[k],
                        com.yourname.radaraddon.campaign.city.CityParams.capitalRadius(cd.radius[k]),false,cd.captureAt[k]>0,160);
                if(rank<score){best=k;score=rank;}
            }
            var reloaded=CampaignCityData.load(cd.save(new CompoundTag()));
            if(best!=8 || reloaded.shapeCursor[0]!=cd.shapeCursor[0] || reloaded.doneChunks[0].size()!=2531)
                throw new AssertionError("unexpected world or order");
            System.out.println("READ-ONLY world: next site "+best+", shape checkpoint "+cd.shapeCursor[0]+"/"+cd.shapeTotal[0]);
        }
        double capital=CityDispatch.rank(Math.hypot(-3688+3425,15044-15135),671,true,false,false,160);
        double town=CityDispatch.rank(Math.hypot(-20449+3425,21843-15135),456,false,false,true,160);
        if (!(capital<town)) throw new AssertionError();
        for (int first=0;first<64;first++) {
            boolean[] seen=new boolean[64];
            for(int k=0;k<64;k++) {
                int slot=CityDispatch.swap((first+k)%64,first,8);
                if (seen[slot] || (k==0 && slot!=8)) throw new AssertionError();
                seen[slot]=true;
            }
        }
        if (!CityDispatch.recovery(4,34,10,10) || CityDispatch.recovery(4,36,10,10)
                || CityDispatch.recovery(4,30,32_000_000,10) || CityDispatch.recovery(5,12,10,10)) throw new AssertionError();
        CampaignCityData data=new CampaignCityData();
        int n=CityHeights.span(456);
        data.state[4]=CampaignCityData.SITED;
        data.radius[4]=456;
        data.x[4]=-20449;data.z[4]=21843;
        data.capture[4]=new CityHeights(data.x[4]-n/2,data.z[4]-n/2,n,63);
        data.capture[4].ground[4]=87;
        data.capture[4].blocked.add(55L);
        data.captureAt[4]=127;
        for(int slot:new int[]{0,8,12}){
            data.state[slot]=CampaignCityData.BUILDING;data.shapeTotal[slot]=3959;
            data.heights[slot]=new CityHeights(0,0,8,63);
            data.shapeCursor[slot]=slot==0?876:0;
            for(long i=0;i<3959;i++)data.doneChunks[slot].add(i);
        }
        var restored=CampaignCityData.load(data.save(new CompoundTag()));
        for(int slot:new int[]{0,8,12})if(!CampaignCityBuild.background(restored,slot))
            throw new AssertionError("tail blocked admission "+slot);
        restored.doneChunks[8].remove(1L);
        if(CampaignCityBuild.background(restored,8))throw new AssertionError("incomplete town");
        if(restored.heights[4]!=null || restored.captureAt[4]!=127 || restored.capture[4].ground[4]!=87
                || !restored.capture[4].blocked.contains(55L))throw new AssertionError();
        restored.unsite(4);
        if(restored.capture[4]!=null || restored.captureAt[4]!=0)throw new AssertionError();
        System.out.println("PASS 64 start offsets, city 8 before 4, budget gates, partial survey NBT and reset");
    }
}
