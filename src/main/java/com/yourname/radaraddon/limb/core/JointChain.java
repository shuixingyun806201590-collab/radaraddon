package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.limb.LimbKinematics;

/** Local sagittal links. CCD rotates the effector about the actual pivot, then projects onto the mechanical stops. */
public final class JointChain {
    public final double[] low, high, dx, dy;
    public final double length;
    public JointChain(int facing,int[][] hinges,int[] cell){
        int n=hinges.length;
        low=new double[n]; high=new double[n]; dx=new double[n]; dy=new double[n];
        double[] f=LimbKinematics.forward(facing);
        double[] a=LimbKinematics.pivot(facing,hinges[0]);
        double total=0;
        for(int i=0;i<n;i++){
            double[] b=i+1<n?LimbKinematics.pivot(facing,hinges[i+1]):null;
            dx[i]=b==null?cell[0]+LimbKinematics.offset(hinges[i])-(a[0]-.5)*f[0]-(a[2]-.5)*f[2]:
                (b[0]-a[0])*f[0]+(b[2]-a[2])*f[2];
            dy[i]=(b==null?.5+cell[2]:b[1])-a[1];
            low[i]=LimbKinematics.pitchMin(hinges[i]);
            high[i]=LimbKinematics.pitchMax(hinges[i]);
            total+=Math.hypot(dx[i],dy[i]);
            a=b;
        }
        length=total;
    }
    public int count(){return low.length;}
    public double clamp(int j,double q){return Math.max(low[j],Math.min(high[j],q));}
    void fk(double[] q,double[][] p){
        double a=0,x=0,y=0;
        for(int i=0;i<count();i++){
            a+=Math.toRadians(q[i]);
            double c=Math.cos(a),s=Math.sin(a);
            p[i][0]=x+=dx[i]*c-dy[i]*s;
            p[i][1]=y+=dx[i]*s+dy[i]*c;
        }
    }
    /** Start at the chosen silhouette. Solve the two foot coordinates together, sharing motion
     * across the chain. Prefer the requested bend direction while the foot can still reach. */
    public double[][] fitShape(double[] q,double x,double y){
        int n=q.length;
        double[][] p=new double[n][2];
        double[] base=q.clone(), best=q.clone();
        for(int i=0;i<n;i++)q[i]=best[i]=clamp(i,q[i]);
        double error=Double.POSITIVE_INFINITY;
        for(int pass=0;pass<12;pass++){
            fk(q,p);
            double fx=p[n-1][0],fy=p[n-1][1],ex=x-fx,ey=y-fy;
            double loss=ex*ex+ey*ey;
            if(loss<error){System.arraycopy(q,0,best,0,n);error=loss;}
            if(error<.000025)return p;
            // J^T (J J^T + lambda I)^-1 applied to the position error.
            double xx=.0025,yy=.0025,xy=0;
            for(int i=0;i<n;i++){
                double a=(i==0?0:p[i-1][1])-fy,b=fx-(i==0?0:p[i-1][0]);
                xx+=a*a;yy+=b*b;xy+=a*b;
            }
            double det=xx*yy-xy*xy;
            double u=(yy*ex-xy*ey)/det,v=(xx*ey-xy*ex)/det;
            for(int i=0;i<n;i++){
                double a=(i==0?0:p[i-1][1])-fy,b=fx-(i==0?0:p[i-1][0]);
                double d=Math.toDegrees(a*u+b*v);
                double next=clamp(i,q[i]+Math.max(-18,Math.min(18,d)));
                if(i>0 && Math.abs(base[i])>15 && next*base[i]<0)next=clamp(i,0);
                q[i]=next;
            }
        }
        System.arraycopy(best,0,q,0,n);
        if(error>.0009)return fit(q,null,x,y);
        fk(q,p);
        return p;
    }
    public double[][] fit(double[] q,double[] bias,double x,double y){
        int n=count();
        double[][] p=new double[n][2];
        for(int i=0;i<n;i++) q[i]=clamp(i,q[i]+(bias==null?0:bias[i]));
        fk(q,p);
        for(int pass=0;pass<16;pass++){
            double ex=p[n-1][0],ey=p[n-1][1];
            if(Math.hypot(x-ex,y-ey)<.012) break;
            for(int i=n-1;i>=0;i--){
                if(bias!=null && pass<10 && Math.abs(bias[i])>.001) continue;
                double px=i==0?0:p[i-1][0],py=i==0?0:p[i-1][1];
                double ax=ex-px,ay=ey-py,bx=x-px,by=y-py;
                double da=Math.atan2(ax*by-ay*bx,ax*bx+ay*by);
                double next=clamp(i,q[i]+Math.toDegrees(da));
                da=Math.toRadians(next-q[i]); q[i]=next;
                double c=Math.cos(da),s=Math.sin(da);
                ex=px+c*ax-s*ay; ey=py+s*ax+c*ay;
            }
            fk(q,p);
        }
        return p;
    }
}
