package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Server-side staged munition FX (must not live under client.* for DistCleaner). */
public class ExplosionSequence {
    private final Level level;
    private final Vec3 pos;
    private final List<Stage> stages = new ArrayList<>();
    private int currentTick = 0;
    private boolean done = false;

    public ExplosionSequence(Level level, Vec3 pos) {
        this.level = level;
        this.pos = pos;
    }

    public ExplosionSequence addStage(int delay, Runnable action) {
        stages.add(new Stage(delay, action));
        return this;
    }

    public void tick() {
        if (done || level.isClientSide) return;
        currentTick++;
        for (Stage stage : stages) {
            if (!stage.triggered && currentTick >= stage.delay) {
                stage.triggered = true;
                stage.action.run();
            }
        }
        done = stages.stream().allMatch(s -> s.triggered);
    }

    public boolean isDone() { return done; }

    public void triggerAll() {
        for (Stage stage : stages) {
            if (!stage.triggered) {
                stage.triggered = true;
                stage.action.run();
            }
        }
        done = true;
    }

    private static class Stage {
        int delay;
        Runnable action;
        boolean triggered = false;
        Stage(int delay, Runnable action) { this.delay = delay; this.action = action; }
    }

    public static ExplosionSequence standard(Level level, Vec3 pos) {
        return new ExplosionSequence(level, pos)
            .addStage(0, () -> {
                if (level instanceof ServerLevel s) {
                    BreadMunitionFx.explosionHit(s, pos);
                }
                level.playSound(null, pos.x, pos.y, pos.z, ModSounds.SHELL_EXPLODE.get(), SoundSource.BLOCKS,
                        2.0f, 0.8f + level.random.nextFloat() * 0.4f);
            })
            .addStage(5, () -> {
                if (level instanceof ServerLevel s) {
                    s.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 0.5, pos.z, 10, 0.8, 0.5, 0.8, 0.03);
                }
            })
            .addStage(20, () -> {
                if (level instanceof ServerLevel s) {
                    s.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 1, pos.z, 5, 0.5, 0.5, 0.5, 0.02);
                }
            });
    }

    public static ExplosionSequence emp(Level level, Vec3 pos) {
        return new ExplosionSequence(level, pos)
            .addStage(0, () -> {
                if (level instanceof ServerLevel s) {
                    BreadMunitionFx.empBlast(s, pos);
                }
                level.playSound(null, pos.x, pos.y, pos.z, ModSounds.EMP_PULSE.get(), SoundSource.BLOCKS, 3.0f, 1.0f);
            })
            .addStage(10, () -> {
                if (level instanceof ServerLevel s) {
                    BreadMunitionFx.empBlast(s, pos.x, pos.y + 0.5, pos.z);
                    s.sendParticles(ParticleTypes.WITCH, pos.x, pos.y, pos.z, 12, 1.5, 1.0, 1.5, 0.05);
                }
            })
            .addStage(30, () -> {
                if (level instanceof ServerLevel s) {
                    s.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 1, pos.z, 8, 1.0, 1.0, 1.0, 0.02);
                }
            });
    }

    public static ExplosionSequence cluster(Level level, Vec3 pos) {
        return new ExplosionSequence(level, pos)
            .addStage(0, () -> {
                if (level instanceof ServerLevel s) {
                    BreadMunitionFx.clusterBurst(s, pos);
                }
                level.playSound(null, pos.x, pos.y, pos.z, ModSounds.MISSILE_EXPLODE.get(), SoundSource.BLOCKS, 1.5f, 1.2f);
            })
            .addStage(5, () -> {
                if (level instanceof ServerLevel s) {
                    s.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 10, 1.0, 1.0, 1.0, 0.05);
                }
            });
    }
}
