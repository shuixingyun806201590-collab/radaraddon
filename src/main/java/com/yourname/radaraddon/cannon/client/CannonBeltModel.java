package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Vector3f;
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
    private final float[] shell, clips, window;
    private final float[][] bands = new float[CannonAmmo.values().length][];
    private final Vector3f pos = new Vector3f(), normal = new Vector3f();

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
        window = unpack(glass.toArray(BakedQuad[]::new));
        var rounds = input.subList(path.firstShell, path.firstShell+path.facesPerShell).toArray(BakedQuad[]::new);
        shell = unpack(rounds);
        clips = unpack(path.firstClip<0 ? sleeves(rounds, path) :
                input.subList(path.firstClip, path.firstClip+path.facesPerClip).toArray(BakedQuad[]::new));
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        for (var ammo : CannonAmmo.values()) {
            String id = "block/ammo_" + ammo.name().toLowerCase(java.util.Locale.ROOT);
            var sprite = atlas.apply(new ResourceLocation("radaraddon", id));
            // Centre each subpixel facet on the identification stripe in the supply window.
            var stripe = new BakedQuad[8];
            for (int i=0; i<8; i++) {
                var q = rounds[16+i];
                stripe[i] = strip(q,q.getVertices().clone(),sprite,9.5f,39.5f,4);
            }
            bands[ammo.ordinal()] = unpack(stripe);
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
    private static BakedQuad[] sleeves(BakedQuad[] shell, BeltPath path) {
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

    // Same white tint, baked light floor and signed normals as the original quad consumer.
    private static final int STRIDE=9, FACE=4*STRIDE;
    private static float[] unpack(BakedQuad[] faces) {
        float[] data=new float[faces.length*FACE];
        int j=0;
        for (var face:faces) {
            int[] raw=face.getVertices();
            int stride=raw.length/4;
            var dir=face.getDirection();
            int n=0;
            for (int i=0;i<raw.length;i+=stride) {
                data[j++]=Float.intBitsToFloat(raw[i]);
                data[j++]=Float.intBitsToFloat(raw[i+1]);
                data[j++]=Float.intBitsToFloat(raw[i+2]);
                data[j++]=Float.intBitsToFloat(raw[i+4]);
                data[j++]=Float.intBitsToFloat(raw[i+5]);
                int packed=raw[i+7]&0xffffff;
                if(packed!=0) n=packed;
                data[j++]=n==0 ? dir.getStepX() : (byte)n/127f;
                data[j++]=n==0 ? dir.getStepY() : (byte)(n>>8)/127f;
                data[j++]=n==0 ? dir.getStepZ() : (byte)(n>>16)/127f;
                data[j++]=Float.intBitsToFloat(raw[i+6]);
            }
        }
        return data;
    }

    private void emit(float[] data, int from, int to, PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        for (int j=from;j<to;j+=STRIDE) {
            pose.pose().transformPosition(data[j],data[j+1],data[j+2],pos);
            pose.normal().transform(data[j+5],data[j+6],data[j+7],normal);
            int baked=Float.floatToRawIntBits(data[j+8]);
            int lit=baked==0 ? light : Math.max(light&65535,baked&65535) | (Math.max(light>>>16,baked>>>16)<<16);
            out.vertex(pos.x,pos.y,pos.z,1,1,1,1,data[j+3],data[j+4],overlay,lit,normal.x,normal.y,normal.z);
        }
    }

    void draw(AircraftCannonBlockEntity gun, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        if (fixed==null) return;
        float advance=gun.beltAdvance(partial);
        float quiver=gun.beltQuiver(partial);
        int first=(int)advance;
        // At most eleven visible slots. Four bits per slot including the empty sentinel.
        long sequence=0;
        for (int i=0;i<=path.open;i++) {
            CannonAmmo round=gun.beltRound(first+i);
            if (round==null) break;
            sequence|=(long)(round.ordinal()+1)<<(4*i);
        }
        if (sequence==0 && (gun.rounds()==0 || window.length==0)) return;
        if (!CannonBeltBuffer.draw(this,gun,buffers,stack,light,overlay,advance,quiver,sequence))
            write(stack,buffers.getBuffer(RenderType.cutout()),light,overlay,gun.rounds(),advance,quiver,sequence);
    }

    void write(PoseStack stack, VertexConsumer out, int light, int overlay, int rounds,
               float advance, float quiver, long sequence) {
        if (rounds>0) emit(window,0,window.length,stack.last(),out,light,overlay);
        for (int index=(int)advance;sequence!=0;index++,sequence>>>=4) {
            var band=bands[(int)(sequence&15)-1];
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
            emit(shell,0,16*FACE,pose,out,light,overlay);
            emit(band,0,band.length,pose,out,light,overlay);
            emit(shell,24*FACE,shell.length,pose,out,light,overlay);
            if (path.firstClip>=0) {
                stack.translate(path.x(.5f)/16,path.y(.5f)/16,0);
                stack.mulPose(Axis.ZP.rotation(angle-path.angle(.5f)));
                stack.translate(-path.x(.5f)/16,-path.y(.5f)/16,0);
            }
            emit(clips,0,clips.length,stack.last(),out,light,overlay);
            stack.popPose();
        }
    }
}
