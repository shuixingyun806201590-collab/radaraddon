package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Compile with TechProjection and Gson. Run from repo root with a scratch output directory. */
public final class HallBlueprintChecks {
    private static final Path ASSETS = Path.of("src/main/resources/assets/radaraddon");

    public static void main(String[] args) throws Exception {
        Path out = Files.createDirectories(Path.of(args[0]));
        for (String node : new String[]{"ind_build", "ind_tools", "ind_freight", "ind_control"}) {
            TechProjection p = industry(node).draw();
            BufferedImage picture = render(out, node, p);
            if (args.length > 1 && args[1].equals("--export")) {
                Path dir = Files.createDirectories(ASSETS.resolve("textures/gui/tech_blueprints"));
                ImageIO.write(picture, "png", dir.resolve(node+".png").toFile());
            } else {
                BufferedImage bundled = ImageIO.read(ASSETS.resolve("textures/gui/tech_blueprints/"+node+".png").toFile());
                if (!Arrays.equals(p.pixels, bundled.getRGB(0,0,1024,640,null,0,1024))) throw new AssertionError(node);
            }
        }
        for (String name : new String[]{"he_zha_dan_", "xun_hang_he_dao_dan_"}) {
            var standard = model("custom/"+name).draw();
            var nuclear = model("custom/"+name).draw(true);
            render(out,name,nuclear);
            if (nuclear.w[2]*standard.h[2] <= standard.w[2]*nuclear.h[2])
                throw new AssertionError("Nuclear fit "+name);
            // Both engineering views must be identical. The amber emblem has its own unused tile.
            for (int i=0; i<256*TechProjection.WIDTH; i++) {
                if (standard.pixels[i]!=nuclear.pixels[i]) throw new AssertionError("View 01/02 "+name);
            }
            int fill=0, edge=0;
            for (int i=0; i<nuclear.pixels.length; i++) {
                int x=i%TechProjection.WIDTH, y=i/TechProjection.WIDTH;
                int ink=nuclear.pixels[i];
                if ((ink & 0xffffff)!=0xe8b84a) continue;
                if (x<768 || y<256 || standard.pixels[i]!=0) throw new AssertionError("Emblem overlap");
                if ((ink>>>24)<128) fill++; else edge++;
            }
            if (fill<100 || edge<100) throw new AssertionError("Missing trefoil fill or outline");
        }
        var pbk = model("custom/pbk500").draw();
        if (pbk.faces() != 6*202 || Math.abs(pbk.length-47.99f) > .001) throw new AssertionError("PBK-500 dimensions");
        render(out,"pbk500",pbk);
        render(out,"frame",TechProjection.frame().draw());
        TechProjection union = new TechProjection();
        union.box(-5,-1,-1,5,1,1);
        union.box(-2,-1,-1,2,1,1);
        union.draw();
        for (int y=10; y<245; y++) for (int x=778; x<1013; x++) {
            int ink = union.pixels[x+y*1024];
            if (ink != 0xff229565 && ink != 0xff08291d) throw new AssertionError("Boolean union");
        }
        System.out.println("Hall blueprint checks passed");
    }

    private static BufferedImage render(Path out, String name, TechProjection p) throws Exception {
        BufferedImage img = new BufferedImage(1024,640,BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0,0,1024,640,p.pixels,0,1024);
        ImageIO.write(img,"png",out.resolve(name+".png").toFile());
        for (int view=0; view<3; view++) {
            int lines = 0;
            for (int y=0; y<p.h[view]; y++) for (int x=0; x<p.w[view]; x++) {
                int color = p.pixels[p.u[view]+x+(p.v[view]+y)*1024];
                if (((color>>8)&255)>120) lines++;
            }
            if (lines < 50) throw new AssertionError(name+" / view "+view);
        }
        System.out.printf("%s: %d faces, %.1f × %.1f × %.1f u%n", name,p.faces(),p.length,p.span,p.height);
        return img;
    }

    // Hand-drafted industrial designs. The same projection pass generates the bundled atlases.
    private static TechProjection industry(String id) {
        TechProjection p = new TechProjection();
        switch (id) {
            case "ind_build" -> {
                // Pallet, two braced storage crates, corner straps and hasps.
                for (int z=0; z<=18; z+=9) p.box(0,0,z,48,2,z+2);
                for (int x=0; x<48; x+=4) p.box(x,2,0,x+3.8f,3,20);
                for (int x : new int[]{1,25}) {
                    p.box(x,3,1,x+22,17,19);
                    for (int i=0; i<6; i++) p.box(x,17,1+i*3,x+22,18,3.6f+i*3);
                    for (int i : new int[]{x+2,x+18}) p.box(i,3,.5f,i+2,18.6f,19.5f);
                    p.box(x,12,.3f,x+22,13,19.7f);
                    p.box(x+9,10,19,x+13,14,20);
                    p.box(x+10,11,20,x+12,12,21);
                }
            }
            case "ind_tools" -> {
                // A milling table with workpiece, spindle and guided head.
                p.box(0,0,0,44,2,19);
                p.box(2,2,2,42,4,17);
                for (int i : new int[]{3, 13}) p.box(4,4,i,41,6,i+3);
                p.box(12,6,1,39,8,18);
                for (int i=2; i<18; i+=3) p.box(12,8,i,39,9,i+2);
                p.box(18,9,6,30,12,13);
                p.box(3,4,5,11,27,14);
                p.box(2,24,4,29,28,15);
                p.box(20,18,5,28,30,14);
                p.box(21,15,6,27,18,13);
                p.box(23,12.5f,8,25,15,11);
                for (int x=4; x<18; x+=2) p.box(x,28,6,x+1,28.7f,13);
                p.box(2,9,14,11,19,16);
                for (int x=3; x<11; x+=3) p.box(x,11,16,x+1.5f,14,17);
            }
            case "ind_freight" -> {
                // Twin rails, ties and a loaded industrial bogie.
                for (int x=0; x<56; x+=5) p.box(x,0,0,x+2,1,22);
                for (int z : new int[]{4,16}) {
                    p.box(0,1,z,57,2,z+2);
                    p.box(0,2,z+.5f,57,3,z+1.5f);
                    for (int x : new int[]{12,18,34,40}) {
                        p.box(x-2,3,z-1,x+2,8,z+3);
                        p.box(x-1,4,z-2,x+1,6,z+4);
                    }
                }
                p.box(7,8,2,45,10,20);
                for (int z : new int[]{2,18}) p.box(8,10,z,44,19,z+2);
                for (int x : new int[]{8,42}) p.box(x,10,3,x+2,19,19);
                for (int x=9; x<44; x+=5) p.box(x,10,1,x+1.5f,19.5f,21);
                for (int x=12; x<41; x+=5) p.box(x,10,5,x+4,17,17);
                p.box(4,8,10,48,9,12);
            }
            case "ind_control" -> {
                // Control cabinet, indicator lamps, input strips and a relay rack.
                p.box(0,0,0,44,2,18);
                p.box(2,2,2,19,21,15);
                p.box(2,21,1,19,22,16);
                p.box(4,11,15,17,19,16);
                p.box(5,12,16,16,18,17);
                for (int x=4; x<18; x+=3) {
                    p.box(x,7,15,x+2,9,16);
                    p.box(x,4,15,x+2,6,16);
                    p.box(x,22,6,x+1,24,8);
                }
                p.box(23,2,1,42,4,17);
                p.box(24,4,2,41,17,5);
                for (int x=24; x<41; x+=3) {
                    p.box(x,5,5,x+2,16,13);
                    p.box(x,13,13,x+2,15,14);
                    p.box(x,5,13,x+2,8,15);
                    p.box(x,16,6,x+2,17,11);
                }
                for (int y=5; y<16; y+=3) p.box(18,y,3,25,y+1,5);
            }
            default -> throw new IllegalArgumentException(id);
        }
        return p;
    }

    static TechProjection model(String path) throws Exception {
        var source = JsonParser.parseString(Files.readString(ASSETS.resolve("models/"+path+".json"))).getAsJsonObject();
        TechProjection p = new TechProjection();
        for (var raw : source.getAsJsonArray("elements")) {
            JsonObject e = raw.getAsJsonObject();
            float[][] corners = new float[8][3];
            for (int i=0; i<8; i++) {
                float[] point = corners[i];
                for (int k=0; k<3; k++) point[k]=e.getAsJsonArray((i & 1<<k)==0?"from":"to").get(k).getAsFloat();
                if (!e.has("rotation")) continue;
                var rot = e.getAsJsonObject("rotation");
                int a="xyz".indexOf(rot.get("axis").getAsString()), b=(a+1)%3, c=(a+2)%3;
                var o=rot.getAsJsonArray("origin");
                float ox=o.get(b).getAsFloat(), oy=o.get(c).getAsFloat();
                float x=point[b]-ox, y=point[c]-oy;
                double r=Math.toRadians(rot.get("angle").getAsDouble());
                point[b]=ox+(float)(x*Math.cos(r)-y*Math.sin(r));
                point[c]=oy+(float)(x*Math.sin(r)+y*Math.cos(r));
            }
            for (int[] face : new int[][]{{0,2,3,1},{4,5,7,6},{0,1,5,4},{2,6,7,3},{0,4,6,2},{1,3,7,5}}) {
                float[] quad = new float[12];
                for (int i=0; i<4; i++) System.arraycopy(corners[face[i]],0,quad,i*3,3);
                p.quad(quad);
            }
        }
        return p;
    }
}
