package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayDeque;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** Called around the actual hurt method, not the proposed Forge damage event. Result-only data. */
public final class DsHurtReceipts {
    private static final ThreadLocal<ArrayDeque<DsHurtFrame>> STACK = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<ArrayDeque<DsExplicitHurt>> EXPLICIT = ThreadLocal.withInitial(ArrayDeque::new);
    private DsHurtReceipts() {}

    public static Object begin(LivingEntity victim, DamageSource source) {
        if (victim == null || !(victim.level() instanceof ServerLevel level)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        var stack = STACK.get(); long now = level.getGameTime();
        if (!stack.isEmpty() && (stack.peek().tick != now || stack.peek().level != level)) {
            for (var frame : stack) frame.ambiguous = true;
            stack.clear(); // An exception cannot leave a live scope for the next tick/world.
        }
        long shot = source == null || source.getDirectEntity() == null ? 0L
                : source.getDirectEntity().getPersistentData().getLong(DsLearnGuide.SHOT);
        var supplied = EXPLICIT.get().peek();
        if (supplied != null && !supplied.claimed && supplied.victim == victim) {
            supplied.claimed = true;
            if (shot <= 0L) shot = supplied.shot;
        }
        if (stack.isEmpty() && !DsLearnTrace.belongs(level, shot)) return null;
        if (stack.size() >= 64) { for (var frame : stack) frame.ambiguous = true; return null; }
        var frame = new DsHurtFrame(victim, level, DsLearnPilot.worldEpoch(level), shot, now);
        stack.push(frame); return frame;
    }

    public static void end(Object token, boolean accepted) {
        if (!(token instanceof DsHurtFrame frame) || frame.closed) return;
        frame.closed = true; var stack = STACK.get();
        if (stack.peek() != frame) {
            for (var parent : stack) parent.ambiguous = true;
            stack.clear(); STACK.remove(); return;
        }
        stack.pop();
        double raw = Math.max(0, frame.before - frame.victim.getHealth());
        for (var parent : stack) if (parent.victim == frame.victim) {
            parent.nested += raw;
            parent.nestedKilled |= raw > 0 && frame.before > 0 && !frame.victim.isAlive() && frame.victim.getHealth() <= 0;
            break;
        }
        double actual = Math.max(0, raw - frame.nested);
        if (accepted && !frame.ambiguous && frame.epoch != null && frame.epoch == DsLearnPilot.worldEpoch(frame.level)
                && frame.victim.level() == frame.level && frame.tick == frame.level.getGameTime() && actual > 0)
            DsLearnHits.living(frame.level, frame.shot, frame.victim, actual,
                    !frame.nestedKilled && frame.before > 0 && !frame.victim.isAlive() && frame.victim.getHealth() <= 0);
        if (stack.isEmpty()) STACK.remove();
    }

    public static void clearCurrentThread() {
        for (var frame : STACK.get()) frame.ambiguous = true;
        STACK.remove();
        EXPLICIT.remove();
    }

    /** Keep the original damage source/physics, while binding the executor's exact logical shot. */
    public static boolean hurtWithShot(long shot, net.minecraft.world.entity.Entity target, DamageSource source, float amount) {
        if (!(target instanceof LivingEntity victim) || !(target.level() instanceof ServerLevel level)
                || !DsLearnTrace.belongs(level, shot)) return target.hurt(source, amount);
        var stack = EXPLICIT.get();
        if (stack.size() >= 64) return target.hurt(source, amount);
        var supplied = new DsExplicitHurt(victim, shot); stack.push(supplied);
        try { return target.hurt(source, amount); }
        finally { stack.remove(supplied); if (stack.isEmpty()) EXPLICIT.remove(); }
    }

    public static boolean hurtWithSource(net.minecraft.world.entity.Entity weapon, net.minecraft.world.entity.Entity target,
            DamageSource source, float amount) {
        long shot = weapon == null ? 0L : weapon.getPersistentData().getLong(DsLearnGuide.SHOT);
        return hurtWithShot(shot, target, source, amount);
    }
}
