package com.yourname.radaraddon.eventveh;
import com.yourname.radaraddon.cannon.*;
import net.minecraft.nbt.*;
import java.util.*;
import java.io.*;
public final class LibraryTest {
 static int n;
 static void ok(boolean b){if(!b)throw new AssertionError("failed "+n);n++;}
 private List<LibraryTest> extras=new ArrayList<>();
 private Map<Long,List<?>> entities=new LinkedHashMap<>();
 private byte[] data; private String key;
 public byte[] getBytes(){return data;}
 public String getFirst(){return key;}
 public LibraryTest getSecond(){return this;}
 public List<LibraryTest> getExtraData(){return extras;}
 public void setEntityData(Map<Long,List<?>> e){entities=e;}
 public void setExtraData(List<LibraryTest> d){extras=d;}
 static LibraryTest row(String key,CompoundTag tag)throws Exception{
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  NbtIo.writeCompressed(tag,out);
  var row=new LibraryTest(); row.data=out.toByteArray(); row.key=key;return row;
 }
 static void clean()throws Exception{
  var fn=EventBlueprint.class.getDeclaredMethod("cleanExtras",Object.class); fn.setAccessible(true);
  var doc=new LibraryTest(); doc.entities.put(4L,List.of("example"));
  var t=new CompoundTag(); t.put("connections_VEntities",new ListTag()); doc.extras.add(row("connections",t));
  doc.extras.add(row("SavedAttachments",t));doc.extras.add(row("empty",new CompoundTag()));
  fn.invoke(null,doc);
  ok(doc.entities.isEmpty());ok(doc.extras.size()==1);ok(doc.extras.get(0).key.equals("connections"));
  fn.invoke(null,doc);ok(doc.extras.size()==1);
  t.putInt("ammo",4);
  doc.extras.add(row("danger",t));
  try {fn.invoke(null,doc);ok(false);}catch(java.lang.reflect.InvocationTargetException e){ok(e.getCause() instanceof IllegalArgumentException);}
 }
 static void pairing(){
  long[] ids={127,23,3};
  var owner=UUID.randomUUID();
  var old=new CompoundTag();
  old.putLongArray("S",ids);old.putLong("primary",23);old.putUUID("P",owner);
  ok(EventService.legacy(old));
  var before=old.copy();new EventService(old);ok(old.equals(before));
  var parts=new ListTag();parts.add(new CompoundTag());old.put("hulls",parts);
  before=old.copy();new EventService(old);ok(old.equals(before));
  old.putString("team","blue");ok(!EventService.legacy(old));
  var live=new HashMap<Long,UUID>();var retiring=new CompoundTag();
  live.put(23L,owner);ok(EventFleet.managed(23L,live,retiring));
  ok(!EventFleet.managed(24L,live,retiring));
  live.remove(23L);retiring.putString("23","example:match");
  ok(EventFleet.managed(23L,live,retiring));
  retiring.remove("23");ok(!EventFleet.managed(23L,live,retiring));
  ok(!EventFleet.managed(0L,live,retiring));
  ok(EventService.paired(ids,23,ids.clone()));
  ok(!EventService.paired(ids,2,ids));
  ok(!EventService.paired(ids,23,new long[]{127,23}));
  ok(!EventService.paired(ids,23,new long[]{3,23,127}));
  for (long[] invalid:new long[][]{{},{1,1},{0,1},{-1,1},new long[65]}) ok(!EventService.paired(invalid,1,invalid));
 }
 static int onboard(List<CannonMagazine> mags,CannonAmmo a){int n=0;for(var g:mags)for(int i=0;i<g.rounds();i++)if(g.at(i)==a)n++;return n;}
 static int stock(List<CannonMagazine> mags,CannonAmmo a,int allotment){
  int available=EventRearm.budget(allotment,AircraftCannonRules.CAPACITY,onboard(mags,a)),total=0;
  for(var g:mags)while(available>0){int took=g.refill(a,AircraftCannonRules.remaining(available));if(took==0)break;available-=took;total+=took;}
  return total;
 }
 static void rearm(){
  ok(EventRearm.budget(-1,1,0)==0);ok(EventRearm.budget(Integer.MAX_VALUE,250,0)==Integer.MAX_VALUE);
  ok(EventRearm.requested(2,2,250,0,250)==250);
  ok(EventRearm.requested(2,2,250,3,17)==17);
  ok(EventRearm.requested(0,0,250,0,250)==0);
  ok(EventRearm.requested(1,2,250,30,250)==95);
  ok(EventRearm.requested(2,3,0,2,5)==0);
  var rnd=new Random(819L);
  for(int sample=0;sample<500;sample++){
   var guns=new ArrayList<CannonMagazine>();for(var p:AircraftCannonProfile.values()){
    var g=new CannonMagazine(p);g.restore(0,null);ok(g.rounds()==0);guns.add(g);
   }
   for(int pass=0;pass<8;pass++){
    for(var g:guns)for(int i=rnd.nextInt(50);i>0;i--)g.consume();
    for(var a:CannonAmmo.values()){
     int n=1+rnd.nextInt(3),before=onboard(guns,a);
     int added=stock(guns,a,n);ok(added>=0&&added<=Math.max(0,n*250-before));ok(onboard(guns,a)==added+before);
     ok(stock(guns,a,n)==0);
    }
   }
  }
 }
 public static void main(String[]args)throws Exception{
  clean();pairing();rearm();System.out.println("library checks "+n);
 }
}
