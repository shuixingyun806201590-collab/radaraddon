"""Isolated transaction exercise. Real production queue & Minecraft NBT, fake players, vault and currency."""
from pathlib import Path
import sys
d=Path(sys.argv[1])
d.mkdir(exist_ok=True,parents=True)
src=Path(__file__).resolve().parents[3]/'src/main/java/com/yourname/radaraddon/shipyard'
a=(src/'YardFactory.java').read_text(encoding='utf8')
a=a[:a.index('    static com.mojang.brigadier.builder.')]+'}\n'
a=a[:a.index('    private static void say(')]+'''
    private static void say(ServerPlayer p,String text){}
    private static void button(ServerPlayer p,String label,String action){}
'''+a[a.index('    private void list('):]
a='\n'.join(s for s in a.splitlines() if not s.startswith('import ') or 'net.minecraft.nbt' in s or 'java.util' in s)
a=a.replace('private ','')
(d/'YardFactory.java').write_text(a,encoding='utf8')
(d/'FactoryRules.java').write_bytes((src/'FactoryRules.java').read_bytes())
(d/'FactoryCheck.java').write_text("""
package com.yourname.radaraddon.shipyard;
import net.minecraft.nbt.*;
import java.util.*;
class ServerPlayer{
    final UUID id=UUID.randomUUID();ShipYardSavedData server=new ShipYardSavedData();
    UUID getUUID(){return id;}ServerPlayer getGameProfile(){return this;}String getName(){return "Alice";}
}
class AircraftBlueprint{
    int sizeX=10,sizeY=8,sizeZ=25;
    List<Integer> blocks=List.of(1);String name="Hull";Object taovShipData;
    CompoundTag save(){return new CompoundTag();}
    static AircraftBlueprint load(CompoundTag v){return new AircraftBlueprint();}
}
class ShipYardSavedData{
    Map<Long,UUID> worldClaims=new HashMap<>();
    ArrayList<StoredShipRecord> vault=new ArrayList<>();
    int cap=1;
    int vaultUsed(){return vault.size();}int slotCap(){return cap;}
    static ShipYardSavedData get(ShipYardSavedData d){return d;}
    ShipYardSavedData profile(UUID u){return this;}boolean isBound(long x){return x==1;}
    void appendImportAudit(BlueprintImportAuditEntry e){}void setDirty(){}
}
class BlueprintImportAuditKind{static int PRODUCTION;}
class BlueprintImportAuditEntry{BlueprintImportAuditEntry(Object... a){}}
class StoredShipRecord{UUID storageId;StoredShipRecord(UUID u,UUID o,String n,AircraftBlueprint b){storageId=u;}}
class ChequeCurrency{
    static int paid;static boolean available=true;
    static boolean itemsPresent(){return true;}
    static boolean pay(ShipYardSavedData a,ServerPlayer p,int total){if(!available)return false;paid+=total;return true;}
    static String shortfall(ShipYardSavedData a,ServerPlayer p,int total){return "";}
}
class BlueprintImportScan{
    Object billable;static boolean passed=true;
    static BlueprintImportScan inspect(AircraftBlueprint b){return new BlueprintImportScan();}
    static AircraftBlueprint sanitize(AircraftBlueprint b){return b;}
}
class TaovHarborPriceLookup{
    List<String> rejects=List.of();int total=3500;
    static TaovHarborPriceLookup price(ServerPlayer p,Object bill){return new TaovHarborPriceLookup();}
}
public class FactoryCheck{
    static int checks=0;
    static void check(boolean ok){if(!ok)throw new AssertionError(checks);checks++;}
    static UUID offer(YardFactory f,ServerPlayer p,int n){
        f.quote(p,1,n,true);return f.offers.get(p.id).getUUID("token");
    }
    public static void main(String[] argv) throws Exception{
        for(int used=0;used<=8;used++)for(int count=-1;count<=10;count++)
            check((FactoryRules.total(used,count,3500)>0)==(count>0&&used+count<=8));
        check(FactoryRules.total(0,8,500000000)==-1);
        check(FactoryRules.minutes(100000,100000,100000)==180);
        check(FactoryRules.unit(180,48000)==48000);
        check(FactoryRules.unit(30,1)==3000);
        check(FactoryRules.stage(100,100,30)==5);
        var f=new YardFactory();var p=new ServerPlayer();var q=new ServerPlayer();
        f.register(p,1,new AircraftBlueprint());
        check(f.books.isEmpty());
        p.server.worldClaims.put(1L,p.id);f.register(p,1,new AircraftBlueprint());
        f.quote(q,1,1,false);check(f.offers.isEmpty());
        var other=new YardFactory();other.quote(p,1,1,false);check(other.offers.isEmpty());
        var id=offer(f,p,1);f.offers.get(p.id).putLong("until",0);f.pay(p,id);check(ChequeCurrency.paid==0);
        ChequeCurrency.available=false;f.pay(p,offer(f,p,1));check(ChequeCurrency.paid==0);
        ChequeCurrency.available=true;
        id=offer(f,p,8);f.pay(q,id);check(ChequeCurrency.paid==0);
        f.pay(p,id);int paid=ChequeCurrency.paid;check(paid>0);f.pay(p,id);check(ChequeCurrency.paid==paid);
        f.quote(p,1,1,false);check(f.offers.isEmpty());
        var jobs=f.book(p).getList("jobs",10);check(jobs.size()==8);
        f.register(p,1,new AircraftBlueprint());f.forget(p,1);
        check(f.book(p).getList("plans",10).size()==1);
        for(int i=1;i<8;i++)check(jobs.getCompound(i).getLong("end")>jobs.getCompound(i-1).getLong("end"));
        f.collect(p,1);check(p.server.vault.isEmpty());
        for(int i=0;i<8;i++)jobs.getCompound(i).putLong("end",1);
        var tag=new CompoundTag();f.save(tag);
        var bytes=new java.io.ByteArrayOutputStream();NbtIo.writeCompressed(tag,bytes);
        var g=new YardFactory();g.load(NbtIo.readCompressed(new java.io.ByteArrayInputStream(bytes.toByteArray())));
        g.collect(q,1);check(q.server.vault.isEmpty());
        BlueprintImportScan.passed=false;g.collect(p,1);check(p.server.vault.isEmpty());
        BlueprintImportScan.passed=true;g.collect(p,1);g.collect(p,1);g.collect(p,2);
        check(p.server.vault.size()==1 && g.book(p).getList("jobs",10).size()==7);
        p.server.cap=10;g.collect(p,1);check(p.server.vault.size()==1);
        g.collect(p,2);check(p.server.vault.size()==2);
        for(int j=3;j<=8;j++)g.collect(p,j);
        g.forget(p,1);check(g.book(p).getList("plans",10).isEmpty());
        System.out.println("PASS "+checks+" queue, ownership, payment, world, NBT and collection checks");
    }
}
""",encoding='utf8')
