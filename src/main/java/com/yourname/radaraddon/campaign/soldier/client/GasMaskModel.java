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
            if (resources.getResource(SKIN).isEmpty()) throw new IOException("Missing " + SKIN);
            var nodes = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes");
            // Wardrobe LOD 0/1/2 and vanilla player armor. Bake together so distance never starts a load.
            SamNode[] loaded = new SamNode[4];
            for (int i = 0; i < loaded.length; i++) {
                var mesh = nodes.get(i).getAsJsonObject();
                var faces = mesh.getAsJsonArray("q");
                if (faces.size() == 0) throw new IOException("Empty mask part " + i);
                for (var entry : faces) {
                    var face = entry.getAsJsonArray();
                    if (face.size() != 32) throw new IOException("Invalid mask quad in part " + i);
                    for (var value : face)
                        if (!Float.isFinite(value.getAsFloat())) throw new IOException("Invalid mask vertex in part " + i);
                }
                loaded[i] = new SamNode(mesh);
            }
            parts = loaded;
        } catch (IOException | RuntimeException ex) {
            parts = null;
            RadarAddonMod.LOGGER.warn("Could not load gas mask mesh {}", MESH, ex);
        }
    }

    static boolean available() { return parts != null; }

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
