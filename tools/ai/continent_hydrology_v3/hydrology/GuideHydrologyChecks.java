package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignSingleZone;
import java.io.*;
import java.util.*;

public final class GuideHydrologyChecks {
    static int checks;
    static void check(boolean c, String reason) { checks++; if (!c) throw new AssertionError(reason); }
    static byte[] bytes(ContinentGuide g) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); g.write(new DataOutputStream(b)); return b.toByteArray();
    }
    static ContinentGuide read(byte[] b) throws Exception { return ContinentGuide.read(new DataInputStream(new ByteArrayInputStream(b))); }
    static ContinentGuide fixture(int version, float[] rx, float[] rz, float[] rw, float[] rl, int[] reaches, ContinentLake[] lakes) {
        int n=256; float[][] fields=new float[6][n*n]; Arrays.fill(fields[0],5000); Arrays.fill(fields[1],.3f);
        return new ContinentGuide(version,42,new double[]{-4000,4000,0},new double[]{-4000,-4000,4000},-4096,-4096,n,n,32,
            fields[0],fields[1],fields[2],fields[3],fields[4],fields[5],rx,rz,rw,rl,reaches,lakes);
    }
    static void fixtures() throws Exception {
        float[] x = new float[1001], z = new float[1001], w = new float[1001], l = new float[1001];
        for(int i=0;i<x.length;i++){x[i]=-2000+i*4;z[i]=-96;w[i]=112;l[i]=91;}
        ContinentGuide g=fixture(3,x,z,w,l,new int[]{0,x.length},new ContinentLake[0]);
        double[] a=new double[6];
        for(int px=-1900;px<1900;px+=37){
            int width=0, deep=0;
            for(int pz=-200;pz<=10;pz++)if(g.water(px,pz,a)&&a[0]<0){width++;if(a[2]-a[1]>=20)deep++;}
            check(width>=100,"actual water width "+width+" at "+px);
            check(deep>=40,"deep navigable centre "+deep);
        }
        for(int px=-2100;px<=2100;px+=31)for(int pz=-350;pz<=150;pz+=19){
            boolean found=g.water(px,pz,a);
            boolean wet=false;
            for(int i=0;i<x.length;i++)if(Math.hypot(px-x[i],pz-z[i])<w[i]/2){wet=true;break;}
            check(!wet||(found&&a[0]<0),"bucket lost wet column at "+px+","+pz);
        }
        check(ContinentShaping.base3d(.9,-1000,0,0,g)==0,"v3 must have monotone density base");
        ContinentLake lake=new ContinentLake(640,-96,760,540,.25,91,52,240,0,.8,false);
        g=fixture(3,x,z,w,l,new int[]{0,x.length},new ContinentLake[]{lake});
        check(g.water(lake.x,lake.z,a)&&a[0]<0&&a[2]==91&&a[2]-a[1]>=50,"giant lake centre depth");
        for(int i=0;i<360;i++){
            double th=i*Math.PI/180, xx=lake.rimX(th),zz=lake.rimZ(th);
            check(Math.abs(lake.edge(xx,zz))<.00001,"same shore for query and placement");
            double dx=xx-lake.x,dz=zz-lake.z;
            check(g.water(lake.x+dx*.98,lake.z+dz*.98,a)&&a[0]<0&&a[2]==91,"lake has uniform closed water level");
        }
        byte[] data=bytes(g);ContinentGuide r=read(data);
        check(r.version==3&&r.lakes()==1&&Arrays.equals(data,bytes(r)),"v3 saved guide roundtrip");
        g=fixture(4,x,z,w,l,new int[]{0,x.length},new ContinentLake[]{lake});
        data=bytes(g);r=read(data);
        check(r.version==4&&r.lakes()==1&&Arrays.equals(data,bytes(r)),"v4 saved guide roundtrip");
        for(int px=-400;px<1900;px+=29)for(int pz=-900;pz<900;pz+=41){double[] b=new double[6];boolean ga=g.water(px,pz,a),gb=r.water(px,pz,b);check(ga==gb&&(!ga||Arrays.equals(a,b)),"v3 read changed geometry");}
        g=fixture(2,x,z,w,l,new int[]{0,x.length},new ContinentLake[0]);data=bytes(g);r=read(data);
        check(r.version==2&&Arrays.equals(data,bytes(r)),"v2 version and bytes preserved");
        check(ContinentShaping.bedY(91,24)==88,"legacy three block river preserved");
        check(ContinentShaping.base3d(.9,-1000,0,0,g)!=0,"legacy noise shape preserved");
        System.out.println("fixtureChecks="+checks);
    }
    static void generated(long seed) throws Exception {
        CampaignSingleZone.Shape shape=CampaignSingleZone.shape(seed);
        ContinentGuideBuilder.Stage1 s=ContinentGuideBuilder.build(seed,shape.xs(),shape.zs());
        int[] ground=new int[s.riverCells()];ContinentGuide bare=s.guideWithoutRivers();
        // Pure hydrology fixture, deliberately independent of the Minecraft implementation. The other suite samples real MC.
        for(int i=0;i<ground.length;i++){int x=s.riverCellX(i),z=s.riverCellZ(i);ground[i]=(int)Math.floor(75+bare.lift(x,z)*1.5+Math.max(0,-bare.erosion(x,z)-.05)*145);}
        ContinentGuide g=s.finish(ground);
        check(g.version==4,"new guide must be v4");check(g.lakes()>=3,"mountain and giant lakes present seed "+seed);
        int mountain=0,giant=0,main=0;double[] q=new double[6];
        for(int i=0;i<g.lakes();i++){
            ContinentLake l=g.lake(i);if(l.mountain)mountain++;else giant++;
            check(g.water(l.x,l.z,q)&&q[0]<0&&q[2]==l.level,"lake centre is water");
            check(l.mountain||Math.min(l.radiusX,l.radiusZ)*2>=1000,"giant lake scale");
            int attached=0;for(int j=0;j<g.riverPoints();j++)if(l.edge(g.pointX(j),g.pointZ(j))<0){attached++;check(g.pointLevel(j)==l.level,"river/lake level disagreement");}
            check(attached>0,"each lake connects a drainage course");
        }
        check(mountain>=1&&giant>=1,"mountain source and lowland giant lake seed "+seed);
        for(int r=0;r<g.reaches();r++){
            for(int i=g.reachStart(r);i<g.reachEnd(r);i++){
                if(i>g.reachStart(r))check(g.pointLevel(i)<=g.pointLevel(i-1),"river flows uphill");
                if(g.pointWidth(i)>=112){main++;if(i%47==0){check(g.water(g.pointX(i),g.pointZ(i),q)&&q[0]<0,"trunk centre missing");check(q[2]-q[1]>=20,"trunk centre shallow");}}
            }
        }
        int outlets=0;
        for(int r=0;r<g.reaches();r++){
            int end=g.reachEnd(r)-1;
            if(mouth(g,end)){inspect(g,Math.max(g.reachStart(r),end-20),end);outlets++;}
        }
        check(outlets>0,"no seaward outlets");
        check(main>100,"major river network");
        byte[] data=bytes(g);check(Arrays.equals(data,bytes(read(data))),"generated guide byte stable");
        // All exact reach junctions must share their water level, regardless of which reach is queried first.
        Map<Long,Float> joins=new HashMap<>();
        for(int r=0;r<g.reaches();r++)for(int p:new int[]{g.reachStart(r),g.reachEnd(r)-1}){
            long key=((long)Float.floatToIntBits(g.pointX(p))<<32)|(Float.floatToIntBits(g.pointZ(p))&0xffffffffL);
            Float before=joins.putIfAbsent(key,g.pointLevel(p));if(before!=null)check(before==g.pointLevel(p),"junction level mismatch "+before+"/"+g.pointLevel(p));
        }
        System.out.println("seed="+seed+" samples="+ground.length+" riverPoints="+g.riverPoints()+" reaches="+g.reaches()+" mountainLakes="+mountain+" giantLakes="+giant+" checks="+checks);
    }
    static void shoreContactRegression() {
        ContinentLake lake=new ContinentLake(0,0,760,540,.25,84,52,240,0,.8,false);
        double maxX=Double.NEGATIVE_INFINITY;
        for(int i=0;i<3600;i++)maxX=Math.max(maxX,lake.rimX(i*Math.PI/1800));
        int count=1001;
        float[] x=new float[count*2],z=new float[x.length],w=new float[x.length],level=new float[x.length];
        for(int i=0;i<count;i++)for(int r=0;r<2;r++){
            int p=r*count+i;
            // First channel's centre never enters the lake, but its 56-block radius touches the actual shore.
            // The parallel channel is only 168 blocks farther away and has no water-footprint contact.
            x[p]=(float)(maxX+(r==0?32:200));z[p]=-2000+i*4;w[p]=112;level[p]=100;
            check(lake.edge(x[p],z[p])>0,"regression centreline unexpectedly enters lake");
        }
        ContinentLake[] lakes={lake};
        ContinentHydrologyBuilder.joinLakeLevels(lakes,x,z,w,level,new int[]{0,count,count*2});
        ContinentGuide g=fixture(3,x,z,w,level,new int[]{0,count,count*2},lakes);
        double[] a=new double[6],b=new double[6];int contacts=0;
        for(int i=0;i<count;i++){
            if(lake.intersectsWaterDisk(x[i],z[i],56)){contacts++;check(level[i]==84,"wide shore-contact channel must meet lake level");}
            check(level[i+count]==100,"non-touching parallel river must keep its own level");
            if(i>0){check(level[i]<=level[i-1],"lake approach flows uphill");check(level[i-1]-level[i]<=1,"lake approach has a water step");}
        }
        check(contacts>10,"fixture must include actual water contact");
        // Compare adjacent wet columns through the actual lake/river union, including the off-centre overlap.
        int adjacent=0;
        for(int px=(int)maxX-60;px<=(int)maxX+90;px+=3)for(int pz=-720;pz<=720;pz+=3){
            if(g.water(px,pz,a)&&a[0]<0&&g.water(px+1,pz,b)&&b[0]<0){
                adjacent++;check(Math.abs(a[2]-b[2])<=1,"lake/river side seam water wall");
            }
        }
        check(adjacent>100,"must sample actual adjacent wet columns");
        System.out.println("shoreContactChecks="+checks+" contacts="+contacts+" adjacentPairs="+adjacent);
    }
    static boolean mouth(ContinentGuide g,int end) {
        for(int r=0;r<g.reaches();r++){
            int i=g.reachStart(r);
            if(g.pointX(i)==g.pointX(end)&&g.pointZ(i)==g.pointZ(end))return false;
        }
        return g.pointLevel(end)==63 && g.coast(g.pointX(end),g.pointZ(end))<120;
    }

    static void inspect(ContinentGuide g,int start,int end) {
        double[] water=new double[6];
        for(int i=start;i<=end;i++){
            double x=g.pointX(i),z=g.pointZ(i);
            if(i>start)check(Math.hypot(x-g.pointX(i-1),z-g.pointZ(i-1))<4.06,"broken mouth centreline");
            check(g.water(x,z,water)&&water[0]<-32&&water[1]<53,"wet shipping lane");
        }
        double x=g.pointX(end),z=g.pointZ(end);
        check(g.coast(x,z)<-320,"outlet must reach open water");
        check(g.water(x,z,water)&&water[2]==62,"outlet must meet sea surface");
        double ux=x-g.pointX(end-1),uz=z-g.pointZ(end-1),len=Math.hypot(ux,uz);
        int wet=0;
        for(int d=0;d<g.pointWidth(end)/2+20;d++){
            double px=x+ux*d/len,pz=z+uz*d/len;
            check(g.water(px,pz,water),"missing end cap");
            check(ContinentShaping.finalWaterDensity(1,62,water)<0,"positive noise sealed mouth");
            if(water[0]>=0)wet++;
        }
        check(wet>10,"must cross the actual cap");
    }

    // Re-run the production post-meander step against a read-only v3 guide. No MC saves are modified.
    static void replay(File file)throws Exception{
        ContinentGuide g;
        try(var in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){g=ContinentGuide.read(in);}
        check(g.version==3,"expected v3 input");
        float[] coast=new float[g.nx*g.nz],zero=new float[coast.length];
        for(int i=0;i<coast.length;i++)coast[i]=(float)g.coast(g.x0+(i%g.nx+.5)*g.cell,g.z0+(i/g.nx+.5)*g.cell);
        int n=0;
        for(int r=0;r<g.reaches();r++){
            int end=g.reachEnd(r)-1;
            if(!mouth(g,end))continue;
            List<double[]> p=new ArrayList<>();
            for(int i=Math.max(g.reachStart(r),end-14);i<=end;i++)
                p.add(new double[]{g.pointX(i),g.pointZ(i),g.pointWidth(i),g.pointLevel(i)});
            int first=p.size()-1;
            ContinentGuideBuilder.extendMouth(g,p);
            int m=p.size();
            float[][] v=new float[4][m];
            for(int i=0;i<m;i++)for(int a=0;a<4;a++)v[a][i]=(float)p.get(i)[a];
            var post=new ContinentGuide(4,g.seed,g.polygonX(),g.polygonZ(),g.x0,g.z0,g.nx,g.nz,g.cell,
                coast,zero,zero,zero,zero,zero,v[0],v[1],v[2],v[3],new int[]{0,m},new ContinentLake[0]);
            inspect(post,first,m-1);
            EstuaryRoute.Probe beach=(x,z)->g.coast(x,z)<-105;
            var plan=EstuaryRoute.cut(g,g.pointX(end),g.pointZ(end),beach);
            check(plan.size()>g.pointWidth(end)*g.pointWidth(end)&&plan.size()<220000,"bounded repair");
            check(new ArrayList<>(plan.entrySet()).equals(new ArrayList<>(
                    EstuaryRoute.cut(g,g.pointX(end),g.pointZ(end),beach).entrySet())),"repeatable preview");
            boolean inside=false, outside=false;
            double[] sample=new double[6];
            for(var e:plan.entrySet()){
                var c=e.getKey();
                inside|=g.water(c.x(),c.z(),sample)&&sample[0]<-2;
                outside|=beach.sea(c.x(),c.z());
                check(e.getValue()>=46 && e.getValue()<=61,"bounded bed");
            }
            check(inside&&outside,"repair must connect both ends");
            double[] dir=p.get(Math.min(first+44,m-1));
            double vx=dir[0]-g.pointX(end),vz=dir[1]-g.pointZ(end),len=Math.hypot(vx,vz);
            for(int offset=0;offset<=65;offset+=5){
                int span=0;
                for(int a=-125;a<=125;a++){
                    int u=(int)Math.round(g.pointX(end)+(offset*vx-a*vz)/len);
                    int b=(int)Math.round(g.pointZ(end)+(offset*vz+a*vx)/len);
                    if(plan.containsKey(new EstuaryRoute.Column(u,b)))span++;
                }
                check(span>=g.pointWidth(end)*.97,"repair neck "+span+" vs "+g.pointWidth(end));
            }
            try{EstuaryRoute.cut(g,g.pointX(end),g.pointZ(end),(x,z)->false);throw new AssertionError("no sea");}
            catch(IllegalArgumentException expected){check(expected.getMessage()!=null,"fail closed");}
            System.out.printf("reach %d coast %.0f -> %.0f%n",r,g.coast(g.pointX(end),g.pointZ(end)),post.coast(v[0][m-1],v[1][m-1]));
            n++;
        }
        check(n>0,"no mouths tested");
        System.out.println("outlets="+n);
    }
    static void banks(){
        Set<ContinentCountryside.Material> seen=new HashSet<>();
        for(int x=-384;x<384;x++)for(int z=-18;z<18;z++){
            int u=x,v=z;
            ContinentCountryside.Output out=(px,y,pz,m)->{
                check(px==u&&pz==v,"cross-column decoration");
                if(v<0)check(y==63+v||y==64+v&&v<=-2&&m==ContinentCountryside.Material.WATER_GRASS,"open water surface");
                else check(y>=63&&y<=66,"bank height");
                seen.add(m);
            };
            if(z<0)ContinentCountryside.margin(out,471,x,63+z,z,-z,x>0);
            else ContinentCountryside.shoreline(out,471,x,63,z,z,x<0,x>=0,z==0);
        }
        for(var key:List.of("MUD","SILT","WATER_GRASS","SEDGE","SHRUB","PEBBLE","LANE","MOSSY","SAND"))
            check(seen.contains(ContinentCountryside.Material.valueOf(key)),key);
        System.out.println("shore materials="+seen.size());
    }

    public static void main(String[] args)throws Exception{
        fixtures();shoreContactRegression();banks();
        if(args.length==2&&args[0].equals("--guide"))replay(new File(args[1]));
        else for(String s:args)generated(Long.parseLong(s));
        System.out.println("PASS "+checks+" pure hydrology assertions");
    }
}
