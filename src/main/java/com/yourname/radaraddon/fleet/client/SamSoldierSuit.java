package com.yourname.radaraddon.fleet.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A fixed set of bone-local face lists, split once per resource reload by distance, role and lens light. */
public final class SamSoldierSuit {
    private static final int LODS=3, GROUPS=4;
    private final Map<String,List<float[]>[]> parts=new HashMap<>();
    final RenderType layer,visorLayer;

    private SamSoldierSuit(ResourceLocation skin,boolean visor) {
        layer=RenderType.entityCutoutNoCull(skin);
        visorLayer=visor?RenderType.entityTranslucent(skin):null;
    }

    @SuppressWarnings("unchecked")
    public static SamSoldierSuit load(ResourceManager resources,String id) {
        var model=new ResourceLocation("radaraddon","sam_models/"+id+".json");
        try (var reader=resources.openAsReader(model)) {
            var skin=SamModels.texture(id);
            if (resources.getResource(skin).isEmpty()) throw new IOException("Missing "+skin);
            boolean visor=id.equals("bionic_herder");
            var suit=new SamSoldierSuit(skin,visor);
            int count=0;
            for (var entry:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("groups")) {
                var group=entry.getAsJsonObject();
                String bone=group.get("bone").getAsString();
                int first=group.get("min").getAsInt(),last=group.get("max").getAsInt();
                if (first<0 || first>last || last>=LODS) throw new IOException("Bad detail level");
                int slot=(group.get("role").getAsBoolean()?2:0)+(group.get("lit").getAsBoolean()?1:0);
                var buckets=suit.parts.computeIfAbsent(bone,k->new List[LODS*GROUPS]);
                for (var value:group.getAsJsonArray("q")) {
                    var face=value.getAsJsonArray();
                    if (++count>4096 || face.size()!=32) throw new IOException("Bad suit face");
                    float[] q=new float[32];
                    for (int i=0;i<32;i++) if (!Float.isFinite(q[i]=face.get(i).getAsFloat()))
                        throw new IOException("Nonfinite suit vertex");
                    for (int lod=first;lod<=last;lod++) {
                        int at=lod*GROUPS+slot;
                        if (buckets[at]==null) buckets[at]=new ArrayList<>();
                        buckets[at].add(q);
                    }
                }
            }
            if (suit.parts.containsKey("head") || suit.parts.containsKey("nose")) throw new IOException("Suit replaces infantry face");
            if (!suit.parts.containsKey("hat") || !suit.parts.containsKey("body")
                    || suit.parts.containsKey("visor")!=visor || suit.parts.containsKey("respirator")!=visor)
                throw new IOException("Incomplete suit");
            return suit;
        } catch (RuntimeException|IOException ex) {
            RadarAddonMod.LOGGER.warn("Could not load infantry suit {}",model,ex);
            return null;
        }
    }

    void draw(String bone,boolean leaf,boolean specialist,boolean masked,int lod,PoseStack.Pose pose,VertexConsumer out,int light,int overlay) {
        drawPart(bone,specialist,lod,pose,out,light,overlay);
        if (!masked && visorLayer!=null && "hat".equals(bone)) drawPart("respirator",specialist,lod,pose,out,light,overlay);
        if (!leaf) return;
        if ("right_leg".equals(bone)) drawPart("right_shin",specialist,lod,pose,out,light,overlay);
        if ("left_leg".equals(bone)) drawPart("left_shin",specialist,lod,pose,out,light,overlay);
    }

    private void drawPart(String bone,boolean specialist,int lod,PoseStack.Pose pose,VertexConsumer out,int light,int overlay) {
        var buckets=parts.get(bone);
        if (buckets==null) return;
        for (int i=0;i<(specialist?4:2);i++) {
            var quads=buckets[lod*GROUPS+i];
            if (quads==null) continue;
            // Low block-light floor on glass and telltales only. Preserve sky light and damage tint.
            int packed=(i&1)==0 ? light : (light&0xffff0000)|Math.max(light&65535,10<<4);
            SamMeshVertices.draw(quads,pose,out,packed,overlay);
        }
    }
}
