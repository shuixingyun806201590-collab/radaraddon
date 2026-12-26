package com.yourname.radaraddon.campaign.soldier.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.soldier.GasMaskItem;
import com.yourname.radaraddon.fleet.client.SamNode;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import java.io.IOException;

/** Shared atlas and rigid head meshes. The player and the taller villager face have different seals. */
public final class GasMaskModel extends Model implements IClientItemExtensions {
    static final ResourceLocation SKIN = new ResourceLocation(GasMaskItem.TEXTURE);
    private static final ResourceLocation MESH = new ResourceLocation("radaraddon", "sam_models/gas_mask.json");
    private static SamNode[] parts;
    private HumanoidModel<?> armor;

    public GasMaskModel() {
        super(RenderType::armorCutoutNoCull);
    }

    static void reload(ResourceManager resources) {
        try (var reader = resources.openAsReader(MESH)) {
            var nodes = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes");
            // Wardrobe LOD 0/1/2 and vanilla player armor. Bake together so distance never starts a load.
            SamNode[] loaded = new SamNode[4];
            for (int i = 0; i < loaded.length; i++) loaded[i] = new SamNode(nodes.get(i).getAsJsonObject());
            parts = loaded;
        } catch (IOException | RuntimeException ex) {
            parts = null;
            RadarAddonMod.LOGGER.warn("Could not load gas mask mesh {}", MESH, ex);
        }
    }

    static void draw(int index, PoseStack pose, VertexConsumer out, int light, int overlay) {
        if (parts != null) parts[index].draw(pose, out, light, overlay, -1, null);
    }

    @Override
    public Model getGenericArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
        armor = original;
        return this;
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer out, int light, int overlay,
                               float red, float green, float blue, float alpha) {
        if (armor == null || !armor.head.visible) return;
        pose.pushPose();
        try {
            armor.head.translateAndRotate(pose);
            draw(3, pose, out, light, overlay);
        } finally {
            pose.popPose();
        }
    }
}
