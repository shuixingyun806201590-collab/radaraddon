package com.yourname.radaraddon.quad;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-only, transient. A pulse selects addresses, never ammunition or a cached world pose. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class QuadSalvo {
    private static final int INTERVAL = 14;
    private static final int MAX_ACTIVE = 256;
    private static final IdentityHashMap<AbstractContraptionEntity, QuadSalvo> ACTIVE = new IdentityHashMap<>();
    private final ServerLevel level;
    private final AbstractContraptionEntity entity;
    private final Contraption structure;
    private final ArrayList<QuadShotAddress> shots = new ArrayList<>();
    private int index;
    private long next;

    private QuadSalvo(ServerLevel level, AbstractContraptionEntity entity) {
        this.level = level;
        this.entity = entity;
        this.structure = entity.getContraption();
    }

    public static void trigger(ServerLevel level, AbstractContraptionEntity entity) {
        if (level == null || entity == null || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()
                || ACTIVE.containsKey(entity) || ACTIVE.size() >= MAX_ACTIVE) return;
        QuadSalvo salvo = new QuadSalvo(level, entity);
        if (!salvo.live()) return;
        var frames = new ArrayList<BlockPos>();
        for (var entry : salvo.structure.getBlocks().entrySet()) {
            if (!(entry.getValue().state().getBlock() instanceof QuadFrameBlock)) continue;
            if (frames.size() >= MountedQuadContraption.MAX_FRAMES) return;
            frames.add(entry.getKey());
        }
        // BlockPos natural order is Y, Z, X. Within a tail always walk slots 0 through 3.
        frames.sort(null);
        for (BlockPos pos : frames) {
            QuadMount mount = new QuadMount(level, entity, pos);
            QuadFrameEntity frame = mount.frame();
            if (frame == null || !frame.launcher()) continue;
            for (int slot = 0; slot < 4; slot++) {
                if (frame.part(slot) != QuadPart.ENGINE) continue;
                QuadLane lane = QuadAssembly.scan(mount, slot);
                if (lane.complete() && lane.target() != null)
                    salvo.shots.add(new QuadShotAddress(pos, slot, frame.getBlockState().getValue(QuadFrameBlock.FACING),
                            lane.frames().size()));
            }
        }
        if (salvo.shots.isEmpty()) return;
        ACTIVE.put(entity, salvo); // install before the first spawn can re-enter a fire callback
        salvo.advance(level.getGameTime());
    }

    private boolean live() {
        return structure != null && structure.anchor != null && entity.getContraption() == structure
                && entity.level() == level && entity.isAlive() && !entity.isRemoved()
                && level.getEntity(entity.getId()) == entity && VsPhysics.isLiveLevel(level)
                && level.hasChunkAt(entity.blockPosition()) && level.isPositionEntityTicking(entity.blockPosition());
    }

    private void advance(long now) {
        if (ACTIVE.get(entity) != this) return;
        if (!live()) { ACTIVE.remove(entity); return; }
        if (now < next) return;
        try {
            while (index < shots.size()) {
                var shot = shots.get(index++);
                QuadMount mount = new QuadMount(level, entity, shot.tail());
                QuadFrameEntity frame = mount.frame();
                if (frame == null || frame.part(shot.slot()) != QuadPart.ENGINE
                        || frame.getBlockState().getValue(QuadFrameBlock.FACING) != shot.facing()
                        || CrewGun.crewOwnsMount(level, mount.original())) continue;
                QuadLane lane = QuadAssembly.scan(mount, shot.slot());
                if (lane.frames().size() != shot.length() || !lane.complete() || lane.target() == null) continue;
                // fire re-reads the GPS and pose and commits snapshots only after a successful native spawn.
                if ("fired".equals(QuadAssembly.fire(mount, shot.slot(), null))) {
                    next = now + INTERVAL;
                    return;
                }
                if (!live() || ACTIVE.get(entity) != this) return;
            }
        } finally {
            if (index >= shots.size()) ACTIVE.remove(entity, this);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || ACTIVE.isEmpty()) return;
        // Spawning may synchronously remove this or another mount.
        for (QuadSalvo salvo : ACTIVE.values().toArray(QuadSalvo[]::new))
            if (salvo.level == level) salvo.advance(level.getGameTime());
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof AbstractContraptionEntity entity)
            ACTIVE.remove(entity);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.values().removeIf(s -> s.level == level);
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) { ACTIVE.clear(); }
}

record QuadShotAddress(BlockPos tail, int slot, Direction facing, int length) {}
