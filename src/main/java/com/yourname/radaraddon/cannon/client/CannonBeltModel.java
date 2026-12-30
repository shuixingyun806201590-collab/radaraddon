package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.cannon.*;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;

/** Split only the loose rounds and catches out of the baked, unrotated OBJ. Retain the original
 * UVs, steel ladder, sockets and hidden bed. The held item still uses the complete static mesh. */
final class CannonBeltModel extends BakedModelWrapper<BakedModel> {
    private final BeltPath path;
    private final List<BakedQuad> fixed;
    private final BakedQuad[] shell, clips, window;
    private final BakedQuad[][] bands = new BakedQuad[CannonAmmo.values().length][8];

    boolean matches(BakedModel model) { return originalModel == model; }

    CannonBeltModel(BakedModel model, BlockState state, AircraftCannonProfile gun) {
        super(model);
        path = BeltPath.of(gun);
        var input = model.getQuads(state, null, RandomSource.create(42), ModelData.EMPTY, null);
        if (input.size() != path.totalFaces) {
            // Resource pack replacements must not be cut by indices belonging to another mesh.
            fixed = null;
            shell = clips = window = null;
            return;
        }
        var base = new ArrayList<BakedQuad>(input.size());
        var glass = new ArrayList<BakedQuad>(4);
        for (int i=0; i<input.size(); i++) {
            if (i>=path.firstShell && i<path.firstShell+path.facesPerShell*path.count) continue;
            if (path.firstClip>=0 && i>=path.firstClip && i<path.firstClip+path.facesPerClip*path.open) continue;
            if (gun == AircraftCannonProfile.HEAVY && i==576 ||
                    gun == AircraftCannonProfile.TWIN && (i==3847 || i==3849 || i==3877 || i==3879))
                glass.add(input.get(i));
            else base.add(input.get(i));
        }
        fixed = List.copyOf(base);
        window = glass.toArray(BakedQuad[]::new);
        shell = input.subList(path.firstShell, path.firstShell+path.facesPerShell).toArray(BakedQuad[]::new);
        clips = path.firstClip<0 ? sleeves() :
                input.subList(path.firstClip, path.firstClip+path.facesPerClip).toArray(BakedQuad[]::new);
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        for (var ammo : CannonAmmo.values()) {
            String id = "block/ammo_" + ammo.name().toLowerCase(java.util.Locale.ROOT);
            var sprite = atlas.apply(new ResourceLocation("radaraddon", id));
            // Centre each subpixel facet on the identification stripe in the supply window.
            for (int i=0; i<8; i++) {
                var q = shell[16+i];
                bands[ammo.ordinal()][i] = strip(q,q.getVertices().clone(),sprite,9.5f,39.5f,4);
            }
        }
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random,
                                               ModelData data, RenderType layer) {
        if (fixed == null) return super.getQuads(state,face,random,data,layer);
        return face == null ? fixed : List.of();
    }

    // Unwrap the two circumferential edges at their individual widths. Units here are
    // texture pixels (16 per block) until the final conversion to sprite coordinates.
    private static BakedQuad strip(BakedQuad q, int[] v, TextureAtlasSprite sprite, float u, float t, int pxPerUnit) {
        int stride = v.length / 4;
        float halfLength = Math.abs(Float.intBitsToFloat(v[2])-Float.intBitsToFloat(v[2*stride+2])) * 8;
        for (int i=0; i<4; i++) {
            int j=i*stride, k=(i^1)*stride;
            float dx=Float.intBitsToFloat(v[j])-Float.intBitsToFloat(v[k]);
            float dy=Float.intBitsToFloat(v[j+1])-Float.intBitsToFloat(v[k+1]);
            float halfWidth=(float)Math.hypot(dx,dy)*8;
            v[j+4] = Float.floatToRawIntBits(sprite.getU((u+(i<2 ? -halfLength : halfLength))/pxPerUnit));
            v[j+5] = Float.floatToRawIntBits(sprite.getV((t+(i==0 || i==3 ? -halfWidth : halfWidth))/pxPerUnit));
        }
        return new BakedQuad(v,q.getTintIndex(),q.getDirection(),sprite,q.isShade(),q.hasAmbientOcclusion());
    }

    // Three early feeds have uninterrupted guides. Form both travelling collars from the
    // existing eight-sided case profile, leaving the two continuous rails untouched.
    private BakedQuad[] sleeves() {
        var result = new BakedQuad[16];
        float x=path.x(.5f)/16, y=path.y(.5f)/16, z=path.z(.5f)/16;
        for (int i=0; i<16; i++) {
            var q=shell[56+i%8];
            int[] v=q.getVertices().clone();
            for(int j=0;j<v.length;j+=v.length/4) {
                v[j]=Float.floatToRawIntBits(x+1.05f*(Float.intBitsToFloat(v[j])-x));
                v[j+1]=Float.floatToRawIntBits(y+1.05f*(Float.intBitsToFloat(v[j+1])-y));
                float offset=(i<8 ? -.063f : .285f)*path.length;
                float edge=Float.intBitsToFloat(v[j+2])<z ? -.19f : .19f;
                v[j+2]=Float.floatToRawIntBits(z+(offset+edge*path.pitch)/16);
            }
            result[i]=strip(q,v,q.getSprite(),18.5f,6.5f,16);
        }
        return result;
    }

    void draw(AircraftCannonBlockEntity gun, float partial, PoseStack stack, VertexConsumer out, int light, int overlay) {
        if (fixed==null) return;
        float advance=gun.beltAdvance(partial);
        float quiver=gun.beltQuiver(partial);
        if (gun.rounds()>0)
            for (var quad : window) out.putBulkData(stack.last(),quad,1,1,1,light,overlay);
        int first=(int)advance;
        for (int index=first; index<=first+path.open; index++) {
            CannonAmmo round=gun.beltRound(index);
            if (round==null) break;
            float s=path.open-.5f+advance-index;
            if (s<=-.45f || s>=path.open+.45f) continue;
            // Dip beneath each rib and both compression lips. The cartridge only translates,
            // the clasp rolls about the bore to follow the tangent of the chute.
            float angle=path.angle(s);
            float rib=(float)Math.cos(Math.PI*s);
            float depth=quiver-.33f*rib*rib;
            if (s<0 || s>path.open) depth-=Math.min(.65f,Math.max(-s,s-path.open)*1.5f);
            double x=path.x(s)+Math.cos(angle)*depth*path.pitch;
            double y=path.y(s)+Math.sin(angle)*depth*path.pitch;
            stack.pushPose();
            stack.translate((x-path.x(.5f))/16,(y-path.y(.5f))/16,(path.z(s)-path.z(.5f))/16);
            var pose=stack.last();
            var band=bands[round.ordinal()];
            for (int i=0;i<shell.length;i++) {
                var quad=i>=16 && i<24 ? band[i-16] : shell[i];
                out.putBulkData(pose,quad,1,1,1,light,overlay);
            }
            if (path.firstClip>=0) {
                stack.translate(path.x(.5f)/16,path.y(.5f)/16,0);
                stack.mulPose(Axis.ZP.rotation(angle-path.angle(.5f)));
                stack.translate(-path.x(.5f)/16,-path.y(.5f)/16,0);
            }
            for (var quad : clips) out.putBulkData(stack.last(),quad,1,1,1,light,overlay);
            stack.popPose();
        }
    }
}
