package com.iruixos.reapwright.landscaping;

import io.papermc.paper.plugin.configuration.PluginMeta;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class LegacyTerrainConfigTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private JavaPlugin plugin;
    private Path path;
    private String previous;

    @Before
    public void setUp() throws Exception {
        plugin = mock(JavaPlugin.class);
        var meta = mock(PluginMeta.class);
        when(meta.getVersion()).thenReturn("2.4.0-dev.6");
        when(plugin.getPluginMeta()).thenReturn(meta);
        when(plugin.getDataFolder()).thenReturn(folder.getRoot());
        when(plugin.getResource(anyString())).thenAnswer(call ->
                getClass().getResourceAsStream("/" + call.getArgument(0, String.class)));
        path = folder.getRoot().toPath().resolve(LandscapeConfig.FILE);
        try (var resource = plugin.getResource(LandscapeConfig.FILE)) {
            String bundled = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            // Server-free fixture with dev.5's settings and an operator-owned empty world table.
            previous = bundled.replace("  legacy-terrain: sample\n", "")
                    .replace("mode: enforce", "mode: audit")
                    .replace("verified-worlds: []", "verified-worlds: [Farm]")
                    .replaceFirst("(?m)^enabled-blocks: .*$", "enabled-blocks: []")
                    .replaceFirst("(?ms)^biome-groups:.*?^world-drops: \\{\\}",
                            "biome-groups: {}\nreward-pools: {}\ndrops: {} # add my loot here\nworld-drops: {creative.2: {}}");
        }
    }

    private List<Path> backups() throws Exception {
        try (var files = Files.list(folder.getRoot().toPath())) {
            return files.filter(file -> file.toString().endsWith(".bak")).toList();
        }
    }

    @Test
    public void existingDev5ConfigGainsSamplingByDefaultAndKeepsEveryOtherValue() throws Exception {
        Files.writeString(path, previous);
        var config = LandscapeConfig.load(plugin);
        assertTrue(config.sampleLegacy);
        assertTrue(config.audit);
        var expected = LandscapeConfig.yaml(previous);
        var origin = (Map<?, ?>) expected.get("origin");
        assertFalse(origin.containsKey("legacy-terrain"));
        expected.put("origin", withMode(origin));
        String migrated = Files.readString(path);
        assertEquals(expected, LandscapeConfig.yaml(migrated));
        assertTrue(migrated.contains("drops: {} # add my loot here"));
        assertEquals(1, backups().size());
        assertEquals(previous, Files.readString(backups().getFirst()));
        assertTrue(LandscapeConfig.load(plugin).sampleLegacy);
        assertEquals(migrated, Files.readString(path));
        assertEquals(1, backups().size());
    }

    private static Map<Object, Object> withMode(Map<?, ?> previous) {
        var origin = new HashMap<Object, Object>(previous);
        origin.put("legacy-terrain", "sample");
        return origin;
    }

    @Test
    public void ineligibleBreaksStillSpendTheirCellWithoutConsultingHistoryOrNeighbours() throws Exception {
        Files.writeString(path, previous);
        var config = LandscapeConfig.load(plugin);
        assertFalse(config.enabled);
        assertTrue(config.track && config.sampleLegacy);
        when(plugin.namespace()).thenReturn("reapwright");
        var world = mock(World.class);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        var block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        var pos = LandStore.Pos.of(block);
        var history = mock(LandHistory.class);
        try (var db = new LandStore(folder.getRoot().toPath().resolve("land.sqlite"))) {
            var origins = new LandOrigins(plugin, db, () -> config, history);
            var before = origins.state(block, Material.DIRT, false);
            assertTrue(db.spend(pos, Material.DIRT, before));
            assertFalse(db.spend(pos, Material.DIRT, before));
            assertFalse(db.canSample(pos));
            verifyNoInteractions(history);
            verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
        }
    }

    @Test
    public void recordedOnlyRemainsExplicitAndInvalidPolicyIsRejectedBeforeWriting() throws Exception {
        String strict = previous.replace("  mode: audit", "  legacy-terrain: recorded-only\n  mode: audit");
        Files.writeString(path, strict);
        assertFalse(LandscapeConfig.load(plugin).sampleLegacy);
        assertEquals(strict, Files.readString(path));
        String invalid = strict.replace("legacy-terrain: recorded-only", "legacy-terrain: allow-any");
        Files.writeString(path, invalid);
        var error = assertThrows(IllegalArgumentException.class, () -> LandscapeConfig.load(plugin));
        assertTrue(error.getMessage().contains("origin.legacy-terrain"));
        assertEquals(invalid, Files.readString(path));
        assertTrue(backups().isEmpty());
    }

    @Test
    public void upgradingAnAnchoredOriginPreservesTheOtherUsersOfThatAnchor() throws Exception {
        String anchored = previous.replace("\norigin:\n", "\norigin: &old-origin\n") + "\nsaved-origin: *old-origin\n";
        Files.writeString(path, anchored);
        var before = LandscapeConfig.yaml(anchored);
        assertTrue(LandscapeConfig.load(plugin).sampleLegacy);
        var after = LandscapeConfig.yaml(Files.readString(path));
        assertEquals(before.get("saved-origin"), after.get("saved-origin"));
        assertEquals(withMode((Map<?, ?>) before.get("origin")), after.get("origin"));
        assertEquals(anchored, Files.readString(backups().getFirst()));
    }
}
