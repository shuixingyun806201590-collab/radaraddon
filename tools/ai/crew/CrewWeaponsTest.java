import com.yourname.radaraddon.crew.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import io.netty.buffer.Unpooled;
import java.util.*;

/** Production inventory, group adapter and wire serializers; run against the real compiled project classpath. */
public final class CrewWeaponsTest {
    private static int checks;
    private static void ok(boolean pass,String why) { checks++;if(!pass) throw new AssertionError(why); }
    private static class Gun implements CrewGunBackend {
        boolean alive=true,ready=true,he,locked,auto;
        int shots,aims,stops,takes,owner,ammo=7;
        final BlockPos pos;
        Gun(int x) { pos=new BlockPos(x,0,0); }
        public boolean present(ServerLevel l,Object s) { return alive; }
        public int owner(ServerLevel l,Object s) { return owner; }
        public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.atCenterOf(pos); }
        public void aim(ServerLevel l,Object s,Vec3 p,long t) { aims++; }
        public boolean fire(ServerLevel l,Object s,long t) { if(!alive || !ready || ammo==0) return false;ammo--;shots++;return true; }
        public void he(ServerLevel l,Object s,boolean value) { if(!locked) he=value; }
        public boolean supportsAmmoSelection(ServerLevel l,Object s) { return true; }
        public boolean selectedHe(ServerLevel l,Object s) { return he; }
        public boolean ammoLocked(ServerLevel l,Object s) { return locked; }
        public boolean automaticFire() { return auto; }
        public int[] rounds(ServerLevel l,Object s,long t) { return new int[]{ammo,3,1}; }
        public CrewGunReadout readout(ServerLevel l,Object s) { return new CrewGunReadout(ready,ammo>0,he,0); }
        public void release(ServerLevel l,Object s,long t,boolean stop) { if(stop) stops++; }
        public void take(ServerLevel l,Object s,long t) { takes++; }
        public BlockPos heldMount(ServerLevel l,Object s) { return pos; }
    }
    public static void main(String[] args) {
        var selection=new CrewWeaponSelection();
        var ids=new ArrayList<String>();for(int i=0;i<4097;i++) ids.add("mount/"+i);
        selection.reconcile(ids);
        for(int i=0;i<ids.size();i++) { ok(selection.selected().equals(ids.get(i)),"cycle every mount without count cap");selection.cycle(ids); }
        ok(selection.selected().equals(ids.get(0)),"cycle wraps");
        ok(!selection.select("otherShip/999",ids) && !selection.toggleMember("otherShip/999",ids),"unlisted ids refused");
        for(String id:ids) ok(selection.toggleMember(id,ids),"unlimited group member");
        ok(selection.useGroup() && selection.active().size()==4097,"large group");
        selection.reconcile(ids.subList(1024,4097));
        ok(selection.active().size()==3073 && selection.selected().equals(ids.get(1024)),"removed entries dropped and fallback deterministic");
        selection.reconcile(List.of());
        ok(selection.active().isEmpty() && !selection.grouped() && !selection.useGroup(),"empty lifecycle");

        var a=new Gun(1);var b=new Gun(2);b.locked=true;b.he=true;b.ready=false;
        var group=new CrewWeaponGroup(List.of(a,b));
        group.take(null,null,1);group.aim(null,null,Vec3.ZERO,1);
        ok(a.takes==1 && b.takes==1 && a.aims==1 && b.aims==1,"aim/take every instance");
        ok(group.fire(null,null,1) && a.shots==1 && b.shots==0,"only ready member fires");
        group.he(null,null,false);
        ok(!a.he && b.he && b.locked,"group ammo choice cannot unlock/change another chamber");
        ok(group.rounds(null,null,1)[0]==6,"shared stores not multiplied by group size");
        ok(group.ownsMount(null,null,a.pos) && group.ownsMount(null,null,b.pos) && !group.ownsMount(null,null,BlockPos.ZERO),"all selected mounts covered by crew hold");
        a.auto=true;ok(!group.automaticFire(null,null),"mixed group cannot auto-fire single-shot weapon");
        b.auto=true;ok(group.automaticFire(null,null),"automatic group");
        b.owner=CrewGunRules.OWNER_HAND;ok(group.owner(null,null)==CrewGunRules.OWNER_HAND,"manual owner blocks group takeover");
        b.alive=false;ok(group.owner(null,null)==CrewGunRules.OWNER_FREE,"missing member has no owner");
        group.release(null,null,2,true);ok(a.stops==1 && b.stops==1,"release every member");

        var live=new ArrayList<CrewWeaponMount>();
        live.add(new CrewWeaponMount("a",Component.literal("First"),a.pos,a));
        live.add(new CrewWeaponMount("b",Component.literal("Second"),b.pos,b));b.alive=true;
        var provider=new Gun(0) {
            public List<CrewWeaponMount> weapons(ServerLevel l,Object s) { return List.copyOf(live); }
        };
        var inventory=new CrewWeaponInventory();
        inventory.refresh(List.of(provider),null,null,0);
        ok(inventory.selected(null,null)==a,"first discovered physical weapon");
        inventory.selection.select("b",inventory.ids());
        ok(inventory.selected(null,null)==b,"different same-type physical weapon");
        b.alive=false;
        ok(inventory.selected(null,null)==CrewGunBackend.NONE,"stale exact slot never falls through to another gun");
        live.remove(1);inventory.refresh(List.of(provider),null,null,20);
        ok(inventory.selected(null,null)==a,"fallback only after discovery reconciles selection");
        live.set(0,new CrewWeaponMount("a",Component.literal("Renamed"),a.pos,new Gun(1)));
        inventory.refresh(List.of(provider),null,null,40);
        ok(inventory.selected(null,null)==a && a.shots==1 && inventory.mounts().get(0).name().getString().equals("Renamed"),"refresh updates labels without replacing bound weapon/cache");
        inventory.forget(1);ok(inventory.mounts().isEmpty(),"lifecycle clears bound inventory");

        for(int action=0;action<=255;action++) {
            var p=new CrewWeaponPacket(0x123456789ABCDEFL,action,"turret_cbc/80000000000",Integer.MAX_VALUE);
            var buf=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponPacket.encode(p,buf);
            ok(p.equals(CrewWeaponPacket.decode(buf)) && !buf.isReadable(),"real intent serializer "+action);buf.release();
        }
        int seen=0;
        for(int page=0;page<=CrewWeaponListPacket.page(Integer.MAX_VALUE,ids.size());page++) {
            var rows=new ArrayList<CrewWeaponOption>();
            for(int i=page*CrewWeaponListPacket.PAGE_SIZE;i<Math.min(ids.size(),(page+1)*CrewWeaponListPacket.PAGE_SIZE);i++) {
                rows.add(new CrewWeaponOption(ids.get(i),Component.literal("Weapon "+i),new BlockPos(i,-3,-i),i%2==0,i%3==0));seen++;
            }
            var p=new CrewWeaponListPacket(9,ids.size(),page,"mount/4096",Component.literal("Last weapon"),true,ids.size(),rows);
            var buf=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponListPacket.encode(p,buf);
            ok(p.equals(CrewWeaponListPacket.decode(buf)) && !buf.isReadable(),"real page serializer "+page);buf.release();
        }
        ok(seen==4097,"pagination reaches every weapon exactly once");
        ok(CrewWeaponListPacket.page(-999,4097)==0 && CrewWeaponListPacket.page(Integer.MAX_VALUE,4097)==512
            && CrewWeaponListPacket.page(Integer.MAX_VALUE,Integer.MAX_VALUE)==268435455,"page bounds and no count cap");
        var bad=new FriendlyByteBuf(Unpooled.buffer());
        bad.writeLong(1);bad.writeVarInt(99);bad.writeVarInt(0);bad.writeUtf("");bad.writeComponent(Component.empty());bad.writeBoolean(false);bad.writeVarInt(0);bad.writeVarInt(9);
        boolean refused=false;try { CrewWeaponListPacket.decode(bad); } catch(IllegalArgumentException expected) { refused=true; }finally { bad.release(); }
        ok(refused,"oversized page rejected before allocating/reading entries");
        for(long epoch:new long[]{0,1,99,Long.MAX_VALUE}) for(int flags=0;flags<64;flags++) {
            var p=new CrewGunPacket(1729,(flags&1)!=0,91,-12,(short)32767,(short)-32768,(flags&2)!=0,
                (flags&4)!=0,(flags&8)!=0,(flags&16)!=0,(flags&32)!=0,epoch);
            var before=new FriendlyByteBuf(Unpooled.buffer());var after=new FriendlyByteBuf(Unpooled.buffer());
            CrewGunPacket.encode(p,before);var encoded=before.copy();
            var q=CrewGunPacket.decode(before);CrewGunPacket.encode(q,after);
            ok(q.weaponEpoch==epoch && !before.isReadable() && io.netty.buffer.ByteBufUtil.equals(encoded,after),"intent epoch and all flags survive serialization");
            before.release();after.release();encoded.release();
        }
        System.out.println("PASS "+checks+" production weapon selection/group/lifecycle/packet checks");
    }
}
