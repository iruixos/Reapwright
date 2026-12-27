package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.mining.MiningOrigin;
import org.bukkit.Material;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.iruixos.reapwright.landscaping.LandStore.*;
import static com.iruixos.reapwright.mining.MiningOrigin.*;
import static org.bukkit.Material.*;
import static org.junit.Assert.*;

public class LegacyTerrainLedgerTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final UUID world = UUID.randomUUID();
    private final Pos source = new Pos(world, 15, 70, -1);

    private Path path() {
        return temp.getRoot().toPath().resolve("ledger.sqlite");
    }

    private State sampled(LandStore store, Pos pos, Material material) {
        var observed = store.state(pos, material, false);
        assertEquals(UNKNOWN, observed.origin());
        assertTrue(store.canSample(pos));
        return new State(PRESUMED_NATURAL, observed.revision(), observed.epoch(), true);
    }

    @Test
    public void onlyUnrecordedTerrainCanUseSamplesAndEachSuccessfulBreakSpendsOnce() throws Exception {
        try (var db = new LandStore(path())) {
            var presumed = sampled(db, source, GRAVEL);
            assertEquals(UNKNOWN, db.state(source, GRAVEL, false, true).origin());
            assertTrue(db.spend(source, GRAVEL, presumed));
            assertFalse(db.spend(source, GRAVEL, presumed));
            assertFalse(db.canSample(source));
            assertEquals(DISTURBED, db.state(source, GRAVEL, false, true).origin());
            int offset = 1;
            for (MiningOrigin kind : List.of(PLACED, FORMED, DISTURBED, GUILD_GENERATED, UNKNOWN)) {
                var pos = source.shift(0, offset++, 0);
                db.mark(pos, kind, DIRT);
                assertFalse(kind.toString(), db.canSample(pos));
                assertEquals(kind, db.state(pos, DIRT, false, true).origin());
            }
            Pos unrecorded = source.shift(0, -1, 0);
            db.covered(world, 0, -1, "NATURAL");
            assertFalse(db.canSample(unrecorded));
            db.covered(world, 0, -1, "HISTORY");
            assertTrue(db.canSample(unrecorded));
            assertEquals(PRESUMED_NATURAL, db.state(unrecorded, DIRT, true, false).origin());
            assertEquals(UNKNOWN, db.state(unrecorded, GRAVEL, true, false).origin());
            db.suspendHistory(world, 0, -1);
            assertFalse(db.canSample(unrecorded));
            Pos placed = unrecorded.shift(0, -1, 0);
            db.imported(world, 0, -1, Map.of(placed, PLACED), db.epoch(), false);
            assertEquals("UNKNOWN", db.coverage(unrecorded));
            assertTrue(db.canSample(unrecorded));
            assertFalse(db.canSample(placed));
            assertEquals(PLACED, db.state(placed, SAND, false, true).origin());
        }
    }

    @Test
    public void sampledFallingSandAndPistonMovesKeepConditionalProvenanceAcrossRestarts() throws Exception {
        UUID entity = UUID.randomUUID();
        Pos landed = source.shift(0, -5, 0), destination = landed.shift(1, 0, 0);
        String token;
        try (var db = new LandStore(path())) {
            token = db.launch(entity, source, SAND, sampled(db, source, SAND));
            assertNotNull(token);
        }
        try (var db = new LandStore(path())) {
            db.land(entity, token, landed, SAND, db.state(landed, AIR, false));
            var moved = db.state(landed, SAND, false, true);
            assertTrue(moved.sampled());
            assertEquals(PRESUMED_NATURAL, moved.origin());
            assertEquals(UNKNOWN, db.state(landed, SAND, true, false).origin());
            assertEquals(UNKNOWN, db.state(landed, GRAVEL, true, true).origin());
            db.moved(List.of(new Move(landed, destination, SAND, moved, db.state(destination, AIR, false))));
        }
        try (var db = new LandStore(path())) {
            assertTrue(db.state(destination, SAND, false, true).sampled());
            assertEquals(DISTURBED, db.state(landed, SAND, false, true).origin());
            assertEquals(UNKNOWN, db.state(destination, SAND, true, false).origin());
            db.imported(world, 1, -1, Map.of(destination, PLACED), db.epoch(), false);
            assertEquals(PLACED, db.state(destination, SAND, false, true).origin());
            assertFalse(db.state(destination, SAND, false, true).sampled());
            assertFalse(db.canSample(destination));
        }
    }

    @Test
    public void gapsSuspendOnlyTheAffectedWorldUntilAChunkIsReviewed() throws Exception {
        Pos adjacent = source.shift(1, 0, 0);
        Pos otherWorld = new Pos(UUID.randomUUID(), source.x(), source.y(), source.z());
        try (var db = new LandStore(path())) {
            db.mark(source.shift(0, 1, 0), PLACED, SAND);
            db.checkpoint(world, 400);
            assertTrue(db.resumed(world, 400));
            assertTrue(db.canSample(source));
            assertFalse(db.resumed(world, 800));
            assertTrue(db.samplingBlocked(source));
            assertFalse(db.canSample(source));
            assertFalse(db.canSample(adjacent));
            assertTrue(db.canSample(otherWorld));
            db.reviewTerrain(world, 0, -1);
            assertTrue(db.canSample(source));
            assertFalse(db.canSample(source.shift(0, 1, 0)));
            assertFalse(db.canSample(adjacent));
        }
        try (var db = new LandStore(path())) {
            assertTrue(db.canSample(source));
            assertFalse(db.canSample(adjacent));
            db.invalidate();
            assertFalse(db.canSample(source));
            assertFalse(db.canSample(otherWorld));
            db.reviewTerrain(world, 0, -1);
            assertTrue(db.canSample(source));
            assertFalse(db.canSample(source.shift(0, 1, 0)));
        }
    }
}
