package com.iruixos.reapwright;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Replanting may use ordinary seeds and saplings. Leave custom items and equipment alone. */
public final class PlantingItems {
    private PlantingItems() {}

    public static boolean usable(ItemStack item, Material type) {
        return item != null && item.getType() == type && item.getAmount() > 0 && !item.hasItemMeta();
    }

    /** Check the full cost before changing any slot. Storage excludes armor and offhand. */
    public static boolean takeFromStorage(PlayerInventory inventory, Material type, int amount) {
        if (amount <= 0) return true;
        ItemStack[] storage = inventory.getStorageContents();
        int available = 0;
        for (ItemStack stack : storage) {
            if (usable(stack, type)) available += stack.getAmount();
            if (available >= amount) break;
        }
        if (available < amount) return false;
        for (int slot = 0; slot < storage.length && amount > 0; slot++) {
            ItemStack stack = storage[slot];
            if (!usable(stack, type)) continue;
            int take = Math.min(amount, stack.getAmount());
            int left = stack.getAmount() - take;
            inventory.setItem(slot, left == 0 ? null : stack.asQuantity(left));
            amount -= take;
        }
        return true;
    }
}
