package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.ManagedStructures;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.bukkit.Material.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public class TerrainSampleTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private record Pos(int x, int y, int z) {}
    private record Chunk(int x, int z) {}

    private static final class Ground {
        private final World world = mock(World.class);
        private final Map<Pos, Material> blocks = new HashMap<>();
        private final Set<Pos> denied = new HashSet<>();
        private final Set<Chunk> unloaded = new HashSet<>();

        Ground() {
            when(world.getMinHeight()).thenReturn(-64);
            when(world.isChunkLoaded(anyInt(), anyInt())).thenAnswer(call ->
                    !unloaded.contains(new Chunk(call.getArgument(0), call.getArgument(1))));
            when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
                int x = call.getArgument(0), y = call.getArgument(1), z = call.getArgument(2);
                assertTrue("Read below build limit", y >= -64);
                assertFalse("Read would load a chunk", unloaded.contains(new Chunk(x >> 4, z >> 4)));
                return block(x, y, z);
            });
        }

        void put(int x, int y, int z, Material material) {
            blocks.put(new Pos(x, y, z), material);
        }

        Block block(int x, int y, int z) {
            Block result = mock(Block.class);
            when(result.getWorld()).thenReturn(world);
            when(result.getX()).thenReturn(x);
            when(result.getY()).thenReturn(y);
            when(result.getZ()).thenReturn(z);
            when(result.getType()).thenReturn(blocks.getOrDefault(new Pos(x, y, z), AIR));
            return result;
        }

        boolean matches(int x, int y, int z) {
            return TerrainSample.matches(block(x, y, z), witness ->
                    !denied.contains(new Pos(witness.getX(), witness.getY(), witness.getZ())));
        }
    }

    private Ground bank(Material target, Material neighbour, Material substrate, int y) {
        var g = new Ground();
        g.put(15, y, 15, target);
        g.put(15, y - 1, 15, substrate);
        g.put(15, y - 2, 15, substrate);
        g.put(15, y, 14, neighbour);        // north, at the same height
        g.put(15, y - 1, 14, substrate);
        g.put(16, y - 1, 15, neighbour);   // east, one step downhill
        g.put(16, y - 2, 15, substrate);
        return g;
    }

    @Test
    public void continuousShoreAndUndergroundGravelCanQualifyWithoutHistory() {
        assertTrue(bank(SAND, RED_SAND, SANDSTONE, 64).matches(15, 64, 15));
        var cave = bank(GRAVEL, GRAVEL, DEEPSLATE, -43);
        cave.put(15, -42, 15, STONE);
        assertTrue(cave.matches(15, -43, 15));
        // An unrecorded old fill with the same physical evidence is indistinguishable.
        assertTrue(bank(GRASS_BLOCK, DIRT, DIRT, 70).matches(15, 70, 15));
    }

    @Test
    public void isolatedBlocksThinPlatformsAndArtificialSubstratesFail() {
        var bank = bank(GRAVEL, SAND, STONE, 64);
        assertFalse(bank.matches(15, 64, 15)); // Adjacent sand does not extend gravel.
        bank = bank(SAND, SAND, SANDSTONE, 64);
        bank.put(15, 62, 15, AIR);
        assertFalse(bank.matches(15, 64, 15));
        bank.put(15, 62, 15, OAK_PLANKS);
        assertFalse(bank.matches(15, 64, 15));
        bank.put(15, 62, 15, STONE);
        bank.put(15, 64, 15, SUSPICIOUS_SAND);
        assertFalse(bank.matches(15, 64, 15));
    }

    @Test
    public void recordedOrProtectedWitnessesCannotSupplyMissingEvidence() {
        for (Pos denied : Set.of(new Pos(15, 63, 15), new Pos(15, 62, 15),
                new Pos(15, 64, 14), new Pos(16, 62, 15))) {
            var soil = bank(GRASS_BLOCK, COARSE_DIRT, STONE, 64);
            soil.denied.add(denied);
            assertFalse("Denied " + denied, soil.matches(15, 64, 15));
        }
    }

    @Test
    public void replacingARequiredStoneSupportExcludesAnOtherwiseMatchingBank() throws Exception {
        var g = bank(GRAVEL, GRAVEL, STONE, 64);
        when(g.world.getUID()).thenReturn(UUID.randomUUID());
        Map<String, Object> values;
        try (var input = getClass().getResourceAsStream("/config-landscaping.yml")) {
            values = LandscapeConfig.yaml(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        // This test exercises provenance; no registry-backed biome groups or item tables are needed.
        values.put("biome-groups", Map.of());
        values.put("reward-pools", Map.of());
        values.put("drops", Map.of());
        values.put("enabled-blocks", java.util.List.of());
        var config = new LandscapeConfig(values);
        var plugin = mock(JavaPlugin.class);
        when(plugin.namespace()).thenReturn("reapwright");
        try (var db = new LandStore(temp.getRoot().toPath().resolve("sample.sqlite"));
                var structures = mockStatic(ManagedStructures.class)) {
            var history = new LandHistory(plugin, db, () -> config);
            var origins = new LandOrigins(plugin, db, () -> config, history);
            var target = g.block(15, 64, 15);
            assertTrue(origins.state(target, GRAVEL).sampled());

            var support = g.block(15, 63, 15);
            var replaced = mock(BlockState.class);
            when(replaced.getType()).thenReturn(AIR);
            var event = mock(BlockPlaceEvent.class);
            when(event.canBuild()).thenReturn(true);
            when(event.getBlockPlaced()).thenReturn(support);
            when(event.getBlockReplacedState()).thenReturn(replaced);
            origins.place(event);
            assertFalse(origins.state(target, GRAVEL).sampled());
            origins.tick();
            assertEquals(com.iruixos.reapwright.mining.MiningOrigin.PLACED,
                    db.state(LandStore.Pos.of(support), STONE, false).origin());
            assertFalse(origins.state(target, GRAVEL).sampled());
        }
    }

    @Test
    public void observingAChunkEdgeOrWorldFloorDoesNotReadUnavailableBlocks() {
        var g = bank(SAND, SAND, STONE, -62);
        assertTrue(g.matches(15, -62, 15));
        g.unloaded.add(new Chunk(1, 0));
        assertFalse(g.matches(15, -62, 15)); // Only the north witness remains.
        g.put(14, -62, 15, SAND);
        g.put(14, -63, 15, STONE);
        assertTrue(g.matches(15, -62, 15));  // Both north and west are loaded.
        assertFalse(g.matches(15, -63, 15));
    }
}
