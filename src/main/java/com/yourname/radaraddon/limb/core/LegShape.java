package com.yourname.radaraddon.limb.core;


/** Side-view editing uses physical segment lengths and the installed hinge stops. */
public final class LegShape {
    private LegShape(){}
    // Desired absolute segment headings in the plane of the leg.
    private static final double[][] FORMS={
        {-38,-56,-86}, {-64,4,-66}, {32,-53,-88}, {-12,-87,-25}, {-78,-4,-76}
    };

    public static double[] preset(JointChain l,int type){
        double[] q=new double[l.count()],form=FORMS[type];
        double accumulated=0;
        for(int j=0;j<q.length;j++){
            int index=q.length==2 ? (j==0?0:type==0?2:1) : (int)Math.round(2.0*j/(q.length-1));
            double rest=Math.toDegrees(Math.atan2(l.dy[j],l.dx[j]));
            double next=form[index];
            if(q.length==2 && type!=0)next=switch(type){
                case 1 -> j==0?-78:-18;
                case 2 -> j==0?14:-75;
                case 3 -> j==0?-10:-82;
                default -> j==0?-74:-39;
            };
            q[j]=l.clamp(j,Math.IEEEremainder(next-rest-accumulated,360));
            accumulated+=q[j];
        }
        return q;
    }

    /** Solve only the prefix ending at the grabbed point. Keep the rest's orientation where possible. */
    public static double[] pull(JointChain l,double[] initial,int point,double x,double y){
        int n=l.count();
        if(point<1 || point>n || !Double.isFinite(x+y))return initial.clone();
        double[] q=initial.clone();
        double[][] p=new double[n][2];
        double turn=0;
        for(int pass=0;pass<20;pass++){
            l.fk(q,p);
            double a=p[point-1][0],b=p[point-1][1];
            if(Math.hypot(a-x,b-y)<.005)break;
            for(int j=point-1;j>=0;j--){
                double u=j==0?0:p[j-1][0],v=j==0?0:p[j-1][1];
                double ax=a-u,ay=b-v,bx=x-u,by=y-v;
                double angle=Math.atan2(ax*by-ay*bx,ax*bx+ay*by);
                double delta=l.clamp(j,q[j]+Math.toDegrees(angle))-q[j];
                q[j]+=delta;turn+=delta;
                double c=Math.cos(Math.toRadians(delta)),s=Math.sin(Math.toRadians(delta));
                a=u+c*ax-s*ay;b=v+s*ax+c*ay;
            }
        }
        if(point<n)q[point]=l.clamp(point,q[point]-turn);
        return q;
    }

    public static CorePose outline(CoreLeg l,double[] angles){
        double[] q=angles.clone();
        double[][] plane=new double[q.length][2],points=new double[q.length+1][3];
        for(int j=0;j<q.length;j++)q[j]=l.links.clamp(j,q[j]);
        l.links.fk(q,plane);
        points[0]=l.hip.clone();
        for(int j=0;j<q.length;j++){
            double x=plane[j][0];
            points[j+1]=new double[]{l.hip[0]+l.fwd[0]*x,l.hip[1]+plane[j][1],l.hip[2]+l.fwd[2]*x};
        }
        return new CorePose(0,q,points[q.length],0,points);
    }

    public static void save(CorePlanner plan,GaitProfile profile,int i,double[] q){
        CoreLeg leg=plan.legs[i];
        CorePose pose=outline(leg,q);
        profile.shaped[i]=true;
        for(double[] row:profile.keys[i])System.arraycopy(pose.pitch,0,row,0,row.length);
        double out=(pose.foot[0]-leg.hip[0])*leg.fwd[0]+(pose.foot[2]-leg.hip[2])*leg.fwd[2];
        double offset=(out-profile.style[GaitProfile.WIDTH]*leg.standOut)/leg.length;
        profile.spread[i]=Math.max(-.35,Math.min(.35,offset));
        reheight(plan,profile);
    }
    public static void reheight(CorePlanner plan,GaitProfile profile){
        // One body height shared by all feet. Include untouched legs in the mean.
        double change=0;
        for(int k=0;k<plan.n;k++)if(profile.shaped[k]){
            var other=plan.legs[k];
            double down=other.hip[1]-outline(other,profile.keys[k][0]).foot[1];
            change+=down-other.standH;
        }
        profile.style[GaitProfile.HEIGHT]=Math.max(.5,Math.min(1.5,1+change/(plan.n*.55*Math.max(.1,plan.h0))));
    }
}
