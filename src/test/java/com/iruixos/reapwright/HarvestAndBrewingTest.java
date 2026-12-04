package com.iruixos.reapwright;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.PluginManager;
import org.bukkit.potion.PotionType;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HarvestAndBrewingTest {
    @Test public void cancelledCandidateConsumesNoSeedsOrDurability() {
        ReapwrightPlugin plugin = mock(ReapwrightPlugin.class, CALLS_REAL_METHODS);
        YamlConfiguration config = new YamlConfiguration();
        config.set("fortune-boost-produce",false);
        doReturn(config).when(plugin).getConfig();
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(Material.WHEAT);
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        ItemStack hoe = mock(ItemStack.class);
        PluginManager manager = mock(PluginManager.class);
        doAnswer(call -> {
            PlayerHarvestBlockEvent harvest = call.getArgument(0);
            assertSame(block,harvest.getHarvestedBlock());
            harvest.setCancelled(true);
            return null;
        }).when(manager).callEvent(any(PlayerHarvestBlockEvent.class));
        try (var bukkit=mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            assertEquals("Another plugin blocked harvesting this crop.",
                    plugin.tryHarvest(player, inventory, hoe, block, mock(Ageable.class)));
        }
        verify(manager).callEvent(any(PlayerHarvestBlockEvent.class));
        verify(block,never()).setBlockData(any(),anyBoolean());
        verifyNoInteractions(inventory);
        verify(player,never()).damageItemStack(any(org.bukkit.inventory.EquipmentSlot.class),anyInt());
    }

    @Test public void changesOnlyMatchingSlotsAndRetainsTheInputBottle() {
        BrewerInventory contents=mock(BrewerInventory.class);
        BrewEvent event=mock(BrewEvent.class);
        when(event.getContents()).thenReturn(contents);
        ItemStack potato=mock(ItemStack.class);
        when(potato.getType()).thenReturn(Material.POISONOUS_POTATO);
        when(contents.getIngredient()).thenReturn(potato);
        ItemStack awkward=bottle(PotionType.AWKWARD), other=bottle(PotionType.WATER);
        when(contents.getItem(0)).thenReturn(awkward);
        when(contents.getItem(1)).thenReturn(other);
        ItemStack copy=mock(ItemStack.class);
        when(awkward.clone()).thenReturn(copy);
        PotionMeta retained=mock(PotionMeta.class);
        doAnswer(call -> {
            Consumer<PotionMeta> edit=call.getArgument(1);
            edit.accept(retained);
            return true;
        }).when(copy).editMeta(eq(PotionMeta.class),any());
        ItemStack vanillaResult=bottle(PotionType.POISON);
        var results=new ArrayList<>(List.of(vanillaResult,other));
        when(event.getResults()).thenReturn(results);
        ReapwrightPlugin.preserveBottleData(event);
        assertSame(copy,results.get(0));
        assertSame(other,results.get(1));
        verify(retained).setBasePotionType(PotionType.POISON);
    }

    private static ItemStack bottle(PotionType type) {
        ItemStack stack=mock(ItemStack.class);
        when(stack.getType()).thenReturn(Material.POTION);
        PotionMeta meta=mock(PotionMeta.class);
        when(meta.getBasePotionType()).thenReturn(type);
        when(stack.getItemMeta()).thenReturn(meta);
        return stack;
    }
}
