package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.munitions.WeaponSpectacle;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayList;
import java.util.List;

/**
 * 弹筒殉爆（用户 10-20）：PAC / 岸舰导弹发射筒被摧毁时，一个大爆炸火球，随后几枚弹在筒里接连殉爆。
 * 纯演出（WeaponSpectacle.visualOnly）：不破坏周围方块、不伤人、不击退。
 */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignCookoff {
    private CampaignCookoff(){}
    /** 主爆威力（火球/冲击环尺寸，非伤害）；之后 MIN..MAX 次殉爆，分散在 SPREAD tick 内。 */
    static final float MAIN_PAC=18,MAIN_ASM=22,MAIN_VEHICLE=14;static final int MIN=2,MAX=4,SPREAD=60,CAP=64;
    private record Burst(ServerLevel level,long at,double x,double y,double z,byte kind,float power){}
    private static final List<Burst> PENDING=new ArrayList<>();

    public static boolean launcher(CampaignKind k){return k==CampaignKind.PAC2||k==CampaignKind.PAC3||k==CampaignKind.ASM||CampaignVehicles.vehicle(k);} // vehicles: ammunition cook-off (10-21)

    /** CampaignCombat.damage 判毁时调用（服务器线程）。 */
    static void start(ServerLevel l,CampaignUnit u){
        if(u==null||!launcher(u.kind)||u.pos==null)return;
        Vec3 c=u.pos.add(0,u.kind.dy/2,0);RandomSource r=l.random;long now=l.getGameTime();
        WeaponSpectacle.visualOnly(l,c.x,c.y,c.z,WeaponSpectacle.LARGE,u.kind==CampaignKind.ASM?MAIN_ASM:CampaignVehicles.vehicle(u.kind)?MAIN_VEHICLE:MAIN_PAC);
        DispatchLoss.campaignCookoff(l,u,c);
        int n=MIN+r.nextInt(MAX-MIN+1);
        for(int i=0;i<n&&PENDING.size()<CAP;i++)
            PENDING.add(new Burst(l,now+8+r.nextInt(SPREAD),c.x+(r.nextDouble()-.5)*u.kind.dx,c.y+r.nextDouble()*u.kind.dy,c.z+(r.nextDouble()-.5)*u.kind.dz,
                i==0?WeaponSpectacle.MEDIUM:WeaponSpectacle.SMALL,8+r.nextFloat()*6));
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||PENDING.isEmpty())return;
        PENDING.removeIf(b->{if(b.level.getGameTime()<b.at)return false;WeaponSpectacle.visualOnly(b.level,b.x,b.y,b.z,b.kind,b.power);return true;});
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){PENDING.clear();}
}
