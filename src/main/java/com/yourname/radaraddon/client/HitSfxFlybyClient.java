package com.yourname.radaraddon.client;

import com.yourname.radaraddon.sfx.hit.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * SFX-HIT-1 near flyby (client tick): every CBC round within {@link #SCAN_RANGE} of the camera, this tick's segment
 * (previous -> current position) against the camera; passing within the calibre's flyby bounds plays a whizz (subsonic) or
 * crack (>= 5 blocks/tick, TK-008) once per round. Rounds younger than {@link #MIN_AGE} ticks are skipped (your own gun's muzzle).
 * CBC's own incoming whistle is kept. 11-17 container probe: a round aimed 3 blocks off measured closest = 3.01.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class HitSfxFlybyClient {
    static final double SCAN_RANGE = 64.0;
    static final int MAX_CHECKED = 128;
    static final int MIN_AGE = 3;
    private static Boolean cbc;

    private HitSfxFlybyClient() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || !HitSfxClientConfig.flyby()) return;
        if (cbc == null) cbc = ModList.get().isLoaded("createbigcannons");
        if (!cbc) return;
        Vec3 c = mc.gameRenderer.getMainCamera().getPosition();
        double r2 = SCAN_RANGE * SCAN_RANGE;
        int checked = 0;
        for (Entity en : mc.level.entitiesForRendering()) {
            if (!(en instanceof rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile)) continue;
            if (en.distanceToSqr(c) > r2 || en.tickCount < MIN_AGE) continue;
            if (++checked > MAX_CHECKED) break;
            HitSfxCaliber cal = caliber(en);
            Vec3 b = en.position();
            double speed = Math.sqrt(en.distanceToSqr(en.xo, en.yo, en.zo));
            double d = HitSfxRules.passDistance(c.x, c.y, c.z, en.xo, en.yo, en.zo, b.x, b.y, b.z);
            if (d < 0) continue;
            HitSfxKind kind = HitSfxRules.flybyKind(speed);
            HitSfxLayer layer = HitSfxRules.layer(kind, cal, d);
            if (layer == HitSfxLayer.NONE || !HitSfxClient.GATE.firstFlyby(en.getId())) continue;
            if (!HitSfxClient.GATE.allowPlay(kind, b.x, b.y, b.z, mc.level.getGameTime())) continue;   // R4: flybys share the per-tick cap
            HitSfxClient.play(mc, HitSfxRules.eventName(kind, cal, HitSfxMaterial.STEEL, layer), kind, cal, d, 1, b.x, b.y, b.z, 0);
        }
    }

    static HitSfxCaliber caliber(Entity en) {
        if (en instanceof rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile ac) {
            return HitSfxRules.cbcCaliber(false, ac.getAutocannonRoundType() == rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoType.MACHINE_GUN);
        }
        return HitSfxCaliber.LARGE;
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent e) {
        if (e.getLevel().isClientSide()) HitSfxClient.GATE.forgetEntity(e.getEntity().getId());
    }
}
