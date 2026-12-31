package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import static com.yourname.radaraddon.campaign.CityCorps.*;
import static com.yourname.radaraddon.campaign.CityDefense.*;
import static com.yourname.radaraddon.campaign.soldier.SquadTemplate.ASH_FOG_WALKER;
import static com.yourname.radaraddon.campaign.soldier.SquadTemplate.SPIDER_HERDER;

public final class BionicChecks {
    private static CityDefense old(int slot,long site){
        long x=site+0x9e3779b97f4a7c15L*(slot+1L);
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return switch(Math.floorMod(x^(x>>>31),3)){
            case 0 -> GROUND;
            case 1 -> MOBILE;
            default -> GUARD;
        };
    }
    public static void main(String[] args)throws Exception{
        assert BIONIC.ordinal()==4 && BIONIC.template()==SPIDER_HERDER;
        assert GROUND.ordinal()==0 && MOBILE.ordinal()==1 && GUARD.ordinal()==2;
        int[] counts=new int[CityDefense.values().length];
        for(int town=0;town<16;town++)for(int seed=-1024;seed<1024;seed++){
            var prior=old(town,seed);
            assert forSite(town,seed,true)==prior;
            var next=forSite(town,seed);
            assert next==prior || next==HUNTER;
            assert next==forSite(town,seed,false);
            counts[next.ordinal()]++;
        }
        for(int n:counts)assert n>7000 && n<9500;
        assert HUNTER.owner(23)==BIONIC && HUNTER.owner(24)==BIONIC && HUNTER.owner(13)==MOTORIZED;
        assert HUNTER.owner(14)==null && HUNTER.owner(0)==null;
        assert HUNTER.total(15)==24 && GROUND.total(15)==19 && MOBILE.total(15)==18 && GUARD.total(15)==11;
        for(var pair:CityDefense.values())for(int raw=0;raw<=255;raw++){
            int total=0;
            for(var roster:SquadTemplate.values()){
                int n=pair.subquota(raw,roster);
                assert n>=0 && n%roster.size()==0;
                if(pair.owner(roster.order)==null)assert n==0;
                total+=n;
            }
            assert total==pair.total(raw);
            assert total>=pair.total(raw-1) && total<=Math.max(raw,pair.total(1));
            assert pair.subquota(raw,SPIDER_HERDER)/5==pair.subquota(raw,ASH_FOG_WALKER)/6;
        }
        assert HUNTER.vehicleCap()==1 && HUNTER.sharedMotor();
        assert S50.equals(HUNTER.nextVehicle(true,false,true,false,0));
        assert N54.equals(HUNTER.nextVehicle(false,false,true,false,0));
        assert IFV.equals(HUNTER.nextVehicle(false,false,false,true,0));
        assert HUNTER.nextVehicle(false,true,false,false,0)==null;
        assert HUNTER.nextVehicle(true,true,true,true,1)==null;
        assert HUNTER.nextVehicle(true,true,true,true,2)==null;
        long[] slot=trackPair(new long[0],0,99,0);
        assert Arrays.equals(slot,trackPair(slot,25,99,0));
        slot=trackPair(slot,70,0,0);
        assert slot[2]==70+MotorRoster.DELAY && slot[3]==0;
        assert Arrays.equals(slot,trackPair(slot,300,0,0));
        var badge=ImageIO.read(Path.of("src/main/resources/assets/radaraddon/textures/gui/bionic.png").toFile());
        assert badge.getWidth()==1024 && badge.getHeight()==1024 && badge.getRGB(0,0)==0;
        // T6 final art has an open diamond pupil, a solid iris, gear tooth, wings and bottom star.
        assert badge.getRGB(512,473)==0 && badge.getRGB(512,448)==0;
        for (int[] at : new int[][]{{512,400},{512,223},{152,278},{872,278},{512,787}})
            assert badge.getRGB(at[0],at[1])==0xffe4fcee;
        int coverage=0;
        for (int y=0;y<1024;y++) for(int x=0;x<1024;x++) {
            int pixel=badge.getRGB(x,y);
            if (pixel==0) continue;
            assert (pixel & 0xffffff)==0xe4fcee;
            if ((pixel>>>24)==255) coverage++;
        }
        assert coverage>220000 && coverage<250000;
        System.out.println("PASS 32768 old and new sites "+Arrays.toString(counts)+", quotas, hull slots, badge");
    }
}
