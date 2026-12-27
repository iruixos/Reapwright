package com.iruixos.reapwright.treefeller;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class ExoticTreePlannerTest {
    record Pos(int x, int y, int z) {}
    private static final class Grid {
        final World world = mock(World.class);
        final Map<Pos, Material> materials = new HashMap<>();
        final Map<Pos, Block> blocks = new HashMap<>();
        Grid() {
            when(world.getMinHeight()).thenReturn(-16);
            when(world.getMaxHeight()).thenReturn(32);
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
            when(world.getType(anyInt(),anyInt(),anyInt())).thenAnswer(args ->
                    materials.getOrDefault(new Pos(args.getArgument(0),args.getArgument(1),args.getArgument(2)), Material.AIR));
            when(world.getBlockAt(anyInt(),anyInt(),anyInt())).thenAnswer(args ->
                    block(args.getArgument(0), args.getArgument(1), args.getArgument(2)));
        }
        Block block(int x, int y, int z) {
            Pos p = new Pos(x,y,z);
            return blocks.computeIfAbsent(p, ignored -> (Block) Proxy.newProxyInstance(
                    Block.class.getClassLoader(), new Class<?>[]{Block.class}, (self, method, args) ->
                    switch (method.getName()) {
                        case "getWorld" -> world;
                        case "getType" -> materials.getOrDefault(p, Material.AIR);
                        case "getX" -> x; case "getY" -> y; case "getZ" -> z;
                        case "getRelative" -> {
                            if (args.length == 3) yield block(x+(int)args[0], y+(int)args[1], z+(int)args[2]);
                            BlockFace face = (BlockFace)args[0];
                            yield block(x+face.getModX(),y+face.getModY(),z+face.getModZ());
                        }
                        case "hashCode" -> p.hashCode();
                        case "equals" -> self == args[0];
                        case "toString" -> p.toString();
                        default -> throw new UnsupportedOperationException(method.toString());
                    }));
        }
    }
    @Test public void disablingFoliageRemovalStillRequiresCanopy() {
        for (Material stem : new Material[]{Material.CRIMSON_STEM,Material.WARPED_STEM,Material.MANGROVE_LOG}) {
            Grid grid = new Grid();
            for (int y=0;y<4;y++) grid.materials.put(new Pos(0,y,0),stem);
            for (boolean leaves : new boolean[]{true,false}) {
                var selection = new ExoticTreePlanner().scan(grid.block(0,0,0),leaves);
                assertFalse(stem.toString(),selection.valid());
                assertEquals("INSUFFICIENT_EXOTIC_FOLIAGE",selection.error());
            }
        }
    }
    @Test public void recognizesNaturalFungusAndReportsPlayerAttachmentsInBothLeafModes() {
        Grid grid = new Grid();
        for (int y=0;y<4;y++) grid.materials.put(new Pos(0,y,0),Material.CRIMSON_STEM);
        grid.materials.put(new Pos(0,-1,0),Material.CRIMSON_NYLIUM);
        for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++)
            grid.materials.put(new Pos(x,4,z),Material.NETHER_WART_BLOCK);
        grid.materials.put(new Pos(1,0,0),Material.OAK_WALL_SIGN);
        grid.materials.put(new Pos(-1,0,0),Material.CHEST);
        for(boolean leaves : new boolean[]{true,false}) {
            var plan = new ExoticTreePlanner().scan(grid.block(0,0,0), leaves);
            assertTrue(plan.error(),plan.valid());
            assertEquals(1,plan.inspection().result().attachments());
            assertEquals(1,plan.inspection().result().suspiciousBlocks());
            assertEquals(9,plan.inspection().result().foliage());
            assertEquals(leaves ? 9 : 0,plan.foliage().size());
        }
    }

    @Test public void unloadedTrunkAndRootHaveNoMaterialRead() {
        var block = mock(Block.class);
        when(block.getWorld()).thenReturn(mock(World.class));
        var planner = new ExoticTreePlanner();
        assertFalse(planner.scanFromMangroveRoot(block,true).valid());
        assertFalse(planner.scan(block,true).valid());
        verify(block,never()).getType();
    }

    @Test public void oversizedFungalCanopyIsRejectedEvenIfAlreadyInTheInitialSearch() {
        Grid grid = new Grid();
        for (int y=0;y<30;y++) {
            for(int x=-2;x<=2;x++) for(int z=-2;z<=2;z++)
                grid.materials.put(new Pos(x,y,z),Material.NETHER_WART_BLOCK);
            grid.materials.put(new Pos(0,y,0),Material.CRIMSON_STEM);
        }
        for (int y=0;y<30;y++) {
            grid.materials.put(new Pos(1,y,0),Material.CRIMSON_STEM);
            for(int z=-2;z<=2;z++) grid.materials.put(new Pos(3,y,z),Material.NETHER_WART_BLOCK);
        }
        var selection = new ExoticTreePlanner().scan(grid.block(0,0,0),true);
        assertEquals("EXOTIC_FOLIAGE_LIMIT", selection.error());
    }
}
