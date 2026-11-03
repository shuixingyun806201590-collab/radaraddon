package com.yourname.radaraddon.ordnance;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneHoistMath;
import com.yourname.radaraddon.crane.CraneHookBlock;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Crane cargo (BOOM-3 stage C2, user 11-03: "升降+抓货"; first written for the 10-21 crane card, 4c942898, withdrawn by
 * the user then and ported here). A {@link CraneHookBlock} on the hook level (hung plumb under a boom head) grabs the
 * block directly below it plus everything glued / attached to it (Create's own assembly rules) and hangs it on as the
 * next level of the tree, turned so it starts at its world heading. Releasing puts it down where it hangs now (not the
 * snapped chain: the crane stays where it is), turned to the nearest quarter, only into free space.
 * <ul>
 *   <li>The hook must hang level: the hook level is kept plumb, so this only refuses an odd tree (a hook tilted by an
 *       axis its plumb turn cannot cancel).</li>
 *   <li>Every grabbed block is checked as a break by the player and every landing cell as a placement (claims, campaign
 *       protection); one refusal cancels the whole pick or drop.</li>
 *   <li>Cargo is never peeled into further levels; turrets in it are carried as plain blocks.</li>
 *   <li>Loading onto a VS ship is phase 3: dropping over a ship is refused for now.</li>
 * </ul>
 */
public final class OrdinanceTelCargoOps {
    private OrdinanceTelCargoOps() {}

    public static final int MAX_CARGO_BLOCKS = 1024;
    /** The hook's structure may lean this much at most (cos 5°). */
    static final double LEVEL_COS = Math.cos(Math.toRadians(5.0));

    /** Operator seat (attack): the first hook in the tree. */
    public static void toggle(@Nullable AbstractContraptionEntity root, ServerPlayer p) {
        List<AbstractContraptionEntity> nodes = OrdinanceTelNestOps.tree(root);
        if (root != null) {
            nodes.add(0, root);
        }
        for (AbstractContraptionEntity n : nodes) {
            BlockPos hook = hookIn(n);
            if (hook != null) {
                toggle(n, hook, p);
                return;
            }
        }
        say(p, "no_hook");
    }

    /** Right click on a hook block of a structure, or the operator seat. */
    public static void toggle(AbstractContraptionEntity node, BlockPos hook, ServerPlayer p) {
        ControlledContraptionEntity cargo = carried(node, hook);
        if (cargo != null) {
            release(cargo, p);
        } else {
            pickUp(node, hook, p);
        }
    }

    @Nullable
    static BlockPos hookIn(AbstractContraptionEntity n) {
        if (n.getContraption() == null || n.getContraption().getBlocks() == null) {
            return null;
        }
        for (Map.Entry<BlockPos, StructureBlockInfo> e : n.getContraption().getBlocks().entrySet()) {
            if (e.getValue() != null && e.getValue().state() != null && e.getValue().state().getBlock() instanceof CraneHookBlock) {
                return e.getKey();
            }
        }
        return null;
    }

    @Nullable
    static ControlledContraptionEntity carried(AbstractContraptionEntity node, BlockPos hook) {
        for (Entity p : node.getPassengers()) {
            if (p instanceof ControlledContraptionEntity c && hook.equals(OrdinanceTelNestOps.hubOf(node.getContraption(), p.getUUID()))) {
                return c;
            }
        }
        return null;
    }

    static void pickUp(AbstractContraptionEntity node, BlockPos hook, ServerPlayer p) {
        Level world = node.level();
        if (world.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(world)) {
            return;
        }
        if (OrdinanceTelNestOps.levelOf(node) + 1 > OrdinanceTelNestOps.MAX_LEVELS) {
            say(p, "too_deep");
            return;
        }
        Vec3 up = node.applyRotation(new Vec3(0, 1, 0), 1.0F);
        if (up.y < LEVEL_COS) {
            say(p, "tilted");
            return;
        }
        Vec3 fwd = node.applyRotation(new Vec3(0, 0, 1), 1.0F);
        float pinned = CraneHoistMath.cargoAngle(fwd.x, fwd.z);
        BlockPos hookWorld = BlockPos.containing(node.toGlobalVector(VecHelper.getCenterOf(hook), 1.0F));
        if (world.getBlockState(hookWorld.below()).isAir()) {
            say(p, "nothing");
            return;
        }
        OrdinanceTelNestContraption load = new OrdinanceTelNestContraption(Direction.DOWN);
        try {
            if (!load.assemble(world, hookWorld) || load.getBlocks() == null || load.getBlocks().isEmpty()) {
                say(p, "nothing");
                return;
            }
        } catch (AssemblyException e) {
            p.displayClientMessage(e.component, true);
            return;
        }
        if (load.getBlocks().size() > MAX_CARGO_BLOCKS) {
            say(p, "too_big");
            return;
        }
        OrdinanceTelBlockEntity tel = OrdinanceTelNestOps.primaryOf(OrdinanceTelNestOps.rootOf(node));
        // every grabbed block counts as a break by the operator (claims, campaign protection); never the crane's own base
        for (BlockPos local : load.getBlocks().keySet()) {
            BlockPos w = load.anchor.offset(local);
            if ((tel != null && w.equals(tel.getBlockPos()))
                    || MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, w, world.getBlockState(w), p))) {
                say(p, "protected");
                return;
            }
        }
        load.removeBlocksFromWorld(world, BlockPos.ZERO);
        OrdinanceTelNestControl ctrl = OrdinanceTelNestControl.cargo(tel != null ? tel.getBlockPos() : hookWorld, pinned);
        ControlledContraptionEntity cargo = ControlledContraptionEntity.create(world, ctrl, load);
        BlockPos at = hookWorld.below();
        cargo.setPos(at.getX(), at.getY(), at.getZ());
        cargo.setRotationAxis(Direction.Axis.Y);
        ctrl.attach(cargo);
        cargo.setAngle(ctrl.angle());
        OrdinanceTelNestOps.adoptCargo(node, cargo, ctrl, hook, hookWorld, world);
        AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(world, (net.minecraft.core.Vec3i) hookWorld);
        say(p, "picked");
    }

    static void release(ControlledContraptionEntity cargo, ServerPlayer p) {
        Level world = cargo.level();
        if (world.isClientSide() || cargo.getContraption() == null || cargo.getContraption().getBlocks() == null) {
            return;
        }
        Vec3 up = cargo.applyRotation(new Vec3(0, 1, 0), 1.0F);
        if (up.y < LEVEL_COS) {
            say(p, "tilted");
            return;
        }
        Vec3 fwd = cargo.applyRotation(new Vec3(0, 0, 1), 1.0F);
        int[] r = OrdinanceTelNestOps.quarter(Direction.Axis.Y,
                OrdinanceTelNestOps.snap90((float) CraneHoistMath.heading(fwd.x, fwd.z)));
        // where it hangs now (the crane is not disassembled, so its own pose counts, not the snapped chain)
        BlockPos anchor = BlockPos.containing(cargo.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO), 1.0F));
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos local : cargo.getContraption().getBlocks().keySet()) {
            cells.add(anchor.offset(OrdinanceTelNestOps.apply(r, local)));
        }
        String refusal = landing(world, cells, p);
        if (refusal != null) {
            say(p, refusal);
            return;
        }
        OrdinanceTelNestOps.dropLevel(cargo, r, anchor);
        AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(world, (net.minecraft.core.Vec3i) anchor);
        say(p, "released");
    }

    /** Null when every cell is free, inside the world, off VS ships and placeable by the player; else the refusal key. */
    @Nullable
    static String landing(Level world, List<BlockPos> cells, ServerPlayer p) {
        List<AABB> ships = new ArrayList<>();
        for (Object ship : VsPhysics.allShips(world)) {
            AABB box = VsPhysics.worldBounds(ship);
            if (box != null) {
                ships.add(box);
            }
        }
        for (BlockPos w : cells) {
            if (world.isOutsideBuildHeight(w) || !world.getBlockState(w).canBeReplaced()) {
                return "blocked";
            }
            Vec3 c = Vec3.atCenterOf(w);
            for (AABB box : ships) {
                if (box.contains(c)) {
                    return "ship";
                }
            }
            BlockSnapshot snap = BlockSnapshot.create(world.dimension(), world, w);
            if (MinecraftForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snap, world.getBlockState(w.below()), p))) {
                return "protected";
            }
        }
        return null;
    }

    private static void say(ServerPlayer p, String key) {
        if (p != null) {
            p.displayClientMessage(Component.translatable("message.radaraddon.crane_hook." + key), true);
        }
    }
}
