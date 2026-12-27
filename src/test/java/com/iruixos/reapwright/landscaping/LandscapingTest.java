package com.iruixos.reapwright.landscaping;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.*;
import static com.iruixos.reapwright.mining.MiningOrigin.*;
import static com.iruixos.reapwright.landscaping.LandStore.*;
import java.util.random.RandomGenerator;
import static org.junit.Assert.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public class LandscapingTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final UUID world = UUID.randomUUID(), player = UUID.randomUUID();
    private Path file() {
        return folder.getRoot().toPath().resolve("land/field.sqlite");
    }
    private Pos pos(int x, int z) {
        return new Pos(world, x, -53, z);
    }
    private LandscapeConfig config() throws Exception {
        String text = new String(getClass().getResourceAsStream("/config-landscaping.yml").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        var map = LandscapeConfig.yaml(text);
        map.put("biome-groups", Map.of());
        map.put("reward-pools", Map.of());
        map.put("drops", Map.of());
        map.put("enabled-blocks", List.of());
        return new LandscapeConfig(map);
    }
    @Test
    public void generationPlacementAndSpentSurviveRestart() throws Exception {
        var p = pos(-17, -1);
        try (var db = new LandStore(file())) {
            assertEquals(UNKNOWN, db.state(p, Material.DIRT, true).origin());
            db.covered(world, -2, -1, "NATURAL");
            var initial = db.state(p, Material.DIRT, false);
            assertEquals(NATURAL, initial.origin());
            assertTrue(db.spend(p, Material.DIRT, initial));
            assertFalse(db.spend(p, Material.DIRT, initial));
            db.mark(p, PLACED, Material.DIRT);
        }
        try (var db = new LandStore(file())) {
            assertEquals(PLACED, db.state(p, Material.DIRT, true).origin());
            assertEquals(UNKNOWN,
                    db.state(new Pos(UUID.randomUUID(), p.x(), p.y(), p.z()), Material.DIRT, true).origin());
        }
    }
    @Test
    public void mixedFallsRetainSeparateTokensAcrossRestartAndBorders() throws Exception {
        var a = pos(15, 0);
        var b = a.shift(0, 1, 0);
        var target = a.shift(1, -9, 0);
        var second = target.shift(0, 1, 0);
        UUID id = UUID.randomUUID(), placed = UUID.randomUUID();
        String token, other;
        try (var db = new LandStore(file())) {
            db.covered(world, 0, 0, "NATURAL");
            db.mark(b, PLACED, Material.GRAVEL);
            var start = db.state(a, Material.GRAVEL, false);
            token = db.launch(id, a, Material.GRAVEL, start);
            other = db.launch(placed, b, Material.GRAVEL, db.state(b, Material.GRAVEL, false));
            assertNotNull(token);
            assertNull(db.launch(id, a, Material.GRAVEL, start));
            assertEquals(DISTURBED, db.state(a, Material.GRAVEL, false).origin());
        }
        try (var db = new LandStore(file())) {
            db.land(id, token, target, Material.GRAVEL, db.state(target, Material.GRAVEL, false));
            db.land(placed, other, second, Material.GRAVEL, db.state(second, Material.GRAVEL, false));
            db.land(id, token, target, Material.GRAVEL, db.state(target, Material.GRAVEL, false));
            var local = db.state(target, Material.GRAVEL, false);
            assertEquals(NATURAL, local.origin());
            assertEquals(PLACED, db.state(second, Material.GRAVEL, true).origin());
            var third = pos(16, 1);
            UUID stage = UUID.randomUUID();
            String next = db.launch(stage, target, Material.GRAVEL, local);
            db.land(stage, next, third, Material.GRAVEL, db.state(third, Material.GRAVEL, false));
            assertEquals(NATURAL, db.state(third, Material.GRAVEL, true).origin());
            var replay = pos(16, 2);
            db.land(stage, next, replay, Material.GRAVEL, db.state(replay, Material.GRAVEL, false));
            assertEquals(UNKNOWN, db.state(replay, Material.GRAVEL, false).origin());
        }
    }
    @Test
    public void itemizedChangedAndForeignFlightsCannotQualify() throws Exception {
        try (var db = new LandStore(file())) {
            var a = pos(4, 4);
            db.covered(world, 0, 0, "NATURAL");
            for (int i = 0; i < 4; i++) {
                var p = a.shift(i, 0, 0);
                var dest = p.shift(0, -3, 0);
                UUID id = UUID.randomUUID();
                var token = db.launch(id, p, Material.SAND, db.state(p, Material.SAND, false));
                if (i == 0)
                    db.abandon(id);
                if (i == 1)
                    token = UUID.randomUUID().toString();
                if (i == 2)
                    dest = new Pos(UUID.randomUUID(), 4, -56, 4);
                Material landed = i == 3 ? Material.RED_SAND : Material.SAND;
                db.land(id, token, dest, landed, db.state(dest, landed, false));
                assertEquals(UNKNOWN, db.state(dest, landed, false).origin());
            }
        }
    }
    @Test
    public void mixedPistonSnapshotsAreSimultaneous() throws Exception {
        try (var db = new LandStore(file())) {
            var a = pos(15, 4);
            var b = pos(16, 4);
            var c = pos(17, 4);
            db.covered(world, 0, 0, "NATURAL");
            db.mark(b, PLACED, Material.DIRT);
            db.moved(List.of(new Move(a, b, Material.SAND, db.state(a, Material.SAND, false),
                                     db.state(b, Material.DIRT, false)),
                    new Move(b, c, Material.DIRT, db.state(b, Material.DIRT, false),
                            db.state(c, Material.AIR, false))));
            assertEquals(DISTURBED, db.state(a, Material.SAND, false).origin());
            assertEquals(NATURAL, db.state(b, Material.SAND, false).origin());
            assertEquals(UNKNOWN, db.state(b, Material.GRAVEL, false).origin());
            assertEquals(PLACED, db.state(c, Material.DIRT, false).origin());
        }
    }
    @Test
    public void certifiedHistoryNeverPromotesLegacyGravityOrSupersedesLocalWork() throws Exception {
        var area = new LandHistory.Area(world, 0, 0);
        var rows = List.of(new LandHistory.Row(-1, -53, 4, 0, "#piston", false, 1L, "DIRT"),
                new LandHistory.Row(2, -53, 4, 1, "Builder", false, 2L, "MUD"),
                new LandHistory.Row(3, -53, 4, 1, "Builder", true, 2L, "MUD"));
        var evidence = LandHistory.classify(area, rows);
        try (var db = new LandStore(file())) {
            db.mark(pos(2, 4), FORMED, Material.MUD);
            db.imported(world, 0, 0, evidence, db.epoch(), true);
            assertEquals(UNKNOWN, db.state(pos(0, 4), Material.DIRT, true).origin());
            assertEquals(FORMED, db.state(pos(2, 4), Material.MUD, true).origin());
            assertEquals(UNKNOWN, db.state(pos(3, 4), Material.MUD, true).origin());
            assertEquals(PRESUMED_NATURAL, db.state(pos(5, 4), Material.DIRT, true).origin());
            assertEquals(UNKNOWN, db.state(pos(5, 4), Material.DIRT, false).origin());
            assertEquals(UNKNOWN, db.state(pos(5, 4), Material.GRAVEL, true).origin());
            long epoch = db.epoch();
            db.invalidate();
            db.imported(world, 0, 0, evidence, epoch, true);
            assertEquals(UNKNOWN, db.state(pos(5, 4), Material.DIRT, true).origin());
        }
    }
    @Test
    public void dirtyShutdownAndUnsupportedSchemasFailClosed() throws Exception {
        try (var db = new LandStore(file())) {
            db.covered(world, 0, 0, "NATURAL");
        }
        try (var sql = DriverManager.getConnection("jdbc:sqlite:" + file()); var cmd = sql.createStatement()) {
            cmd.executeUpdate("UPDATE meta SET dirty=1");
        }
        try (var db = new LandStore(file())) {
            assertEquals(UNKNOWN, db.state(pos(1, 1), Material.DIRT, true).origin());
        }
        try (var sql = DriverManager.getConnection("jdbc:sqlite:" + file()); var cmd = sql.createStatement()) {
            cmd.execute("PRAGMA user_version=42");
        }
        assertThrows(java.sql.SQLException.class, () -> new LandStore(file()));
    }
    @Test
    public void fortuneChangesDiscoveryChanceAndKeepsPoolWeights() throws Exception {
        var c = config();
        var pool = List.of(
                new LandscapeConfig.Member(Material.BONE, 1), new LandscapeConfig.Member(Material.CLAY_BALL, 3));
        var entry = new LandscapeConfig.Entry(pool, 4, 20, 1, 1, true, Set.of("minecraft:ocean"), "test");
        assertFalse(entry.applies("minecraft:plains"));
        assertTrue(entry.applies("minecraft:ocean"));
        int hits = 0, bones = 0;
        var rand = new Random(271);
        for (int i = 0; i < 100_000; i++) {
            var find = entry.roll(c.multiplier(1), rand);
            if (find != null) {
                hits++;
                assertEquals(1, find.quantity());
                if (find.item() == Material.BONE)
                    bones++;
            }
        }
        assertEquals(26_660, hits, 550); // 20% base chance times 1.333 at Fortune I.
        assertEquals(hits * .25, bones, 220);
    }

    @Test
    public void everyFortuneLevelAppliesItsConfiguredProbabilityThreshold() throws Exception {
        var config = config();
        var pool = List.of(new LandscapeConfig.Member(Material.NAUTILUS_SHELL, 1));
        var scaled = new LandscapeConfig.Entry(pool, 1, .10, 1, 1, true, null, "Rare");
        var optOut = new LandscapeConfig.Entry(pool, 1, .10, 1, 1, false, null, "Rare");
        double[] factors = {1, 1.333, 1.667, 2};
        for (int level = 0; level < factors.length; level++) {
            double factor = config.multiplier(level);
            assertEquals(factors[level], factor, 0);
            assertThreshold(scaled, factor, .10 * factors[level]);
            assertThreshold(optOut, factor, .10);
        }
        assertEquals(factors[0], config.multiplier(-1), 0);
        assertThreshold(scaled, config.multiplier(16), .20);
    }

    private static void assertThreshold(LandscapeConfig.Entry entry, double factor, double threshold) {
        var rng = mock(RandomGenerator.class);
        when(rng.nextDouble(100)).thenReturn(Math.nextDown(threshold), threshold, Math.nextUp(threshold));
        when(rng.nextInt(1, 2)).thenReturn(1);
        assertEquals(1, entry.roll(factor, rng).quantity());
        assertNull(entry.roll(factor, rng));
        assertNull(entry.roll(factor, rng));
    }

    @Test
    public void guaranteedRollsKeepTheirInclusiveBaseQuantityAndDisabledRollsStayDisabled() throws Exception {
        var config = config();
        var pool = List.of(new LandscapeConfig.Member(Material.PRISMARINE_SHARD, 1));
        var always = new LandscapeConfig.Entry(pool, 1, 100, 1, 3, true, null, "Rare");
        var capped = new LandscapeConfig.Entry(pool, 1, 60, 1, 3, true, null, "Rare");
        var disabled = new LandscapeConfig.Entry(pool, 1, 0, 1, 3, true, null, "Rare");
        double factor = config.multiplier(3);
        var rng = mock(RandomGenerator.class);
        when(rng.nextDouble(100)).thenReturn(Math.nextDown(100.0), Math.nextDown(100.0), 0.0);
        when(rng.nextInt(1, 4)).thenReturn(1, 3);
        assertEquals(1, always.roll(factor, rng).quantity());
        assertEquals(3, capped.roll(factor, rng).quantity());
        assertNull(disabled.roll(factor, rng));
    }

    @Test
    public void fortuneBoostsTridentFindsButKeepsTheConditionalEnchantmentThreshold() throws Exception {
        var config = config();
        var trident = new LandscapeConfig.Entry(List.of(new LandscapeConfig.Member(Material.TRIDENT, 1)),
                1, .001, 1, 1, true, null, "Rare", Set.of(), new RewardVariant("trident", null, 20));
        var rng = mock(RandomGenerator.class);
        // The same draw misses without Fortune and succeeds with Fortune III. The
        // enchantment roll at exactly 20% stays outside the enchantment threshold.
        when(rng.nextDouble(100)).thenReturn(.0015, .0015, 20.0);
        when(rng.nextInt(1, 2)).thenReturn(1);
        var item = mock(ItemStack.class);
        try (var stacks = mockStatic(ItemStack.class)) {
            stacks.when(() -> ItemStack.of(Material.TRIDENT)).thenReturn(item);
            assertNull(trident.roll(config.multiplier(0), rng));
            var found = trident.roll(config.multiplier(3), rng);
            assertEquals("TRIDENT", found.discovery());
            assertEquals(1, found.quantity());
            assertSame(item, found.prototype());
        }
    }

    @Test
    public void migrationAndDuplicateYamlRespectAdminOwnership() {
        var edited = LandscapeConfig.yaml("enabled: false\ndrops: {}\nworld-drops: {staging.1: {}}\njournal: "
                                          + "{milestones: {unique-finds: [3]}}\n");
        var defaults =
                LandscapeConfig.yaml("enabled: true\ndrops: {overworld: {DIRT: {}}}\nworld-drops: {another: "
                                     + "{}}\njournal: {enabled: true, milestones: {excavated-blocks: [100]}}\n");
        assertTrue(LandscapeConfig.merge(edited, defaults, ""));
        assertEquals(false, edited.get("enabled"));
        assertEquals(Map.of(), edited.get("drops"));
        assertEquals(Map.of("staging.1", Map.of()), edited.get("world-drops"));
        assertEquals(
                Map.of("enabled", true, "milestones", Map.of("unique-finds", List.of(3))), edited.get("journal"));
        assertThrows(RuntimeException.class, () -> LandscapeConfig.yaml("drops: {}\ndrops: {}\n"));
    }
    @Test
    public void committedDiscoveriesAreOwnerBoundAndIdempotent() throws Exception {
        var c = config();
        var e = new FieldRecords.Excavation(player, pos(1, 2), "Field", "minecraft:beach", Material.SAND);
        var loot = List.of(new LandscapeConfig.Find(Material.NAUTILUS_SHELL, 2, "Rare"));
        try (var db = new LandStore(file())) {
            var records = new FieldRecords(db);
            String id = records.prepare(e, loot);
            assertEquals(1, db.count("SELECT COUNT(*) FROM awards"));
            assertEquals(1, records.finish(id, e, loot, c).size());
            assertTrue(records.finish(id, e, loot, c).isEmpty());
            records.finish(records.prepare(e, loot), e, loot, c);
            records.finish(null, e, List.of(), c);
            var data = records.read(player);
            assertEquals(3, data.excavations());
            assertEquals(1, data.finds().size());
            assertEquals(4, data.finds().getFirst().units());
            assertEquals(2, data.finds().getFirst().events());
            assertTrue(records.read(UUID.randomUUID()).finds().isEmpty());
            assertTrue(data.milestones().contains("First nautilus shell"));
            records.prepare(e, loot); // Simulate losing confirmation of inventory delivery.
        }
        try (var db = new LandStore(file())) {
            assertEquals(1, db.count("SELECT COUNT(*) FROM awards"));
            assertEquals(3, new FieldRecords(db).read(player).excavations());
        }
    }

    @Test
    public void unobservedWorldTimeInvalidatesOnlyThatWorld() throws Exception {
        UUID other = UUID.randomUUID();
        var source = pos(4, 4);
        try (var db = new LandStore(file())) {
            db.covered(world, 0, 0, "NATURAL");
            db.covered(other, 0, 0, "NATURAL");
            db.mark(pos(5, 4), PLACED, Material.GRAVEL);
            db.checkpoint(world, 500);
            db.checkpoint(other, 600);
        }
        try (var db = new LandStore(file())) {
            assertTrue(db.resumed(world, 500));
            assertEquals(NATURAL, db.state(source, Material.DIRT, false).origin());
            assertFalse(db.resumed(world, 501));
            assertEquals(UNKNOWN, db.state(source, Material.DIRT, false).origin());
            assertEquals(PLACED, db.state(pos(5, 4), Material.GRAVEL, false).origin());
            assertTrue(db.resumed(other, 600));
            assertEquals(NATURAL, db.state(new Pos(other, 4, -53, 4), Material.DIRT, false).origin());
        }
    }
    @Test
    public void interleavedExcavationsRemainIsolatedAcrossCachedSections() throws Exception {
        final int players = 16, perPlayer = 256;
        var owners = new UUID[players];
        var c = config();
        for (int i = 0; i < players; i++) owners[i] = new UUID(0, i + 1);
        try (var db = new LandStore(file())) {
            var records = new FieldRecords(db);
            long[] elapsed = new long[2];
            for (int pass = 0; pass < 2; pass++) {
                boolean journalled = pass == 1;
                for (int cx = 0; cx < 16; cx++) db.covered(world, cx, pass, "NATURAL");
                long start = System.nanoTime();
                for (int i = 0; i < players * perPlayer; i++) {
                    var p = pos(i % 256, pass * 16 + i / 256);
                    var e = new FieldRecords.Excavation(
                            owners[i % players], p, "Field", "minecraft:plains", Material.DIRT);
                    var state = db.state(p, Material.DIRT, false);
                    assertEquals(NATURAL, state.origin());
                    db.atomic(() -> {
                        assertTrue(db.spend(p, Material.DIRT, state));
                        if (journalled)
                            records.finish(null, e, List.of(), c);
                        return null;
                    });
                }
                elapsed[pass] = (System.nanoTime() - start) / 1_000_000;
            }
            System.out.printf(
                    "Landscaping ledger, 4096 blocks / 16 owners: tracking %d ms, tracking with profiles %d ms%n",
                    elapsed[0], elapsed[1]);
            for (var owner : owners) assertEquals(perPlayer, records.read(owner).excavations());
            assertEquals(0, db.count("SELECT COUNT(*) FROM awards"));
        }
    }
}
