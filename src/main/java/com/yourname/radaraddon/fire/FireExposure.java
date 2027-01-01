package com.yourname.radaraddon.fire;

import com.yourname.radaraddon.munitions.WeaponFxGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;

/** One heat sample and at most one pulse per server tick, regardless of how many projectiles hit. */
public final class FireExposure {
    public static final int DOSE = 6;
    private static final int CONTACT_GRACE = 4;
    private static final float FEED_HEAT = .012f, IDLE_HEAT = .006f;
    private float heat = .2f;
    private int hotTicks;
    private long fed = Long.MIN_VALUE, advanced = Long.MIN_VALUE;
    private BlockState material;
    private int resistance;
    private boolean weakened;

    public float heat() { return heat; }

    public void reset(float initial) {
        heat = Float.isFinite(initial) ? Math.max(0, Math.min(1, initial)) : .2f;
        hotTicks = 0;
        fed = advanced = Long.MIN_VALUE;
        material = null;
    }

    static int resistance(float hardness, double toughness) {
        if (hardness < 0 || !Float.isFinite(hardness)) return 0;
        if (hardness >= 5 || toughness >= 8) return 12;
        if (hardness > 2 || toughness > 3) return 3;
        return 1;
    }

    private static double toughness(ServerLevel level, BlockPos pos, BlockState state) {
        try {
            double t = BlockArmorPropertiesHandler.getProperties(state).toughness(level, state, pos, true);
            return Double.isFinite(t) ? t : 0;
        } catch (RuntimeException | LinkageError unavailable) {
            return 0;
        }
    }

    public boolean sample(ServerLevel level, BlockPos pos, BlockState state) {
        if (material != state) {
            if (material != null) reset(.2f);
            material = state;
            float hard = state.getDestroySpeed(level, pos);
            // The adjacent fire may already have reduced the reported hardness, including on reload.
            if (hard >= 0 && WeakFireNerf.multiplier(level, pos) < 1)
                hard = Math.max(hard, state.getBlock().defaultDestroyTime());
            resistance = resistance(hard, toughness(level, pos, state));
        }
        return resistance != 0;
    }

    public void feed(long now, int ticks) {
        feed(now, ticks, resistance);
    }

    void feed(long now, int ticks, int weight) {
        if (ticks <= 0 || weight <= 0 || fed == now) return;
        fed = now;
        heat = Math.min(1, heat + Math.min(4, ticks)*FEED_HEAT/weight);
    }

    boolean stale(long now) {
        return fed == Long.MIN_VALUE || now < fed || now - fed > CONTACT_GRACE;
    }

    public boolean pulse(ServerLevel level, BlockPos pos) {
        if (resistance == 12 && hotTicks == 0 && heat >= 1 - IDLE_HEAT/resistance) {
            // Use the same armor context as heatCell. Some materials have no weak-fire modifier.
            WeaponFxGate.enterBlockFx();
            try { weakened = WeakFireNerf.multiplier(level,pos) < 1 && toughness(level,pos,material) <= 3; }
            finally { WeaponFxGate.leaveBlockFx(); }
        }
        return advance(level.getGameTime(), resistance, weakened);
    }

    boolean advance(long now, int weight, boolean weakened) {
        if (weight <= 0 || advanced == now) return false;
        advanced = now;
        if (weight > 1 && stale(now)) heat = Math.max(0, heat - .025f);
        else heat = Math.min(1, heat + IDLE_HEAT/weight);
        if (heat < 1) {
            hotTicks = 0;
            return false;
        }
        // Native crack recovery subtracts three points every second. Unmodified armor needs more pulses.
        int interval = weight == 1 ? 3 : weight == 3 ? 6 : weakened ? 24 : 7;
        if (++hotTicks < interval) return false;
        hotTicks = 0;
        return true;
    }
}
