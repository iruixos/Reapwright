package com.iruixos.reapwright.treefeller;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Owns payouts and wear for already verified world changes, including an interrupted harvest. */
final class HarvestSettlement implements AutoCloseable {
    final Map<Block, Collection<ItemStack>> drops = new LinkedHashMap<>();
    private final Player player;
    private final ItemStack axe;
    private final boolean allowBreak;
    int wear;
    private boolean closed;

    HarvestSettlement(Player player, ItemStack axe, boolean allowBreak) {
        this.allowBreak = allowBreak;
        this.player = player;
        this.axe = axe;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            for (var entry : drops.entrySet()) {
                Block block = entry.getKey();
                for (ItemStack item : entry.getValue()) {
                    if (!item.isEmpty()) block.getWorld().dropItemNaturally(block.getLocation(), item);
                }
            }
        } finally {
            ToolWear.apply(player, axe, wear, allowBreak);
        }
    }
}
