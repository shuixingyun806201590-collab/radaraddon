package com.yourname.radaraddon.campaign;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.Comparator;

/** /campaign debug：逐环列出"为什么节点没打我/HUD 没警告"，给实测排查用。 */
public final class CampaignDebug {
    private CampaignDebug(){}
    static String objectives(ServerLevel level,CampaignSavedData d,CampaignNode n){
        var radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);
        String repair=n.pacRepairAt<0?"无维修计划":"维修剩余 "+((Math.max(0,n.pacRepairAt-d.clock)+19)/20)+" 秒";
        var text=new StringBuilder("硬目标 · 雷达").append(n.radarOffline||radar!=null&&!radar.alive()?"离线":
                radar==null?"未部署":"在线").append(n.radarOffline?"（离线标记开）":"（离线标记关）")
                .append(" · ").append(n.disabled?"已结算，停止维修":repair);
        if(n.targets==null){
            double range=NodeSites.placeDistance(d);
            String why=n.disabled?"已停建":n.radarOffline||n.pacRepairAt>=0?"防空瘫痪":
                    CampaignBases.nearFlat(level,n.pos)>range?"超出布置距离 "+(int)range+" 格":
                    !n.placed||n.placing?"基地尚未放置":n.invulnUntil>d.clock?"保护期内":"等待施工调度";
            return text+" · 未开工（"+why+"）";
        }
        for(int i=0;i<NodeObjectives.COUNT;i++){
            var slot=n.targets.sites[i];
            String status=slot.lost?"已毁":slot.built?"已建":slot.blocked?"阻塞":
                    !slot.selected?(slot.attempt>0?"拒建("+slot.attempt+"/"+NodeObjectives.LIMIT+")":"待选址"):
                    !NodeSiteWork.resident(level,i,(int)Math.floor(n.pos.x)+slot.x,(int)Math.floor(n.pos.z)+slot.z)?"待加载区块":
                    (n.disabled||n.radarOffline||n.pacRepairAt>=0?"停工(":"施工中(")+slot.cursor+")";
            text.append(" · ").append(i).append("号").append(status);
        }
        return text.toString();
    }
    public static int report(CommandSourceStack s){
        ServerPlayer p;try{p=s.getPlayerOrException();}catch(Exception e){s.sendFailure(Component.literal("需要玩家执行"));return 0;}
        ServerLevel l=s.getServer().overworld();CampaignSavedData d=CampaignSavedData.get(l);
        line(s,"§b[战役诊断] 战役 "+(!d.enabled?"§c停用（OP 执行 /campaign enable）":d.paused?"§e暂停":"§a运行")+"§b · 你在"+(p.serverLevel()==l?"主世界":"§c其他维度"));
        line(s,terrainLine(l));
        if(p.serverLevel()!=l){line(s,"§c战役只在主世界运行，回主世界再查");return 1;}
        long ship=CampaignIntel.playerShip(p);line(s,"载具识别 "+CampaignPlayerShip.how(p));line(s,CampaignIntel.playerPosReport(p));
        line(s,"载具 "+(ship==0?"无（按人算：空中 2500 格/地面 900 格内有视线就会被发现）":"#"+ship)+"§r · 在天上 "+CampaignIntel.airborne(l,p)
            +" · 豁免 "+(CampaignIntel.exempt(d,p)?"§c是（创造/旁观；测试可 /campaign config engage_creative 1）":"否")+"§r · 挂架已装填 "+CampaignIntel.armed(l,p));
        Vec3 pos=CampaignIntel.playerPos(p);int zone=-1;for(int i=0;i<d.regions.size();i++)if(d.regions.get(i).contains(pos.x,pos.z))zone=i;
        line(s,layoutLine(d));
        line(s,"所在控制区 "+(zone<0?"无（中立区：只有已经和你交火的单位会追你）":"#"+zone));
        CampaignNode n=d.nodes.values().stream().min(Comparator.comparingDouble(x->x.pos.distanceToSqr(pos))).orElse(null);
        if(n==null){line(s,"§c没有节点");return 1;}
        line(s,"最近节点 #"+n.id+" "+n.type+" 区#"+n.zone+" 距离 "+(int)Math.hypot(n.pos.x-pos.x,n.pos.z-pos.z)+" 格"+(n.disabled?" §c(已摧毁，重建中)":"")+(n.placed?" · 方块已放置":" · §e方块未放置"+(n.diagnostic.isEmpty()?"（水平 "+(int)NodeSites.placeDistance(d)+" 格内才布置）":"："+n.diagnostic)));
        CampaignUnit radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);
        if(radar==null||!radar.alive())line(s,"§c雷达已毁：节点看不见、不能制导");
        else{
            boolean sees=CampaignIntel.enemySees(l,radar,p,com.yourname.radaraddon.fleet.FleetRound.PAC2.range,false); // look only: no DET warning from running debug
            line(s,"雷达 "+(radar.radiating?"开机":"§e关机（躲反辐射）")+"§r · 现在看得见你 "+sees+" · 跟踪你 "+p.getUUID().equals(radar.hostile)
                +" · 最后看到 "+(radar.lastSeen<=0?"从未":(d.clock-radar.lastSeen)/20+" 秒前"));
        }
        StringBuilder ammo=new StringBuilder();
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile())ammo.append(u.kind.name()).append(u.alive()?"":"(毁)").append(u.kind==CampaignKind.PAC2||u.kind==CampaignKind.PAC3||u.kind==CampaignKind.ASM?"×"+u.ammo:"").append(' ');
        line(s,"部件 "+ammo.toString().trim());
        if(NodeSites.eligible(n)||n.targets!=null)line(s,objectives(l,d,n));
        line(s,"战斗 "+(n.battleStart<0?"未开战":"已开战 "+(d.clock-n.battleStart)/20+" 秒，增援 "+n.dispatched+"/"+Math.max(0,n.reinforcementBudget))+" · 预备队 "+n.reserve);
        CampaignUnit near=d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()).min(Comparator.comparingDouble(u->u.pos.distanceToSqr(pos))).orElse(null);
        if(near!=null){long live=d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()&&!u.representation.equals("VIRTUAL")).count();
            line(s,"最近敌机/舰 #"+near.contact+" "+near.kind+" "+near.representation+" 距离 "+(int)near.pos.distanceTo(pos)+" 格 任务 "+near.task+(near.diagnostic.isEmpty()?"":" 诊断 "+near.diagnostic)+"（"+(int)d.config.get("materialize")+" 格内刷成真 VS 载具）");
            StringBuilder lives=new StringBuilder();d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()&&!u.representation.equals("VIRTUAL")).sorted(Comparator.comparingDouble(u->u.pos.distanceToSqr(pos))).limit(8)
                .forEach(u->lives.append(" ").append(u.kind).append(u.shell?"[壳]":"").append(u.representation.equals("LIVE")?"":"("+u.representation+")").append(" ").append((int)u.pos.distanceTo(pos)).append("格").append(u.diagnostic.isEmpty()?"":"["+u.diagnostic+"]"));
            line(s,"实体化 "+live+"/"+(int)d.config.get("live_limit")+" ·"+lives+(d.spawnWhy.isEmpty()?"":" · 等待："+d.spawnWhy)+(near.spawnFails>0?" · 该单位失败 "+near.spawnFails+" 次，"+Math.max(0,(near.spawnRetryAt-d.clock)/20)+" 秒后重试（"+near.diagnostic+"）":""));}
        // Nearest real (live) enemy aircraft: is it engaging, does it see you, may it fire, who flies it.
        CampaignUnit air=d.units.values().stream().filter(u->u.alive()&&u.live()&&(u.kind==CampaignKind.FIGHTER||u.kind==CampaignKind.BOMBER||u.kind==CampaignKind.HELI)).min(Comparator.comparingDouble(u->u.pos.distanceToSqr(pos))).orElse(null);
        if(air!=null){long seen=d.clock-air.trackSeen;long target=CampaignBodies.focus(l,air.shipId);
            line(s,"最近实体敌机 "+air.kind+" #"+air.shipId+" "+(int)air.pos.distanceTo(pos)+" 格 · 任务 "+air.task+" · 目标是你 "+p.getUUID().equals(air.hostile)
                +" · 上次看见你 "+(seen>100000?"从未":seen/20+" 秒前")+" · 可开火 "+(target>0&&CampaignBodies.permits(l,air.shipId,target))
                +" · 驾驶 "+(CampaignBodies.holdsPilotNow(l,air)?"战役接管":"放手攻击")+(com.yourname.radaraddon.ai.BvrAirGhost.isPiloted(air.shipId)?"(radaraddon 飞控)":"(TAOV 原生)")
                +" · 弹 "+air.ammo+(air.loadoutKnown?"":"(挂架未识别)")+(air.diagnostic.isEmpty()?"":" · "+air.diagnostic));}
        // Helicopters (user 10-23 "never saw one"): how many exist, the nearest one, and why it is not coming for you.
        long helis=d.units.values().stream().filter(u->u.alive()&&u.kind==CampaignKind.HELI).count();
        CampaignUnit heli=d.units.values().stream().filter(u->u.alive()&&u.kind==CampaignKind.HELI).min(Comparator.comparingDouble(u->u.pos.distanceToSqr(pos))).orElse(null);
        line(s,"直升机 "+helis+" 架"+(heli==null?"（巡逻周期里出，本区无存活直升机时每轮 1/2）":" · 最近 "+heli.representation+" "+(int)heli.pos.distanceTo(pos)+" 格 · 任务 "+heli.task
            +(heli.diagnostic.isEmpty()?"":" · "+heli.diagnostic))+(CampaignIntel.airborne(l,p)?" · 你在空中：直升机只打船和步行玩家，不追飞机":""));
        // Fire control per weapon type: the nearest PAC and coastal battery, why they are (not) shooting.
        for(String type:new String[]{"PAC","COASTAL"}){
            CampaignNode f=d.nodes.values().stream().filter(x->x.type.equals(type)&&!x.disabled).min(Comparator.comparingDouble(x->x.pos.distanceToSqr(pos))).orElse(null);
            if(f==null){line(s,(type.equals("PAC")?"防空":"岸舰")+"火控：§c没有这类节点");continue;}
            StringBuilder rounds=new StringBuilder();for(CampaignUnit u:d.units.values())if(u.node==f.id&&u.alive()&&(u.kind==CampaignKind.PAC2||u.kind==CampaignKind.PAC3||u.kind==CampaignKind.ASM))rounds.append(u.kind.name()).append("×").append(u.ammo).append(d.clock<u.restartAfter?"(冷却)":"").append(' ');
            line(s,(type.equals("PAC")?"防空":"岸舰")+"火控 #"+f.id+" 区#"+f.zone+" 距离 "+(int)Math.hypot(f.pos.x-pos.x,f.pos.z-pos.z)+" 格 · "+(f.fireWhy.isEmpty()?"待机":f.fireWhy)+" · "+rounds.toString().trim()
                +(type.equals("COASTAL")?" · 射程 "+(int)d.config.get("asm_range"):""));
        }
        if(zone>=0){int z=zone;StringBuilder mix=new StringBuilder();for(CampaignNode x:d.nodes.values())if(x.zone==z)mix.append(x.type).append(x.disabled?"(毁)":"").append(' ');line(s,"本区节点 "+mix.toString().trim());}
        line(s,"HUD 警告最后发送 "+CampaignThreats.lastSent(p,l.getGameTime()));
        line(s,CampaignScars.status());
        for(String road:CampaignRoads.status(l).split("\n"))line(s,road);
        return 1;
    }
    /** ZONE-1: layout (single or four zones); single: quadrant, centre, area, nearest distance to the origin, the 12 vertices. */
    static String layoutLine(CampaignSavedData d){
        if(d.layout!=CampaignSingleZone.LAYOUT_SINGLE)return "布局 4 区（旧战役）";
        if(d.regions.isEmpty())return "布局 单区（区数据缺失）";
        CampaignRegion r=d.regions.get(0);int[] q=d.zoneQuad;StringBuilder v=new StringBuilder();
        for(int i=0;i<r.x.length;i++)v.append(i==0?"":" ").append('(').append(Math.round(r.x[i])).append(',').append(Math.round(r.z[i])).append(')');
        String quad=q.length>=3?"象限 "+q[0]+"（"+(CampaignSingleZone.qx(q[0])>0?"+x":"-x")+(CampaignSingleZone.qz(q[0])>0?"+z":"-z")+"）· 中心 ("+q[1]+","+q[2]+")":"象限 ?";
        return "布局 单区 · "+quad+" · 面积 "+Math.round(CampaignSingleZone.area(r.x,r.z)/1e6)+" km² · 离原点最近 "+Math.round(CampaignSingleZone.distance(r.x,r.z,0,0))+" 格 · 顶点 "+v;
    }
    /** Terrain is selected before world generation, independently of /campaign enable. */
    static String terrainLine(ServerLevel level){
        if(level.dimension()!=net.minecraft.world.level.Level.OVERWORLD)return "大陆地形 §r仅作用于主世界战区及附近；当前维度保留原生成器";
        var packs=level.getServer().getWorldData().getDataConfiguration().dataPacks();
        boolean continent=packs.getEnabled().contains(com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy.CONTINENT);
        boolean legacy=packs.getEnabled().contains(com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy.LEGACY);
        if(continent&&legacy)return "大陆地形 §c配置冲突：TERR-1 与 TERR-2 同时启用";
        if(!continent&&!legacy)return "大陆地形 §e未启用"+
            (packs.getDisabled().contains(com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy.CONTINENT)?"（存档已禁用）":"（按当前世界生成器）");
        var terrain=com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(level.getServer(),level.getSeed());
        if(terrain==null)return "大陆地形 §c尚未就绪：未取得当前世界的地形快照";
        if(terrain.table()==null||continent&&terrain.guide()==null)return "大陆地形 §e不适用于当前生成器或高度/海平面设置；保留原地形（详见 TERR2 启动日志）";
        String mode=continent?"TERR-2 v"+terrain.guide().version:"旧 TERR-1";
        return "大陆地形 §a已启用（"+mode+"）§r · "+(continent?"仅战区及附近240格，区外沿用原主世界；":"")+"远景同步，已生成区块保留";
    }
    private static void line(CommandSourceStack s,String t){s.sendSuccess(()->Component.literal(t),false);}
}

