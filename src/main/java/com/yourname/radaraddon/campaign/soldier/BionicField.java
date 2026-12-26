package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignNuke;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.limb.BionicSounds;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.WeatherSample;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Per-operator work. Only allocated for the two specialist squads. */
final class BionicField {
    private long checkWeather,nextHiss,nextScreen,nextVantage;
    private boolean filter;
    private WeatherSample weather;

    boolean filtered(ServerLevel level,SoldierMob actor){
        long now=level.getGameTime();
        if(now<checkWeather)return filter;
        checkWeather=now+20;
        var campaign=CampaignSavedData.get(level);
        double haze=campaign.enabled?CampaignNuke.exposure(campaign,actor.getX(),actor.getZ()):0;
        double rain,storm;
        if(RegionalWeatherAccess.enabled(level)){
            if(weather==null)weather=new WeatherSample();
            RegionalWeatherAccess.sample(level,0,actor.getX(),actor.getZ(),weather);
            rain=weather.rain;
            storm=weather.storm;
        }else{
            rain=level.getRainLevel(1);
            storm=level.getThunderLevel(1);
        }
        boolean smoke=SquadSmoke.inside(level,actor.getEyePosition());
        filter=BionicMask.active(smoke,haze,rain,storm);
        if(nextHiss==0)nextHiss=now+actor.member()*17L;
        if(BionicMask.breathing(smoke,haze) && now>=nextHiss){
            BionicSounds.play(level,actor.position(),"respirator_hiss");
            nextHiss=now+110+level.random.nextInt(90);
        }
        return filter;
    }
    void screen(ServerLevel level,SoldierMob actor,SoldierSquad squad,Vec3 threat){
        long now=level.getGameTime();
        if(now<nextScreen || actor.smokeSpent || actor.smoking() || actor.smokeReserved
                || squad==null || squad.smokeSpent || squad.grenades.busy(now))return;
        double distance=actor.distanceToSqr(threat);
        if(distance<36 || distance>38*38)return;
        nextScreen=now+25;
        SquadSmoke.command(level,List.of(actor),threat);
    }

    /** Borrow one normal march path slot. A roof is only selected if the navigator can actually reach it. */
    boolean climb(ServerLevel level,SoldierMob actor,SoldierWorld ground,SoldierSquad squad,long now){
        if(now<nextVantage || squad==null || !actor.onGround() || !actor.hasGoal())return false;
        nextVantage=now+160+level.random.nextInt(40);
        BlockPos best=null;
        double score=0;
        double start=Math.hypot(actor.goalX()-actor.getX(),actor.goalZ()-actor.getZ());
        for(int r=4;r<=16;r+=4)for(int i=0;i<8;i++){
            double angle=i*Math.PI/4;
            int x=actor.getBlockX()+(int)Math.round(r*Math.cos(angle));
            int z=actor.getBlockZ()+(int)Math.round(r*Math.sin(angle));
            if(!ground.loaded(x,z))continue;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            double gain=y-actor.getY(),remaining=Math.hypot(actor.goalX()-x-.5,actor.goalZ()-z-.5);
            if(gain<2 || gain>12 || remaining>start+6 || !ground.standable(x,y,z)
                    || !squad.claims.free(x+.5,y,z+.5,actor.member(),now))continue;
            double value=gain+.35*(start-remaining)-.15*r;
            if(value>score && level.getWorldBorder().isWithinBounds(new BlockPos(x,y,z))){
                score=value; best=new BlockPos(x,y,z);
            }
        }
        if(best==null)return false;
        var nav=actor.getNavigation();
        var path=nav.createPath(best,0);
        if(path!=null && path.canReach() && nav.moveTo(path,1.15))
            squad.claims.claim(best.getX()+.5,best.getY(),best.getZ()+.5,actor.member(),now);
        return true; // Even an unreachable roof used this tick's single navigation budget.
    }
}
