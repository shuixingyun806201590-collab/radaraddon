package com.yourname.radaraddon.firecontrol;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.InertBigCannonProjectileProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCannonPropellantBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

/**
 * 探测附近已组装 CBC 大口径炮膛内：药筒/火药装药 + 弹种重力/阻力。
 * <p>
 * 药量必须用 {@code getChargePower()}（与 CBC {@code shoot(..., chargesUsed)} 一致），
 * 不能读药筒 NBT 的 Power 档位——否则第一发按档位算、开火后才被 SPAWN 校准。
 */
public final class MunitionProbe {

    public static final double SEARCH = 64.0;
    private static final long CACHE_MS = 120_000L;
    private static final String CBCMS_PROBE = "com.yourname.radaraddon.compat.cbcms.CbcMsDualCannonProbe";

    private static volatile boolean cbcmsTried;
    private static volatile java.lang.reflect.Method cbcmsIsDual;
    private static volatile java.lang.reflect.Method cbcmsTryProbe;

    private static volatile MunitionLoadout lastGood;
    private static volatile long lastGoodMs;
    private static volatile BlockPos lastOrigin;

    private MunitionProbe() {}

    /**
     * {@code cd} 字段存 CBC 阻力系数（如 0.01）。
     */
    /** SPAWN 观测到的初速写入缓存，立刻修正后续解（含同一次开火后的 HUD）。 */
    public static void noteObservedMuzzle(double speed, Vec3 muzzleHint) {
        if (speed < 0.5 || speed > FireControlSolver.MAX_MUZZLE) return;
        MunitionLoadout base = lastGood;
        double g = base != null ? base.gravity() : FireControlSolver.DEFAULT_GRAVITY;
        double drag = base != null ? base.cd() : FireControlSolver.DEFAULT_DRAG;
        boolean q = base != null ? base.quadraticDrag() : FireControlSolver.DEFAULT_QUADRATIC;
        BlockPos mount = base != null ? base.mountPos() : null;
        Vec3 muzzle = muzzleHint != null ? muzzleHint : (base != null ? base.muzzleHint() : null);
        String shell = stripObservedPrefix(base != null ? base.label() : null);
        int life = base != null ? base.lifetimeTicks() : 0;
        String lab = String.format("观测初速%.2f", speed);
        if (!shell.isEmpty()) lab = lab + " " + shell;
        lastGood = new MunitionLoadout(speed, g, drag, q, lab, true, mount, muzzle, life);
        lastGoodMs = System.currentTimeMillis();
        FireControlDiagLog.info("PROBE", "noteObservedMuzzle speed=" + String.format("%.3f", speed));
    }

    /** 观测初速只改数字，不要把旧前缀叠进 label（会撑爆 HUD 的 96 字上限崩服）。 */
    private static String stripObservedPrefix(String label) {
        if (label == null || label.isEmpty()) return "";
        String s = label;
        while (s.startsWith("观测初速")) {
            int sp = s.indexOf(' ');
            if (sp < 0 || sp + 1 >= s.length()) return "";
            s = s.substring(sp + 1);
        }
        return s;
    }

    /**
     * 按炮座读取已组装大口径膛内装药/弹种。空膛返回默认弹道（仍带 mount）。
     */
    public static MunitionLoadout probeMount(ServerLevel level, BlockPos mountPos) {
        if (level == null || mountPos == null) {
            return MunitionLoadout.manual(FireControlSolver.DEFAULT_CHARGE);
        }
        BlockEntity be = level.getBlockEntity(mountPos);
        PitchOrientedContraptionEntity poce = null;
        if (be instanceof CannonMountBlockEntity mount) poce = mount.getContraption();
        else if (be instanceof rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity fixed) {
            poce = fixed.getContraption();
        }
        if (poce == null || !poce.isAlive()) {
            return vacant(mountPos);
        }
        return probeFromPoce(mountPos.immutable(), poce);
    }

    /** 已有炮座组装件时读装药，不查块、不 getBlockEntity。 */
    public static MunitionLoadout probeFromPoce(BlockPos mountPos, PitchOrientedContraptionEntity poce) {
        if (poce == null || !poce.isAlive()) {
            return vacant(mountPos);
        }
        Contraption c = poce.getContraption();
        if (c == null) {
            return vacant(mountPos);
        }
        BlockPos mp = mountPos == null ? poce.blockPosition() : mountPos.immutable();
        MunitionLoadout dual = probeCbcmsIfPresent(mp, c, poce);
        if (dual != null) return dual;
        if (c instanceof MountedFarRocketContraption) {
            MunitionLoadout far = FarRocketOps.probeLoadout(c, poce, mp);
            if (far != null) return far;
            return new MunitionLoadout(FarRocketOps.Kind.GUIDED.speed, FarRocketOps.GRAVITY, 1.0e-6, false,
                    "1× 空膛火箭 g=-0.030", true, mp, poce.position(), FarRocketOps.LIFE_TICKS);
        }
        if (c instanceof com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption) {
            var layout = com.yourname.radaraddon.ordnance.OrdinanceScan.scanContraption(c, null);
            boolean stacked = layout != null && layout.length() >= 3;
            int life = (int) Math.max(40.0, com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.RANGE_M / 1.7);
            return new MunitionLoadout(1.7, 0.02, 1.0e-6, false,
                    stacked ? "1× 弹道导弹" : "空膛/未组装",
                    stacked, mp, poce.position(), life);
        }
        if (!(c instanceof MountedBigCannonContraption big)) {
            return new MunitionLoadout(FireControlSolver.DEFAULT_CHARGE,
                    FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG,
                    FireControlSolver.DEFAULT_QUADRATIC, "非大口径炮", false, mp, poce.position());
        }
        MunitionLoadout loaded = readMounted(mp, big, poce, FireControlSolver.DEFAULT_CHARGE);
        if (loaded != null) return loaded;
        return new MunitionLoadout(FireControlSolver.DEFAULT_CHARGE,
                FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG,
                FireControlSolver.DEFAULT_QUADRATIC, "空膛", false, mp, muzzleOf(big, poce));
    }

    public static boolean isVacant(MunitionLoadout load) {
        if (load == null || load.label() == null || load.label().isEmpty()) return true;
        String lab = load.label();
        return lab.contains("空膛/未组装") || "空膛".equals(lab) || lab.contains("非大口径");
    }

    private static MunitionLoadout vacant(BlockPos mountPos) {
        return new MunitionLoadout(FireControlSolver.DEFAULT_CHARGE,
                FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG,
                FireControlSolver.DEFAULT_QUADRATIC, "空膛/未组装", false,
                mountPos == null ? null : mountPos.immutable(), null);
    }

    /** CBCMS 探测走反射，避免硬链 {@code CbcMsDualCannonProbe$DualShell} 把本类带崩。 */
    private static MunitionLoadout probeCbcmsIfPresent(BlockPos mp, Contraption c,
                                                       PitchOrientedContraptionEntity poce) {
        if (c == null || poce == null) return null;
        if (!ModList.get().isLoaded("cbcmoreshells")) return null;
        try {
            bindCbcms();
            if (cbcmsIsDual == null || cbcmsTryProbe == null) return null;
            if (!Boolean.TRUE.equals(cbcmsIsDual.invoke(null, c))) return null;
            Object dual = cbcmsTryProbe.invoke(null, mp, c, poce);
            return dual instanceof MunitionLoadout load ? load : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void bindCbcms() {
        if (cbcmsTried) return;
        synchronized (MunitionProbe.class) {
            if (cbcmsTried) return;
            cbcmsTried = true;
            try {
                Class<?> cl = Class.forName(CBCMS_PROBE, true, MunitionProbe.class.getClassLoader());
                cbcmsIsDual = cl.getMethod("isDual", Contraption.class);
                cbcmsTryProbe = cl.getMethod("tryProbe", BlockPos.class, Contraption.class,
                        AbstractContraptionEntity.class);
            } catch (Throwable ignored) {
            }
        }
    }

    public static MunitionLoadout probeNear(ServerLevel level, BlockPos origin, double manualFallback) {
        Vec3 originWorld = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(level, origin);

        AABB box = new AABB(originWorld, originWorld).inflate(SEARCH);

        MunitionLoadout[] slotBest = {null};
        double[] slotBestDist = {SEARCH * SEARCH};
        MunitionLoadout[] slotEmpty = {null};
        double[] slotEmptyDist = {SEARCH * SEARCH};

        for (PitchOrientedContraptionEntity poce : level.getEntitiesOfClass(
                PitchOrientedContraptionEntity.class, box, e -> e.isAlive())) {
            Contraption c = poce.getContraption();
            Vec3 mountWorld = poce.position();
            double d = mountWorld.distanceToSqr(originWorld);
            if (d >= SEARCH * SEARCH) continue;
            BlockPos mountPos = poce.blockPosition();
            MunitionLoadout probed = null;
            MunitionLoadout empty = null;
            MunitionLoadout cbcms = probeCbcmsIfPresent(mountPos, c, poce);
            if (cbcms != null) {
                if (cbcms.label() != null && cbcms.label().contains("空膛")) {
                    empty = cbcms;
                } else {
                    probed = cbcms;
                }
            }
            if (probed == null && empty == null && c instanceof MountedFarRocketContraption) {
                probed = FarRocketOps.probeLoadout(c, poce, mountPos);
                if (probed != null && probed.label() != null && probed.label().contains("空膛")) {
                    empty = probed;
                    probed = null;
                }
            }
            if (probed == null && empty == null && c instanceof MountedBigCannonContraption big) {
                probed = readMounted(mountPos, big, poce, manualFallback);
                if (probed == null) empty = emptyHint(mountPos, big, poce, manualFallback);
            }
            if (probed != null) {
                if (d < slotBestDist[0]) {
                    slotBest[0] = probed;
                    slotBestDist[0] = d;
                }
            } else if (empty != null && d < slotEmptyDist[0]) {
                slotEmpty[0] = empty;
                slotEmptyDist[0] = d;
            }
        }

        // 兜底：炮座方块扫描（实体 AABB 偶发漏船）
        if (slotBest[0] == null) {
            int r = (int) Math.ceil(SEARCH);
            ExistingBlockEntities.forEachBox(level,
                    origin.getX() - r, origin.getY() - 12, origin.getZ() - r,
                    origin.getX() + r, origin.getY() + 16, origin.getZ() + r,
                    be -> {
                        if (!(be instanceof CannonMountBlockEntity mount)) return;
                        PitchOrientedContraptionEntity poce = mount.getContraption();
                        if (poce == null) return;
                        Contraption c = poce.getContraption();
                        if (!(c instanceof MountedBigCannonContraption big)) return;
                        BlockPos at = be.getBlockPos();
                        Vec3 mountWorld = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(level, at);
                        double d = mountWorld.distanceToSqr(originWorld);
                        if (d >= SEARCH * SEARCH) return;
                        MunitionLoadout probed = readMounted(at.immutable(), big, poce, manualFallback);
                        if (probed != null && d < slotBestDist[0]) {
                            slotBest[0] = probed;
                            slotBestDist[0] = d;
                        } else if (probed == null && d < slotEmptyDist[0]) {
                            slotEmpty[0] = emptyHint(at.immutable(), big, poce, manualFallback);
                            slotEmptyDist[0] = d;
                        }
                    });
        }

        MunitionLoadout best = slotBest[0];
        MunitionLoadout nearestEmpty = slotEmpty[0];

        if (best != null) {
            lastGood = best;
            lastGoodMs = System.currentTimeMillis();
            lastOrigin = origin.immutable();
            return best;
        }

        if (lastGood != null
                && System.currentTimeMillis() - lastGoodMs <= CACHE_MS
                && (lastOrigin == null || lastOrigin.closerThan(origin, SEARCH * 1.5))) {
            Vec3 muzzle = nearestEmpty != null ? nearestEmpty.muzzleHint() : lastGood.muzzleHint();
            MunitionLoadout cached = new MunitionLoadout(
                    lastGood.charge(), lastGood.gravity(), lastGood.cd(), lastGood.quadraticDrag(),
                    "缓存:" + lastGood.label(), true, lastGood.mountPos(), muzzle, lastGood.lifetimeTicks());
            if (level.getGameTime() % 40 == 0) {
                FireControlDiagLog.info("PROBE", "chamber empty → cache " + cached.label()
                        + " n=" + String.format("%.2f", cached.charge()));
            }
            return cached;
        }

        double calibrated = FireControlShellTrace.lastMuzzleSpeed(300_000L);
        if (calibrated > 0.5) {
            FireControlDiagLog.info("PROBE", "using SPAWN calibrate speed=" + String.format("%.2f", calibrated));
            MunitionLoadout cal = new MunitionLoadout(calibrated,
                    FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG,
                    FireControlSolver.DEFAULT_QUADRATIC,
                    String.format("校准初速%.2f", calibrated), true,
                    nearestEmpty != null ? nearestEmpty.mountPos() : null,
                    nearestEmpty != null ? nearestEmpty.muzzleHint() : null);
            lastGood = cal;
            lastGoodMs = System.currentTimeMillis();
            lastOrigin = origin.immutable();
            return cal;
        }

        if (nearestEmpty != null) {
            return new MunitionLoadout(manualFallback,
                    FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG,
                    FireControlSolver.DEFAULT_QUADRATIC,
                    String.format("手动装药%.1f(=初速)", manualFallback), false,
                    nearestEmpty.mountPos(), nearestEmpty.muzzleHint());
        }
        return MunitionLoadout.manual(manualFallback);
    }

    private static MunitionLoadout emptyHint(BlockPos mountPos, MountedBigCannonContraption big,
                                     AbstractContraptionEntity poce, double manualFallback) {
        return new MunitionLoadout(
                manualFallback,
                FireControlSolver.DEFAULT_GRAVITY,
                FireControlSolver.DEFAULT_DRAG,
                FireControlSolver.DEFAULT_QUADRATIC,
                "空膛·用缓存/手动",
                false,
                mountPos,
                muzzleOf(big, poce));
    }

    private static Vec3 muzzleOf(MountedBigCannonContraption big, AbstractContraptionEntity poce) {
        Vec3 muzzle = poce.position();
        try {
            Direction push = big.initialOrientation();
            BlockPos start = big.getStartPos();
            if (start != null && push != null) {
                BlockPos tip = start;
                for (int i = 0; i < 64; i++) {
                    BlockPos next = tip.relative(push);
                    if (!(big.presentBlockEntities.get(next) instanceof IBigCannonBlockEntity)) break;
                    tip = next;
                }
                muzzle = poce.toGlobalVector(Vec3.atCenterOf(tip), 1.0f);
            }
        } catch (Throwable ignored) {}
        return muzzle;
    }

    private static MunitionLoadout readMounted(BlockPos mountPos,
                                       MountedBigCannonContraption big,
                                       AbstractContraptionEntity poce,
                                       double manualFallback) {
        float chargeSum = 0f;
        int powderPieces = 0;
        String shellName = "?";
        double gravity = FireControlSolver.DEFAULT_GRAVITY;
        double drag = FireControlSolver.DEFAULT_DRAG;
        boolean quadratic = FireControlSolver.DEFAULT_QUADRATIC;
        boolean foundShell = false;
        boolean naval = com.yourname.radaraddon.cannon.naval.NavalCannonIds.isNavalContraption(big);
        boolean navalShell = false;
        Vec3 muzzle = muzzleOf(big, poce);

        // 1) 优先读 presentBlockEntities（膛内行为）
        for (Object beObj : big.presentBlockEntities.values()) {
            if (!(beObj instanceof IBigCannonBlockEntity cbe)) continue;
            try {
                BigCannonBehavior behavior = cbe.cannonBehavior();
                if (behavior == null) continue;
                StructureTemplate.StructureBlockInfo info = behavior.block();
                MunitionChargePiece piece = readChargePiece(info);
                if (piece == null) continue;
                if (piece.shell()) {
                    foundShell = true;
                    shellName = piece.name();
                    gravity = piece.gravity();
                    drag = piece.drag();
                    quadratic = piece.quadratic();
                    if (com.yourname.radaraddon.cannon.naval.NavalCannonIds.isNavalMunition(blockOf(info))) {
                        naval = true;
                        navalShell = true;
                    }
                } else if (piece.power() > 0f) {
                    chargeSum += piece.power();
                    powderPieces++;
                    if (com.yourname.radaraddon.cannon.naval.NavalCannonIds.isNavalMunition(blockOf(info))) {
                        naval = true;
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2) 兜底：contraption.blocks（有时行为块 NBT 空但 blocks 有药）
        boolean needPowderFromBlocks = chargeSum <= 0f;
        boolean needShellFromBlocks = !foundShell;
        if (needPowderFromBlocks || needShellFromBlocks) {
            try {
                for (StructureTemplate.StructureBlockInfo info : big.getBlocks().values()) {
                    MunitionChargePiece piece = readChargePiece(info);
                    if (piece == null) continue;
                    if (piece.shell() && needShellFromBlocks && !foundShell) {
                        foundShell = true;
                        shellName = piece.name();
                        gravity = piece.gravity();
                        drag = piece.drag();
                        quadratic = piece.quadratic();
                        if (com.yourname.radaraddon.cannon.naval.NavalCannonIds.isNavalMunition(blockOf(info))) {
                            naval = true;
                            navalShell = true;
                        }
                    } else if (!piece.shell() && piece.power() > 0f && needPowderFromBlocks) {
                        chargeSum += piece.power();
                        powderPieces++;
                        if (com.yourname.radaraddon.cannon.naval.NavalCannonIds.isNavalMunition(blockOf(info))) {
                            naval = true;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (!foundShell && chargeSum <= 0f) return null;

        double chargeRaw = chargeSum > 0 ? chargeSum : manualFallback;
        // NG-N5：巨炮自有弹出膛钳到 NavalMuzzle.MAX_BPT（24）；巨炮里装 CBC 弹不钳，仍按旧上限。
        double cap = navalShell ? com.yourname.radaraddon.cannon.naval.NavalMuzzle.MAX_BPT
                : naval ? FireControlSolver.MAX_MUZZLE : 24.0;
        double n = Math.max(0.5, Math.min(cap, chargeRaw));
        String label = String.format("%s药%.2f×%d %s g=%.3f drag=%.3f%s",
                naval ? "NAVAL" : "CBC",
                chargeSum, powderPieces, shellName, gravity, drag, quadratic ? "Q" : "");
        FireControlDiagLog.info("PROBE", "mount=" + mountPos.toShortString()
                + " " + label + " muzzleSpeed=" + String.format("%.2f", n)
                + " muzzle=" + fmt(muzzle));
        return new MunitionLoadout(n, gravity, drag, quadratic, label, true, mountPos, muzzle);
    }

    private static MunitionChargePiece readChargePiece(StructureTemplate.StructureBlockInfo info) {
        if (info == null || info.state() == null || info.state().isAir()) return null;
        BlockState st = info.state();
        Block block = st.getBlock();

        if (block instanceof ProjectileBlock<?> pb) {
            String name = shortId(block.getDescriptionId());
            double gravity = FireControlSolver.DEFAULT_GRAVITY;
            double drag = FireControlSolver.DEFAULT_DRAG;
            boolean quadratic = FireControlSolver.DEFAULT_QUADRATIC;
            BallisticPropertiesComponent bal = ballisticsOf(pb);
            if (bal != null) {
                double g = bal.gravity();
                gravity = g == 0 ? FireControlSolver.DEFAULT_GRAVITY : g;
                drag = bal.drag() > 0 ? bal.drag() : FireControlSolver.DEFAULT_DRAG;
                quadratic = bal.isQuadraticDrag();
            }
            return new MunitionChargePiece(true, name, 0f, gravity, drag, quadratic);
        }

        // 关键：必须用 getChargePower，不要用 NBT Power 档位
        if (block instanceof BigCartridgeBlock cart) {
            float p = cart.getChargePower(info);
            if (p > 0f) return new MunitionChargePiece(false, "cartridge", p,
                    FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG, false);
            return null;
        }
        if (block instanceof BigCannonPropellantBlock prop) {
            float p = prop.getChargePower(info);
            if (p > 0f) return new MunitionChargePiece(false, "powder", p,
                    FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG, false);
        }
        return null;
    }

    private static Block blockOf(StructureTemplate.StructureBlockInfo info) {
        return info == null || info.state() == null ? null : info.state().getBlock();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BallisticPropertiesComponent ballisticsOf(ProjectileBlock pb) {
        try {
            EntityType<? extends AbstractBigCannonProjectile> type = pb.getAssociatedEntityType();
            if (type == null) return null;
            InertBigCannonProjectileProperties inert =
                    CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE.getPropertiesOf(type);
            if (inert != null) {
                BallisticPropertiesComponent b = inert.ballistics();
                if (b != null) return b;
            }
            BigCannonCommonShellProperties common =
                    CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE.getPropertiesOf(type);
            if (common != null) return common.ballistics();
        } catch (Throwable t) {
            FireControlDiagLog.info("PROBE", "ballistics fail: " + t.getMessage());
        }
        return null;
    }

    private static String shortId(String descId) {
        int i = descId.lastIndexOf('.');
        return i >= 0 ? descId.substring(i + 1) : descId;
    }

    private static String fmt(Vec3 v) {
        if (v == null) return "-";
        return String.format("%.1f,%.1f,%.1f", v.x, v.y, v.z);
    }
}
