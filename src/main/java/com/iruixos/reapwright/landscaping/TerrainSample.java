package com.iruixos.reapwright.landscaping;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Physical evidence for one previously unrecorded block. A match is a presumption of origin. */
final class TerrainSample {
    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    static final Set<Material> GROUND = groundMaterials();

    private static Set<Material> groundMaterials() {
        var materials = EnumSet.copyOf(LandscapeConfig.SUPPORTED);
        materials.addAll(EnumSet.of(Material.STONE, Material.DEEPSLATE, Material.GRANITE, Material.DIORITE,
                Material.ANDESITE, Material.TUFF, Material.CALCITE, Material.DRIPSTONE_BLOCK, Material.BEDROCK,
                Material.SANDSTONE, Material.RED_SANDSTONE, Material.TERRACOTTA, Material.WHITE_TERRACOTTA,
                Material.ORANGE_TERRACOTTA, Material.YELLOW_TERRACOTTA, Material.RED_TERRACOTTA,
                Material.BROWN_TERRACOTTA, Material.LIGHT_GRAY_TERRACOTTA, Material.ICE, Material.PACKED_ICE,
                Material.BLUE_ICE, Material.MOSS_BLOCK, Material.PALE_MOSS_BLOCK));
        return Set.copyOf(materials);
    }

    private TerrainSample() {}

    static boolean matches(Block target, Predicate<Block> usable) {
        World world = target.getWorld();
        int x = target.getX(), y = target.getY(), z = target.getZ();
        if (y - 2 < world.getMinHeight() || !world.isChunkLoaded(x >> 4, z >> 4))
            return false;
        Material material = target.getType();
        if (!LandscapeConfig.SUPPORTED.contains(material))
            return false;
        if (!ground(world.getBlockAt(x, y - 1, z), usable) || !ground(world.getBlockAt(x, y - 2, z), usable))
            return false;

        String family = LandscapeConfig.family(material);
        int neighbours = 0;
        for (BlockFace direction : SIDES) {
            int nx = x + direction.getModX(), nz = z + direction.getModZ();
            if (!world.isChunkLoaded(nx >> 4, nz >> 4))
                continue;
            if (matchesColumn(world, nx, y, nz, family, usable) && ++neighbours == 2)
                return true;
        }
        return false;
    }

    private static boolean matchesColumn(World world, int x, int y, int z, String family, Predicate<Block> usable) {
        // Looking down one block allows a sloping beach or hillside to supply evidence.
        for (int height = y; height >= y - 1; height--) {
            Block block = world.getBlockAt(x, height, z);
            Material material = block.getType();
            if (LandscapeConfig.SUPPORTED.contains(material) && LandscapeConfig.family(material).equals(family)
                    && usable.test(block) && ground(world.getBlockAt(x, height - 1, z), usable))
                return true;
        }
        return false;
    }

    private static boolean ground(Block block, Predicate<Block> usable) {
        return GROUND.contains(block.getType()) && usable.test(block);
    }
}
