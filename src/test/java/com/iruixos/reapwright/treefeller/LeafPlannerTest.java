package com.iruixos.reapwright.treefeller;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.Before;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LeafPlannerTest {
    private final World world = mock(World.class);
    private final Block leaf = mock(Block.class);
    private final Block own = mock(Block.class);
    private final Set<Block> logs = Set.of(own);

    @Before public void setup() {
        when(leaf.getWorld()).thenReturn(world);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.getType(anyInt(),anyInt(),anyInt())).thenReturn(Material.AIR);
        when(world.getBlockAt(anyInt(),anyInt(),anyInt())).thenReturn(mock(Block.class));
    }

    private void ownAt(int x, int y) {
        when(own.getX()).thenReturn(x);
        when(own.getY()).thenReturn(y);
        when(world.getType(x,y,0)).thenReturn(Material.OAK_LOG);
        when(world.getBlockAt(x,y,0)).thenReturn(own);
    }

    @Test public void refuseMissingChunksBeforeReadingAnyCandidate() {
        ownAt(2, 0);
        when(world.isChunkLoaded(-1,0)).thenReturn(false);
        assertFalse(LeafPlanner.ownedByTree(leaf, logs, 5));
        verify(world, never()).getType(anyInt(),anyInt(),anyInt());
        verify(world, never()).getBlockAt(anyInt(),anyInt(),anyInt());
    }

    @Test public void ambiguousOrCloserForeignLogsWinButFurtherCornersDoNot() {
        ownAt(2,0);
        assertTrue(LeafPlanner.ownedByTree(leaf, logs, 5));
        when(world.getType(-2,2,2)).thenReturn(Material.OAK_LOG);
        assertTrue(LeafPlanner.ownedByTree(leaf, logs, 5));
        when(world.getType(0,0,-2)).thenReturn(Material.BIRCH_WOOD);
        assertFalse(LeafPlanner.ownedByTree(leaf, logs, 5));
        when(world.getType(0,0,-2)).thenReturn(Material.AIR);
        when(world.getType(1,0,1)).thenReturn(Material.WARPED_STEM);
        assertFalse(LeafPlanner.ownedByTree(leaf, logs, 5));
    }

    @Test public void distantTieStaysWithNeighbourEvenForLongerDiagonal() {
        ownAt(4,0);
        assertTrue(LeafPlanner.ownedByTree(leaf, logs, 4));
        when(world.getType(-4,4,4)).thenReturn(Material.CRIMSON_HYPHAE);
        assertFalse(LeafPlanner.ownedByTree(leaf, logs, 4));
        assertFalse(LeafPlanner.ownedByTree(leaf, logs, 3));
    }
}
