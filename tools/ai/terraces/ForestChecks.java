package com.yourname.radaraddon.worldgen.continent;
import com.yourname.radaraddon.vehicle.tree.*;
import java.util.*;
public class ForestChecks implements TreeWorld {
    final ForestCrown c = new ForestCrown();
    boolean buried;
    int rootWidth;
    public boolean loaded(int x,int y,int z){return true;}
    public boolean blocked(int x,int y,int z){return false;}
    public int part(int x,int y,int z){
      if(y == -1 && buried && x>=0 && x<rootWidth && z>=0 && z<rootWidth) return TreePart.LOG;
      if(y < 0) return TreePart.OTHER;
      if(Math.abs(x)>8 || Math.abs(z)>8 || y>27)return TreePart.NONE;
      int a = c.cells[ForestCrown.index(x,y,z)];
      return a<0 ? TreePart.LOG : a>0 && a<7 ? TreePart.LEAF : TreePart.NONE;
    }
    public int leafDistance(int x,int y,int z){return c.cells[ForestCrown.index(x,y,z)];}
    public boolean ground(int x,int y,int z){return y<0 && part(x,y,z)==TreePart.OTHER;}
    public static void main(String[] args){new ForestChecks().test();}
    void test() {
      int scans=0;
      byte[] v=new byte[c.cells.length];
      int[] q=new int[1024];
      int[] d={-1,1,-19,19,-361,361};
      for(ForestCrown.Form form: ForestCrown.Form.values()){
        int min=10000,max=0,maxLogs=0,maxH=0,minH=1000,maxR=0,s=0,a=0,total=2000;
        for(int i=0;i<total;i++){
          boolean wide=(form.name().startsWith("GIANT") || form==ForestCrown.Form.DARK_OAK || form==ForestCrown.Form.EMERGENT) && i%4!=3;
          int h=switch(form){
            case AZALEA,OAK,SWAMP -> 4+i%3;
            case BUSH -> 1;
            case CHERRY -> 7+i%2;
            case MANGROVE -> 2+i%12;
            case GIANT_SPRUCE,GIANT_PINE,EMERGENT -> 10+i%22;
            case DARK_OAK,SPRUCE,ACACIA,PINE -> 6+i%4;
            default -> 4+i%10;
          };
          c.grow(form,h,wide,i);
          boolean block=i%2==0;
          c.connect(p -> !block || (ForestCrown.x(p)<2 && ForestCrown.z(p)>-3));
          int leaves=c.size-c.logs;
          if(leaves<8 || c.logs>128)throw new AssertionError(form+" sparse "+leaves+" logs="+c.logs);
          Arrays.fill(v,(byte)0);
          int n=1;
          q[0]=ForestCrown.index(0,0,0);
          v[q[0]]=1;
          for(int j=0;j<n;j++)for(int dir:d){
            int p=q[j]+dir;
            if(c.cells[p]<0 && v[p]==0){v[p]=1;q[n++]=p;}
          }
          if(n!=c.logs)throw new AssertionError("Disconnected logs "+form+" "+i);
          int top=0;
          for(int j=0;j<c.size;j++) {
            int p=c.order[j],y=ForestCrown.y(p),r=Math.max(Math.abs(ForestCrown.x(p)),Math.abs(ForestCrown.z(p)));
            top=Math.max(top,y);
            if(j<c.logs)maxR=Math.max(maxR,r);
            if(y>27 || r>8 || wide && y<4 && j>=c.logs)throw new AssertionError("bounds "+form);
            if(j<c.logs){
                if (c.bark(p) && y==0 && c.cells[p+361]<0) throw new AssertionError("trunk bark");
                continue;
            }
            int dist=7;
            for(int dir:d){int v2=c.cells[p+dir]; if(v2!=0)dist=Math.min(dist,Math.max(v2,0)+1);}
            if(dist!=c.cells[p])throw new AssertionError("bad dist "+form+" "+dist+" "+c.cells[p]);
          }
          if(!block){
            min=Math.min(min,leaves);max=Math.max(max,leaves);s+=leaves;maxLogs=Math.max(maxLogs,c.logs);a+=c.logs;maxH=Math.max(maxH,top);minH=Math.min(minH,top);
          }
          if(i<100) for (int cap=0;cap<2;cap++) {
            buried = cap==1;
            rootWidth = wide ? 2 : 1;
            int extra = buried ? rootWidth*rootWidth : 0;
            TreeShape shape=TreeScan.scan(this,0,0,0,TreeLimits.NORMAL);
            if(!shape.ok()||shape.logs!=c.logs+extra || shape.leaves!=leaves || shape.girth!=(wide?4:1))throw new AssertionError(form+" "+shape.status+" "+shape.logs+"/"+c.logs+" leaves "+shape.leaves+"/"+leaves);
            if(!TreeFell.decide(shape,40000,6,60000,4).fell())throw new AssertionError("cannot fell "+form);
            scans++;
          }
        }
        System.out.printf("%-14s height=%2d-%2d logs=%2d (%2d) leaves=%3d-%3d (%3d) radius=%d%n",form,minH,maxH,maxLogs,2*a/total,min,max,2*s/total,maxR);
      }
      System.out.println(scans+" TreeScan scans passed");
    }
}
