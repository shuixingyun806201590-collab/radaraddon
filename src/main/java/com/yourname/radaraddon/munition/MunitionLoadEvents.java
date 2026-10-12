package com.yourname.radaraddon.munition;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class MunitionLoadEvents {

    private MunitionLoadEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.getServer() == null) return;
        try {
            for (ServerLevel sl : e.getServer().getAllLevels()) {
                MunitionLoad.tickLevel(sl);
            }
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        try {
            if (e.getLevel() instanceof Level lv) {
                MunitionLoad.clearLevel(lv);
                com.yourname.radaraddon.block.entity.MissileFuelerBlockEntity.clearLevel(lv);
                com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity.clearLevel(lv);
            }
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.getLevel().isClientSide()) return;
        BlockPos pos = e.getPos().immutable();
        BlockState st = e.getPlacedBlock();
        LaserPodRackScan.Slot slot = LaserPodRackScan.classify(st, pos, e.getLevel().getBlockEntity(pos));
        if (slot == null) return;
        if (!(e.getLevel() instanceof ServerLevel sl)) {
            if (MunitionLoad.isVlsKind(slot.kind())) {
                BlockEntity be = e.getLevel().getBlockEntity(pos);
                if (be != null) MunitionLoad.markVlsEmpty(be);
                else MunitionLoad.onInserted(e.getLevel(), pos);
            } else if (slot.loaded() && !MunitionLoad.isAaKind(slot.kind())
                    && !LaserPodRackScan.isDecoyKind(slot.kind())) {
                MunitionLoad.onInserted(e.getLevel(), pos);
            }
            return;
        }
        sl.getServer().tell(new net.minecraft.server.TickTask(sl.getServer().getTickCount() + 1, () -> {
            if (!sl.isLoaded(pos)) return;
            BlockEntity be = sl.getBlockEntity(pos);
            LaserPodRackScan.Slot now = LaserPodRackScan.classify(sl.getBlockState(pos), pos, be);
            if (now == null) return;
            if (MunitionLoad.isVlsKind(now.kind())) {
                MunitionLoad.onInserted(sl, pos);
            } else if (now.loaded() && !MunitionLoad.isAaKind(now.kind())
                    && !LaserPodRackScan.isDecoyKind(now.kind())) {
                MunitionLoad.onInserted(sl, pos);
            }
        }));
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        Level level = e.getLevel();
        if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
        BlockPos pos = e.getPos().immutable();
        BlockState before = sl.getBlockState(pos);
        int ammo = MunitionLoad.physicalAmmo(sl, pos);
        sl.getServer().tell(new net.minecraft.server.TickTask(sl.getServer().getTickCount() + 1, () -> {
            if (!sl.isLoaded(pos)) return;
            MunitionLoad.afterInteract(sl, pos, before, ammo);
        }));
    }

    @SubscribeEvent
    public static void onContraptionJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide) return;
        Entity ent = e.getEntity();
        if (!(ent instanceof AbstractContraptionEntity ace)) return;
        Contraption c = ace.getContraption();
        if (c == null || c.anchor == null || c.getBlocks() == null) return;
        for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> en : c.getBlocks().entrySet()) {
            StructureTemplate.StructureBlockInfo info = en.getValue();
            if (info == null || info.state() == null) continue;
            BlockPos local = en.getKey() != null ? en.getKey() : info.pos();
            BlockPos original = c.anchor.offset(local);
            BlockEntity be = c.presentBlockEntities.get(local);
            if (be != null) {
                MunitionLoad.rehydrate(e.getLevel(), original, be);
            }
        }
    }
}
