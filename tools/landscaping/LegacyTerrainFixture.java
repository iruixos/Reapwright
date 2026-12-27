package com.iruixos.reapwright.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;

/** Find actual vanilla deposits before Reapwright is installed and save their coordinates for a second boot. */
record LegacyTerrainFixture(Block sand, Block grass, Block isolated) {
    private static final List<BlockFace> SIDES =
            List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    static void prepare(World world, Path file) throws IOException {
        if (Bukkit.getPluginManager().getPlugin("Reapwright") != null)
            throw new IllegalStateException("Prepare legacy terrain before installing Reapwright");
        if (Files.exists(file)) throw new IllegalStateException("Use a fresh legacy fixture data directory");
        var searchFrom = new Location(world, 2400, 64, 2400);
        Block sand = surface(world, searchFrom, Biome.BEACH, Material.SAND);
        Block grass = surface(world, searchFrom, Biome.PLAINS, Material.GRASS_BLOCK);
        Block isolated = sand.getRelative(0, 20, 0);
        isolated.getRelative(BlockFace.DOWN).setType(Material.OAK_PLANKS);
        isolated.setType(Material.SAND);
        var yaml = new YamlConfiguration();
        yaml.set("world", world.getUID().toString());
        save(yaml, "sand", sand);
        save(yaml, "grass", grass);
        save(yaml, "isolated", isolated);
        Files.createDirectories(file.getParent());
        yaml.save(file.toFile());
        world.save();
    }

    private static Block surface(World world, Location center, Biome biome, Material material) {
        var result = world.locateNearestBiome(center, 6144, 32, 64, biome);
        if (result == null) throw new IllegalStateException("No " + biome + " found near the seed location");
        var near = result.getLocation();
        for (int radius = 0; radius <= 128; radius += 2) {
            for (int dx = -radius; dx <= radius; dx += 2) {
                for (int dz = -radius; dz <= radius; dz += 2) {
                    if (Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                    var block = world.getHighestBlockAt(near.getBlockX() + dx, near.getBlockZ() + dz,
                            HeightMap.OCEAN_FLOOR);
                    if (block.getBiome() != biome || block.getType() != material
                            || !block.getRelative(BlockFace.UP).isEmpty()) continue;
                    Material support = material == Material.SAND ? Material.SAND : Material.DIRT;
                    if (block.getRelative(BlockFace.DOWN).getType() != support
                            || block.getRelative(BlockFace.DOWN, 2).getType() != support) continue;
                    if (SIDES.stream().allMatch(side -> block.getRelative(side).getType() == material
                            && block.getRelative(side).getRelative(BlockFace.DOWN).getType() == support))
                        return block;
                }
            }
        }
        throw new IllegalStateException("No suitable dry native " + material + " deposit near " + near);
    }

    static LegacyTerrainFixture load(World world, Path file) {
        var yaml = YamlConfiguration.loadConfiguration(file.toFile());
        if (!world.getUID().toString().equals(yaml.getString("world")))
            throw new IllegalStateException("Use the world from the prepare-legacy run");
        return new LegacyTerrainFixture(load(world, yaml, "sand"), load(world, yaml, "grass"),
                load(world, yaml, "isolated"));
    }

    private static void save(YamlConfiguration yaml, String key, Block block) {
        yaml.set(key, List.of(block.getX(), block.getY(), block.getZ()));
    }

    private static Block load(World world, YamlConfiguration yaml, String key) {
        var xyz = yaml.getIntegerList(key);
        if (xyz.size() != 3 || !world.isChunkGenerated(xyz.get(0) >> 4, xyz.get(2) >> 4))
            throw new IllegalStateException("Missing pre-generated " + key + " chunk");
        world.setChunkForceLoaded(xyz.get(0) >> 4, xyz.get(2) >> 4, true);
        return world.getBlockAt(xyz.get(0), xyz.get(1), xyz.get(2));
    }
}
