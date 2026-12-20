package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weather.*;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Closest commissioned station. No hidden city location or garrison information is transmitted. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class WeatherStation {
    private WeatherStation(){}
    private static final Map<ServerPlayer,Long> subscriptions=new WeakHashMap<>();
    static LiteralArgumentBuilder<CommandSourceStack> commands(){
        return Commands.literal("weather").executes(c->report(c.getSource(),false))
            .then(Commands.literal("city").executes(c->report(c.getSource(),true)))
            .then(Commands.literal("watch").executes(c->{
                var p=c.getSource().getPlayerOrException();
                boolean on=subscriptions.remove(p)==null;
                if(on)subscriptions.put(p,Long.MIN_VALUE);
                p.sendSystemMessage(Component.literal(on?"已订阅本地强天气预警，本次在线有效":"已关闭本地强天气预警"));
                return 1;
            }));
    }
    private static int report(CommandSourceStack src,boolean city) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player=src.getPlayerOrException();
        ServerLevel l=player.serverLevel();
        if(!RegionalWeatherAccess.enabled(l)){src.sendFailure(Component.literal("请在启用区域天气的主世界使用"));return 0;}
        Vec3 pos=VsPhysics.viewerPosition(player);
        double x=pos.x,z=pos.z,y=pos.y;
        String station="当前高度";
        if(city){
            var cd=CampaignCityData.get(l);
            double dist=Double.POSITIVE_INFINITY;
            int slot=-1;
            for(int i=0;i<cd.state.length;i++){
                if(!CampaignCityBuild.operational(cd,i))continue;
                double r=Math.hypot(x-cd.x[i],z-cd.z[i]);
                if(r<dist){slot=i;dist=r;}
            }
            if(slot<0){src.sendFailure(Component.literal("暂无已完工的城市气象站"));return 0;}
            String name=cd.charts[slot]==null?"":cd.charts[slot].getString("name");
            station=(name.isBlank()?"城镇 "+slot:name)+" 气象站 · 海平面";
            x=cd.x[slot];z=cd.z[slot];y=l.getSeaLevel()+2;
        }
        var s=new WeatherSample();
        var text=new StringBuilder("§b【"+station+"】§7 区域估算 · /weatherchart");
        for(int m:WeatherChart.TIMES){
            long t=l.getGameTime()+1200L*m,day=l.getDayTime()+1200L*m;
            if(m==0)RegionalWeatherAccess.sample(l,0,x,z,s);
            else RegionalWeatherField.sample(t,0,x,z,s);
            text.append("\n§7").append(m==0?"现在":"+"+m+" 分钟").append("  §f")
                .append(Atmosphere.name(s,day,y,l.getSeaLevel())).append("  风速 ")
                .append(Math.round(Atmosphere.speed(t,x,z,y,s))).append(" m/s  视程 ")
                .append(Math.round(Atmosphere.visibility(s,y,l.getSeaLevel()))).append(" m");
        }
        player.sendSystemMessage(Component.literal(text.toString()));
        return 1;
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel l)||subscriptions.isEmpty()
                ||l.getGameTime()%400!=0||!RegionalWeatherAccess.enabled(l))return;
        long now=l.getGameTime();
        var s=new WeatherSample();
        for(var p:l.players()){
            Long due=subscriptions.get(p);
            if(due==null||now<due)continue;
            Vec3 pos=VsPhysics.viewerPosition(p);
            for(int m=0;m<=10;m++){
                RegionalWeatherField.sample(now+m*1200L,0,pos.x,pos.z,s);
                int risk=WeatherChart.hazard(s);
                if(risk==0)continue;
                p.sendSystemMessage(Component.literal("§6【气象预警】§f本地"+(m==0?"正在出现":"约 "+m+" 分钟后可能出现")
                        +(risk==2?"强雷暴":"强降水")+"，输入 /weatherchart 查看移动趋势"));
                subscriptions.put(p,now+12000);
                break;
            }
        }
    }
}
