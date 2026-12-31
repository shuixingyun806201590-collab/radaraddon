package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import java.util.*;

final class AirDisplay {
    private static final String[] STATE={"正常","受损","瘫痪","已占领"};
    private static final String[] ROLE={"","拦截","空袭","SEAD","护航","支援运输","高空压制"};
    static int open(CommandSourceStack source)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var p=source.getPlayerOrException();var l=source.getServer().overworld();var d=CampaignSavedData.get(l);
        if(!d.enabled||p.serverLevel()!=l){source.sendFailure(Component.literal("请在已启用战役的主世界查看。"));return 0;}
        d.air.observing.put(p.getUUID(),d.clock+3600);
        d.air.opening=p.getUUID();
        try{CampaignIntel.send(l,d,p,true);}finally{d.air.opening=null;}
        return 1;
    }
    static void alert(ServerLevel l,CampaignSavedData d){
        d.air.observing.values().removeIf(end->end<d.clock);
        for(var p:l.players()){
            var u=warning(l,d,p);
            Long old=d.air.alarm.get(p.getUUID());
            if(u==null){
                if(old!=null){
                    d.air.alarm.remove(p.getUUID());
                    p.displayClientMessage(Component.literal("§a空袭警报解除"),true);
                }
            }else if(old==null||old!=u.air.flight){
                d.air.alarm.put(p.getUUID(),u.air.flight);
                p.playNotifySound(ModSounds.NUKE_SIREN_START.get(),SoundSource.HOSTILE,1,1);
            }
        }
        d.air.alarm.keySet().removeIf(id->l.getPlayerByUUID(id)==null);
    }
    private static CampaignUnit warning(ServerLevel l,CampaignSavedData d,ServerPlayer p){
        for(var u:d.units.values())if(raid(u)&&CampaignFront.flat(u.air.area,CampaignIntel.playerPos(p))<2400)return u;
        return null;
    }
    private static boolean raid(CampaignUnit u){
        return u.air!=null&&u.air.role==AirMission.BOMBS&&u.alive()&&u.task.equals("RAID");
    }
    private static void row(ListTag rows,String line){rows.add(StringTag.valueOf(line));}
    static void snapshot(ServerLevel l,CampaignSavedData d,ServerPlayer p,CompoundTag data,boolean open){
        boolean admin=d.air.observing.containsKey(p.getUUID())&&p.hasPermissions(2);
        var rows=new ListTag();
        if(admin){
            data.putBoolean("openAir",open&&p.getUUID().equals(d.air.opening));
            if(CampaignPacTest.active(d))row(rows,d.pacTestAir?"单节点 + 机场拦截":"单节点未启用机场  /campaign test air");
            row(rows,d.air.cycle.status(d.clock,d.config));
            row(rows,"在场战斗机 "+CampaignRuntime.aliveFighters(d)+" / "+CampaignRuntime.cap(d,CampaignKind.FIGHTER)+"    活动编队 "+AirCommand.activeFlights(d));
            row(rows,"调度  "+d.air.why+"   "+d.spawnWhy+d.air.cooldowns(d.clock));
            row(rows,"实体  "+CampaignShell.physics(d)+" / "+(int)d.config.get("live_limit")+"   远程外壳  "+CampaignShell.shells(d));
            for(var b:d.air.bases.values()){
                row(rows,"机场 "+b.slot+"  "+(AirCommand.constructed(CampaignCityData.get(l),b.slot)?STATE[b.state]:"施工中")+"   跑道 "+b.length+" m   缺口 "+Long.bitCount(b.missing)+"/60   下次起飞 "+Math.max(0,(b.nextLaunch-d.clock+19)/20)+" s");
                row(rows,"库存   普通 "+b.stock[0]+"/8    王牌 "+b.stock[1]+"/2    轰炸机 "+b.stock[2]+"/6");
            }
        }
        ListTag raids=null;int count=0;
        for(var u:d.units.values()){
            if(u.air==null||!u.alive())continue;
            var m=u.air;
            if(admin){
                String phase=m.taxi()?(d.clock<m.departure?"待飞":"起飞"):switch(u.task){
                    case "RETURN"->m.landingTick==0?"返航":m.landingTick<=AirRoute.FINAL?"降落":m.landingTick<=AirRoute.FINAL+AirRoute.ROLL?"滑行":"停稳";case "EGRESS"->"脱离";case "ENGAGE"->"接敌";case "RAID"->"进场";default->"搜索";};
                if(m.holding)phase="外围待命";
                String call=u.ace?"王牌":m.fighter()?u.blueprint.endsWith("FOX3")?"中距":"格斗":"支援";
                row(rows,ROLE[m.role]+" #"+(m.flight&65535)+"   "+call+"   "+phase+"   "+
                        (u.shell?"外壳":u.live()?"实体":"虚拟")+"   "+Math.round(u.vel.length())+" m/s   生成 "+Math.round(m.spawnMs*10)/10.0+" ms");
                if(!u.diagnostic.isBlank())row(rows,"  "+u.diagnostic);
            }
            if(!raid(u))continue;
            if(raids==null)raids=new ListTag();
            CompoundTag t=new CompoundTag();t.putLong("id",m.flight);
            t.putString("town",CampaignCitySiege.townName(CampaignCityData.get(l),m.town));
            CampaignUnit.vector(t,"p",u.pos);CampaignUnit.vector(t,"v",u.vel);raids.add(t);
            if(d.air.alarm.getOrDefault(p.getUUID(),-1L)==m.flight){data.putString("airAlarm",t.getString("town"));count++;}
        }
        if(raids!=null)data.put("airRaids",raids);
        if(count!=0)data.putInt("airCount",count);
        if(admin)data.put("airStatus",rows);
    }
    private AirDisplay(){}
}
