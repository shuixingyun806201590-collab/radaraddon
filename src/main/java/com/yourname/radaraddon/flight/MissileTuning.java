package com.yourname.radaraddon.flight;

import com.yourname.radaraddon.munition.MissileBurnout;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Server snapshot boundary. Workers receive only scaled samples/immutable profiles. */
public final class MissileTuning {
    private MissileTuning() {}
    public static MissileFlightScale get(ServerLevel level) {
        return VS2ReflectionHelper.isLiveMinecraftLevel(level) && level.getServer().isSameThread()
                ? MissileTuningData.get(level).scale() : MissileFlightScale.DEFAULT;
    }
    public static MissileFlightScale get(Entity e) {
        return e != null && e.getClass().getName().startsWith("com.yourname.radaraddon.")
                && (MissileBurnout.applies(e) || e instanceof OrdinanceMissileEntity
                    || e instanceof com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity)
                && e.level() instanceof ServerLevel sl ? get(sl) : MissileFlightScale.DEFAULT;
    }
    public static FlightSample sample(Entity e, FlightSample s) { return get(e).apply(s); }
    /**
     * IR-1 (user 10-26 "红外弹很弱", chose "按速度倍率补过载"): the 10-25 speed preset leaves turn G unscaled, so an IR dogfight round's
     * turn rate (g/v) fell to 1/k and its radius grew k^2. IR air-to-air rounds get k times the G (k = max(1, speed)), which keeps the
     * authored turn rate; every other missile keeps the unscaled G.
     */
    public static double irGScale(Entity e) {
        if (e == null || !com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(e).isIr()) return 1.0;
        double k = get(e).speed();
        return k > 1.0 && Double.isFinite(k) ? k : 1.0;
    }
    /** Legacy boost stages multiply only their authored increment and obey the tuned cap. */
    public static double boost(Entity e, double original) {
        MissileFlightScale t = get(e);
        if (t.isDefault()) return original;
        double v = e.getDeltaMovement().length();
        double cap = com.yourname.radaraddon.MissileFlightProfiles.forEntity(e).maxSpeed() * t.speed()
                + com.yourname.radaraddon.BreadMissileVsSafety.launchSpeedStackBpt(e);
        return v < 1e-8 ? original : Math.min(1 + (original - 1) * t.acceleration(), cap / v);
    }
}
