"""Exercise the real FarMesh atlas with NativeImage.upload replaced by a CPU mirror.
No game, OpenGL or timing guarantees. Checks strip bounds, frame-level atomicity and retry.
"""
import subprocess
import tempfile
from pathlib import Path

from run import PACKAGE, REPO, SCRATCH, SOURCES, STUBS

IMAGE = """
package com.mojang.blaze3d.platform;
import java.util.Arrays;
public class NativeImage {
    public static int largest, count;
    public static boolean fail;
    final int w;
    final int[] image, device;
    public NativeImage(int w){this.w=w;image=new int[w*w];device=new int[w*w];}
    public int getWidth(){return w;}
    public int getHeight(){return w;}
    public int getPixelRGBA(int x,int y){return image[y*w+x];}
    public void setPixelRGBA(int x,int y,int c){image[y*w+x]=c;}
    public void upload(int l,int x,int y,int sx,int sy,int a,int b,boolean u,boolean v,boolean z,boolean q){
        if(fail){fail=false;throw new IllegalStateException("probe failure");}
        if(l!=0||sx!=x||sy!=y||x<0||y<0||x+a>w||y+b>w||a<1||b<1||a*b*4>15552||b>36)
            throw new AssertionError("invalid subregion");
        largest=Math.max(largest,a*b*4);
        count++;
        for(int j=0;j<b;j++)System.arraycopy(image,(y+j)*w+x,device,(y+j)*w+x,a);
    }
    public void check(){if(!Arrays.equals(image,device))throw new AssertionError("CPU/GL mirror mismatch");}
}
"""
TEXTURE = """
package net.minecraft.client.renderer.texture;
import com.mojang.blaze3d.platform.NativeImage;
public class DynamicTexture {
    public static DynamicTexture[] pair=new DynamicTexture[2];
    public static int n;
    final NativeImage img;
    public DynamicTexture(int w,int h,boolean b){
        if(w!=h)throw new AssertionError();
        img=new NativeImage(w);
        pair[n++%2]=this;
    }
    public int getId(){return 1;}
    public NativeImage getPixels(){return img;}
    public void close(){}
    public void bind(){}
    public void setFilter(boolean a,boolean b){}
}
"""
PROBE = """
package com.yourname.radaraddon.dhground.client;
import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.dhground.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import java.util.*;

public class AtlasProbe {
    static void require(boolean condition) {if (!condition) throw new AssertionError();}
    public static void main(String[] args) {
        long[] stats = new long[18];
        int[] px = new int[2048];
        int written = 0;
        for(int mode=0;mode<8;mode++) {
            DhGroundConfig.slots=(mode&1)!=0;
            DhGroundConfig.batch=(mode&2)!=0;
            DhGroundConfig.upgrade=(mode&4)!=0;
            int tier=mode;
            int initial=DynamicTexture.n;
            DhGroundMeshColours.beginUploads(500000L);
            require(!DhGroundMeshColours.prepareOne(tier));
            require(DynamicTexture.n==initial+1 && !DhGroundMeshColours.ready(tier));
            DhGroundMeshColours.beginUploads(500000L);
            require(DhGroundMeshColours.prepareOne(tier));
            require(DynamicTexture.n==initial+2 && DhGroundMeshColours.ready(tier));
            // Include bit 31 in both dimensions, and diagonal neighbours in non-linear slot order.
            for(int i=0;i<1100;) {
                DhGroundMeshColours.beginUploads(i==0 ? 0 : 800000L);
                int start=i;
                while(i<1100 && DhGroundMeshColours.canPut()) {
                    int at=(i*33)&1023;
                    DhGroundTile t=new DhGroundTile(tier,(at&31)-17,(at>>5)-16,(short)63,(short)-64,new short[100],new short[64]);
                    for(int j=0;j<px.length;j++)px[j]=i*2048+j+1;
                    DhGroundMeshColours.put(t,px,true,k->true);
                    require(Arrays.equals(px,DhGroundMeshColours.read(t)));
                    i++;written++;
                }
                if(start==0 && DhGroundConfig.batch){
                    NativeImage.fail=true;
                    try {DhGroundMeshColours.flush(); throw new AssertionError();}
                    catch(IllegalStateException expected){require(DhGroundMeshColours.dirty());}
                }
                DhGroundMeshColours.flush();
                DhGroundMeshColours.uploadStats(stats);
                require(!DhGroundMeshColours.dirty() && DhGroundMeshColours.flush()==0);
                require(stats[12]>=2 && stats[12]<=8 && stats[13]==i-start && stats[13]<=stats[12]);
                require(stats[11]<=15552 && stats[5]>0 && stats[4]>=2);
                if(i==1100 || (i&63)<8)
                    for(DynamicTexture tex:DynamicTexture.pair)tex.getPixels().check();
            }
            DhGroundMeshColours.clear();
            require(!DhGroundMeshColours.dirty());
        }
        require(NativeImage.largest==15552);
        System.out.println("PASS atlas modes=8 tiles="+written+" calls="+NativeImage.count+" maxBytes="+NativeImage.largest);
    }
}
"""


def main():
    stubs = dict(STUBS)
    stubs["com/mojang/blaze3d/platform/NativeImage.java"] = IMAGE
    stubs["net/minecraft/client/renderer/texture/DynamicTexture.java"] = TEXTURE
    cfg = PACKAGE + "DhGroundConfig.java"
    stubs[cfg] = stubs[cfg].split("    public static boolean meshVisualUpgrade")[0] + """
    public static boolean slots, batch, upgrade;
    public static boolean meshVisualUpgrade(){return upgrade;}
    public static boolean meshArt(){return art;}
    public static boolean meshTextureSlots(){return slots;}
    public static boolean meshBatchUpload(){return batch;}
}
"""
    stubs[PACKAGE + "client/AtlasProbe.java"] = PROBE
    with tempfile.TemporaryDirectory(prefix="colour-probe-") as tmp:
        root = Path(tmp)
        files = [REPO / "src/main/java" / n for n in SOURCES + [SCRATCH, PACKAGE + "DhGroundWater.java",
                                                               PACKAGE + "DhGroundFineSurface.java"]]
        for name, body in stubs.items():
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf8")
            files.append(path)
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", root, *files], check=True)
        subprocess.run(["java", "-XX:ActiveProcessorCount=2", "-Xmx160m", "-cp", root,
                        "com.yourname.radaraddon.dhground.client.AtlasProbe"], check=True)


if __name__ == "__main__":
    main()
