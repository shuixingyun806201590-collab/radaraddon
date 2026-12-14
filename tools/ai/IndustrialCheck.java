import com.yourname.radaraddon.industry.*;
import java.util.*;

public class IndustrialCheck {
    static int checks;
    static void check(boolean b) { ++checks; if(!b)throw new AssertionError("check "+checks); }
    static int sum(MinePool pool){return Arrays.stream(pool.stocks).sum();}
    public static void main(String[] args) {
        int high=0,zone=0;
        for(int a=-50;a<50;a++) for(int b=-50;b<50;b++) {
            int kinds=0;
            for(int k=0;k<4;k++) {
                int x=Deposit.center(a*2+(k&1)),z=Deposit.center(b*2+(k>>1));
                Deposit d=Deposit.at(1289341,x,z,false);
                check(d.equals(Deposit.at(1289341,d.x(),d.z(),false)));
                check(Deposit.key(x,z)==d.key());
                check(Math.hypot(x-d.x(),z-d.z())+Deposit.RADIUS<=116);
                check(d.contains(d.x()+24,d.z())&&!d.contains(d.x()+25,d.z()));
                Deposit w=Deposit.at(1289341,x,z,true);
                check(d.x()==w.x() && d.z()==w.z() && d.kind()==w.kind() && d.grade()<=w.grade());
                if(w.grade()==2)zone++;
                if(d.grade()==2)high++;
                kinds|=1<<d.kind();
            }
            check(kinds==15);
        }
        check(high>0 && zone>high*2);
        for(int grade=0;grade<3;grade++) {
            for(int count=1;count<=12;count++) {
                MinePool lazy=new MinePool(0,grade),ticks=new MinePool(0,grade);
                for(int i=0;i<count;i++) {
                    UUID owner=new UUID(0,i);
                    check(lazy.place(owner,i)==i && ticks.place(owner,i)==i);
                    check(lazy.place(owner,99)==-2);
                    check(lazy.slot(i)==i);
                }
                lazy.hand=0;
                lazy.settle(99,grade);
                check(lazy.hand==0 && sum(lazy)==0);
                lazy.settle(100,grade);
                check(sum(lazy)==Math.min(count,3+grade*2));
                check(lazy.hand==3+grade);
                lazy.settle(2000,grade);
                for(int i=0;i<20;i++) ticks.settle(100*(i+1),grade);
                check(Arrays.equals(ticks.stocks,lazy.stocks));
                for(int i=0;i<count;i++) check(Math.abs(lazy.stocks[0]-lazy.stocks[i])<=1);
                lazy.settle(10000000000L,grade);
                check(sum(lazy)==count*128);
                lazy.stocks[0]=0;
                lazy.levels[0]=2;
                lazy.settle(10000000001L,grade);
                check(lazy.stocks[0]==0);
                lazy.settle(10000000100L,grade);
                check(lazy.remove(0)==2 && lazy.slot(0)<0);
            }
        }
        System.out.println("PASS "+checks+" checks; high-grade "+high+" vs "+zone+" of 40000");
    }
}
