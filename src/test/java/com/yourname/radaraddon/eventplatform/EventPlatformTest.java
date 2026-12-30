package com.yourname.radaraddon.eventplatform;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.scores.Scoreboard;
import org.junit.Test;
import static org.junit.Assert.*;

public class EventPlatformTest {
    @Test public void temporaryTeamsUseMembershipEvenWhenPlayerNameIsAlsoATeam() {
        var board=new Scoreboard();
        var sameName=board.addPlayerTeam("Pilot");
        var original=board.addPlayerTeam("before");
        var event=board.addPlayerTeam(EventRoster.key(2,"red"));
        board.addPlayerToTeam("Pilot",original);
        board.addPlayerToTeam("Other",sameName);
        EventRoster.assign(board,"Pilot",null);
        assertNull(board.getPlayersTeam("Pilot"));
        EventRoster.assign(board,"Pilot",event);
        assertSame(event,board.getPlayersTeam("Pilot"));
        EventRoster.assign(board,"Pilot",original);
        assertSame(original,board.getPlayersTeam("Pilot"));
        assertSame(sameName,board.getPlayersTeam("Other"));
        assertTrue(event.getPlayers().isEmpty());
    }

    @Test public void returningSeatCountsOnlyOtherOnlineMembersOfThisTeamAndRound() {
        var d=new EventPlatformSavedData();
        d.active=true;
        d.round=4;
        d.limit=1;
        var returning=new EventMember(UUID.randomUUID(),4,"Pilot",new CompoundTag());
        var replacement=new EventMember(UUID.randomUUID(),4,"Second",new CompoundTag());
        var old=new EventMember(UUID.randomUUID(),3,"Old",new CompoundTag());
        var rival=new EventMember(UUID.randomUUID(),4,"Rival",new CompoundTag());
        returning.team=replacement.team=old.team="red";
        rival.team="blue";
        for (var m:new EventMember[]{returning,replacement,old,rival}) d.members.put(m.id,m);
        assertFalse(EventRoster.fullOnReturn(d,returning,Stream.of(returning.id,old.id,rival.id)));
        assertTrue(EventRoster.fullOnReturn(d,returning,Stream.of(replacement.id,returning.id)));
        d.limit=2;
        assertFalse(EventRoster.fullOnReturn(d,returning,Stream.of(replacement.id,returning.id)));
    }

    @Test public void membershipSurvivesRestartAndDoesNotEnterAnotherMatch() {
        var d=new EventPlatformSavedData();
        d.active=true;
        d.round=17;
        d.limit=24;
        d.refill=72;
        d.maxSpeed=145;
        d.rscore=9;
        d.bscore=4;
        d.kit.put("minecraft:arrow",32);
        d.blue.center=new BlockPos(-320,95,4);
        d.blue.hasCenter=true;
        d.blue.dim="minecraft:overworld";
        d.fleet.putLong("id",91);
        d.air.putInt("remaining",3);
        var id=UUID.randomUUID();
        var bag=new CompoundTag();
        bag.putInt("selected",8);
        bag.putString("team","before");
        var m=new EventMember(id,d.round,"测试员",bag);
        m.team="blue";
        m.attacker=UUID.randomUUID();
        m.damagedAt=300;
        m.countdown=40;
        m.kills=3;
        d.members.put(id,m);
        var wire=d.save(new CompoundTag());
        d.fleet.putLong("id",7);
        var copy=EventPlatformSavedData.load(wire);
        assertEquals(91,copy.fleet.getLong("id"));
        assertEquals(3,copy.air.getInt("remaining"));
        assertEquals(24,copy.limit);
        assertEquals(72,copy.refill);
        assertEquals(145,copy.maxSpeed);
        assertEquals(9,copy.rscore);
        assertEquals(4,copy.bscore);
        assertEquals(32,copy.kit.get("minecraft:arrow").intValue());
        assertEquals(4,copy.presets.size());
        assertEquals(d.blue.center,copy.blue.center);
        assertTrue(copy.blue.hasCenter);
        var restored=copy.member(id);
        assertNotNull(restored);
        assertEquals(bag,restored.original);
        assertEquals(3,restored.kills);
        assertEquals(0,restored.countdown);
        assertEquals(m.attacker,restored.attacker);
        assertEquals(m.damagedAt,restored.damagedAt);
        assertFalse(restored.view().contains("original"));
        assertFalse(restored.view().contains("attacker"));
        copy.active=false;
        assertNull(copy.member(id));
        copy.active=true;
        copy.round++;
        assertNull(copy.member(id));
        assertEquals(bag,copy.members.get(id).original);
    }

    @Test public void limitsZonesAndCredit() {
        assertTrue(EventRules.full(8,9,8,false));
        assertTrue(EventRules.full(4,3,8,true));
        assertFalse(EventRules.full(4,4,8,true));
        assertFalse(EventRules.full(4,3,8,false));
        assertTrue(EventRules.inside(-54,100.999,-50,96,4));
        assertFalse(EventRules.inside(-54.001,99,-50,96,4));
        assertFalse(EventRules.inside(-54,101,-50,96,4));
        assertFalse(EventRules.inside(Double.NaN,0,0,0,4));
        assertEquals(5*20,EventRules.DEPLOY_TICKS);
        assertTrue(EventRules.credit(700,200));
        assertFalse(EventRules.credit(701,200));
        assertFalse(EventRules.credit(701,702));
        assertFalse(EventRules.credit(1,-1));
    }

    @Test public void audienceAndBroadcastParsing() {
        var b=EventConsole.parseBroadcast("red alert 返回基地 整备");
        assertEquals("red",b.getString("audience"));
        assertEquals("返回基地 整备",b.getString("text"));
        assertEquals("warn",EventConsole.parseBroadcast("集合").getString("level"));
        assertNull(EventConsole.parseBroadcast("red bad 错误指令"));
        assertNull(EventConsole.parseBroadcast(" "));
        assertNull(EventConsole.parseBroadcast("测".repeat(181)));
        for (String team : new String[]{"red","blue",""}) {
            assertTrue(EventRules.accepts("all",team));
            assertEquals(team.isEmpty(),EventRules.accepts("spec",team));
            assertEquals(team.equals("red"),EventRules.accepts("red",team));
            assertEquals(team.equals("blue"),EventRules.accepts("blue",team));
            assertFalse(EventRules.accepts("unknown",team));
        }
    }

    @Test public void formAndPreviewRoundTrip() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var fields=new CompoundTag();
            fields.putLong("ship",1L<<56);
            fields.putInt("seq",432);
            fields.putDouble("x",-63.75);
            fields.putBoolean("official",true);
            fields.putString("name","训练机");
            EventRequest.encode(new EventRequest("fleet_check",fields),buf);
            var form=EventRequest.decode(buf);
            assertEquals("fleet_check",form.op());
            assertEquals(fields,form.args());
            assertEquals(0,buf.readableBytes());
            fields.putIntArray("points",new int[8192*3]);
            EventUpdate.encode(new EventUpdate("fleet_preview",fields),buf);
            assertEquals(fields,EventUpdate.decode(buf).data());
            assertEquals(0,buf.readableBytes());
            assertThrows(IllegalArgumentException.class,()->EventRequest.encode(new EventRequest("kit",fields),buf));
        } finally { buf.release(); }
    }

    @Test public void invalidFormsCannotReachServerHandlers() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeUtf("join").writeVarInt(17);
            assertThrows(IllegalArgumentException.class,()->EventRequest.decode(buf));
            buf.clear();
            buf.writeUtf("fleet_spawn").writeVarInt(1).writeUtf("x").writeByte(6).writeDouble(Double.NaN);
            assertThrows(IllegalArgumentException.class,()->EventRequest.decode(buf));
            buf.clear();
            buf.writeZero(2049);
            assertThrows(IllegalArgumentException.class,()->EventRequest.decode(buf));
        } finally { buf.release(); }
    }
}
