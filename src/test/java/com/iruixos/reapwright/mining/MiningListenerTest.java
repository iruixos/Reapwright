package com.iruixos.reapwright.mining;

import org.bukkit.ExplosionResult;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.junit.Test;

import java.util.List;

import static org.mockito.Mockito.*;

public class MiningListenerTest {
    @Test public void noToolOrWorldLookupForUntrackedBreaks() {
        var mining = mock(MiningBonusLoot.class, CALLS_REAL_METHODS);
        doReturn(true).when(mining).isBonusLootActive();
        var event = mock(BlockBreakEvent.class);
        var block = mock(Block.class);
        when(event.isDropItems()).thenReturn(true);
        when(event.getBlock()).thenReturn(block);
        when(block.getType()).thenReturn(Material.OAK_LOG);
        mining.rememberManualTool(event);
        verify(event, never()).getPlayer();
        verify(block, never()).getWorld();
    }

    @Test public void onlyBlockDestroyingExplosionsCanChangeOrigins() {
        var origins = mock(MiningOrigins.class, CALLS_REAL_METHODS);
        for (ExplosionResult result : ExplosionResult.values()) {
            var block = mock(Block.class);
            when(block.getType()).thenReturn(Material.DIRT);
            var entityBlast = mock(EntityExplodeEvent.class);
            var blockBlast = mock(BlockExplodeEvent.class);
            when(entityBlast.getExplosionResult()).thenReturn(result);
            when(entityBlast.blockList()).thenReturn(List.of(block));
            when(blockBlast.getExplosionResult()).thenReturn(result);
            when(blockBlast.blockList()).thenReturn(List.of(block));
            origins.onExplosion(entityBlast);
            origins.onBlockExplosion(blockBlast);
            boolean destructive = result == ExplosionResult.DESTROY || result == ExplosionResult.DESTROY_WITH_DECAY;
            verify(block, times(destructive ? 2 : 0)).getType();
        }
    }
}
