package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Run on the mod compile output with -ea. No server, player or Minecraft registry needed. */
public final class AirCorpsChecks {
    public static void main(String[] args)throws Exception{
        int[] towns=new int[3];
        for(int i=0;i<CampaignCityData.SLOTS;i++){
            int n=i/CampaignCityData.ZONES;
            var corps=CityCorps.forTown(i);
            assert corps==(n%3==2?CityCorps.AIR_ASSAULT:n%2==0?CityCorps.MOTORIZED:CityCorps.MECHANIZED);
            towns[corps.ordinal()]++;
        }
        assert CityCorps.forTown(-1)==CityCorps.MOTORIZED && CityCorps.forTown(CampaignCityData.SLOTS)==CityCorps.MOTORIZED;
        assert CityCorps.AIR_ASSAULT.title.equals("空降部队");
        String names=Files.readString(Path.of("src/main/resources/data/radaraddon/ai_vehicles/bundled.json"));
        var all=new HashSet<>(AirCorps.JETS);
        all.addAll(AirCorps.HELIS);
        all.add(AirCorps.AA);
        assert all.size()==9;
        for(String key:all){
            assert AirCorps.flies(key);
            assert names.contains("\"name\":\""+key.substring(8)+"\""):key;
        }
        assert !AirCorps.flies("default:jh17-nuke") && !AirCorps.flies("default:noxes-jdam") && !AirCorps.flies(null);
        assert AirdropCatalog.BLUEPRINT.equals("para-transport") && names.contains(AirdropCatalog.BLUEPRINT);
        int[] roster=SquadTemplate.INFANTRY.roster(0);
        assert Arrays.equals(roster,new int[]{0,0,0,0,1}) && roster.length<=AirdropCatalog.SEATS;
        for(int i=0;i<roster.length;i++)for(int seed=0;seed<2;seed++)
            assert SoldierOutfit.select(roster[i],false,i,true,false,seed)==SoldierOutfit.AIRBORNE*2+seed;
        for(int i=0;i<16;i++){
            boolean enabled=(i&1)!=0,busy=(i&2)!=0;
            int room=(i&4)!=0?5:4;
            assert AirCorps.canLift(enabled,busy,room,5,(i&8)!=0?900:899)==(i==13);
        }
        int[] events=new int[6];
        for(int i=0;i<256;i++){
            SiegeDirectorInput in=new SiegeDirectorInput();
            in.airborne=true;in.players=1+i%6;in.sectors=8;in.held=1;in.frontTarget=1;
            in.playersFlying=(i&1)!=0;in.playersInVehicles=(i&2)!=0;in.capital=(i&4)!=0;
            in.infantry=true;in.liveInfantry=0;
            SiegeDirector dir=new SiegeDirector(i);
            for(int j=0;j<720;j++){
                SiegeOrder order=dir.step(in,5);
                if(order!=null)events[order.kind]++;
            }
        }
        assert events[0]==0 && events[1]==0 && events[2]>0 && events[3]>0 && events[4]>0 && events[5]==0;
        var im=ImageIO.read(Path.of("src/main/resources/assets/radaraddon/textures/gui/airborne.png").toFile());
        assert im.getWidth()==im.getHeight() && im.getRGB(0,0)==0 && (im.getRGB(512,768)>>>24)>250;
        System.out.println("PASS towns "+Arrays.toString(towns)+" events "+Arrays.toString(events)+"; airframes, infantry, dress, cooldown and badge");
    }
}
