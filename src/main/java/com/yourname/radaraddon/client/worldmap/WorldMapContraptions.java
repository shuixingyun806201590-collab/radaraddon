package com.yourname.radaraddon.client.worldmap;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Create 已组装结构叠在世界图上。
 * 名册在实体进出世界时维护，不再每帧遍历全部实体。
 * 块顶烤在结构本地贴图里，每帧只把四个角变到屏幕上。
 * 独立顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WorldMapContraptions {

    private static final Set<Integer> IDSET = new HashSet<>();
    private static int[] ids = new int[128];
    private static int idCount;
    private static ClientLevel bound;

    private WorldMapContraptions() {}

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() == null || !event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (entity instanceof AbstractContraptionEntity) add(entity.getId());
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() == null || !event.getLevel().isClientSide()) return;
        int id = event.getEntity().getId();
        if (remove(id)) WorldMapContraptionSheet.forget(id);
    }

    public static void clear() {
        IDSET.clear();
        idCount = 0;
        bound = null;
        WorldMapContraptionSheet.clear();
    }

    static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
        if (!ModList.get().isLoaded("create")) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || view == null) return;
        catchUp(level);
        double left = view.camX - (w * 0.5) / view.pxPerBlock;
        double top = view.camZ - (h * 0.5) / view.pxPerBlock;
        double right = view.camX + (w * 0.5) / view.pxPerBlock;
        double bottom = view.camZ + (h * 0.5) / view.pxPerBlock;
        float pt = mc.getFrameTime();
        WorldMapContraptionSheet.beginPass();
        g.enableScissor(x, y, x + w, y + h);
        try {
            int i = 0;
            while (i < idCount) {
                Entity entity = level.getEntity(ids[i]);
                if (!(entity instanceof AbstractContraptionEntity ace) || !ace.isAlive()) {
                    int dead = ids[i];
                    removeAt(i);
                    WorldMapContraptionSheet.forget(dead);
                    continue;
                }
                i++;
                AABB box = ace.getBoundingBox();
                if (box == null) continue;
                Vec3 center = worldOf(level, ace.blockPosition(),
                        new Vec3((box.minX + box.maxX) * 0.5, (box.minY + box.maxY) * 0.5, (box.minZ + box.maxZ) * 0.5));
                if (center == null) continue;
                double rad = Math.hypot(box.maxX - box.minX, box.maxZ - box.minZ) * 0.5 + 4.0;
                if (center.x + rad < left || center.x - rad > right || center.z + rad < top || center.z - rad > bottom) {
                    continue;
                }
                boolean onShip = VS2ReflectionHelper.isVS2Present()
                        && VS2ReflectionHelper.getShipManagingPos(level, ace.blockPosition()) != null;
                double ox = 0;
                double oz = 0;
                if (!onShip) {
                    Vec3 pos = ace.position();
                    if (pos != null && WorldMapEngine.INSTANCE.heightKnownAt(Mth.floor(pos.x), Mth.floor(pos.z))) {
                        int gy = WorldMapEngine.INSTANCE.heightAt(Mth.floor(pos.x), Mth.floor(pos.z));
                        double alt = Mth.clamp(pos.y - gy, 0.8, 24.0);
                        ox = alt * 0.12;
                        oz = alt * 0.32;
                    }
                }
                WorldMapContraptionSheet.draw(g, ace, view, x, y, w, h, pt, ox, oz);
            }
        } finally {
            g.disableScissor();
        }
    }

    /** 换世界时补一次名册。之后只靠进出事件，不每帧扫实体表。 */
    private static void catchUp(ClientLevel level) {
        if (bound == level) return;
        bound = level;
        WorldMapContraptionSheet.clear();
        IDSET.clear();
        idCount = 0;
        AABB span = new AABB(-4.0e7, -4096.0, -4.0e7, 4.0e7, 4096.0, 4.0e7);
        for (AbstractContraptionEntity ace : level.getEntitiesOfClass(AbstractContraptionEntity.class, span)) {
            if (ace.isAlive()) add(ace.getId());
        }
    }

    /** 船上的襟翼和组装件经常停在船坞坐标，先变到世界再和地图窗口比。 */
    static Vec3 worldOf(ClientLevel level, net.minecraft.core.BlockPos hint, Vec3 v) {
        if (v == null) return null;
        if (Math.abs(v.x) < 1.0e6 && Math.abs(v.z) < 1.0e6) return v;
        return CannonScopeAttachments.ensureWorldCoords(level, hint, v);
    }

    private static void add(int id) {
        if (!IDSET.add(id)) return;
        if (idCount >= ids.length) ids = Arrays.copyOf(ids, ids.length * 2);
        ids[idCount++] = id;
    }

    private static boolean remove(int id) {
        if (!IDSET.remove(id)) return false;
        for (int i = 0; i < idCount; i++) {
            if (ids[i] != id) continue;
            removeAt(i);
            return true;
        }
        return true;
    }

    private static void removeAt(int index) {
        int id = ids[index];
        IDSET.remove(id);
        ids[index] = ids[--idCount];
    }
}
