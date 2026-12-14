package com.yourname.radaraddon.industry;

/** Stable world-space coordinates. Only the search circle is public. */
public record Deposit(int x,int z,int kind,int grade) {
    public static final int CELL=384, RADIUS=24;
    public static final String[] NAMES={"铁砂","铜矿","石英矿","碳质矿"};
    public static final String[] GRADES={"常规","富集","高品位"};
    public static int cell(int n) { return Math.floorDiv(n,CELL); }
    public static int center(int cell) { return cell*CELL+CELL/2; }
    public static long key(int x,int z) { return ((long)cell(x)<<32) | (cell(z)&0xffffffffL); }
    public long key() { return key(x,z); }
    public static Deposit at(long seed,int x,int z,boolean zone) {
        int a=cell(x), b=cell(z);
        // One of every material in each 2x2 group, including negative coordinates.
        var r=new java.util.Random(seed ^ (a>>1)*0x632be59bd9b4e019L ^ (b>>1)*0x9e3779b97f4a7c15L);
        int kind=((a&1)+2*(b&1)+r.nextInt(4))&3;
        r.setSeed(seed ^ a*0x9e3779b97f4a7c15L ^ b*0x632be59bd9b4e019L);
        int dx=r.nextInt(129)-64, dz=r.nextInt(129)-64;
        int q=r.nextInt(100);
        return new Deposit(center(a)+dx,center(b)+dz,kind,q<(zone?35:10)?2:q<(zone?80:40)?1:0);
    }
    public boolean contains(int px,int pz) { return Math.hypot(px-x,pz-z)<=RADIUS; }
    public String label() { return GRADES[grade]+NAMES[kind]+"  X "+x+"  Z "+z; }
}
