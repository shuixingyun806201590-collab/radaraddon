package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import java.nio.file.*;
import com.yourname.radaraddon.ai.tac.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Run on the mod compile output with -ea. No server, player or Minecraft registry needed. */
public final class AirCorpsChecks {
    public static void main(String[] args)throws Exception{
        int[] towns=new int[CityDefense.values().length];
        for(int i=0;i<CampaignCityData.SLOTS;i++)for(long seed=0;seed<64;seed++){
            CityDefense pair=CityDefense.forSite(i,seed);
            assert pair==CityDefense.forSite(i,seed);
            assert pair.first!=pair.second && !pair.has(CityCorps.SPECIAL);
            towns[pair.ordinal()]++;
        }
        for(CityDefense pair:CityDefense.values()){
            assert towns[pair.ordinal()]>0 && pair.total(0)==0 && pair.owner(-1)==null;
            for(int raw=1;raw<=96;raw++){
                assert pair.total(raw)>=pair.total(raw-1);
                assert pair.total(raw)<=Math.max(raw,pair.total(1));
                for(CityCorps corps:List.of(pair.first,pair.second)){
                    int n=corps.strength();
                    assert pair.owner(corps.template().order)==corps;
                    assert pair.quota(raw,corps)>=n && pair.quota(raw,corps)%n==0;
                }
            }
            assert pair.vehicleCap()==1;
            assert pair.nextVehicle(true,true,true,true,1)==null;
            assert pair.nextVehicle(true,true,true,true,2)==null;
            if(pair.has(CityCorps.MECHANIZED)){
                assert CityDefense.N90.equals(pair.nextVehicle(true,true,true,true,0));
                assert CityDefense.Z90.equals(pair.nextVehicle(false,true,true,true,0));
                assert CityDefense.N90.equals(pair.nextVehicle(true,false,false,false,0));
                assert pair.nextVehicle(false,false,false,false,0)==null;
            }
        }
        var g=CityDefense.GROUND;
        assert g.total(15)==19 && CityDefense.MOBILE.total(15)==18 && CityDefense.GUARD.total(15)==11;
        assert CityDefense.N54.equals(g.nextVehicle(false,false,true,false,0));
        assert CityDefense.IFV.equals(g.nextVehicle(false,false,false,true,0));
        assert CityDefense.N54.equals(CityDefense.MOBILE.nextVehicle(true,true,true,true,0));
        assert CityDefense.IFV.equals(CityDefense.MOBILE.nextVehicle(false,false,false,true,0));
        assert CityDefense.GUARD.nextVehicle(false,false,true,true,0)==null;
        long[] slots=CityDefense.trackPair(new long[0],10,11,12);
        slots=CityDefense.trackPair(slots,50,0,12);
        assert slots[2]==3650 && slots[3]==0;
        slots=CityDefense.trackPair(slots,80,0,0);
        assert slots[2]==3650 && slots[3]==3680;
        assert Arrays.equals(slots,CityDefense.trackPair(slots,120,0,0));
        assert CityDefense.trackPair(slots,3650,27,0)[3]==3680;
        checkFlights();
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
        // The ordinary airborne roster is five riflemen since 3920e349f4.
        assert Arrays.equals(roster,new int[]{0,0,0,0,0}) && roster.length<=AirdropCatalog.SEATS;
        for(int i=0;i<roster.length;i++)for(int seed=0;seed<2;seed++)
            assert SoldierOutfit.select(roster[i],false,i,true,false,seed)==SoldierOutfit.AIRBORNE*2+seed;
        for(int i=0;i<16;i++){
            boolean enabled=(i&1)!=0,busy=(i&2)!=0;
            int room=(i&4)!=0?5:4;
            assert AirCorps.canLift(enabled,busy,room,5,(i&8)!=0?900:899)==(i==13);
            assert AirCorps.canLift(enabled,busy,room,5,(i&8)!=0?180:179,180)==(i==13);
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

    private static void checkFlights(){
        for(int span:new int[]{1,14,60})for(double range:new double[]{72,150,350,1200}){
            HeliBody b=new HeliBody(new TacV(0,55,-range),TacV.ZERO,Math.PI,0);
            HeliMemory m=new HeliMemory();
            HeliPicture p=new HeliPicture();
            p.kind=HeliPlanner.KIND_GUN;p.hasTarget=true;p.landTarget=true;p.tSpan=span;
            int fired=0;
            for(int i=0;i<1500;i++){
                p.t=i*.05;p.pos=b.pos;p.vel=b.vel;p.yaw=b.yaw;p.pitch=b.pitch;
                p.agl=p.aglAhead=b.pos.y;
                HeliCommand cmd=HeliPlanner.plan(p,m);
                assert cmd.mode!=HeliMode.RUN && cmd.mode!=HeliMode.BREAK;
                if(cmd.fireGun)fired++;
                b.step(cmd.vel,cmd.yaw,cmd.pitch);
                assert b.pos.z<0 && Math.abs(b.pos.x)<1;
            }
            assert fired>0 && b.pos.flat().len()>=130 && b.pos.flat().len()<=170;
            p.los=false;assert !HeliPlanner.plan(p,m).fireGun;
            p.aglAhead=5;assert HeliPlanner.plan(p,m).mode==HeliMode.FLOOR;
        }
        HeliPicture sea=new HeliPicture();
        sea.hasTarget=true;sea.tSpan=50;sea.pos=new TacV(0,55,-420);
        HeliMemory mem=new HeliMemory();
        assert HeliPlanner.plan(sea,mem).mode==HeliMode.RUN;
        sea.landTarget=true;assert HeliPlanner.plan(sea,mem).mode==HeliMode.TRANSIT;
        System.out.println("PASS land hover, approach, separation from sea runs, blocked sight and floor recovery");
    }
}
