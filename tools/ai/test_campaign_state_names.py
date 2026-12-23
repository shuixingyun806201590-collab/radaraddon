#!/usr/bin/env python3
"""JRN-1 (user 11-17 "234做了吧"): the campaign's files keep block states by name (campaign/CampaignStateNames), not by the number the
game gives a state while it runs - that number follows the order blocks were registered in and moves when a mod is added, taken out
or updated. The real CampaignStateNames and the real CampaignRoadJournal (the roads' and towns' journals) compiled on the city build
double (test_campaign_city_build.py) with a block registry whose numbers this test can move:
 1. a journal saved, every state's number then moved (two blocks of another mod registered before them), read back: the same states;
 2. a file by name is not marked to be written again;
 3. a file of the old version (the numbers themselves) read as it was, marked, and written anew by name (version 2) at the next save;
 4. a name this game does not know read as air;
 5. nothing recorded (-1) stays -1.
Mutants: "numbers" (the palette writes the numbers: check 1 must fail), "no-upgrade" (an old file not marked: check 3 must fail).
CampaignScars, CampaignCityRepair and CampaignRoadCraters use the same two calls (CampaignStateNames.Out / read); their doubles
(test_campaign_village_scars, test_city_repair) run on a stand-in. Needs a JDK and VILLAGE_TEST_CLASSPATH (fastutil)."""
import importlib.util, os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
spec = importlib.util.spec_from_file_location('city_build', ROOT / 'tools/ai/test_campaign_city_build.py')
cb = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cb)
STUB = dict(cb.STUB)
STUB.pop(PACKAGE + '.CampaignStateNames')                 # the real one
BLOCK = 'net.minecraft.world.level.block.Block'
assert 'static final java.util.List<net.minecraft.world.level.block.state.BlockState> IDS' in STUB[BLOCK]
STUB[BLOCK] = STUB[BLOCK].replace('static final java.util.List<net.minecraft.world.level.block.state.BlockState> IDS',
                                  'public static final java.util.List<net.minecraft.world.level.block.state.BlockState> IDS')
STUB['net.minecraft.commands.arguments.blocks.BlockStateParser'] = '''public class BlockStateParser{public record Result(net.minecraft.world.level.block.state.BlockState blockState){}
public static String serialize(net.minecraft.world.level.block.state.BlockState s){return "minecraft:"+s.getBlock().id;}
public static Result parseForBlock(Object lookup,String s,boolean nbt)throws Exception{for(net.minecraft.world.level.block.state.BlockState b:net.minecraft.world.level.block.Block.IDS)if(("minecraft:"+b.getBlock().id).equals(s))return new Result(b);throw new Exception("unknown block "+s);}}'''
REG = 'net.minecraft.core.registries.BuiltInRegistries'
assert 'public static class Reg{' in STUB[REG]
STUB[REG] = STUB[REG].replace('public static class Reg{', 'public static class Reg{public Object asLookup(){return null;}', 1)

HARNESS = '''package com.yourname.radaraddon.campaign;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
public class StateNamesCheck {
    static int fails;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }
    static BlockState at(int id) { return Block.stateById(id); }
    static DataOutputStream file(Path f) throws IOException { Files.createDirectories(f.getParent()); return new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(f))); }
    static int version(Path f) throws IOException { try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(f)))) { in.readInt(); return in.readInt(); } }
    public static void main(String[] a) throws Exception {
        Path root = Files.createTempDirectory("jrn1");
        net.minecraft.server.MinecraftServer.root = root;
        net.minecraft.server.level.ServerLevel l = new net.minecraft.server.level.ServerLevel();
        Path dir = root.resolve("data").resolve("radaraddon_campaign_roads");
        BlockState air = Blocks.AIR.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), coarse = Blocks.COARSE_DIRT.defaultBlockState(),
                gravel = Blocks.GRAVEL.defaultBlockState(), log = Blocks.OAK_LOG.defaultBlockState();
        for (BlockState s : new BlockState[]{air, dirt, coarse, gravel, log}) Block.getId(s);
        BlockPos p1 = new BlockPos(1, 64, 2), p2 = new BlockPos(3, 65, 4), p3 = new BlockPos(5, 66, 6), p4 = new BlockPos(7, 67, 8);
        // 1, 2, 5: saved, the numbers moved, read back
        CampaignRoadJournal j = new CampaignRoadJournal(7);
        j.note(p1, dirt, gravel); j.note(p2, log, coarse); j.note(p3, air, gravel);
        j.placed.put(p4.asLong(), Block.getId(dirt));                  // nothing recorded before it (prior -1)
        j.dirty = true;
        j.save(l.getServer());
        CampaignFileWriter.flush();                                     // CAMP-PERF: the write runs on its own thread; a server stop flushes it before any restart
        Block.IDS.add(1, new BlockState(new Block("othermod_a")));
        Block.IDS.add(1, new BlockState(new Block("othermod_b")));
        CampaignRoadJournal k = new CampaignRoadJournal(7);
        k.load(l);
        check(at(k.prior.get(p1.asLong())) == dirt && at(k.placed.get(p1.asLong())) == gravel && at(k.prior.get(p2.asLong())) == log
                && at(k.placed.get(p2.asLong())) == coarse && at(k.prior.get(p3.asLong())) == air && at(k.placed.get(p3.asLong())) == gravel,
                "1 the journal read back by name after every state's number moved (" + k.placed.size() + " entries)");
        check(!k.dirty, "2 a file by name not marked to be written again");
        check(k.prior.get(p4.asLong()) == -1 && at(k.placed.get(p4.asLong())) == dirt, "5 nothing recorded stays -1");
        // 3: an old file (version 1: the numbers themselves, of this run)
        try (DataOutputStream out = file(dir.resolve("zone-8.bin"))) {
            out.writeInt(0x52445231); out.writeInt(1); out.writeInt(1);
            out.writeLong(p1.asLong()); out.writeInt(Block.getId(log)); out.writeInt(Block.getId(coarse));
        }
        CampaignRoadJournal o = new CampaignRoadJournal(8);
        o.load(l);
        boolean read = at(o.prior.get(p1.asLong())) == log && at(o.placed.get(p1.asLong())) == coarse;
        o.save(l.getServer());
        CampaignFileWriter.flush();
        check(read && version(dir.resolve("zone-8.bin")) == 2, "3 an old file read by its numbers and written anew by name (version " + version(dir.resolve("zone-8.bin")) + ")");
        // 4: a name this game does not know
        try (DataOutputStream out = file(dir.resolve("zone-9.bin"))) {
            out.writeInt(0x52445231); out.writeInt(2);
            out.writeInt(2); out.writeUTF("minecraft:gravel"); out.writeUTF("minecraft:othermod_gone");
            out.writeInt(1); out.writeLong(p2.asLong()); out.writeInt(1); out.writeInt(0);
        }
        CampaignRoadJournal u = new CampaignRoadJournal(9);
        u.load(l);
        check(at(u.prior.get(p2.asLong())) == air && at(u.placed.get(p2.asLong())) == gravel, "4 a name this game does not know read as air");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
'''


def run(mutant=None, harness=HARNESS):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-state-names-') as tmp:
        tmp = Path(tmp)
        files = []
        # This test uses the real file writer, not a full city builder.
        # Avoid unrelated worldgen doubles and duplicate railway stubs.
        stubs = {n: body for n, body in STUB.items() if n.startswith('net.minecraft.')
                 or n.endswith(('.RadarAddonMod', '.CampaignVillages'))}
        stubs[PACKAGE + '.CampaignFarPreparation'] = 'final class CampaignFarPreparation{static void changed(Object l,int x,int z){}}'
        for name, body in stubs.items():
            p = tmp / Path(name.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True); p.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body); files.append(p)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        names = (base / 'CampaignStateNames.java').read_text()
        journal = (base / 'CampaignRoadJournal.java').read_text()
        if mutant == 'numbers':
            names = names.replace('return BlockStateParser.serialize(Block.stateById(id));', 'return String.valueOf(id);')
            names = names.replace('BlockState st = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState();\n                return Block.getId(st);', 'return Integer.parseInt(s);')
        if mutant == 'no-upgrade':
            journal = journal.replace('if (names == null) dirty = true;', '')
        assert mutant is None or names != (base / 'CampaignStateNames.java').read_text() or journal != (base / 'CampaignRoadJournal.java').read_text(), 'mutant ' + mutant + ' changed nothing'
        for n, text in (('CampaignStateNames', names), ('CampaignRoadJournal', journal)):
            p = tmp / (n + '.java'); p.write_text(text); files.append(p)
        for n in ('CampaignFileWriter',):
            p = tmp / (n + '.java'); p.write_text((base / (n + '.java')).read_text()); files.append(p)
        p = tmp / 'StateNamesCheck.java'; p.write_text(harness); files.append(p)
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], capture_output=True, text=True)
        if c.returncode != 0:
            print(c.stdout + c.stderr)
            raise SystemExit('compile failed')
        return subprocess.run(['java', '-Djava.io.tmpdir=' + str(tmp), '-cp', str(tmp / 'classes') + os.pathsep + cp, PACKAGE + '.StateNamesCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None:
        return 0
    print(r.stdout.strip())
    ok = r.returncode == 0
    caught = 0
    for m, line in (('numbers', 'FAIL 1 '), ('no-upgrade', 'FAIL 3 ')):
        rm = run(m)
        hit = rm.returncode != 0 and line in rm.stdout
        print(('PASS' if hit else 'FAIL') + ' mutant caught: ' + m)
        caught += hit
    print('mutants caught %d/2' % caught)
    return 0 if ok and caught == 2 else 1


if __name__ == '__main__':
    sys.exit(main())
