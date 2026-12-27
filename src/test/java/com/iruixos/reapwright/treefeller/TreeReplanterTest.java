package com.iruixos.reapwright.treefeller;

import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class TreeReplanterTest {
    @Test public void maturePropaguleCanPayFromImmutableAttachmentDrops() {
        Block base = mock(Block.class);
        Block soil = mock(Block.class);
        when(base.getRelative(BlockFace.DOWN)).thenReturn(soil);
        when(soil.getType()).thenReturn(Material.MUD);
        when(base.getType()).thenReturn(Material.AIR, Material.MANGROVE_PROPAGULE);
        var site = new TreeReplanter.Site(List.of(base), Map.of(base, Material.MUD), Material.MANGROVE_PROPAGULE);
        ItemStack propagule = mock(ItemStack.class);
        when(propagule.getType()).thenReturn(Material.MANGROVE_PROPAGULE);
        when(propagule.getAmount()).thenReturn(1);
        Player player = mock(Player.class);
        TreeProtectionAudit audit = mock(TreeProtectionAudit.class);
        // TreeAttachmentStates returns a List.of(...) for a mature hanging propagule.
        String status = new TreeReplanter().plant(site, Map.of(base, List.of(propagule)), player, false, false, audit);
        assertTrue(status, status.startsWith("replanted 1 MANGROVE_PROPAGULE"));
        verify(propagule).setAmount(0);
        verify(base).setType(Material.MANGROVE_PROPAGULE, false);
        verify(audit).placed(player, base);
    }
}
