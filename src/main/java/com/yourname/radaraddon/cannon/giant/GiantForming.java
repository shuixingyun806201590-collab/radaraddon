package com.yourname.radaraddon.cannon.giant;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b forming and unforming. Forming: our casings / power inputs / spines get FORMED (drawn by the master), the feeder and
 * adapter are turned to the gun axis, every CBCMS barrel is swapped for a {@link GiantBarrelSlotBlock} that keeps its state
 * and data. Unforming (any part removed, except when a piston / contraption moves it): everything back as it was; shells
 * already in the loader drop. {@link #busy} keeps our own block swaps from re-entering. Top-level class.
 */
public final class GiantForming {
    static boolean busy;

    private GiantForming() {}

    /** After something was placed near pos: forms the gun if the rules pass, else tells the player what is missing. */
    static void tryForm(ServerLevel level, BlockPos pos, @Nullable Player player) {
        GiantScanResult r = GiantScan.scan(level, pos);
        if (r == null) return;
        if (r.frame() != null && level.getBlockState(r.frame().origin()).getBlock() instanceof GiantCasingBlock
                && level.getBlockState(r.frame().origin()).getValue(GiantCasingBlock.FORMED)) return;
        if (!r.rules().ok()) {
            if (player != null) player.displayClientMessage(Component.literal(r.rules().errors().get(0)).withStyle(ChatFormatting.GOLD), true);
            return;
        }
        form(level, r);
        if (player != null) {
            GiantLayout lay = r.layout();
            player.displayClientMessage(Component.literal("巨型转管机炮成型：" + lay.columns.size() + " 管 · " + lay.longest() + " 节 · "
                    + (lay.mounted ? "CBC 火炮底座" : "单独搭，接轴就转")).withStyle(ChatFormatting.GREEN), false);
            for (String w : r.rules().warnings()) player.displayClientMessage(Component.literal("注意：" + w).withStyle(ChatFormatting.YELLOW), false);
        }
    }

    static void form(ServerLevel level, GiantScanResult r) {
        GiantFrame f = r.frame();
        GiantLayout lay = r.layout();
        if (f == null || lay == null) return;
        BlockPos master = f.origin();
        Direction.Axis axis = f.forward().getAxis();
        busy = true;
        try {
            for (GiantCell c : lay.cells()) {
                BlockPos p = f.pos(c);
                BlockState st = level.getBlockState(p);
                Block b = st.getBlock();
                if (b instanceof GiantCasingBlock) {
                    level.setBlock(p, st.setValue(GiantCasingBlock.FORMED, true), Block.UPDATE_ALL);
                    if (level.getBlockEntity(p) instanceof GiantCasingBlockEntity be) be.setFormed(master.subtract(p), p.equals(master) ? lay : null);
                } else if (b instanceof GiantDriveBlock) {
                    level.setBlock(p, st.setValue(GiantDriveBlock.FORMED, true), Block.UPDATE_ALL);
                    if (level.getBlockEntity(p) instanceof GiantDriveBlockEntity be) {
                        be.master = master.subtract(p);
                        be.setChanged();
                    }
                } else if (b instanceof GiantSpineBlock) {
                    level.setBlock(p, st.setValue(GiantSpineBlock.FORMED, true).setValue(GiantSpineBlock.AXIS, axis), Block.UPDATE_ALL);
                } else if (b instanceof GiantFeederBlock && st.getValue(GiantFeederBlock.AXIS) != axis) {
                    level.setBlock(p, st.setValue(GiantFeederBlock.AXIS, axis), Block.UPDATE_ALL);
                } else if (b instanceof GiantAdapterBlock && st.getValue(GiantAdapterBlock.AXIS) != axis) {
                    level.setBlock(p, st.setValue(GiantAdapterBlock.AXIS, axis), Block.UPDATE_ALL);
                } else if (GiantIds.barrelKind(st) >= 0) {
                    BlockEntity old = level.getBlockEntity(p);
                    CompoundTag data = old == null ? null : old.saveWithoutMetadata();
                    level.setBlock(p, GiantRegistry.BARREL_SLOT.get().defaultBlockState(), Block.UPDATE_ALL);
                    if (level.getBlockEntity(p) instanceof GiantBarrelSlotBlockEntity be) {
                        be.original = st;
                        be.originalData = data;
                        be.master = master.subtract(p);
                        be.setChanged();
                    }
                }
            }
        } finally {
            busy = false;
        }
        BlockState ms = level.getBlockState(master);
        level.sendBlockUpdated(master, ms, ms, Block.UPDATE_ALL);
    }

    /** Puts every part back as it was (broken = the part being removed now, left alone). */
    static void unform(Level level, BlockPos master, @Nullable BlockPos broken) {
        if (!(level.getBlockEntity(master) instanceof GiantCasingBlockEntity m) || m.layout == null) return;
        GiantLayout lay = m.layout;
        GiantFrame f = lay.frame(master);
        busy = true;
        try {
            for (ItemStack s : m.loaded) if (!s.isEmpty()) Block.popResource(level, master, s.copy());
            for (GiantCell c : lay.cells()) {
                BlockPos p = f.pos(c);
                if (p.equals(broken)) continue;
                BlockState st = level.getBlockState(p);
                Block b = st.getBlock();
                if (b instanceof GiantCasingBlock) {
                    if (level.getBlockEntity(p) instanceof GiantCasingBlockEntity be && !p.equals(master)) be.setFormed(null, null);
                    if (!p.equals(master)) level.setBlock(p, st.setValue(GiantCasingBlock.FORMED, false), Block.UPDATE_ALL);
                } else if (b instanceof GiantDriveBlock) {
                    if (level.getBlockEntity(p) instanceof GiantDriveBlockEntity be) {
                        be.master = null;
                        be.setChanged();
                    }
                    level.setBlock(p, st.setValue(GiantDriveBlock.FORMED, false), Block.UPDATE_ALL);
                } else if (b instanceof GiantSpineBlock) {
                    level.setBlock(p, st.setValue(GiantSpineBlock.FORMED, false), Block.UPDATE_ALL);
                } else if (b instanceof GiantBarrelSlotBlock && level.getBlockEntity(p) instanceof GiantBarrelSlotBlockEntity be) {
                    BlockState orig = be.original;
                    CompoundTag data = be.originalData;
                    level.setBlock(p, orig, Block.UPDATE_ALL);
                    BlockEntity nbe = data == null ? null : level.getBlockEntity(p);
                    if (nbe != null) {
                        nbe.load(data);
                        nbe.setChanged();
                    }
                }
            }
            m.setFormed(null, null);
            if (!master.equals(broken)) {
                BlockState ms = level.getBlockState(master);
                if (ms.getBlock() instanceof GiantCasingBlock) level.setBlock(master, ms.setValue(GiantCasingBlock.FORMED, false), Block.UPDATE_ALL);
                level.sendBlockUpdated(master, ms, level.getBlockState(master), Block.UPDATE_ALL);
            }
        } finally {
            busy = false;
        }
    }

    /** A part's onRemove (before its block entity goes). */
    static void removed(Level level, BlockPos pos, BlockState state, boolean moving) {
        if (level.isClientSide || busy || moving) return;
        BlockPos master = findMaster(level, pos, state);
        if (master == null) return;
        // Relocation clears non-entity cells one by one with moving=false. Only an unmoved
        // master should dismantle its neighbours after the move finishes.
        if (!state.hasBlockEntity() && level.getBlockEntity(master) instanceof GiantCasingBlockEntity be) {
            be.pendingBreak = pos.immutable();
            return;
        }
        unform(level, master, pos);
    }

    @Nullable
    static BlockPos findMaster(Level level, BlockPos pos, BlockState state) {
        BlockEntity be = level.getBlockEntity(pos);
        BlockPos m = be instanceof GiantCasingBlockEntity c ? c.masterPos()
                : be instanceof GiantDriveBlockEntity d ? d.masterPos()
                : be instanceof GiantBarrelSlotBlockEntity s ? s.masterPos() : null;
        if (m == null && state.getBlock() instanceof GiantSpineBlock && state.getValue(GiantSpineBlock.FORMED)) {
            Direction.Axis ax = state.getValue(GiantSpineBlock.AXIS);
            for (Direction d : new Direction[]{Direction.fromAxisAndDirection(ax, Direction.AxisDirection.POSITIVE),
                    Direction.fromAxisAndDirection(ax, Direction.AxisDirection.NEGATIVE)})
                for (int i = 1; i <= GiantScan.MAX_SPINE + 1 && m == null; i++) {
                    BlockPos q = pos.relative(d, i);
                    if (!level.isLoaded(q)) break;
                    if (level.getBlockEntity(q) instanceof GiantCasingBlockEntity c) m = c.masterPos();
                    else if (!(level.getBlockState(q).getBlock() instanceof GiantSpineBlock)) break;
                }
        }
        if (m == null && (state.getBlock() instanceof GiantFeederBlock || state.getBlock() instanceof GiantAdapterBlock))
            for (Direction d : Direction.values())
                if (level.getBlockEntity(pos.relative(d)) instanceof GiantCasingBlockEntity c && c.masterPos() != null) {
                    m = c.masterPos();
                    break;
                }
        if (m == null || !(level.getBlockEntity(m) instanceof GiantCasingBlockEntity mb) || mb.layout == null) return null;
        GiantFrame f = mb.layout.frame(m);
        return mb.layout.cells().contains(f.cell(pos)) ? m : null;
    }

    /** Right-click on a casing / power input: the formed gun's state, or why it does not form. */
    static void report(ServerLevel level, BlockPos pos, Player player) {
        BlockEntity be = level.getBlockEntity(pos);
        BlockPos m = be instanceof GiantCasingBlockEntity c ? c.masterPos() : be instanceof GiantDriveBlockEntity d ? d.masterPos() : null;
        if (m != null && level.getBlockEntity(m) instanceof GiantCasingBlockEntity mb && mb.isMaster()) {
            player.displayClientMessage(Component.literal(GiantMaster.status(level, mb)), false);
            return;
        }
        GiantScanResult r = GiantScan.scan(level, pos);
        if (r == null) return;
        if (r.rules().ok()) {
            tryForm(level, pos, player);
            return;
        }
        player.displayClientMessage(Component.literal("巨型转管机炮还不能成型：").withStyle(ChatFormatting.GOLD), false);
        int n = 0;
        for (String e : r.rules().errors()) {
            if (n++ >= 6) break;
            player.displayClientMessage(Component.literal("· " + e), false);
        }
    }
}
