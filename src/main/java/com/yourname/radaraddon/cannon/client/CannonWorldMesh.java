package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.EnumMap;

/** Share the baked OBJ and atlas with the item renderer. Cache rigid parts in local coordinates. */
public final class CannonWorldMesh {
    private static final EnumMap<AircraftCannonProfile,CannonWorldMesh> CACHE = new EnumMap<>(AircraftCannonProfile.class);
    private final Matrix4f transform = new Matrix4f();
    private final VertexBuffer[][] buffers = new VertexBuffer[4][25];
    private final RenderType layer = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private final BakedModel[] parts = new BakedModel[4];
    private final BlockState north;
    private final AircraftCannonProfile gun;
    private VertexBuffer hot;
    private boolean bakedHeat;
    final CannonBeltModel belt;

    private static String[] suffixes(AircraftCannonProfile gun) {
        return switch (gun) {
            case ROTARY_20, HEAVY -> new String[]{"_drum"};
            case SINGLE_40, SINGLE_57, SINGLE_75 -> new String[]{"_barrel"};
            case BELLY_30 -> new String[]{"_yaw", "_pitch", "_barrel"};
            default -> new String[0];
        };
    }

    private static ResourceLocation part(AircraftCannonProfile gun, String suffix) {
        return new ResourceLocation("radaraddon", "block/" + gun.id + suffix);
    }

    public static java.util.List<ResourceLocation> extraModelLocations(AircraftCannonProfile gun) {
        return java.util.Arrays.stream(suffixes(gun)).map(s -> part(gun,s)).toList();
    }

    static void register(ModelEvent.RegisterAdditional event) {
        for (var gun : AircraftCannonProfile.values())
            for (var id : extraModelLocations(gun)) event.register(id);
    }

    private CannonWorldMesh(AircraftCannonProfile gun, BlockState north) {
        this.north = north;
        this.gun = gun;
        var mc = Minecraft.getInstance();
        parts[0] = mc.getBlockRenderer().getBlockModel(north);
        int index = 1;
        for (var id : extraModelLocations(gun))
            parts[index++] = mc.getModelManager().getModel(id);
        int feed = gun == AircraftCannonProfile.BELLY_30 ? 1 : 0;
        belt = new CannonBeltModel(parts[feed], north, gun);
        parts[feed] = belt;
    }

    static void clear() {
        CannonBeltBuffer.clear();
        for (var model : CACHE.values()) {
            if (model.hot!=null) model.hot.close();
            for (var group : model.buffers)
                for (var vbo : group) if (vbo!=null) vbo.close();
        }
        CACHE.clear();
    }

    static CannonWorldMesh get(AircraftCannonProfile gun, BlockState north) {
        var mesh = CACHE.get(gun);
        if (mesh == null) CACHE.put(gun, mesh = new CannonWorldMesh(gun, north));
        return mesh;
    }

    // Five independent levels of block and sky light. No per-block or per-frame buffer ownership.
    private static final int[] LEVEL = {0,4,8,12,15};
    private static final BufferBuilder STAGING = new BufferBuilder(65536);

    private VertexBuffer upload(int index, int light) {
        var faces=parts[index].getQuads(north, null, RandomSource.create(42), ModelData.EMPTY, null);
        if (!bakedHeat && index==CannonHeatMask.part(gun)) {
            hot=CannonHotBarrel.bake(gun,faces,STAGING);
            bakedHeat=true;
        }
        var identity = new PoseStack().last();
        STAGING.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        for (var q : faces)
            STAGING.putBulkData(identity, q, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        VertexBuffer buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(STAGING.end());
        return buffer;
    }

    void begin() { layer.setupRenderState(); }

    void draw(int index,PoseStack pose,int light) {
        int block=(((light>>>4)&15)+2)/4, sky=(((light>>>20)&15)+2)/4;
        int key=sky*5+block;
        VertexBuffer buffer=buffers[index][key];
        if (buffer==null) buffers[index][key]=buffer=upload(index,LEVEL[block]<<4 | LEVEL[sky]<<20);
        transform.set(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        buffer.bind();
        buffer.drawWithShader(transform,RenderSystem.getProjectionMatrix(),RenderSystem.getShader());
    }

    // Every variant draws the barrel last. The copied transform survives the pose-stack pop.
    void glow(float heat) { CannonHotBarrel.draw(hot,transform,heat); }

    void end() {
        VertexBuffer.unbind();
        layer.clearRenderState();
    }
}
