package com.yourname.radaraddon.campaign.client;

import java.util.Arrays;
import static com.yourname.radaraddon.campaign.client.XaeroLand.*;

/** Marching squares over three samples (transparent, enemy, friendly). Each template is built once. */
final class XaeroTile {
    // Clockwise corners and edge midpoints. The two colours always share identical vertices.
    private static final double[] X={0,.5,1,1,1,.5,0,0,.5},Y={0,0,0,.5,1,1,1,.5,.5};
    static final XaeroTile[] TILES=new XaeroTile[256];
    static {
        for (int i=0;i<TILES.length;i++) {
            int[] p={i&3,(i>>2)&3,(i>>4)&3,(i>>6)&3};
            if (p[0]<3 && p[1]<3 && p[2]<3 && p[3]<3) TILES[i]=new XaeroTile(p);
        }
    }

    static final int BLUE=0x4e86b8,RED=0x9e443b,BLUE_EDGE=0x82b7df,RED_EDGE=0xe48172;
    private byte[] triangles=new byte[32],fronts=new byte[8];
    private int n,m;

    private XaeroTile(int[] p) {
        int cuts=0;
        for (int i=0;i<4;i++) if (p[i]!=p[(i+1)&3]) cuts++;
        if (cuts==0) {
            face(p[0],0,2,4);
            face(p[0],0,4,6);
        } else if (cuts==2) {
            // A corner is cut diagonally, rather than by two axis-aligned stair steps.
            for (int i=0;i<4;i++) {
                if (p[i]==0 || p[i]==p[(i+3)&3]) continue;
                int a=(2*i+7)&7,b=2*i,j=i;
                while (p[j]==p[(j+1)&3]) {
                    j=(j+1)&3;
                    face(p[i],a,b,2*j);
                    b=2*j;
                }
                face(p[i],a,b,b+1);
                if (p[i]==FRIEND && p[(j+1)&3]==ENEMY) edge(b+1,a);
            }
        } else {
            // A saddle or a coastal junction. Never continue a front along the shore.
            for (int i=0;i<4;i++) {
                int j=(i+1)&3,mid=2*i+1;
                if (p[i]==p[j]) face(p[i],2*i,2*j,8);
                else {
                    face(p[i],2*i,mid,8);
                    face(p[j],mid,2*j,8);
                    if (p[i]==FRIEND && p[j]==ENEMY) edge(mid,8);
                    if (p[i]==ENEMY && p[j]==FRIEND) edge(8,mid);
                }
            }
        }
        triangles=Arrays.copyOf(triangles,n);
        fronts=Arrays.copyOf(fronts,m);
    }

    private void face(int team,int a,int b,int c) {
        if (team==0) return;
        triangles[n++]=(byte)team;
        triangles[n++]=(byte)a; triangles[n++]=(byte)b; triangles[n++]=(byte)c;
    }

    private void edge(int from,int to) { fronts[m++]=(byte)from; fronts[m++]=(byte)to; }

    boolean hasFront() { return m>0; }

    private static double x(int i,long joins) {
        return i==1 || i==5 ? .5+(byte)(joins>>>((i-1)*8))/128. : X[i];
    }

    private static double y(int i,long joins) {
        return i==3 || i==7 ? .5+(byte)(joins>>>((i-1)*8))/128. : Y[i];
    }

    void fill(ThreatCanvas canvas,double x,double y,double w,double h,long joins) {
        for (int i=0;i<n;i+=4) {
            boolean blue=triangles[i]==FRIEND;
            int a=triangles[i+1],b=triangles[i+2],c=triangles[i+3];
            canvas.mapTriangle(x+w*x(a,joins),y+h*y(a,joins),x+w*x(b,joins),y+h*y(b,joins),x+w*x(c,joins),y+h*y(c,joins),
                    blue ? BLUE : RED,blue ? 56f/255 : 41f/255);
        }
    }

    void front(ThreatCanvas canvas,double x,double y,double w,double h,long joins) {
        for (int i=0;i<m;i+=2) {
            int a=fronts[i],b=fronts[i+1];
            double ax=x+w*x(a,joins),ay=y+h*y(a,joins),bx=x+w*x(b,joins),by=y+h*y(b,joins);
            double length=Math.hypot(bx-ax,by-ay);
            if (length<1e-6) continue;
            double dx=(bx-ax)/length,dy=(by-ay)/length;
            // Shared normals at a cell seam keep the two ribbons joined at every scale.
            double sa=(byte)(joins>>>(8*a))/128.,sb=(byte)(joins>>>(8*b))/128.;
            double ux=normalX(a,dx,dy,sa),uy=normalY(a,dx,dy,sa);
            double vx=normalX(b,dx,dy,sb),vy=normalY(b,dx,dy,sb);
            double width=Math.min(2.15,Math.max(.75,h*.54));
            canvas.mapLine(ax,ay,bx,by,width*3.4,0xe6debf,.14f);
            ribbon(canvas,ax,ay,bx,by,ux,uy,vx,vy,width,BLUE_EDGE);
            ribbon(canvas,ax,ay,bx,by,ux,uy,vx,vy,-width,RED_EDGE);
        }
    }

    private static double normalX(int at,double dx,double dy,double slope) {
        if (at==8) return -dy;
        return (at==1 || at==5 ? -Math.signum(dy) : -slope*Math.signum(dx))/Math.sqrt(1+slope*slope);
    }

    private static double normalY(int at,double dx,double dy,double slope) {
        if (at==8) return dx;
        return (at==3 || at==7 ? Math.signum(dx) : slope*Math.signum(dy))/Math.sqrt(1+slope*slope);
    }

    private static void ribbon(ThreatCanvas c,double ax,double ay,double bx,double by,
                               double ux,double uy,double vx,double vy,double width,int ink) {
        double x=ax+ux*width,y=ay+uy*width,u=bx+vx*width,v=by+vy*width;
        c.mapTriangle(ax,ay,bx,by,u,v,ink,.95f);
        c.mapTriangle(ax,ay,u,v,x,y,ink,.95f);
    }
}
