package com.yourname.radaraddon.client.screen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Worker-only geometry for the same OKB projection. Never request chunks or parse a player's world. */
final class TechBlueprintAssembly {
    private TechBlueprintAssembly() {}

    static TechProjection vehicle(String key) throws IOException {
        String path = switch (key) {
            case "truck","ifv8","n54","n90m","z90m","n1000" -> "ground_blueprints/"+key;
            case "rseji","rseji-tv","rseji-kh38" -> "ai_schematics/default-rseji";
            case "rseji-AGM","rseji-aa","rseji-rk" -> "ai_schematics/default-"+key;
            case "ch53" -> "ai_schematics/default-ch53-lift";
            case "il76" -> "ai_schematics/default-para-transport";
            case "fighter" -> "ai_schematics/default-noxes-FOX3";
            case "attack" -> "ai_schematics/default-jh17";
            default -> null;
        };
        if (path==null) return null;
        try (var in=TechBlueprintAssembly.class.getResourceAsStream("/data/radaraddon/"+path+".nbt")) {
            if (in==null) throw new IOException("Missing "+path);
            var root=NbtIo.readCompressed(in);
            TechProjection p=new TechProjection();
            if (root.contains("schematicsContent")) {
                var body=root.getCompound("schematicsContent");
                var palette=body.getCompound("offset_palette");
                var blocks=body.getCompound("block_data");
                Set<BlockPos> hull=new HashSet<>();
                for (String k:blocks.getAllKeys()) {
                    if (!blocks.contains(k,Tag.TAG_COMPOUND)) continue;
                    var cell=blocks.getCompound(k);
                    BlockPos pos=BlockPos.of(cell.getLong("pos"));
                    var state=palette.getCompound(Integer.toString(cell.getInt("paletteId")));
                    if (blocks.size()>900) hull.add(pos);
                    else block(p,pos,state);
                }
                if (!hull.isEmpty()) mergeHull(p,hull);
            } else {
                var blocks=root.getList("blocks",Tag.TAG_COMPOUND);
                var palette=root.getList("palette",Tag.TAG_COMPOUND);
                Set<BlockPos> hull=new HashSet<>();
                for (int i=0;i<blocks.size();i++) {
                    var cell=blocks.getCompound(i);
                    var xyz=cell.getList("pos",Tag.TAG_INT);
                    BlockPos pos=new BlockPos(xyz.getInt(0),xyz.getInt(1),xyz.getInt(2));
                    var state=palette.getCompound(cell.getInt("state"));
                    if (blocks.size()>900 && !state.getString("Name").equals("minecraft:air")) hull.add(pos);
                    else block(p,pos,state);
                }
                if (!hull.isEmpty()) mergeHull(p,hull);
            }
            if (p.faces()==0) throw new IOException("No blocks in "+path);
            return p;
        }
    }

    // The transport has over 3,000 cells. Merge adjoining runs without changing their footprint.
    private static void mergeHull(TechProjection p,Set<BlockPos> cells) {
        var ordered=new java.util.ArrayList<>(cells);
        ordered.sort(BlockPos::compareTo);
        for (BlockPos start:ordered) {
            if (!cells.contains(start)) continue;
            int dx=1,dz=1,dy=1;
            while (cells.contains(start.east(dx))) dx++;
            rows:while (true) {
                for(int i=0;i<dx;i++) if(!cells.contains(start.offset(i,0,dz))) break rows;
                dz++;
            }
            levels:while(true) {
                for(int i=0;i<dx;i++) for(int k=0;k<dz;k++)
                    if(!cells.contains(start.offset(i,dy,k))) break levels;
                dy++;
            }
            for(int i=0;i<dx;i++) for(int j=0;j<dy;j++) for(int k=0;k<dz;k++) cells.remove(start.offset(i,j,k));
            int x=start.getX()*16,y=start.getY()*16,z=start.getZ()*16;
            p.box(x,y,z,x+16*dx,y+16*dy,z+16*dz);
        }
    }

    private static void block(TechProjection p,BlockPos pos,CompoundTag state) {
        String name=state.getString("Name");
        if (name.isBlank()||name.equals("minecraft:air")) return;
        var props=state.getCompound("Properties");
        int x=pos.getX()*16,y=pos.getY()*16,z=pos.getZ()*16;
        String type=props.getString("type");
        if (name.endsWith("_slab") && ("top".equals(type)||"bottom".equals(type))) {
            y+="top".equals(type)?8:0;
            p.box(x,y,z,x+16,y+8,z+16);
        } else if (name.endsWith(":copycat_layer") && props.getString("layers").matches("[1-8]")) {
            int size=2*Integer.parseInt(props.getString("layers"));
            String dir=props.getString("facing");
            p.box(x+("west".equals(dir)?16-size:0),y+("down".equals(dir)?16-size:0),z+("north".equals(dir)?16-size:0),
                    x+("east".equals(dir)?size:16),y+("up".equals(dir)?size:16),z+("south".equals(dir)?size:16));
        } else if (name.endsWith(":copycat_board")) {
            if ("true".equals(props.getString("up"))) p.box(x,y+15,z,x+16,y+16,z+16);
            if ("true".equals(props.getString("down"))) p.box(x,y,z,x+16,y+1,z+16);
            if ("true".equals(props.getString("west"))) p.box(x,y,z,x+1,y+16,z+16);
            if ("true".equals(props.getString("east"))) p.box(x+15,y,z,x+16,y+16,z+16);
            if ("true".equals(props.getString("north"))) p.box(x,y,z,x+16,y+16,z+1);
            if ("true".equals(props.getString("south"))) p.box(x,y,z+15,x+16,y+16,z+16);
        } else p.box(x,y,z,x+16,y+16,z+16);
    }

    // The terminal supplies two corners, not a block scan. A labelled layout drawing uses the real
    // footprint, clearance and representative vehicle or equipment, never inferred world contents.
    static TechProjection site(int type,int x,int z,int y,TechProjection equipment) throws IOException {
        var p=new TechProjection();
        float w=x*16f,d=z*16f,h=y*16f;
        p.box(0,0,0,w,2,d);
        if (type==0 || type==4) {
            for (float side:new float[]{3,d-5}) {
                p.box(2,2,side,w-2,3,side+2);
                for (int i=0;i<=6;i++) {
                    float a=5+(w-10)*i/6;
                    p.box(a-1,2,side,a+1,6,side+2);
                    p.box(a-2,6,side-1,a+2,8,side+3);
                }
            }
            if (type==0) {
                float r=Math.min(w,d)*.34f;
                for (int step=0;step<48;step++) {
                    double a=step*Math.PI/24;
                    float u=w/2+(float)Math.cos(a)*r,v=d/2+(float)Math.sin(a)*r;
                    p.box(u-3,2,v-3,u+3,3,v+3);
                }
                for(float a:new float[]{-.5f,.5f}) p.box(w/2+a*r-3,2,d/2-r*.68f,w/2+a*r+3,3,d/2+r*.68f);
                p.box(w/2-r*.5f,2,d/2-3,w/2+r*.5f,3,d/2+3);
            } else for (int i=0;i<9;i++) p.box(w*i/9,2,d/2-1,w*(i+.55f)/9,3,d/2+1);
            p.place(vehicle(type==0?"rseji":"attack"),w/2,3,d/2,w*.84f,h-5,d*.79f);
        } else if(type==1) {
            // Two open pallet racks, three bays and a service aisle.
            for (float a:new float[]{w*.08f,w*.66f}) {
                for(int i=0;i<4;i++) for(float b:new float[]{a,a+.25f*w})
                    p.box(b,2,d*(.06f+i*.29f),b+2,h*.8f,d*(.06f+i*.29f)+2);
                for(int j=0;j<3;j++) p.box(a,3+j*h*.38f,d*.06f,a+.26f*w,5+j*h*.38f,d*.94f);
                p.place(equipment,a+.13f*w,5,d*.22f,.25f*w,.36f*h,.27f*d);
                for (int i=1;i<3;i++) for (int j=0;j<2;j++) {
                    float b=d*(.08f+i*.29f),c=5+j*h*.38f;
                    p.box(a+3,c,b,a+w*.24f,c+h*.27f,b+d*.24f);
                    for(int k:new int[]{1,3}) p.box(a+2,c,b+d*.06f*k,a+w*.24f+1,c+h*.27f+1,b+d*(.06f*k+.018f));
                }
            }
        } else if(type==2) {
            for(float a:new float[]{.12f*w,.88f*w}) {
                for(float b:new float[]{.12f*d,.86f*d}) p.box(a-3,2,b-3,a+3,h*.86f,b+3);
                p.box(a-4,h*.86f,d*.08f,a+4,h*.92f,d*.92f);
            }
            p.box(w*.08f,h*.92f,d*.6f,w*.92f,h,d*.66f);
            p.box(w*.44f,h*.8f,d*.57f,w*.56f,h*.98f,d*.68f);
            p.box(w*.495f,h*.54f,d*.62f,w*.505f,h*.8f,d*.63f);
            for(float b:new float[]{d*.32f,d*.64f}) p.box(.14f*w,2,b,w*.86f,8,b+6);
            p.place(vehicle("truck"),w/2,8,d/2,.72f*w,h*.56f,d*.55f);
        } else {
            for(int i=0;i<3;i++) for(int j=0;j<2;j++) {
                float a=w*(.08f+i*.3f),b=d*(.07f+j*.55f);
                for(float u:new float[]{a,a+w*.19f}) for(float v:new float[]{b,b+d*.28f})
                    p.box(u,2,v,u+2,h*.58f,v+2);
                for(float c:new float[]{h*.1f,h*.4f}) {
                    p.box(a,c,b,a+.19f*w,c+4,b+.28f*d);
                    p.box(a,c+4,b,a+.19f*w,c+7,b+.07f*d);
                }
            }
            p.place(equipment,w*.18f,2,d/2,w*.18f,h*.6f,d*.19f);
        }
        return p;
    }
}
