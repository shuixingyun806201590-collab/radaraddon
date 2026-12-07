import com.yourname.radaraddon.vs2.CraftAeroSolve;import java.util.*;
public class AeroSolveCheck {public static void main(String[] args){Random r=new Random(7);int checks=0;for(int t=0;t<10000;t++){
 double[] d=new double[36],mi=new double[6],v=new double[6],a=new double[36],f=new double[6];double dt=1./60,before=0;
 for(int i=0;i<6;i++){mi[i]=Math.pow(10,r.nextDouble()*3-2);v[i]=r.nextDouble()*2-1;before+=v[i]*v[i]/mi[i];}
 for(int wing=0;wing<12;wing++){double[] g=new double[6];for(int i=0;i<6;i++)g[i]=r.nextDouble()*2-1;double k=Math.pow(10,r.nextDouble()*5);for(int i=0;i<6;i++)for(int j=0;j<6;j++)d[i*6+j]+=k*g[i]*g[j];}
 for(int i=0;i<6;i++)for(int j=0;j<6;j++){a[i*6+j]=(i==j?1:0)+dt*d[i*6+j]*mi[j];f[i]-=d[i*6+j]*v[j];}
 if(!CraftAeroSolve.solve(a,f))throw new AssertionError("singular positive damping");double after=0;
 for(int i=0;i<6;i++){double next=v[i]+dt*mi[i]*f[i];after+=next*next/mi[i];}
 if(!Double.isFinite(after)||after>before*(1+1e-8))throw new AssertionError("damping adds energy");checks++;
 }System.out.println("PASS "+checks+" coupled anisotropic passive damping cases; native flight pending");}}
