package com.yourname.radaraddon.campaign;

import com.google.gson.*;
import com.mojang.brigadier.StringReader;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import java.io.Reader;
import java.util.*;

/** Vanilla block templates shared with the actual 3D preview; no new block/item registrations. */
final class CampaignVillageTemplate {
    final int width,height,depth;final int[] entrance;final int[][] columnTop;final List<int[]> blocks;final List<BlockState> palette;
    CampaignVillageTemplate(int[] size,int[] entrance,int[][] top,List<int[]> blocks,List<BlockState> palette) {
        width=size[0];height=size[1];depth=size[2];this.entrance=entrance;columnTop=top;this.blocks=blocks;this.palette=palette;
    }
    CampaignVillageTemplate(ServerLevel l,String id) throws Exception {
        blocks=new ArrayList<>();palette=new ArrayList<>();
        try(Reader reader=l.getServer().getResourceManager().openAsReader(new ResourceLocation("radaraddon","campaign_structures/"+id+".json"))){
            JsonObject j=JsonParser.parseReader(reader).getAsJsonObject();if(j.get("schema").getAsInt()!=1)throw new IllegalArgumentException("template schema");
            JsonArray size=j.getAsJsonArray("size");width=size.get(0).getAsInt();height=size.get(1).getAsInt();depth=size.get(2).getAsInt();if(width<1||depth<1||height<1||width>45||depth>45||height>24)throw new IllegalArgumentException("template bounds");columnTop=new int[width][depth];
            JsonArray e=j.getAsJsonArray("entrance");entrance=new int[]{e.get(0).getAsInt(),e.get(1).getAsInt(),e.get(2).getAsInt()};
            for(JsonElement p:j.getAsJsonArray("palette")){String value=p.getAsString();if(!value.startsWith("minecraft:"))throw new IllegalArgumentException("non-vanilla palette");BlockState state=BlockStateParser.parseForBlock(l.holderLookup(Registries.BLOCK),new StringReader(value),false).blockState();if(state.hasBlockEntity())throw new IllegalArgumentException("block entity in scenery");palette.add(state);}
            for(JsonElement raw:j.getAsJsonArray("blocks")){JsonArray a=raw.getAsJsonArray();int[] b={a.get(0).getAsInt(),a.get(1).getAsInt(),a.get(2).getAsInt(),a.get(3).getAsInt()};if(b[0]<0||b[0]>=width||b[1]<0||b[1]>=height||b[2]<0||b[2]>=depth||b[3]<0||b[3]>=palette.size())throw new IllegalArgumentException("template coordinate");blocks.add(b);columnTop[b[0]][b[2]]=Math.max(columnTop[b[0]][b[2]],b[1]);}
        }
    }
    /** Only roofs/walls need full-height clearance; the open yard needs three walkable blocks, not the tower's whole height. */
    int clearance(int x,int z){return x<0||z<0||x>=width||z>=depth?3:Math.max(3,columnTop[x][z]+1);}
}
