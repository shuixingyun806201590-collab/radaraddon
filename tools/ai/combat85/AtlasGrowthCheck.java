package com.yourname.radaraddon.dhground.client;

/** Simulates growth by a few cells every frame. Reports array bytes allocated
 * from the actual atlas, plus the original exact-size policy for the same input. */
public final class AtlasGrowthCheck {
    public static void main(String[] args) throws Exception {
        var atlas=new DhGroundDhCoverageAtlas();
        int[] input=new int[3*16384];
        for(int i=0;i<16384;i++){input[3*i]=i*16;input[3*i+2]=16;}
        long before=0,after=0;
        var a=atlas.getClass().getDeclaredField("previous");
        var b=atlas.getClass().getDeclaredField("input");
        a.setAccessible(true);
        b.setAccessible(true);
        long[][] prev={null,null};
        int[] pixels=null, remembered=null;
        for(int i=1;i<=512;i++){
            int count=32*i;
            if(!atlas.update(input,count,16384,count) || atlas.owners(count-1,0)!=1 ||
                    atlas.owners(count,0)!=0)throw new AssertionError("coverage");
            long[] packed=(long[])a.get(atlas);
            int[] stored=(int[])b.get(atlas);
            int values=atlas.width()*atlas.height()*4;
            if(stored.length<3*count||packed.length<count||atlas.pixels().length<values)throw new AssertionError();
            before+=8L*count+12L*count+4L*values;
            if(packed!=prev[i&1])after+=8L*packed.length;
            if(stored!=remembered)after+=4L*stored.length;
            if(pixels!=atlas.pixels())after+=4L*atlas.pixels().length;
            prev[i&1]=packed;remembered=stored;pixels=atlas.pixels();
        }
        if(after*8>=before)throw new AssertionError();
        System.out.printf("PASS 512 growth steps, array bytes %d -> %d%n",before,after);
    }
}
