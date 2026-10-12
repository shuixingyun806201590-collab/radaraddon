package com.yourname.radaraddon.compat.ia;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端：优先 bundled BB 栈，必要时回退 IA 反射。
 */
@OnlyIn(Dist.CLIENT)
public final class IaBbModelBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean reflectionTried;
    private static boolean reflectionOk;
    private static Map<?, ?> modelsMap;
    private static Method animSet;
    private static Method renderModel;
    private static final Map<ResourceLocation, Entity> STUBS = new ConcurrentHashMap<>();

    private IaBbModelBridge() {}

    public static boolean isReady() {
        if (BundledBbBridge.isReady()) {
            return true;
        }
        if (!IaSoftCompat.isImmersivePresent()) {
            return false;
        }
        ensureReflection();
        return reflectionOk;
    }

    @SuppressWarnings("unchecked")
    private static void ensureReflection() {
        if (reflectionTried) {
            return;
        }
        reflectionTried = true;
        try {
            Class<?> loader = Class.forName("immersive_aircraft.resources.BBModelLoader");
            Field f = loader.getField("MODELS");
            modelsMap = (Map<?, ?>) f.get(null);

            Class<?> anim = Class.forName("immersive_aircraft.resources.bbmodel.BBAnimationVariables");
            animSet = anim.getMethod("set", String.class, float.class);

            Class<?> renderer = Class.forName(
                    "immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer");
            for (Method m : renderer.getMethods()) {
                if ("renderModel".equals(m.getName()) && m.getParameterCount() == 11) {
                    renderModel = m;
                    break;
                }
            }
            if (modelsMap == null || animSet == null || renderModel == null) {
                LOGGER.warn("[Carrier/IA] bridge incomplete");
                return;
            }
            reflectionOk = true;
            LOGGER.info("[Carrier/IA] BBModel reflection bridge ready · models={}", modelsMap.size());
        } catch (Throwable t) {
            LOGGER.warn("[Carrier/IA] bridge init failed: {}", t.toString());
            reflectionOk = false;
        }
    }

    /**
     * @return true 若成功绘制 BB 模型
     */
    public static boolean renderGhost(
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            ResourceLocation modelId,
            float yaw,
            float pitch,
            float roll,
            float engineRot,
            float gearState,
            float partialTick
    ) {
        if (BundledBbBridge.renderGhost(pose, buffers, light, modelId, yaw, pitch, roll, engineRot, gearState, partialTick)) {
            return true;
        }
        return renderGhostViaReflection(pose, buffers, light, modelId, yaw, pitch, roll, engineRot, gearState, partialTick);
    }

    /** @deprecated 无起落架参数时默认放下 */
    public static boolean renderGhost(
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            ResourceLocation modelId,
            float yaw,
            float pitch,
            float roll,
            float engineRot,
            float partialTick
    ) {
        return renderGhost(pose, buffers, light, modelId, yaw, pitch, roll, engineRot, 1f, partialTick);
    }

    private static boolean renderGhostViaReflection(
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            ResourceLocation modelId,
            float yaw,
            float pitch,
            float roll,
            float engineRot,
            float gearState,
            float partialTick
    ) {
        if (!IaSoftCompat.isImmersivePresent()) {
            return false;
        }
        ensureReflection();
        if (!reflectionOk || modelId == null) {
            return false;
        }
        Object bbModel = modelsMap.get(modelId);
        if (bbModel == null) {
            return false;
        }
        Entity stub = stubFor(modelId);
        if (stub == null) {
            return false;
        }

        try {
            float time = ((Minecraft.getInstance().level.getGameTime() % 24000L) + partialTick) / 20.0f;
            animSet.invoke(null, "time", time);
            animSet.invoke(null, "engine_rotation", engineRot);
            animSet.invoke(null, "gear_state", gearState);

            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));

            renderModel.invoke(null, bbModel, pose, buffers, light, time, stub, null,
                    1.0f, 1.0f, 1.0f, 1.0f);
            pose.popPose();
            return true;
        } catch (Throwable t) {
            LOGGER.debug("[Carrier/IA] render failed {}: {}", modelId, t.toString());
            try {
                pose.popPose();
            } catch (Throwable ignored) {
            }
            return false;
        }
    }

    public static boolean hasModel(ResourceLocation modelId) {
        if (modelId == null) {
            return false;
        }
        if (BundledBbBridge.hasModel(modelId)) {
            return true;
        }
        if (!IaSoftCompat.isImmersivePresent()) {
            return false;
        }
        ensureReflection();
        return reflectionOk && modelsMap.containsKey(modelId);
    }

    private static Entity stubFor(ResourceLocation modelId) {
        return STUBS.computeIfAbsent(modelId, id -> {
            try {
                Level level = Minecraft.getInstance().level;
                if (level == null) {
                    return null;
                }
                EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
                if (type == null) {
                    type = ForgeRegistries.ENTITY_TYPES.getValue(
                            new ResourceLocation("immersive_aircraft", "biplane"));
                }
                if (type == null) {
                    return null;
                }
                Entity e = type.create(level);
                if (e != null) {
                    e.setPos(0, 0, 0);
                    e.setYRot(0);
                    e.setXRot(0);
                }
                return e;
            } catch (Throwable t) {
                LOGGER.debug("[Carrier/IA] stub create failed: {}", t.toString());
                return null;
            }
        });
    }
}
