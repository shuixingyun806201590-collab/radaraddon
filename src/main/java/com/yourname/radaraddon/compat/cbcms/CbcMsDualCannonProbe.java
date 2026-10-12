package com.yourname.radaraddon.compat.cbcms;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedDualCannonContraption;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.material.DualCannonMaterial;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.IDualCannonBlockEntity;
import com.cainiao1053.cbcmoreshells.index.CBCMSMunitionPropertiesHandlers;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.DualCannonProjectileBlock;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.config.DualCannonIncendiaryProperties;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.config.DualCannonProperties;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.config.DualCannonPropertiesComponent;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.firecontrol.FireControlDiagLog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;

/**
 * CBCMS Dual/Single 炮：{@code fireShot} 用 {@code getInitVel()}（弹种 JSON {@code initial_vel}）当
 * {@code Entity.shoot} 初速，不是大口径的 chargesUsed。
 */
public final class CbcMsDualCannonProbe {

    /** Dual AP 空膛兜底，对齐 {@code normal_ap_shot.json}。 */
    public static final double DEFAULT_INIT_VEL = 8.0;
    public static final double DEFAULT_GRAVITY = -0.04;
    public static final double DEFAULT_DRAG = 0.011;
    private static volatile long lastProbeMs;
    private static volatile String lastProbeLine = "";

    private CbcMsDualCannonProbe() {}

    public static boolean isDual(@Nullable Contraption c) {
        if (c instanceof MountedDualCannonContraption) return true;
        if (c == null) return false;
        String n = c.getClass().getName();
        return n.contains("cbcmoreshells") && n.contains("CannonContraption");
    }

    @Nullable
    public static MunitionLoadout tryProbe(BlockPos mountPos, Contraption c,
                                                 AbstractContraptionEntity poce) {
        if (!(c instanceof MountedDualCannonContraption dual) || poce == null) {
            if (c == null || poce == null) return null;
            String n = c.getClass().getName();
            if (!n.contains("cbcmoreshells") || !n.contains("CannonContraption")) return null;
            return probeGenericCbcms(mountPos, c, poce);
        }
        Vec3 muzzle = muzzleOf(dual, poce);
        String shellName = "?";
        double gravity = DEFAULT_GRAVITY;
        double drag = DEFAULT_DRAG;
        boolean quadratic = false;
        double vel = DEFAULT_INIT_VEL;
        int jsonLife = 40;
        boolean found = false;

        for (Object beObj : dual.presentBlockEntities.values()) {
            if (!(beObj instanceof IDualCannonBlockEntity dbe)) continue;
            BigCannonBehavior behavior = dbe.cannonBehavior();
            if (behavior == null) continue;
            CbcMsDualShell shell = fromInfo(behavior.block());
            if (shell == null) continue;
            found = true;
            shellName = shell.name();
            gravity = shell.gravity();
            drag = shell.drag();
            quadratic = shell.quadratic();
            vel = shell.vel();
            jsonLife = shell.lifetime();
            break;
        }
        if (!found) {
            try {
                for (StructureTemplate.StructureBlockInfo info : dual.getBlocks().values()) {
                    CbcMsDualShell shell = fromInfo(info);
                    if (shell == null) continue;
                    found = true;
                    shellName = shell.name();
                    gravity = shell.gravity();
                    drag = shell.drag();
                    quadratic = shell.quadratic();
                    vel = shell.vel();
                    jsonLife = shell.lifetime();
                    break;
                }
            } catch (Throwable ignored) {
            }
        }

        double n = Math.max(0.5, Math.min(24.0, vel));
        int added = addedLifetime(dual);
        int life = Math.max(8, jsonLife + added);
        String label = String.format("CBCMS药%.2f×1 %s g=%.3f drag=%.3f%s life=%d",
                n, found ? shellName : "(空膛)", gravity, drag, quadratic ? "Q" : "", life);
        String probeLine = "dual mount=" + mountPos.toShortString()
                + " " + label + " muzzleSpeed=" + String.format("%.2f", n)
                + " jsonLife=" + jsonLife + " added=" + added;
        long now = System.currentTimeMillis();
        if (!probeLine.equals(lastProbeLine) || now - lastProbeMs > 2000L) {
            lastProbeLine = probeLine;
            lastProbeMs = now;
            FireControlDiagLog.info("PROBE", probeLine);
        }
        return new MunitionLoadout(n, gravity, drag, quadratic, label, true,
                mountPos.immutable(), muzzle, life);
    }

    @Nullable
    private static MunitionLoadout probeGenericCbcms(BlockPos mountPos, Contraption c,
                                                     AbstractContraptionEntity poce) {
        Vec3 muzzle = poce.position();
        String shellName = "?";
        double gravity = DEFAULT_GRAVITY;
        double drag = DEFAULT_DRAG;
        boolean quadratic = false;
        double vel = DEFAULT_INIT_VEL;
        int jsonLife = 40;
        boolean found = false;
        try {
            for (Object beObj : c.presentBlockEntities.values()) {
                if (!(beObj instanceof IDualCannonBlockEntity dbe)) continue;
                BigCannonBehavior behavior = dbe.cannonBehavior();
                if (behavior == null) continue;
                CbcMsDualShell shell = fromInfo(behavior.block());
                if (shell == null) continue;
                found = true;
                shellName = shell.name();
                gravity = shell.gravity();
                drag = shell.drag();
                quadratic = shell.quadratic();
                vel = shell.vel();
                jsonLife = shell.lifetime();
                break;
            }
        } catch (Throwable ignored) {
        }
        if (!found) {
            try {
                for (StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
                    CbcMsDualShell shell = fromInfo(info);
                    if (shell == null) continue;
                    found = true;
                    shellName = shell.name();
                    gravity = shell.gravity();
                    drag = shell.drag();
                    quadratic = shell.quadratic();
                    vel = shell.vel();
                    jsonLife = shell.lifetime();
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        double n = Math.max(0.5, Math.min(24.0, vel));
        int life = Math.max(8, jsonLife + 50);
        String label = String.format("CBCMS药%.2f×1 %s g=%.3f drag=%.3f%s life=%d",
                n, found ? shellName : "(空膛)", gravity, drag, quadratic ? "Q" : "", life);
        return new MunitionLoadout(n, gravity, drag, quadratic, label, true,
                mountPos.immutable(), muzzle, life);
    }

    private static int addedLifetime(MountedDualCannonContraption dual) {
        try {
            DualCannonMaterial mat = dual.getCannonMaterial();
            if (mat != null && mat.properties() != null) {
                return Math.max(0, mat.properties().addedLifetime());
            }
        } catch (Throwable ignored) {
        }
        return 50;
    }

    private static Vec3 muzzleOf(MountedDualCannonContraption dual, AbstractContraptionEntity poce) {
        Vec3 muzzle = poce.position();
        try {
            Direction push = dual.initialOrientation();
            BlockPos start = dual.getStartPos();
            if (start != null && push != null) {
                BlockPos tip = start;
                for (int i = 0; i < 64; i++) {
                    BlockPos next = tip.relative(push);
                    if (!(dual.presentBlockEntities.get(next) instanceof IDualCannonBlockEntity)) break;
                    tip = next;
                }
                muzzle = poce.toGlobalVector(Vec3.atCenterOf(tip), 1.0f);
            }
        } catch (Throwable ignored) {
        }
        return muzzle;
    }

    @Nullable
    private static CbcMsDualShell fromInfo(@Nullable StructureTemplate.StructureBlockInfo info) {
        if (info == null || info.state() == null || info.state().isAir()) return null;
        BlockState st = info.state();
        Block block = st.getBlock();
        if (!(block instanceof DualCannonProjectileBlock<?> pb)) return null;
        String name = shortId(block.getDescriptionId());
        double gravity = DEFAULT_GRAVITY;
        double drag = DEFAULT_DRAG;
        boolean quadratic = false;
        double vel = DEFAULT_INIT_VEL;
        int lifetime = 40;
        CbcMsDualProps props = propsOf(pb);
        if (props != null) {
            if (props.gravity() != 0) gravity = props.gravity();
            if (props.drag() > 0) drag = props.drag();
            quadratic = props.quadratic();
            if (props.vel() > 0.25) vel = props.vel();
            if (props.lifetime() > 0) lifetime = props.lifetime();
        }
        return new CbcMsDualShell(name, vel, gravity, drag, quadratic, lifetime);
    }

    @Nullable
    private static CbcMsDualProps propsOf(DualCannonProjectileBlock<?> pb) {
        try {
            EntityType<?> type = pb.getAssociatedEntityType();
            if (type == null) return null;
            DualCannonProperties common =
                    CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES.getPropertiesOf(type);
            if (common != null) {
                CbcMsDualProps p = dualProps(common.ballistics(), common.dualCannonProperties());
                if (p != null && p.vel() > 0.25) return p;
            }
            DualCannonIncendiaryProperties inc =
                    CBCMSMunitionPropertiesHandlers.DUAL_CANNON_INCENDIARY_PROPERTIES.getPropertiesOf(type);
            if (inc != null) {
                return dualProps(inc.ballistics(), inc.dualCannonProperties());
            }
            return common == null ? null : dualProps(common.ballistics(), common.dualCannonProperties());
        } catch (Throwable t) {
            FireControlDiagLog.info("PROBE", "dual props fail: " + t.getMessage());
            return null;
        }
    }

    @Nullable
    private static CbcMsDualProps dualProps(@Nullable BallisticPropertiesComponent bal,
                                            @Nullable DualCannonPropertiesComponent dual) {
        double g = DEFAULT_GRAVITY;
        double d = DEFAULT_DRAG;
        boolean q = false;
        double vel = DEFAULT_INIT_VEL;
        int lifetime = 40;
        if (bal != null) {
            if (bal.gravity() != 0) g = bal.gravity();
            if (bal.drag() > 0) d = bal.drag();
            q = bal.isQuadraticDrag();
        }
        if (dual != null && dual.initialVel() > 0.25f) vel = dual.initialVel();
        if (dual != null && dual.lifetime() > 0) lifetime = dual.lifetime();
        return new CbcMsDualProps(vel, g, d, q, lifetime);
    }

    private static String shortId(String descId) {
        int i = descId.lastIndexOf('.');
        return i >= 0 ? descId.substring(i + 1) : descId;
    }
}
