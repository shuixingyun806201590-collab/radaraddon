import com.yourname.radaraddon.crew.*;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import io.netty.buffer.Unpooled;
import java.io.*;
import java.util.*;

/** Actual production profiles, NbtIo, Create transforms, edit rules, inventory, fire router and wire codecs. No game-world claim. */
public final class CrewWeaponConfigTest {
    private static int checks;
    private static void ok(boolean pass,String why) { checks++;if(!pass) throw new AssertionError(why); }
    private static final class Gun implements CrewGunBackend {
        boolean ready=true,alive=true,accept=true;
        int attempts,shots;
        public boolean present(ServerLevel l,Object s) { return alive; }
        public int owner(ServerLevel l,Object s) { return CrewGunRules.OWNER_FREE; }
        public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.ZERO; }
        public void aim(ServerLevel l,Object s,Vec3 p,long t) {}
        public boolean fire(ServerLevel l,Object s,long t) { attempts++;if(!alive || !ready || !accept) return false;shots++;return true; }
        public CrewGunReadout readout(ServerLevel l,Object s) { return new CrewGunReadout(ready,true,false,0); }
        public void he(ServerLevel l,Object s,boolean he) {}
        public int[] rounds(ServerLevel l,Object s,long t) { return new int[]{10,0,0}; }
        public void release(ServerLevel l,Object s,long t,boolean stop) {}
    }
    private static CrewWeaponMount mount(BlockPos pos,CrewGunBackend gun) {
        return new CrewWeaponMount(CrewWeaponMount.id("rack",pos),Component.literal("Rack"),pos,gun);
    }
    public static void main(String[] args) throws Exception {
        Direction[] facing={Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST};
        var frame=new CrewWeaponFrame(new BlockPos(123456,71,-654321),Direction.WEST);
        var config=new CrewWeaponConfig();config.ensureGroup();var first=config.current();
        first.name="对空 🔧";first.sequential=true;config.revision=97;
        for(int i=0;i<4097;i++) first.members.add(new CrewWeaponRef("rack",new BlockPos(i,2,-i),true));
        config.selected=first.members.iterator().next();config.grouped=true;
        for(int i=0;i<128;i++) { var g=config.create("组 "+i);g.members.add(config.selected); }
        config.chooseGroup(first.id);
        var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(config.save(),bytes);
        var loaded=CrewWeaponConfig.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        ok(loaded.save().equals(config.save()),"compressed real NBT roundtrip retains all groups/members/order/mode/selection");
        ok(loaded.groups.size()==129 && loaded.current().members.size()==4097,"no weapons/groups count cap");
        loaded.current().members.clear();loaded.current().name="clone";
        ok(config.current().members.size()==4097 && config.current().name.equals("对空 🔧"),"copy has no shared mutable group/NBT state");
        ok(config.save().getAllKeys().equals(Set.of("Version","Revision","Selected","Group","Grouped","Groups")),"only profile choices persisted");
        var snapshot=config.save();
        for(var dir:facing) {
            var to=new CrewWeaponFrame(new BlockPos(-12345,-8,77777),dir);var copy=config.rebase(frame,to);
            ok(copy.rebase(to,frame).save().equals(snapshot),"rebasing all replicas roundtrips");
            var it=copy.current().members.iterator();
            for(var ref:config.current().members) ok(ref.resolve(frame).equals(it.next().resolve(to)),"every replica addresses same physical mount");
        }
        for(var dir:facing) for(var axis:Direction.Axis.values()) for(var rotation:Rotation.values()) for(var mirror:Mirror.values()) {
            var transform=new StructureTransform(new BlockPos(900,-11,444),axis,rotation,mirror);
            // Destination is the state already transformed by Create. Horizontal seats retain a horizontal direction.
            var target=transform.rotateFacing(transform.mirrorFacing(dir));if(target.getAxis().isVertical()) target=dir;
            var from=new CrewWeaponFrame(BlockPos.ZERO,dir);var to=new CrewWeaponFrame(BlockPos.ZERO,target);
            var sample=new CrewWeaponConfig();sample.ensureGroup();sample.grouped=true;
            for(int x=-1;x<=1;x++) for(int y=-1;y<=1;y++) for(int z=-1;z<=1;z++) sample.current().members.add(new CrewWeaponRef("rack",new BlockPos(x,y,z),true));
            sample.selected=sample.current().members.iterator().next();var tag=sample.save();tag.putString("Forward",dir.getName());
            var transformed=CrewWeaponConfig.read(CrewArmamentTransform.apply(tag,transform,target));
            var it=transformed.current().members.iterator();
            for(var ref:sample.current().members) {
                var absolute=from.absolute(ref.offset());
                // Difference of transformed block positions exercises Create's centering/translation independently of production linear-vector path.
                var expected=transform.apply(absolute).subtract(transform.apply(BlockPos.ZERO));
                ok(to.absolute(it.next().offset()).equals(expected),"Create rotation/mirror reference follows actual transformed block grid");
            }
            ok(tag.getString("Forward").equals(dir.getName()),"transform does not mutate source blueprint NBT");
            ok(transformed.selected.equals(transformed.current().members.iterator().next()),"selected reference transformed consistently");
        }
        var a=new Gun();var b=new Gun();var c=new Gun();var sequence=new CrewWeaponGroup(List.of(a,b,c),true);
        for(int i=0;i<300;i++) { ok(sequence.fire(null,null,i),"sequential shot succeeds");ok(a.shots==(i+3)/3 && b.shots==(i+2)/3 && c.shots==(i+1)/3,"one shot per request and round-robin order"); }
        b.ready=false;c.accept=false;
        ok(sequence.fire(null,null,301) && a.shots==101,"next first member fires");
        ok(sequence.fire(null,null,302) && a.shots==102 && b.shots==100 && c.shots==100 && c.attempts==101,"skip not-ready and failed actual launch without consuming turn");
        a.alive=false;c.accept=false;int count=a.shots+b.shots+c.shots;
        ok(!sequence.fire(null,null,303) && count==a.shots+b.shots+c.shots,"no success with absent or rejected members");
        a.alive=true;b.ready=true;c.accept=true;
        new CrewWeaponGroup(List.of(a,b,c),false).fire(null,null,304);
        ok(a.shots==103 && b.shots==101 && c.shots==101,"salvo still routes one actual call to each ready member");

        var live=new ArrayList<CrewWeaponMount>();var ma=mount(frame.origin().offset(2,0,3),a);var mb=mount(frame.origin().offset(-4,1,5),b);
        live.add(ma);live.add(mb);
        CrewGunBackend provider=new CrewGunBackend() {
            public List<CrewWeaponMount> weapons(ServerLevel l,Object s) { return List.copyOf(live); }
            public boolean present(ServerLevel l,Object s) { return false; }
            public int owner(ServerLevel l,Object s) { return 0; }
            public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.ZERO; }
            public void aim(ServerLevel l,Object s,Vec3 p,long t) {}
            public boolean fire(ServerLevel l,Object s,long t) { return false; }
            public void he(ServerLevel l,Object s,boolean h) {}
            public int[] rounds(ServerLevel l,Object s,long t) { return new int[3]; }
            public CrewGunReadout readout(ServerLevel l,Object s) { return new CrewGunReadout(false,false,false,0); }
            public void release(ServerLevel l,Object s,long t,boolean stop) {}
        };
        var inventory=new CrewWeaponInventory();inventory.refresh(List.of(provider),null,null,0);
        var edits=new CrewWeaponConfig();edits.apply(inventory,frame);
        ok(inventory.selected(null,null)==a,"new vehicle selects first available weapon");
        ok(!CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.SELECT,"rack/foreign"),"unknown weapon cannot enter profile");
        ok(CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.SELECT,mb.id()),"select actual second weapon");edits.apply(inventory,frame);
        ok(inventory.selected(null,null)==b,"saved selection uses exact physical instance");
        for(var m:live) CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.TOGGLE_GROUP,m.id());
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.USE_GROUP,"");edits.apply(inventory,frame);
        ok(inventory.selected(null,null) instanceof CrewWeaponGroup,"saved group becomes bound production group");
        var saved=edits.save();live.clear();inventory.refresh(List.of(provider),null,null,20);edits.apply(inventory,frame);
        ok(inventory.selected(null,null)==CrewGunBackend.NONE && edits.save().equals(saved) && inventory.selection.grouped(),"temporary unload retains group, no fallback shot");
        var replacement=new Gun();live.add(mount(mb.position(),replacement));inventory.refresh(List.of(provider),null,null,40);edits.apply(inventory,frame);
        ok(inventory.selected(null,null)==replacement,"reappearing same id replaces dead bound cache");
        edits.grouped=false;edits.selected=CrewWeaponRef.of(ma,frame);edits.apply(inventory,frame);
        ok(inventory.selected(null,null)==CrewGunBackend.NONE,"missing saved single gun cannot silently select another");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.NEXT,"");edits.apply(inventory,frame);
        ok(inventory.selected(null,null)==replacement,"explicit next selects an available weapon");
        String groupId=edits.group;long revision=edits.revision;
        ok(CrewWeaponEdits.current(edits,groupId,revision),"current client config accepted");edits.revision++;
        ok(!CrewWeaponEdits.current(edits,groupId,revision),"stale concurrent revision refused");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.CREATE_GROUP," \n对空§\t"+"🔧".repeat(40));
        ok(edits.current().name.codePointCount(0,edits.current().name.length())<=32 && !edits.current().name.contains("§") && !edits.current().name.contains("\n"),"Unicode name bounded, controls/format stripped");
        ok(!CrewWeaponEdits.current(edits,groupId,edits.revision),"different viewed group refused even at same revision");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.PREV_GROUP,"");
        ok(edits.group.equals(groupId) && edits.grouped,"browse saved groups changes active group");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.TOGGLE_MODE,"");ok(edits.current().sequential,"mode stored independently");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.CLEAR_GROUP,"");edits.apply(inventory,frame);
        ok(edits.grouped && inventory.selected(null,null)==CrewGunBackend.NONE,"explicitly empty active group never falls through");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.DELETE_GROUP,"");
        CrewWeaponEdits.apply(edits,inventory,frame,CrewWeaponPacket.DELETE_GROUP,"");
        ok(edits.groups.size()==1 && edits.current().members.isEmpty() && !edits.grouped,"delete last group leaves usable empty default");
        for(int action=0;action<=CrewWeaponPacket.CLEAR_GROUP;action++) {
            var request=new CrewWeaponPacket(99,action,"对空 🔧",512,groupId,Long.MAX_VALUE);
            var buf=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponPacket.encode(request,buf);
            ok(CrewWeaponPacket.decode(buf).equals(request) && !buf.isReadable(),"real action/group/revision wire roundtrip");buf.release();
        }
        var info=new CrewWeaponGroupInfo(groupId,"🔧".repeat(32),128,129,4097,1,true,Long.MAX_VALUE);
        var page=new CrewWeaponListPacket(88,1,0,mb.id(),Component.literal("Rack"),true,1,List.of(new CrewWeaponOption(mb.id(),mb.name(),BlockPos.ZERO,true,true)),info);
        var buf=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponListPacket.encode(page,buf);
        ok(CrewWeaponListPacket.decode(buf).equals(page) && !buf.isReadable(),"real group info packet keeps offline count/Unicode/mode/revision");buf.release();
        var malformed=new CompoundTag();malformed.putInt("Version",1);malformed.putLong("Revision",-9);
        var malformedConfig=CrewWeaponConfig.read(malformed);
        ok(malformedConfig.revision==0 && malformedConfig.selected==null && malformedConfig.groups.size()==1,"malformed missing fields recover empty default");
        var refTag=new CompoundTag();refTag.putString("Family","x".repeat(160));refTag.putBoolean("Addressed",true);
        ok(CrewWeaponRef.read(refTag)==null,"addressed family reserves space for position on wire");
        System.out.println("PASS "+checks+" production profile/NBT/Create transform/group editing/fire/wire checks");
    }
}
