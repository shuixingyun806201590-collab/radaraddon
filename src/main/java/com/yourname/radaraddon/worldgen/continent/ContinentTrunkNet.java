package com.yourname.radaraddon.worldgen.continent;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Frozen, world-local alignment. Buckets include the shoulder, so a column reads exactly one bucket. */
public final class ContinentTrunkNet {
    static final int CUT_RADIUS = 50; // 7m half carriageway + a 21m cut at 1:2.
    private static final int SHIFT = 6, PAD = CUT_RADIUS;
    public static final ContinentTrunkNet EMPTY = new ContinentTrunkNet(List.of());
    private final List<TrunkSegment> lines;
    private final List<TrunkBridgeSpan> bridges;
    private final int left, north, width, height;
    private final int[] start, refs;

    ContinentTrunkNet(List<TrunkSegment> segments) {
        lines = List.copyOf(segments);
        var spans = new ArrayList<TrunkBridgeSpan>();
        int x0=0,z0=0,x1=0,z1=0;
        if (!lines.isEmpty()) {
            x0=x1=lines.get(0).x0();
            z0=z1=lines.get(0).z0();
        }
        for (TrunkSegment s : lines) {
            x0=Math.min(x0,Math.min(s.x0(),s.x1()));
            z0=Math.min(z0,Math.min(s.z0(),s.z1()));
            x1=Math.max(x1,Math.max(s.x0(),s.x1()));
            z1=Math.max(z1,Math.max(s.z0(),s.z1()));
            if (s.span()!=null) spans.add(s.span());
        }
        if (spans.size()>8192) throw new IllegalArgumentException("bridge count");
        bridges=List.copyOf(spans);
        left=(x0-PAD)>>SHIFT;
        north=(z0-PAD)>>SHIFT;
        width=((x1+PAD)>>SHIFT)-left+1;
        height=((z1+PAD)>>SHIFT)-north+1;
        if ((long)width*height>8_000_000) throw new IllegalArgumentException("trunk bounds");
        start = new int[width*height+1];
        index(null);
        long count=0;
        for(int i=0;i<start.length;i++) {
            count+=start[i];
            if(count>16_000_000) throw new IllegalArgumentException("trunk buckets");
            start[i]=(int)count;
        }
        refs = new int[(int)count];
        index(refs);
    }

    private void index(int[] out) {
        for(int i=0;i<lines.size();i++) {
            TrunkSegment s=lines.get(i);
            int x0=(Math.min(s.x0(),s.x1())-PAD)>>SHIFT, x1=(Math.max(s.x0(),s.x1())+PAD)>>SHIFT;
            int z0=(Math.min(s.z0(),s.z1())-PAD)>>SHIFT, z1=(Math.max(s.z0(),s.z1())+PAD)>>SHIFT;
            for(int z=z0;z<=z1;z++) for(int x=x0;x<=x1;x++) {
                if(s.distance2(x*64+32,z*64+32)>96*96) continue;
                int b=(z-north)*width+x-left;
                if(out==null) start[b]++;
                else out[--start[b]]=i;
            }
        }
    }

    private int bucket(int x,int z) {
        int a=(x>>SHIFT)-left,b=(z>>SHIFT)-north;
        return a<0||a>=width||b<0||b>=height ? -1 : b*width+a;
    }

    public List<TrunkBridgeSpan> bridges() { return bridges; }
    public List<TrunkSegment> lines() { return lines; }
    public boolean nearby(int x,int z) {
        int b=bucket(x,z);
        return b>=0 && start[b]!=start[b+1];
    }

    /** Priority for a chunk intersecting an actual carriageway, including tunnels and portals. */
    public int roadPriority(int cx,int cz) {
        int x=cx*16,z=cz*16,b=bucket(x,z),best=4;
        if(b<0) return -1;
        for(int i=start[b];i<start[b+1];i++) {
            var s=lines.get(refs[i]);
            double r=s.footprint()+.5;
            if(s.distance2(x+7.5,z+7.5)>(11+r)*(11+r)) continue;
            // Separate the footprint on X, Z and the road normal.
            if(!intersectsChunk(s,x,z,r)) continue;
            if(s.span()!=null) return 0;
            best=Math.min(best,s.tier()==TrunkSegment.HIGHWAY ? 1 : s.rural()?3:2);
        }
        return best==4 ? -1 : best;
    }

    private static boolean intersectsChunk(TrunkSegment s,int x,int z,double r) {
        if(Math.max(s.x0(),s.x1())<x-r || Math.min(s.x0(),s.x1())>x+15+r
                || Math.max(s.z0(),s.z1())<z-r || Math.min(s.z0(),s.z1())>z+15+r) return false;
        double dx=(double)s.x1()-s.x0(),dz=(double)s.z1()-s.z0();
        double side=Math.abs((x+7.5-s.x0())*dz-(z+7.5-s.z0())*dx);
        return side<=7.5*(Math.abs(dx)+Math.abs(dz))+r*Math.sqrt(dx*dx+dz*dz);
    }

    public boolean reserved(int x,int z,int margin) {
        int b=bucket(x,z);
        if(b>=0) for(int i=start[b];i<start[b+1];i++) {
            TrunkSegment s=lines.get(refs[i]);
            // Street entrances meet the pavement, not the occasional portal wings.
            double r=s.extent()+margin+.5;
            if(s.distance2(x,z)<=r*r) return true;
        }
        return false;
    }

    public boolean intersects(int x0,int z0,int x1,int z1,int margin) {
        for(int z=z0;z<=z1+3;z+=4) for(int x=x0;x<=x1+3;x+=4)
            if(reserved(Math.min(x,x1),Math.min(z,z1),margin+3)) return true;
        return false;
    }

    /** City siting needs the whole corridor, including railway bends, ramps and bridge decks. */
    public boolean intersectsDisc(int x,int z,int radius) {
        int x0=Math.max(0,((x-radius)>>SHIFT)-left),x1=Math.min(width-1,((x+radius)>>SHIFT)-left);
        int z0=Math.max(0,((z-radius)>>SHIFT)-north),z1=Math.min(height-1,((z+radius)>>SHIFT)-north);
        for(int j=z0;j<=z1;j++) for(int k=x0;k<=x1;k++) {
            int b=j*width+k;
            for(int i=start[b];i<start[b+1];i++) {
                var s=lines.get(refs[i]);
                double reach=radius+s.extent()+.5;
                if(s.distance2(x,z)<=reach*reach) return true;
            }
        }
        return false;
    }

    public TrunkSegment nearest(int x,int z,int radius,boolean rail) {
        int b=bucket(x,z);
        TrunkSegment best=null;
        double reach=(radius+.5)*(radius+.5),min=reach;
        boolean covered=false;
        if(b>=0) for(int i=start[b];i<start[b+1];i++) {
            TrunkSegment s=lines.get(refs[i]);
            if(s.rail()!=rail) continue;
            double d=s.distance2(x,z);
            if(d>reach) continue;
            boolean inside=d<(s.half()+.5)*(s.half()+.5);
            // Widening a country turnout must not erase the main carriageway's edge or centre stripe.
            if(inside && covered && s.rural()!=best.rural()) {
                if(s.rural()) continue;
                min=d; best=s;
                continue;
            }
            if(inside!=covered ? inside : d<min || d==min && s.span()!=null) {
                min=d; best=s; covered=inside;
            }
        }
        return best;
    }

    /** Long queries are for site selection only. Skip distant buckets and duplicate segment references. */
    public TrunkSegment roadNear(int x,int z,int radius) {
        TrunkSegment best=null;
        double min=(double)radius*radius;
        int bx=(x>>SHIFT)-left,bz=(z>>SHIFT)-north,reach=(radius+63)>>SHIFT;
        for(int j=Math.max(0,bz-reach);j<=Math.min(height-1,bz+reach);j++)
            for(int k=Math.max(0,bx-reach);k<=Math.min(width-1,bx+reach);k++) {
                int b=j*width+k;
                for(int i=start[b];i<start[b+1];i++) {
                    TrunkSegment s=lines.get(refs[i]);
                    if(s==best || s.rail() || s.span()!=null) continue;
                    double d=s.distance2(x,z);
                    if(d<=min) { min=d; best=s; }
                }
            }
        return best;
    }

    static boolean paved(TrunkSegment s,int x,int z) {
        return s!=null && s.distance2(x,z)<(s.half()+.5)*(s.half()+.5);
    }
    public boolean rail(int x,int z) { return paved(nearest(x,z,6,true),x,z); }
    public boolean bridge(int x,int z) {
        int b=bucket(x,z);
        if(b>=0) for(int i=start[b];i<start[b+1];i++) {
            TrunkSegment s=lines.get(refs[i]);
            if(s.span()!=null && paved(s,x,z)) return true;
        }
        return false;
    }

    public int surfaceY(int x,int z) {
        TrunkSegment r=nearest(x,z,6,true);
        if(paved(r,x,z)) return r.height(x,z);
        TrunkSegment s=nearest(x,z,8,false);
        return paved(s,x,z) ? s.height(x,z) : Integer.MIN_VALUE;
    }

    public int clearance(int x,int z,int margin) {
        int b=bucket(x,z),high=Integer.MIN_VALUE;
        if(b>=0) for(int i=start[b];i<start[b+1];i++) {
            TrunkSegment s=lines.get(refs[i]);
            double r=margin+s.footprint()+.5;
            if(s.distance2(x,z)<=r*r) high=Math.max(high,s.top());
        }
        return high;
    }

    double bank(int x,int z,double top) {
        TrunkSegment road=nearest(x,z,CUT_RADIUS,false),rail=nearest(x,z,CUT_RADIUS,true);
        // Pier decks and overpasses are separate geometry. Only earthworks change the ground mesh.
        return earthwork(road,rail,x,z,top);
    }

    static double earthwork(TrunkSegment road,TrunkSegment rail,int x,int z,double top) {
        if(flyover(road,rail,x,z)) rail=null;
        double a=slope(road,x,z,top), b=slope(rail,x,z,top);
        // Do not let the opposite shoulder fill a bridge opening or move the other pavement.
        if(paved(road,x,z)) return top+a;
        if(paved(rail,x,z)) return top+b;
        return top+(Math.abs(a)>=Math.abs(b)?a:b);
    }

    static boolean covered(TrunkSegment s,int x,int z,double top) {
        return s.span()==null && top-s.height(x,z)>s.coverLimit();
    }

    /** A metre of rise needs two metres beyond the shoulder. Taller fills taper into pier approaches. */
    private static double slope(TrunkSegment s,int x,int z,double top) {
        if(s==null || s.span()!=null) return 0;
        double rise=s.height(x,z)-top;
        if(covered(s,x,z,top) || rise>=16) return 0;
        double run=Math.max(0,Math.sqrt(s.distance2(x,z))-s.half());
        if(rise<0) {
            // Two level verge columns outside rural shoulders before the existing 1:2 cut.
            if(s.rural()) run=Math.max(0,run-2);
            return Math.min(0,rise+run*.5);
        }
        return Math.max(0,Math.min(rise,16-rise)-run*.5);
    }

    static boolean flyover(TrunkSegment road,TrunkSegment rail,int x,int z) {
        return road!=null && rail!=null && road.distance2(x,z)<13*13 && rail.height(x,z)>=road.height(x,z)+8;
    }

    /** A bounded strategic overlay. Merge collinear runs, never merge away bridge endpoints. */
    public int[] chart() {
        int[] out=new int[Math.min(lines.size(),48000)*5];
        int n=0;
        for(TrunkSegment s:lines) {
            int style=(s.rail()?1:0)+(s.span()!=null?2:0);
            if(style<2 && n>=5 && out[n-1]==style && s.station()!=0 && out[n-3]==s.x0() && out[n-2]==s.z0()) {
                double a=s.x0()-out[n-5],b=s.z0()-out[n-4],dx=s.x1()-s.x0(),dz=s.z1()-s.z0();
                if(Math.abs(a*dz-b*dx)<1.5*Math.hypot(a,b) && a*dx+b*dz>0) {
                    out[n-3]=s.x1();out[n-2]=s.z1();continue;
                }
            }
            if(n==out.length)break;
            out[n++]=s.x0();out[n++]=s.z0();out[n++]=s.x1();out[n++]=s.z1();out[n++]=style;
        }
        return java.util.Arrays.copyOf(out,n);
    }

    void write(DataOutput out) throws IOException {
        out.writeInt(lines.size());
        for(TrunkSegment s:lines) {
            out.writeInt(s.x0()); out.writeInt(s.z0()); out.writeInt(s.x1()); out.writeInt(s.z1());
            out.writeShort(s.y0()); out.writeShort(s.y1()); // The upper three unused chainage bits preserve the record size and old, untiered lines.
            out.writeInt(s.station() | s.tier()<<28);
            out.writeBoolean(s.rail());
            out.writeByte(s.span()==null?0:s.span().kind());
            if(s.span()!=null) out.writeShort(s.span().depth());
        }
    }

    static ContinentTrunkNet read(DataInput in) throws IOException {
        int n=in.readInt();
        if(n<0 || n>500_000) throw new IOException("bad trunk count");
        var all=new ArrayList<TrunkSegment>(n);
        for(int i=0;i<n;i++) {
            int x=in.readInt(),z=in.readInt(),u=in.readInt(),v=in.readInt();
            int a=in.readShort(),b=in.readShort(),packed=in.readInt(),tier=packed>>>28,phase=packed&0xfffffff;
            boolean rail=in.readBoolean();
            int kind=in.readUnsignedByte(),depth=kind==0?0:in.readUnsignedShort();
            if(Math.abs((long)x)>30000000 || Math.abs((long)z)>30000000 || Math.hypot((double)u-x,(double)v-z)>16384
                    || (x==u && z==v) || a<1 || b<1 || a>300 || b>300 || tier>4 || tier!=0 && (tier==TrunkSegment.RAIL)!=rail || kind>6
                    || kind!=0 && (a!=b || (kind>=TrunkBridgeSpan.R1)!=rail))
                throw new IOException("invalid trunk segment "+i);
            var span=kind==0?null:new TrunkBridgeSpan(x,z,u,v,a,depth,kind);
            all.add(new TrunkSegment(x,z,u,v,a,b,phase,rail,span,tier));
        }
        return new ContinentTrunkNet(all);
    }
}
