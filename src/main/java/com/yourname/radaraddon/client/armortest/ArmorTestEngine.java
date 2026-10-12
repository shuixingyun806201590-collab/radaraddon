package com.yourname.radaraddon.client.armortest;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.AiSchematicMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 蓝图网格射线穿甲：对齐 CBC AbstractBigCannonProjectile.calculateBlockPenetration。
 */
public final class ArmorTestEngine {

    private static final Logger LOG = RadarAddonMod.LOGGER;
    private static final float MIN_VEL_BONUS = 1.0f;
    private static final float PEN_BONUS_SCALE = 0.1f;
    private static final float BASE_BOUNCE = 0.33f;
    private static final int MAX_LAYERS = 64;

    private ArmorTestEngine() {}

    public static Map<Long, Integer> buildIndex(AiSchematicMesh mesh) {
        Map<Long, Integer> map = new HashMap<>(Math.max(16, mesh.count() * 2));
        int n = mesh.count();
        for (int i = 0; i < n; i++) {
            map.put(pack(mesh.x[i], mesh.y[i], mesh.z[i]), i);
        }
        LOG.info("[ArmorTest] index built cells={} size={}x{}x{} cx={},{},{}",
                n, mesh.sizeX, mesh.sizeY, mesh.sizeZ, mesh.cx, mesh.cy, mesh.cz);
        return map;
    }

    public static long pack(int x, int y, int z) {
        return (x & 0xFFFFFL) | ((y & 0xFFFFFL) << 20) | ((z & 0xFFFFFL) << 40);
    }

    public static Pick pick(AiSchematicMesh mesh, Map<Long, Integer> index,
                            int px, int py, int pw, int ph,
                            float yawDeg, float pitchDeg, float zoom,
                            double mouseX, double mouseY) {
        if (mesh == null || mesh.isEmpty() || index == null || index.isEmpty()) {
            LOG.warn("[ArmorTest] pick abort: mesh/index empty");
            return null;
        }

        float span = Math.max(mesh.sizeX, Math.max(mesh.sizeY, mesh.sizeZ));
        float scale = Math.min(pw, ph) / Math.max(8f, span * 1.15f) * Math.max(0.35f, zoom);

        double mx = mouseX - (px + pw * 0.5);
        double my = mouseY - (py + ph * 0.55);
        double viewX = mx / scale;
        double viewY = -my / scale;

        float yaw = yawDeg * Mth.DEG_TO_RAD;
        float pitch = pitchDeg * Mth.DEG_TO_RAD;
        Vec3 center = new Vec3(mesh.cx, mesh.cy, mesh.cz);

        double depth = span * 2.5 + 16.0;
        Vec3 viewNear = new Vec3(viewX, viewY, depth);
        Vec3 viewFar = new Vec3(viewX, viewY, -depth);
        Vec3 nearMesh = center.add(invRxRy(viewNear, yaw, pitch));
        Vec3 farMesh = center.add(invRxRy(viewFar, yaw, pitch));
        Vec3 dir = farMesh.subtract(nearMesh);
        if (dir.lengthSqr() < 1e-10) {
            LOG.warn("[ArmorTest] pick zero dir view=({}, {}) yaw={} pitch={}", viewX, viewY, yawDeg, pitchDeg);
            return new Pick(-1, nearMesh, new Vec3(0, 0, 1), null);
        }
        dir = dir.normalize();
        Vec3 eye = nearMesh;

        LOG.info("[ArmorTest] pick mouse=({},{}) stage=({},{} {}x{}) view=({},{}) scale={} yaw={} pitch={} zoom={} eye=({},{},{}) dir=({},{},{}) cells={}",
                String.format("%.1f", mouseX), String.format("%.1f", mouseY),
                px, py, pw, ph,
                String.format("%.2f", viewX), String.format("%.2f", viewY),
                String.format("%.4f", scale), yawDeg, pitchDeg, zoom,
                String.format("%.2f", eye.x), String.format("%.2f", eye.y), String.format("%.2f", eye.z),
                String.format("%.3f", dir.x), String.format("%.3f", dir.y), String.format("%.3f", dir.z),
                mesh.count());

        RayHit hit = firstHit(mesh, index, eye, dir, span * 5.0 + 64.0);
        if (hit == null) {
            hit = nearestScreenHit(mesh, px, py, pw, ph, yawDeg, pitchDeg, zoom, mouseX, mouseY, 22.0);
            if (hit != null) {
                LOG.info("[ArmorTest] pick fallback nearest cell={} ({},{},{}) dPx={}",
                        hit.cellIndex, hit.x, hit.y, hit.z, String.format("%.1f", hit.t));
            } else {
                LOG.warn("[ArmorTest] pick MISS ray+fallback indexSize={} bbox={}x{}x{}",
                        index.size(), mesh.sizeX, mesh.sizeY, mesh.sizeZ);
            }
        } else {
            LOG.info("[ArmorTest] pick HIT cell={} ({},{},{}) t={}",
                    hit.cellIndex, hit.x, hit.y, hit.z, String.format("%.2f", hit.t));
        }

        if (hit == null) {
            return new Pick(-1, eye, dir, null);
        }
        Vec3 aim = new Vec3(hit.x + 0.5, hit.y + 0.5, hit.z + 0.5);
        Vec3 shotDir = aim.subtract(eye);
        if (shotDir.lengthSqr() < 1e-8) shotDir = dir;
        else shotDir = shotDir.normalize();
        eye = aim.subtract(shotDir.scale(Math.max(6.0, span * 0.35)));
        return new Pick(hit.cellIndex, eye, shotDir, hit);
    }

    /** view = Rx * Ry * w  =>  w = Ry^-1 * Rx^-1 * view */
    private static Vec3 invRxRy(Vec3 view, float yawRad, float pitchRad) {
        double x = view.x, y = view.y, z = view.z;
        double cp = Math.cos(-pitchRad), sp = Math.sin(-pitchRad);
        double y1 = y * cp - z * sp;
        double z1 = y * sp + z * cp;
        double cy = Math.cos(-yawRad), sy = Math.sin(-yawRad);
        double x2 = x * cy + z1 * sy;
        double z2 = -x * sy + z1 * cy;
        return new Vec3(x2, y1, z2);
    }

    /** view = Rx * Ry * w */
    private static Vec3 applyRxRy(Vec3 w, float yawRad, float pitchRad) {
        double x = w.x, y = w.y, z = w.z;
        double cy = Math.cos(yawRad), sy = Math.sin(yawRad);
        double x1 = x * cy + z * sy;
        double z1 = -x * sy + z * cy;
        double cp = Math.cos(pitchRad), sp = Math.sin(pitchRad);
        double y2 = y * cp - z1 * sp;
        double z2 = y * sp + z1 * cp;
        return new Vec3(x1, y2, z2);
    }

    private static RayHit nearestScreenHit(AiSchematicMesh mesh,
                                           int px, int py, int pw, int ph,
                                           float yawDeg, float pitchDeg, float zoom,
                                           double mouseX, double mouseY, double maxPx) {
        float span = Math.max(mesh.sizeX, Math.max(mesh.sizeY, mesh.sizeZ));
        float scale = Math.min(pw, ph) / Math.max(8f, span * 1.15f) * Math.max(0.35f, zoom);
        float yaw = yawDeg * Mth.DEG_TO_RAD;
        float pitch = pitchDeg * Mth.DEG_TO_RAD;
        double best = maxPx * maxPx;
        RayHit bestHit = null;
        int n = mesh.count();
        int step = Math.max(1, n / 12000);
        for (int i = 0; i < n; i += step) {
            double sx = mesh.x[i] + 0.5 - mesh.cx;
            double sy = mesh.y[i] + 0.5 - mesh.cy;
            double sz = mesh.z[i] + 0.5 - mesh.cz;
            Vec3 view = applyRxRy(new Vec3(sx, sy, sz), yaw, pitch);
            double screenX = px + pw * 0.5 + view.x * scale;
            double screenY = py + ph * 0.55 - view.y * scale;
            double dx = screenX - mouseX;
            double dy = screenY - mouseY;
            double d2 = dx * dx + dy * dy;
            if (d2 < best) {
                best = d2;
                int x = mesh.x[i];
                int y = mesh.y[i];
                int z = mesh.z[i];
                bestHit = new RayHit(i, x, y, z, new Vec3(x + 0.5, y + 0.5, z + 0.5),
                        new Vec3(0, 0, 1), Math.sqrt(d2));
            }
        }
        return bestHit;
    }

    public record Pick(int cellIndex, Vec3 origin, Vec3 direction, RayHit firstHit) {}

    public record RayHit(int cellIndex, int x, int y, int z, Vec3 hitPos, Vec3 normal, double t) {}

    public static RayHit firstHit(AiSchematicMesh mesh, Map<Long, Integer> index,
                                  Vec3 origin, Vec3 dir, double maxDist) {
        List<RayHit> hits = march(mesh, index, origin, dir, maxDist, 1);
        return hits.isEmpty() ? null : hits.get(0);
    }

    public static List<RayHit> march(AiSchematicMesh mesh, Map<Long, Integer> index,
                                     Vec3 origin, Vec3 dir, double maxDist, int maxHits) {
        List<RayHit> out = new ArrayList<>();
        if (dir.lengthSqr() < 1e-12) return out;
        dir = dir.normalize();

        int x = Mth.floor(origin.x);
        int y = Mth.floor(origin.y);
        int z = Mth.floor(origin.z);

        int stepX = dir.x > 0 ? 1 : (dir.x < 0 ? -1 : 0);
        int stepY = dir.y > 0 ? 1 : (dir.y < 0 ? -1 : 0);
        int stepZ = dir.z > 0 ? 1 : (dir.z < 0 ? -1 : 0);

        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.x);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.y);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.z);

        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY
                : ((stepX > 0 ? (x + 1) - origin.x : origin.x - x) * tDeltaX);
        double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY
                : ((stepY > 0 ? (y + 1) - origin.y : origin.y - y) * tDeltaY);
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY
                : ((stepZ > 0 ? (z + 1) - origin.z : origin.z - z) * tDeltaZ);

        double t = 0;
        Vec3 lastNormal = new Vec3(-dir.x, -dir.y, -dir.z).normalize();
        int guard = (int) (maxDist * 4) + 64;
        for (int i = 0; i < guard && t <= maxDist; i++) {
            if (x >= 0 && y >= 0 && z >= 0 && x < mesh.sizeX && y < mesh.sizeY && z < mesh.sizeZ) {
                Integer cell = index.get(pack(x, y, z));
                if (cell != null) {
                    Vec3 hitPos = origin.add(dir.scale(t + 1e-4));
                    out.add(new RayHit(cell, x, y, z, hitPos, lastNormal, t));
                    if (out.size() >= maxHits) return out;
                }
            }

            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    t = tMaxX;
                    tMaxX += tDeltaX;
                    x += stepX;
                    lastNormal = new Vec3(-stepX, 0, 0);
                } else {
                    t = tMaxZ;
                    tMaxZ += tDeltaZ;
                    z += stepZ;
                    lastNormal = new Vec3(0, 0, -stepZ);
                }
            } else if (tMaxY < tMaxZ) {
                t = tMaxY;
                tMaxY += tDeltaY;
                y += stepY;
                lastNormal = new Vec3(0, -stepY, 0);
            } else {
                t = tMaxZ;
                tMaxZ += tDeltaZ;
                z += stepZ;
                lastNormal = new Vec3(0, 0, -stepZ);
            }
        }
        return out;
    }

    public static ArmorTestResult simulate(AiSchematicMesh mesh, Map<Long, Integer> index,
                                           ArmorShellSpec shell, float charge,
                                           Vec3 origin, Vec3 direction) {
        if (shell == null || mesh == null || mesh.isEmpty()) {
            return miss(shell, charge, origin, direction, "无网格");
        }
        float muzzle = Mth.clamp(charge, 0.5f, 32f);
        Vec3 dir = direction.normalize();
        double span = Math.max(mesh.sizeX, Math.max(mesh.sizeY, mesh.sizeZ));
        List<RayHit> path = march(mesh, index, origin, dir, span * 3.0 + 48.0, MAX_LAYERS);
        if (path.isEmpty()) {
            LOG.warn("[ArmorTest] simulate miss: no cells along ray from ({},{},{}) dir ({},{},{})",
                    String.format("%.2f", origin.x), String.format("%.2f", origin.y), String.format("%.2f", origin.z),
                    String.format("%.3f", dir.x), String.format("%.3f", dir.y), String.format("%.3f", dir.z));
            return miss(shell, charge, origin, dir, "未命中船体");
        }
        LOG.info("[ArmorTest] simulate pathLayers={} shell={} charge={}", path.size(), shell.id(), charge);

        Level level = Minecraft.getInstance().level;
        BlockPos dummy = BlockPos.ZERO;
        float mass = shell.durabilityMass();
        List<ArmorTestResult.Layer> layers = new ArrayList<>();
        List<ArmorTestResult.BrokenCell> broken = new ArrayList<>();
        int penetrated = 0;
        ArmorTestResult.Outcome finalOut = ArmorTestResult.Outcome.MISS;
        float baBoom = 0f;
        boolean surface = true;
        RayHit lastPenHit = null;

        for (RayHit hit : path) {
            if (mass <= 1e-4f) break;
            int pid = mesh.pid[hit.cellIndex] & 0xFFFF;
            if (pid >= mesh.palette.length) continue;
            BlockState shape = mesh.palette[pid];
            BlockState armorState = resolveArmorState(mesh, pid, shape);
            if (armorState == null || armorState.isAir()) continue;

            BlockArmorPropertiesProvider props = BlockArmorPropertiesHandler.getProperties(armorState);
            double hardness = safeHardness(props, level, armorState, dummy);
            double toughness = safeToughness(props, level, armorState, dummy);

            Vec3 vel = dir.scale(muzzle);
            Vec3 normal = hit.normal.lengthSqr() < 1e-8 ? dir.scale(-1) : hit.normal.normalize();
            double incidence = Math.max(0.0, vel.normalize().dot(normal.scale(-1)));
            double velMag = muzzle;
            double bonus = 1.0 + Math.max(0.0, (velMag - MIN_VEL_BONUS) * PEN_BONUS_SCALE);
            double incidentVel = velMag * incidence;
            double momentum = mass * incidentVel * bonus;

            double hardnessPenalty = hardness - shell.penetration();
            double toughnessPenalty = toughness - momentum;
            double bounceBonus = Math.min(Math.max(1.0 - hardnessPenalty, 0.0), 1.6);
            boolean forcePen = (shell.durabilityMass() * shell.penetration()) > toughness;
            double deflection = shell.deflection();
            double bounceChance = deflection < 0.01 || incidence > deflection
                    ? 0.0
                    : Math.max(BASE_BOUNCE, 1.0 - incidence / deflection) * bounceBonus;

            // 预测：名义路径不掷骰；若跳弹率≥50% 标为倾向跳弹，否则按破块判定
            boolean likelyBounce = surface && bounceChance >= 0.50 && !forcePen;
            boolean blockBroken = toughnessPenalty < 0.01;
            boolean shatter = surface && !likelyBounce && hardnessPenalty > shell.toughness();

            ArmorTestResult.Outcome outcome;
            float massBefore = mass;
            float massAfter = mass;
            float overPen = 0f;

            if (likelyBounce) {
                outcome = ArmorTestResult.Outcome.BOUNCE;
                float durabilityPenalty = ((float) Math.max(0.0, hardnessPenalty) + 1.0f)
                        * (float) toughness / Math.max(1e-4f, (float) incidentVel);
                massAfter = Math.max(0f, mass - durabilityPenalty * 0.5f);
                mass = massAfter;
                finalOut = outcome;
                layers.add(layer(hit, armorState, hardness, toughness, incidence, momentum,
                        hardnessPenalty, massBefore, massAfter, outcome, bounceChance, forcePen, overPen, shatter));
                // 反射：R = I - 2(I·N)N（N 朝向来弹侧）
                Vec3 bouncePt = hit.hitPos != null
                        ? hit.hitPos
                        : new Vec3(hit.x + 0.5, hit.y + 0.5, hit.z + 0.5);
                double nd = dir.dot(normal);
                Vec3 bounceDir = dir.subtract(normal.scale(2.0 * nd));
                if (bounceDir.lengthSqr() < 1e-8) {
                    bounceDir = normal; // 近法线入射退化：沿法线弹开
                } else {
                    bounceDir = bounceDir.normalize();
                }
                // 略抬起离开表面，避免立刻再穿进同一格
                bouncePt = bouncePt.add(normal.scale(0.08));
                float fly = (float) Math.max(10.0, span * 0.55);
                String summary = buildSummary(shell, charge, muzzle, layers, finalOut, penetrated, mass, baBoom);
                return new ArmorTestResult(shell, charge, muzzle, origin, dir, layers, broken,
                        finalOut, mass, baBoom, penetrated, summary, bouncePt, bounceDir, fly);
            }

            if (blockBroken) {
                outcome = ArmorTestResult.Outcome.PENETRATE;
                float durabilityPenalty = forcePen
                        ? 0.33f * (float) toughness / Math.max(1e-4f, (float) incidentVel)
                        : ((float) Math.max(0.0, hardnessPenalty) + 1.0f)
                        * (float) toughness / Math.max(1e-4f, (float) incidentVel);
                massAfter = Math.max(0f, mass - durabilityPenalty);
                mass = massAfter;
                penetrated++;
                lastPenHit = hit;
                broken.add(new ArmorTestResult.BrokenCell(hit.cellIndex, hit.x, hit.y, hit.z, false));
                if (surface) {
                    float f = (float) (toughness / Math.max(1e-6, momentum));
                    overPen = f < 0.15f ? 2.0f - 2.0f * f : 0.0f;
                }
                if (shatter) {
                    // 穿过去但弹体碎裂：后续不再穿透，后效按碎裂处理
                    finalOut = ArmorTestResult.Outcome.SHATTER;
                    layers.add(layer(hit, armorState, hardness, toughness, incidence, momentum,
                            hardnessPenalty, massBefore, massAfter, outcome, bounceChance, forcePen, overPen, true));
                    baBoom = estimateBa(shell, massAfter, overPen, true);
                    break;
                }
                finalOut = ArmorTestResult.Outcome.PENETRATE;
                layers.add(layer(hit, armorState, hardness, toughness, incidence, momentum,
                        hardnessPenalty, massBefore, massAfter, outcome, bounceChance, forcePen, overPen, false));
                surface = false;
                if (mass <= 1e-4f) {
                    finalOut = ArmorTestResult.Outcome.STOP;
                    baBoom = estimateBa(shell, 0f, overPen, false);
                    break;
                }
            } else {
                outcome = ArmorTestResult.Outcome.STOP;
                massAfter = 0f;
                mass = 0f;
                finalOut = outcome;
                // 未穿：冲击剥落/爆炸等效
                overPen = 2.0f;
                layers.add(layer(hit, armorState, hardness, toughness, incidence, momentum,
                        hardnessPenalty, massBefore, massAfter, outcome, bounceChance, forcePen, overPen, shatter));
                baBoom = estimateBa(shell, 0f, overPen, shatter);
                // 撞击点轻微破坏示意
                broken.add(new ArmorTestResult.BrokenCell(hit.cellIndex, hit.x, hit.y, hit.z, true));
                lastPenHit = hit;
                break;
            }
        }

        if (layers.isEmpty()) {
            return miss(shell, charge, origin, dir, "未命中实体方块");
        }

        // 穿出船体仍有质量：后效爆炸（APHE）
        if (finalOut == ArmorTestResult.Outcome.PENETRATE && mass > 1e-4f) {
            baBoom = Math.max(baBoom, estimateBa(shell, mass, 0f, false));
        }

        // 后效爆炸破坏邻格
        if (baBoom > 0.15f && lastPenHit != null) {
            int rad = Mth.clamp(Math.round(baBoom * 0.65f), 1, 4);
            addExplosionBroken(mesh, index, broken, lastPenHit.x, lastPenHit.y, lastPenHit.z, rad, dir);
        }

        String summary = buildSummary(shell, charge, muzzle, layers, finalOut, penetrated, mass, baBoom);
        return new ArmorTestResult(shell, charge, muzzle, origin, dir, layers, broken,
                finalOut, mass, baBoom, penetrated, summary);
    }

    private static void addExplosionBroken(AiSchematicMesh mesh, Map<Long, Integer> index,
                                           List<ArmorTestResult.BrokenCell> broken,
                                           int cx, int cy, int cz, int rad, Vec3 dir) {
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (ArmorTestResult.BrokenCell b : broken) seen.add(b.cellIndex());
        // 偏向前方半球
        int fx = (int) Math.round(Math.signum(dir.x));
        int fy = (int) Math.round(Math.signum(dir.y));
        int fz = (int) Math.round(Math.signum(dir.z));
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dy = -rad; dy <= rad; dy++) {
                for (int dz = -rad; dz <= rad; dz++) {
                    if (dx * dx + dy * dy + dz * dz > rad * rad) continue;
                    // 略偏前进方向
                    if (fx != 0 && dx * fx < 0 && Math.abs(dx) > rad / 2) continue;
                    if (fy != 0 && dy * fy < 0 && Math.abs(dy) > rad / 2) continue;
                    if (fz != 0 && dz * fz < 0 && Math.abs(dz) > rad / 2) continue;
                    int x = cx + dx, y = cy + dy, z = cz + dz;
                    Integer cell = index.get(pack(x, y, z));
                    if (cell == null || !seen.add(cell)) continue;
                    broken.add(new ArmorTestResult.BrokenCell(cell, x, y, z, true));
                }
            }
        }
    }

    private static float estimateBa(ArmorShellSpec shell, float remainMass, float overPen, boolean shattered) {
        float boom = 0f;
        if (shell.hasExplosive() && !shattered) {
            // 穿入后有剩余质量 → 内爆；未穿时 overPen 当冲击
            if (remainMass > 0.05f) {
                boom = shell.explosivePower() * Math.min(1.5f, 0.35f + remainMass / Math.max(0.1f, shell.durabilityMass()));
            } else if (overPen > 0.01f) {
                boom = Math.max(overPen, shell.explosivePower() * 0.35f);
            }
        } else if (overPen > 0.01f) {
            boom = overPen; // 动能过穿冲击
        }
        return boom;
    }

    private static String buildSummary(ArmorShellSpec shell, float charge, float muzzle,
                                       List<ArmorTestResult.Layer> layers,
                                       ArmorTestResult.Outcome finalOut, int penetrated,
                                       float remainMass, float baBoom) {
        StringBuilder sb = new StringBuilder();
        sb.append(shell.displayName()).append(" @").append(String.format("%.1f", charge));
        sb.append(" → ");
        switch (finalOut) {
            case PENETRATE -> sb.append("击穿 ").append(penetrated).append(" 层");
            case STOP -> sb.append("未击穿（停在第 ").append(layers.size()).append(" 层）");
            case BOUNCE -> sb.append("倾向跳弹");
            case SHATTER -> sb.append("击穿后弹体碎裂");
            default -> sb.append("未命中");
        }
        if (remainMass > 0.05f && finalOut == ArmorTestResult.Outcome.PENETRATE) {
            sb.append(" · 剩余质量 ").append(String.format("%.2f", remainMass));
        }
        if (baBoom > 0.05f) {
            sb.append(" · 后效 ").append(String.format("%.1f", baBoom));
        }
        if (!layers.isEmpty()) {
            ArmorTestResult.Layer L0 = layers.get(0);
            sb.append(" · 入射 ").append(String.format("%.0f°", L0.incidenceDeg()));
            if (L0.bounceChance() > 0.05) {
                sb.append(" · 跳弹率 ").append(String.format("%.0f%%", L0.bounceChance() * 100));
            }
        }
        return sb.toString();
    }

    private static ArmorTestResult.Layer layer(RayHit hit, BlockState state,
                                               double hardness, double toughness,
                                               double incidence, double momentum,
                                               double hardnessPenalty,
                                               float massBefore, float massAfter,
                                               ArmorTestResult.Outcome outcome,
                                               double bounceChance, boolean forcePen,
                                               float overPen, boolean shattered) {
        return new ArmorTestResult.Layer(
                hit.cellIndex, hit.x, hit.y, hit.z, state, label(state),
                hardness, toughness, Math.toDegrees(Math.acos(Mth.clamp(incidence, 0, 1))),
                momentum, hardnessPenalty, massBefore, massAfter, outcome,
                bounceChance, forcePen, overPen, shattered);
    }

    private static BlockState resolveArmorState(AiSchematicMesh mesh, int pid, BlockState shape) {
        BlockState mat = mesh.materialAt(pid);
        if (mat != null && !mat.isAir()) return mat;
        return shape;
    }

    private static double safeHardness(BlockArmorPropertiesProvider props, Level level,
                                       BlockState state, BlockPos pos) {
        try {
            if (props == null) return 1.0;
            return props.hardness(level, state, pos, true);
        } catch (Throwable t) {
            return 1.0;
        }
    }

    private static double safeToughness(BlockArmorPropertiesProvider props, Level level,
                                        BlockState state, BlockPos pos) {
        try {
            if (props == null) {
                return Math.max(1.0, state.getBlock().getExplosionResistance());
            }
            return props.toughness(level, state, pos, true);
        } catch (Throwable t) {
            try {
                return Math.max(1.0, state.getBlock().getExplosionResistance());
            } catch (Throwable t2) {
                return 1.0;
            }
        }
    }

    private static String label(BlockState state) {
        try {
            var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            return id == null ? "?" : id.getPath();
        } catch (Throwable t) {
            return "?";
        }
    }

    private static ArmorTestResult miss(ArmorShellSpec shell, float charge, Vec3 o, Vec3 d, String why) {
        return new ArmorTestResult(shell, charge, charge, o == null ? Vec3.ZERO : o,
                d == null ? new Vec3(0, 0, 1) : d, List.of(), List.of(),
                ArmorTestResult.Outcome.MISS, shell == null ? 0 : shell.durabilityMass(),
                0f, 0, why);
    }
}
