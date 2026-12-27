package com.iruixos.reapwright;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class PlantingItemsTest {
    private ItemStack saplings(int amount, boolean custom) {
        ItemStack item = mock(ItemStack.class);
        when(item.getType()).thenReturn(Material.DARK_OAK_SAPLING);
        when(item.hasItemMeta()).thenReturn(custom);
        when(item.getAmount()).thenReturn(amount);
        return item;
    }

    @Test public void fullFootprintUsesOnlyPlainStacksFromOneStorageSnapshot() {
        PlayerInventory storage = mock(PlayerInventory.class);
        ItemStack custom = saplings(4, true), first = saplings(2, false), last = saplings(5, false);
        ItemStack remaining = saplings(3, false);
        when(last.asQuantity(3)).thenReturn(remaining);
        when(storage.getStorageContents()).thenReturn(new ItemStack[] {custom, first, null, last});
        assertTrue(PlantingItems.takeFromStorage(storage, Material.DARK_OAK_SAPLING, 4));
        verify(storage).getStorageContents();
        verify(storage).setItem(1, null);
        verify(storage).setItem(3, remaining);
        verifyNoMoreInteractions(storage);
    }

    @Test public void insufficientPlainSaplingsNeverPartiallyCharge() {
        PlayerInventory storage = mock(PlayerInventory.class);
        ItemStack one = saplings(1, false), named = saplings(3, true);
        when(storage.getStorageContents()).thenReturn(new ItemStack[] {one, null, named});
        assertFalse(PlantingItems.takeFromStorage(storage, Material.DARK_OAK_SAPLING, 4));
        verify(storage).getStorageContents();
        verifyNoMoreInteractions(storage);
    }
}
