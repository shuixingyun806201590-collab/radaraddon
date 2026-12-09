package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Real side-file I/O and production fill recovery for the independently reproduced 157-cell split-basin failure. */
public final class CityPondPersistenceReview {
    private static int checks;
    private static void check(boolean pass, String message) { checks++; if (!pass) throw new AssertionError(message); }
    private static CityPondPos pos(int x, int y, int z) { return new CityPondPos(x, y, z); }
    private static void rejected(Path file, CityPondIdentity identity, String why) throws Exception {
        boolean refused = false;
        try { CityPondIntentStore.load(file, identity); } catch (IOException expected) { refused = true; }
        check(refused, why);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); CityPondReview.tags(true);
        Path folder = Path.of(args[0]); Files.createDirectories(folder);
        Path file = folder.resolve("city-0.bin");
        var identity = new CityPondIdentity(12345, 56789, 0, 0, 0, 64, 42);
        check(CityPondIntentStore.load(file, identity).pending() == null, "absent intent created work");
        CityPondReview.World world = new CityPondReview.World();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 63; y <= 65; y++) world.lava(x, y, z);
        for (int x = 12; x < 17; x++) for (int z = 0; z < 5; z++) for (int y = 63; y <= 65; y++) world.lava(x, y, z);
        for (int x = 5; x < 12; x++) world.lava(x, 63, 2);
        world.lava(30, 65, 30);
        CityPond selected = CityPondSafety.inspect(world, pos(2, 65, 2));
        check(selected.status() == CityPondStatus.READY && selected.blocks().size() == 157, "wrong connected-basin fixture");
        var intent = CityPondIntentState.empty(identity).begin(0, selected);
        CityPondIntentStore.save(file, intent);
        check(Files.size(file) < 4096, "157-cell intent unexpectedly large");
        check(world.writes == 0, "terrain changed before the full intent was persisted");
        CampaignCityPondFill first = new CampaignCityPondFill(0, selected);
        CityPondFillResult slice = CityPondSafety.fill(world, first.pond, 0, 57);
        check(slice.writes() == 57 && !slice.done(), "first slice did not cut the shared bottom connector");
        check(CityPondSafety.inspect(world, pos(2, 65, 2)).blocks().size() == 50,
                "restart counterexample no longer splits into a misleading small visible remainder");
        // Simulate losing every in-memory job/cursor. Recovery reads the complete original list, never re-inspects one seed.
        var recovered = CityPondIntentStore.load(file, identity);
        check(recovered.pending() != null && recovered.pending().blocks().size() == 157,
                "restart lost the original larger pond or its disconnected side component");
        CampaignCityPondFill resumed = new CampaignCityPondFill(recovered.pending().ownerChunk(),
                new CityPond(CityPondStatus.READY, recovered.pending().blocks()));
        int restoredWrites = 0, slices = 0;
        while (resumed.next < resumed.pond.blocks().size()) {
            CityPondFillResult step = CityPondSafety.fill(world, resumed.pond, resumed.next, 17);
            check(step.writes() <= 17 && step.status() == CityPondStatus.READY, "restored fill escaped the tick budget");
            check(step.next() > resumed.next, "restored cursor made no progress");
            resumed.next = step.next(); restoredWrites += step.writes(); slices++;
        }
        check(restoredWrites == 100 && world.writes == 157 && world.waters == 0,
                "restart changed a fill-only job into water or replayed completed writes");
        for (CityPondPos p : selected.blocks()) check(world.block(p).is(Blocks.DIRT), "orphan lava remains after restart: " + p);
        check(world.block(pos(30,65,30)).is(Blocks.LAVA), "recovery edited an unrelated pond");
        CityPondIntentStore.save(file, recovered.finish());
        var finished = CityPondIntentStore.load(file, identity);
        check(finished.pending() == null && finished.omittedChunks().containsAll(recovered.pending().chunks()),
                "completion forgot its land-only scenery policy before the city chunk could finish");
        check(finished.omittedChunks().size() == 2, "cross-chunk pond coverage was not preserved");
        // Same operation used by undo/forced/drop before their in-memory reset; an old file cannot resurrect the task.
        CityPondIntentStore.save(file, CityPondIntentState.cancelled(identity));
        var cancelled = CityPondIntentStore.load(file, identity);
        check(cancelled.cancelled() && cancelled.pending() == null && cancelled.omittedChunks().isEmpty(), "cancelled fill would resume after undo");
        boolean revived = false;
        try { cancelled.begin(0, selected); revived = true; } catch (IllegalStateException expected) { }
        check(!revived, "partial undo restart could select a fresh pond for the same city identity");
        var replacementIdentity = new CityPondIdentity(12345, 77777, 0, 20, 30, 64, 42);
        check(!CityPondIntentStore.load(file, replacementIdentity).cancelled(), "retired previous site blocked a new city identity");
        CityPondIntentStore.save(file, CityPondIntentState.empty(identity));
        check(CityPondIntentStore.load(file, replacementIdentity).pending() == null,
                "preflight retirement before resite could not accept the subsequently assigned new identity");
        CityPondIntentStore.save(file, recovered);
        rejected(file, new CityPondIdentity(98765, 56789, 0, 0, 0, 64, 42), "another world seed accepted a saved task");
        rejected(file, new CityPondIdentity(12345, 56790, 0, 0, 0, 64, 42), "a replaced city accepted its predecessor's task");
        byte[] complete = Files.readAllBytes(file), broken = complete.clone(); broken[20] ^= 1; Files.write(file, broken);
        rejected(file, identity, "corrupt intent accepted silently"); Files.write(file, complete);
        Path badParent = folder.resolve("not-a-directory"); Files.writeString(badParent, "occupied");
        int unchanged = world.writes;
        boolean failed = false;
        try { CityPondIntentStore.save(badParent.resolve("city.bin"), intent); } catch (IOException expected) { failed = true; }
        check(failed && world.writes == unchanged, "failed intent persistence allowed terrain mutation");
        check(CityPondIntentStore.load(file, identity).pending().blocks().size() == 157, "another failed save damaged the valid file");
        check(Files.notExists(file.resolveSibling("city-0.bin.tmp")), "successful atomic write left its temporary file");
        System.out.println("POND_PERSISTENCE PASS checks=" + checks + " original_component=157 first_slice=57 resumed_fill=100"
                + " orphan_lava=0 water_writes=0 resumed_slices=" + slices + " budget=17 actual_file_io=true");
        System.out.println("BOUNDARIES production intent store/fill and actual Minecraft block states; world/journal campaign boundary fixtures; no live ServerLevel, command dispatch, fluid-tick or full undo-disk run");
    }
}
