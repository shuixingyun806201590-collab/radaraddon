package com.yourname.radaraddon.client.armortest;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/**
 * 装甲测试会话：弹种/装药、点选、穿甲结果、飞行动画进度。
 */
public final class ArmorTestController {

    public boolean enabled;
    /** 装甲模式下可单独开关弱点透视 */
    public boolean xrayEnabled = true;
    /** 弹种列表展开 */
    public boolean shellListOpen;
    public int shellListScroll;

    public int shellIndex;
    public float charge = 8f;

    public ArmorTestResult result;
    public float anim;
    public boolean animPlaying;

    private AiSchematicMesh meshRef;
    private Map<Long, Integer> index;

    public ArmorShellSpec shell() {
        return ArmorShellCatalog.byIndex(shellIndex);
    }

    public void nextShell(int delta) {
        shellIndex = Math.floorMod(shellIndex + delta, ArmorShellCatalog.all().size());
    }

    public void selectShell(int index) {
        if (ArmorShellCatalog.all().isEmpty()) return;
        shellIndex = Math.floorMod(index, ArmorShellCatalog.all().size());
    }

    public void adjustCharge(float delta) {
        charge = Mth.clamp(charge + delta, 1f, 24f);
    }

    public void ensureIndex(AiSchematicMesh mesh) {
        if (mesh == null || mesh.isEmpty()) {
            meshRef = null;
            index = null;
            return;
        }
        if (mesh != meshRef) {
            meshRef = mesh;
            index = ArmorTestEngine.buildIndex(mesh);
            clearShot();
        }
    }

    public void clearShot() {
        result = null;
        anim = 0f;
        animPlaying = false;
    }

    public void fireAt(AiSchematicMesh mesh, int px, int py, int pw, int ph,
                       float yaw, float pitch, float zoom,
                       double mx, double my) {
        ensureIndex(mesh);
        if (index == null) return;
        ArmorTestEngine.Pick pick = ArmorTestEngine.pick(mesh, index, px, py, pw, ph, yaw, pitch, zoom, mx, my);
        if (pick == null || pick.cellIndex() < 0) {
            result = new ArmorTestResult(shell(), charge, charge,
                    pick == null ? Vec3.ZERO : pick.origin(),
                    pick == null ? new Vec3(0, 0, 1) : pick.direction(),
                    java.util.List.of(), java.util.List.of(),
                    ArmorTestResult.Outcome.MISS, shell().durabilityMass(),
                    0f, 0, "未命中船体");
            anim = 0f;
            animPlaying = true;
            return;
        }
        result = ArmorTestEngine.simulate(mesh, index, shell(), charge, pick.origin(), pick.direction());
        anim = 0f;
        animPlaying = true;
    }

    public void tickAnim(float dt) {
        if (!animPlaying || result == null) return;
        anim = Math.min(1f, anim + dt);
        if (anim >= 1f) animPlaying = false;
    }

    public float shellProgress() {
        return anim;
    }

    public int highlightedLayerCount() {
        if (result == null || result.layers == null || result.layers.isEmpty()) return 0;
        int n = result.layers.size();
        if (!animPlaying && anim >= 1f) return n;
        return Mth.clamp((int) Math.floor(anim * (n + 0.999f)), 0, n);
    }

    /** 后效破坏块在动画后半段再显示 */
    public boolean showBroken() {
        return result != null && shellProgress() >= 0.45f;
    }
}
