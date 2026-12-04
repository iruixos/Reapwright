package com.iruixos.reapwright.treefeller;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Statistic;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

final class ToolWear {
    private ToolWear() {}

    static int maximum(ItemStack stack) {
        if (stack.getItemMeta() instanceof Damageable meta && meta.hasMaxDamage()) return meta.getMaxDamage();
        return stack.getType().getMaxDurability();
    }

    static boolean[] roll(ItemStack stack, int logs) {
        if (stack.getItemMeta().isUnbreakable()) return new boolean[logs];
        return AxeWear.roll(logs, stack.getEnchantmentLevel(Enchantment.UNBREAKING), ThreadLocalRandom.current());
    }

    // Unbreaking was rolled before the harvest to offer the player a reliable axe-break decision.
    static void apply(Player player, ItemStack held, int wear, boolean allowBreak) {
        if (wear <= 0 || !(held.getItemMeta() instanceof Damageable meta) || meta.isUnbreakable()) return;
        var event = new PlayerItemDamageEvent(player, held, wear, wear);
        if (!event.callEvent() || event.getDamage() <= 0) return;
        int maximum = maximum(held);
        if (maximum < 1) return;
        long damage = (long) meta.getDamage() + event.getDamage();
        // A listener can increase damage. The reserved final durability point still requires acknowledgement.
        if (!allowBreak) damage = Math.min(damage, maximum - 1L);
        boolean stillHeld = player.getInventory().getItemInMainHand().equals(held);
        if (damage >= maximum) {
            new PlayerItemBreakEvent(player, held).callEvent();
            player.broadcastSlotBreak(EquipmentSlot.HAND);
            player.incrementStatistic(Statistic.BREAK_ITEM, held.getType());
            held.subtract();
            if (stillHeld) player.getInventory().setItemInMainHand(held.isEmpty() ? null : held);
        } else {
            meta.setDamage((int) damage);
            held.setItemMeta(meta);
            if (stillHeld) player.getInventory().setItemInMainHand(held);
        }
    }
}
