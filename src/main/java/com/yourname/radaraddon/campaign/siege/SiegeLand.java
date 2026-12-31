package com.yourname.radaraddon.campaign.siege;

/** A bounded survey at battle start. Coarse nodes, but every link is checked one block at a time. */
final class SiegeLand {
    private static final int WET=Integer.MIN_VALUE;
    final int cx,cz,radius,step,side;
    final boolean[] mainland;
    final int[] sites,grade;
    final byte[] rank;
    int count;

    SiegeLand(SiegeTerrain ground,int cx,int cz,int radius) {
        this.cx=cx; this.cz=cz; this.radius=radius;
        step=Math.max(3,(radius+63)/64);
        side=2*(radius/step)+1;
        int n=side*side,root=-1,nearest=Integer.MAX_VALUE;
        mainland=new boolean[n];
        grade=new int[n];
        rank=new byte[n];
        sites=new int[n];
        for(int i=0;i<n;i++){
            int x=x(i),z=z(i),d=(x-cx)*(x-cx)+(z-cz)*(z-cz);
            grade[i]=d>radius*radius ? WET : ground.height(x,z);
            if(grade[i]==WET)continue;
            rank[i]=(byte)ground.priority(x,z);
            if(d<nearest && rank[i]>=0 && stable(ground,x,z,grade[i])){root=i;nearest=d;}
        }
        if(root<0)return;
        int[] offsets={-1,1,-side,side};
        int head=0,tail=0;
        sites[tail++]=root;
        mainland[root]=true;
        while(head<tail){
            int i=sites[head++];
            if(rank[i]>=0)sites[count++]=i;
            for(int offset:offsets){
                int j=i+offset;
                if(j<0 || j>=n || mainland[j] || grade[j]==WET || Math.abs(i%side-j%side)>1)continue;
                if(!path(ground,x(i),z(i),grade[i],x(j),z(j)))continue;
                sites[tail++]=j;
                mainland[j]=true;
            }
        }
    }

    int x(int i){return cx+(i%side-side/2)*step;}
    int z(int i){return cz+(i/side-side/2)*step;}
    SiegeZone zone(int i,int kind,String name){return new SiegeZone(kind,name,x(i),z(i),grade[i]);}

    private static boolean path(SiegeTerrain ground,int x,int z,int y,int tx,int tz){
        while(x!=tx || z!=tz){
            if(x!=tx)x+=Integer.signum(tx-x);
            else z+=Integer.signum(tz-z);
            int next=ground.height(x,z);
            if(next==WET || Math.abs(next-y)>2)return false;
            y=next;
        }
        return true;
    }

    static boolean connected(SiegeTerrain ground,int x,int z,int cx,int cz,int step,int side,boolean[] mainland){
        int u=Math.floorDiv(x-cx+step/2,step)+side/2,v=Math.floorDiv(z-cz+step/2,step)+side/2;
        if(u<0 || v<0 || u>=side || v>=side || !mainland[v*side+u])return false;
        int y=ground.height(x,z);
        return y!=WET && ground.priority(x,z)>=0 && path(ground,x,z,y,cx+(u-side/2)*step,cz+(v-side/2)*step);
    }

    // Reject ledges and unsupported tips. Building footprints never count as walkable open ground.
    static boolean stable(SiegeTerrain ground,int x,int z,int y){
        if(y==WET || ground.priority(x,z)<0)return false;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            if(dx==0 && dz==0)continue;
            int h=ground.height(x+dx,z+dz);
            if(h==WET || Math.abs(h-y)>2)return false;
        }
        return true;
    }

    boolean supports(SiegeTerrain ground,int x,int z,int r){
        return connected(ground,x,z,cx,cz,step,side,mainland) && stable(ground,x,z,ground.height(x,z))
                && coverage(x,z,r)>=.62;
    }

    /** Recheck the winners at block resolution so thin strips cannot alias the sampling grid. */
    boolean majority(SiegeTerrain ground,java.util.List<SiegeZone> zones){
        for(int i=0;i<zones.size();i++){
            SiegeZone a=zones.get(i);
            int r=SiegeSeeds.radius(radius,zones.size(),i),dry=0,total=0;
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                if(dx*dx+dz*dz>r*r)continue;
                total++;
                int x=a.x+dx,z=a.z+dz;
                if(ground.height(x,z)!=WET && ground.priority(x,z)>=0)dry++;
            }
            if(dry*2<=total)return false;
        }
        return true;
    }

    double coverage(int x,int z,int r){
        int dry=0,total=0;
        int u=Math.floorDiv(x-cx,step)+side/2,v=Math.floorDiv(z-cz,step)+side/2,span=r/step+1;
        for(int a=u-span;a<=u+span;a++){
            int dx=cx+(a-side/2)*step-x;
            for(int b=v-span;b<=v+span;b++){
                int dz=cz+(b-side/2)*step-z;
                if(dx*dx+dz*dz>r*r)continue;
                total++;
                if(a>=0 && a<side && b>=0 && b<side && mainland[b*side+a] && rank[b*side+a]>=0)dry++;
            }
        }
        return total==0?0:(double)dry/total;
    }
}
