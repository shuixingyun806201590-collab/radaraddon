"""Run the actual hire, payment, bundle and change methods against a 36-slot inventory."""
from pathlib import Path
from tempfile import TemporaryDirectory
import re
import subprocess

base = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
def source(rel):
    return (base / (rel + ".java")).read_text(encoding="utf-8")

cur = source("shipyard/ChequeCurrency")
ops = source("logistics/Supplies")
rules = source("logistics/SupplyRules")
config = source("shipyard/ShipYardConfig")
def section(text, start, end):
    return text[text.index(start):text.index(end, text.index(start))]

java = """
import java.util.*;
class PlayerYardProfile { long pendingBalance; }
class Item {}
class ItemStack {
    Item item; int n;
    ItemStack(Item i,int count){item=i;n=count;}
    boolean is(Item i){return item==i && n>0;}
    boolean isEmpty(){return n==0;}
    int getCount(){return n;}
    void shrink(int k){n-=k;}
}
class Inventory {
    List<ItemStack> slots=new ArrayList<>();
    boolean add(ItemStack s){return slots.size()<36 && slots.add(s);}
    int getContainerSize(){return slots.size();}
    ItemStack getItem(int i){return slots.get(i);}
}
class ShipYardSavedData {
    boolean dirty;
    PlayerYardProfile a=new PlayerYardProfile();
    static ShipYardSavedData get(ShipYardSavedData d){return d;}
    PlayerYardProfile profile(int id){return a;}
    void setDirty(){dirty=true;}
}
class ServerPlayer {
    ShipYardSavedData server=new ShipYardSavedData();
    Inventory bag=new Inventory();
    int getUUID(){return 1;}
    Inventory getInventory(){return bag;}
    int serverLevel(){return 0;}
    void drop(ItemStack s,boolean flag){throw new AssertionError("unexpected drop");}
}
class PostSites {static boolean groundReady(int l,SupplyPost p){return true;}}
class SupplyPost {
    Map<Integer,SupplyUnit> pool=new HashMap<>();
    String offer(){return "rseji";}
    int squadLot(){return 0;}
}
class SupplyBook {boolean room(SupplyPost p,String m,int n){return true;} void setDirty(){}}
class SupplyUnit {
    int id=1; SupplyUnit roster=this;
    SupplyUnit(String m,boolean hire){} void putInt(String s,int n){}
}
class ShipYardConfig {
""" + re.search(r"public static final int STACK_TO_CHEQUE = .*?;",config)[0] + """
}
class ChequeCurrency {
    static final Item single=new Item(),bundle=new Item();
    static Item chequeItem(){return single;}
    static Item stackItem(){return bundle;}
    static boolean itemsPresent(){return true;}
""" + section(cur,"public static long payable","public static Item chequeItem") + section(
    cur,"public static int balanceInInventory","    /** 背包主栏") + section(
    cur,"public static boolean tryTake","    /** 点数掉在地上") + cur[cur.index("public static void giveChequePoints"):] + """
class PaymentCheck {
    static Set<String> INF=Set.of("infantry");
    static int remaining(int l,SupplyPost p,boolean v){return 0;}
    static void hired(SupplyPost p,boolean v,long now){}
""" + re.search(r"static final Map<String,Integer> PRICE=.*?;",rules)[0] + re.search(
    r"static int price.*",rules)[0] + section(ops,"static String charge","static int remaining") + section(
    ops,"static String hire","static String buy") + """
    static void run(long balance,int bundles,int singles,boolean ok,long left,int cash){
        ServerPlayer p=new ServerPlayer();
        p.server.a.pendingBalance=balance;
        for(int n=bundles;n>0;n-=64) assert p.bag.add(new ItemStack(ChequeCurrency.bundle,Math.min(64,n)));
        if(singles>0) assert p.bag.add(new ItemStack(ChequeCurrency.single,singles));
        SupplyPost post=new SupplyPost();
        String result=hire(p,new SupplyBook(),post,true);
        assert result.isEmpty()==ok && p.server.dirty==ok && post.pool.size()==(ok?1:0);
        assert p.server.a.pendingBalance==left && ChequeCurrency.balanceInInventory(p.bag)==cash;
        if(!ok) assert result.contains("/myship deposit");
    }
    public static void main(String[] args){
        assert price("rseji")==22000;
        run(25000,0,0,true,3000,0);
        run(10000,1333,3,true,0,0);
        run(10000,1333,2,false,10000,11999);
        run(0,2304,0,false,0,20736);
        run(21998,1,0,true,0,7);
        run(25000,1,0,true,3000,9);
        System.out.println("PASS 6 hire payments including shortfall, change, priority and 36 full slots");
    }
}
"""
with TemporaryDirectory() as tmp:
    Path(tmp, "PaymentCheck.java").write_text(java, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "PaymentCheck.java"], cwd=tmp, check=True)
    subprocess.run(["java", "-ea", "PaymentCheck"], cwd=tmp, check=True)
