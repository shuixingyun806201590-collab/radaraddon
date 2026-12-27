package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.gps.GpsTileData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/** Main-thread mutable tile. Every LOD retains height and observation provenance; IO receives snapshots only. */
public final class WorldMapTile {
    public final int lod,rx,rz;
    public final int[] argb=new int[WorldMapCoords.PIXELS];
    public final short[] height=new short[WorldMapCoords.PIXELS];
    public final byte[] quality=new byte[WorldMapCoords.PIXELS];
    private final long[] chunkMask=new long[4];
    private boolean gpuDirty=true,diskDirty;
    private long flushRevision;
    private int pendingFlushes;
    // Coalesce edits in progress, but checkpoint a continuously changing tile every four passes.
    boolean checkpointDue(){
        boolean due=(pendingFlushes!=0 && revision==flushRevision)||pendingFlushes>=3;
        flushRevision=revision;
        pendingFlushes=Math.min(3,pendingFlushes+1);
        return due;
    }
    private int knownPixels;
    private long lastUseMs,revision;
    @Nullable private NativeImage image;
    @Nullable private DynamicTexture texture;
    @Nullable private ResourceLocation texId;

    WorldMapTile(int lod,int rx,int rz){
        if(!GpsTileData.coordinates(lod,rx,rz))throw new IllegalArgumentException("GPS tile coordinates");
        this.lod=lod;this.rx=rx;this.rz=rz;
        Arrays.fill(argb,GpsTileData.BLANK);Arrays.fill(height,GpsTileData.UNKNOWN_HEIGHT);touch();
    }
    public static WorldMapTile fromData(GpsTileData data){WorldMapTile tile=new WorldMapTile(data.lod(),data.rx(),data.rz());tile.applyLoaded(data);return tile;}
    long[] diskMask(){return chunkMask;} // borrowed only for the synchronous copy in WorldMapDisk
    public GpsTileData snapshot(){return new GpsTileData(lod,rx,rz,argb,height,quality,chunkMask);}
    public long key(){return WorldMapCoords.key(lod,rx,rz);}
    public void touch(){lastUseMs=System.currentTimeMillis();}
    public long lastUseMs(){return lastUseMs;}
    public long revision(){return revision;}
    public boolean isDiskDirty(){return diskDirty;}
    public void markDiskDirty(){diskDirty=true;gpuDirty=true;revision++;}
    public void clearDiskDirty(){diskDirty=false;pendingFlushes=0;}
    public void markGpuDirty(){gpuDirty=true;}
    public boolean chunkFilled(int x,int z){int i=(z<<4)|x;return (chunkMask[i>>6]&(1L<<(i&63)))!=0;}
    public void markChunkFilled(int x,int z){int i=(z<<4)|x;long bit=1L<<(i&63);if((chunkMask[i>>6]&bit)==0){chunkMask[i>>6]|=bit;diskDirty=true;revision++;}}
    long[] chunkMask(){return chunkMask;}
    void setChunkMask(long[] mask){System.arraycopy(mask,0,chunkMask,0,4);}
    public int pixel(int x,int z){return argb[z*256+x];}
    public int qualityAt(int x,int z){return quality[z*256+x];}
    public void setPixel(int x,int z,int color,int y){setSample(z*256+x,color,y,GpsTileData.OBSERVED);}
    public void setArgb(int i,int color){setReduced(i,color,height[i],GpsTileData.blank(color)?0:Math.max(1,quality[i]));}

    /** A lower quality estimate can never replace an observed building or updated terrain. */
    public boolean setSample(int i,int color,int y,int source){
        if(source<quality[i])return false;
        return setReduced(i,color,y,source);
    }
    /** Used by a parent LOD reducer; its quality describes all contributors, not a new observation. */
    public boolean setReduced(int i,int color,int y,int source){
        if(source<0||source>GpsTileData.OBSERVED)throw new IllegalArgumentException("GPS source quality");
        if(GpsTileData.blank(color))source=0;
        short elevation=source==0||y==GpsTileData.UNKNOWN_HEIGHT?GpsTileData.UNKNOWN_HEIGHT:(short)Math.max(Short.MIN_VALUE+1,Math.min(Short.MAX_VALUE,y));
        if(source==0)color=GpsTileData.BLANK;
        if(argb[i]==color&&height[i]==elevation&&quality[i]==source)return false;
        if(quality[i]==0&&source>0)knownPixels++;else if(quality[i]>0&&source==0)knownPixels--;
        argb[i]=color;height[i]=elevation;quality[i]=(byte)source;gpuDirty=true;diskDirty=true;revision++;return true;
    }

    /** Late disk results cannot replace current equal-quality samples. Loading alone never dirties the disk. */
    public void applyLoaded(GpsTileData data){
        if(data.lod()!=lod||data.rx()!=rx||data.rz()!=rz)throw new IllegalArgumentException("GPS tile key mismatch");
        boolean changed=false;
        for(int i=0;i<argb.length;i++)if(data.quality()[i]>quality[i]){
            if(quality[i]==0)knownPixels++;argb[i]=data.colors()[i];height[i]=data.heights()[i];quality[i]=data.quality()[i];changed=true;
        }
        for(int i=0;i<4;i++){long n=chunkMask[i]|data.chunkMask()[i];if(n!=chunkMask[i]){chunkMask[i]=n;changed=true;}}
        if(changed){gpuDirty=true;revision++;}
    }
    public boolean hasContent(){return knownPixels>0;}
    void markHasContent(){knownPixels=0;for(int i=0;i<argb.length;i++)if(!GpsTileData.blank(argb[i])){if(quality[i]==0)quality[i]=GpsTileData.LEGACY;knownPixels++;}gpuDirty=true;revision++;}

    private static int uploadsInWindow;
    public static void beginFrame(){uploadsInWindow=0;}
    static boolean uploadAllowed(){return uploadsInWindow++<2;}

    @Nullable ResourceLocation residentTexture(){return texId;}
    @Nullable public ResourceLocation ensureGpu(){
        touch();if(gpuDirty&&!uploadAllowed())return texture==null?null:texId;
        if(texture==null){
            image=new NativeImage(NativeImage.Format.RGBA,256,256,false);texture=new DynamicTexture(image);
            texId=new ResourceLocation("radaraddon","worldmap/l"+lod+"/"+(rx<0?"n":"p")+Math.abs(rx)+"_"+(rz<0?"n":"p")+Math.abs(rz));
            Minecraft.getInstance().getTextureManager().register(texId,texture);gpuDirty=true;
        }
        if(gpuDirty){upload();gpuDirty=false;}return texId;
    }
    /** Relief is derived from immutable base colour on every upload, never multiplied back into stored pixels. */
    public int displayColor(int i){
        if(quality[i]==0||GpsTileData.blank(argb[i]))return 0;
        int color=argb[i],y=height[i];if(y==GpsTileData.UNKNOWN_HEIGHT)return color;
        int x=i&255,z=i>>>8;
        int north=z>0&&quality[i-256]>0&&height[i-256]!=GpsTileData.UNKNOWN_HEIGHT?height[i-256]:y;
        int west=x>0&&quality[i-1]>0&&height[i-1]!=GpsTileData.UNKNOWN_HEIGHT?height[i-1]:y;
        double slope=((y-north)*.075+(y-west)*.035)/(1<<lod);
        double factor=Math.max(.67,Math.min(1.12,.96+slope));
        int r=Math.min(255,(int)(((color>>>16)&255)*factor)),g=Math.min(255,(int)(((color>>>8)&255)*factor)),b=Math.min(255,(int)((color&255)*factor));
        return 0xff000000|(r<<16)|(g<<8)|b;
    }
    private void upload(){
        if(image==null)return;
        for(int i=0;i<argb.length;i++){int color=displayColor(i);image.setPixelRGBA(i&255,i>>>8,(color&0xff00ff00)|((color>>>16)&255)|((color&255)<<16));}
        com.yourname.radaraddon.client.ShaderPipelineCompat.aroundTextureUpload(texture::upload);
    }
    public void closeGpu(){if(texId!=null){Minecraft.getInstance().getTextureManager().release(texId);texId=null;}texture=null;image=null;gpuDirty=true;}
}
