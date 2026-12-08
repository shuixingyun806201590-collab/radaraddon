import com.yourname.radaraddon.world.ChunkFreePolicy;

public final class GroundSamplingCheck {
    static int checks;
    static void check(boolean value) { checks++; if(!value)throw new AssertionError("check "+checks); }
    public static void main(String[] args) {
        check(!ChunkFreePolicy.needsGroundSamples(3000,3000,0,320,false));
        check(!ChunkFreePolicy.needsGroundSamples(3000,3030,30,320,false));
        check(ChunkFreePolicy.needsGroundSamples(3000,3000,0,320,true));
        check(ChunkFreePolicy.needsGroundSamples(330,300,-30,320,false));
        check(ChunkFreePolicy.needsGroundSamples(300,340,40,320,false));
        check(ChunkFreePolicy.needsGroundSamples(1000,900,-30,320,false));
        check(!ChunkFreePolicy.needsGroundSamples(1000,950,-30,320,false));
        check(ChunkFreePolicy.needsGroundSamples(3000,3000,0,4096,false));
        check(ChunkFreePolicy.needsGroundSamples(Double.NaN,3000,0,320,false));
        check(ChunkFreePolicy.needsGroundSamples(3000,Double.POSITIVE_INFINITY,0,320,false));
        check(ChunkFreePolicy.needsGroundSamples(3000,3000,Double.NaN,320,false));
        // Every actual segment intersecting the world's vertical block range must retain sampling.
        for(int ceiling:new int[]{128,256,320,4096}) {
            for(int y=ceiling-64;y<=ceiling+64;y++) {
                for(int vy=-100;vy<=100;vy++) {
                    double next=y+vy;
                    boolean required=Math.min(y,next)<=ceiling;
                    check(!required||ChunkFreePolicy.needsGroundSamples(y,next,vy,ceiling,false));
                }
            }
        }
        System.out.println("GroundSamplingCheck PASS "+checks+"; airborne, descending, crossing, custom height, pending and nonfinite");
    }
}
