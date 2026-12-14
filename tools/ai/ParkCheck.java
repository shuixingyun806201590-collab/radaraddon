import com.yourname.radaraddon.industry.*;
import java.util.*;

public class ParkCheck {
    static int n;
    static void check(boolean ok) { if(!ok)throw new AssertionError("failure "+n); n++; }
    static Workshop add(Park p,int type,int recipe,int mode,int amount) {
        var w=new Workshop(type,p.buildings.size());
        w.recipe[0]=recipe; w.mode[0]=mode; w.amount[0]=amount;
        p.buildings.add(w);
        return w;
    }
    static Park create(int seed) {
        Random random=new Random(seed);
        Park p=new Park(0);
        for(int i=0;i<8;i++) {
            var w=add(p,random.nextInt(3),0,0,0);
            if(w.type==2) continue;
            for(int k=0;k<3;k++) {
                w.recipe[k]=random.nextInt(w.type==0?4:2);
                w.mode[k]=random.nextInt(4);
                w.amount[k]=1+random.nextInt(100);
            }
        }
        for(int i=0;i<10;i++) p.stock[i]=random.nextInt(p.capacity()+1);
        return p;
    }
    public static void main(String[] args) {
        Park p=new Park(0);
        check(p.lines()==1);
        var mill=add(p,0,0,1,4);
        p.stock[0]=20;
        p.settle(99); check(p.stock[4]==0);
        p.settle(900); check(p.stock[4]==4 && p.stock[0]==16 && mill.mode[0]==0);
        check(p.lines()==2);
        mill.mode[0]=3; mill.amount[0]=8;
        p.settle(1900); check(p.stock[4]==8);
        p.stock[4]=5;
        p.settle(2000); check(p.stock[4]==6);
        Arrays.fill(mill.mode,2);
        p.settle(2100); check(p.stock[4]==9);
        add(p,1,1,2,1);
        p.stock[5]=2; p.stock[7]=2;
        p.settle(2200); check(p.stock[9]==1 && p.stock[4]==8);
        check(p.lines()==3);
        var store=add(p,2,0,0,0);
        check(p.capacity()==384);
        p.stock[4]=384;
        p.settle(100000000000L);
        check(!p.canRemove(store));
        p.stock[4]=0; p.settle(100000000001L); check(p.stock[4]==0);
        for(int seed=0;seed<500;seed++) {
            Park a=create(seed),b=create(seed);
            a.settle(20000);
            for(int t=100;t<=20000;t+=100)b.settle(t);
            check(Arrays.equals(a.stock,b.stock));
            for(int k=0;k<8;k++) {
                check(Arrays.equals(a.buildings.get(k).mode,b.buildings.get(k).mode));
                check(Arrays.equals(a.buildings.get(k).amount,b.buildings.get(k).amount));
            }
            a.settle(10000000000000L);
            for(int stock:a.stock)check(stock>=0 && stock<=a.capacity());
        }
        System.out.println("PASS "+n);
    }
}
