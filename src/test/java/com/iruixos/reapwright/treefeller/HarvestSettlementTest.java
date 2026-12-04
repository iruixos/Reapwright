package com.iruixos.reapwright.treefeller;

import java.util.List;
import org.bukkit.World;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HarvestSettlementTest {
    @Test public void failedAuditPaysVerifiedDropsExactlyOnce() {
        Block block = mock(Block.class);
        World world = mock(World.class);
        ItemStack drop = mock(ItemStack.class);
        Location pos = new Location(world, 1, 2, 3);
        when(block.getWorld()).thenReturn(world);
        when(block.getLocation()).thenReturn(pos);
        HarvestSettlement settlement = new HarvestSettlement(mock(Player.class), mock(ItemStack.class), false);
        try (settlement) {
            settlement.drops.put(block, List.of(drop));
            throw new TreeProtectionAudit.AuditFailure("audit fixture", null);
        } catch (TreeProtectionAudit.AuditFailure expected) {
            assertEquals("audit fixture", expected.getMessage());
        }
        settlement.close();
        verify(world, times(1)).dropItemNaturally(pos, drop);
    }
}
