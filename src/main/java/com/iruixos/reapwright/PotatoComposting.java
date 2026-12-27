package com.iruixos.reapwright;

import io.papermc.paper.event.block.CompostItemEvent;
import io.papermc.paper.event.entity.EntityCompostItemEvent;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Hopper;
import org.bukkit.block.data.Levelled;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.ThreadLocalRandom;

/** Poisonous potatoes use the configured chance without changing vanilla item definitions. */
final class PotatoComposting implements Listener {
    private static final int FULL = 7; // The next vanilla step is ripening, then bone meal extraction.
    private final Plugin plugin;
    private boolean enabled;
    private double chance;

    PotatoComposting(Plugin plugin) {
        this.plugin = plugin;
    }

    void configure(ConfigurationSection config) {
        enabled = config.getBoolean("poisonous-potatoes.composting.enabled", true);
        chance = Math.clamp(config.getDouble("poisonous-potatoes.composting.chance", 0.65), 0.0, 1.0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCompost(PlayerInteractEvent event) {
        if (!enabled || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY
                || event.getMaterial() != Material.POISONOUS_POTATO) return;
        Block block = event.getClickedBlock();
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || !accepting(block)) return;
        var inventory = player.getInventory();
        ItemStack held = inventory.getItemInMainHand();
        if (!held.isSimilar(event.getItem())) return;
        event.setCancelled(true);
        attempt(block, inventory, inventory.getHeldItemSlot(), held.asOne(), player);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent event) {
        // Avoid asking Paper to materialize a moving stack for unrelated transfers.
        if (!enabled || event.getDestination().getType() != InventoryType.COMPOSTER) return;
        queueTransfer(event);
    }

    void queueTransfer(InventoryMoveItemEvent event) {
        ItemStack moving = event.getItem();
        if (moving.getType() != Material.POISONOUS_POTATO) return;
        Location destination = event.getDestination().getLocation();
        if (destination == null || !destination.isWorldLoaded()) return;
        Block block = destination.getBlock();
        if (!accepting(block)) return;
        Inventory source = event.getSource();
        for (int slot = 0; slot < source.getSize(); slot++) {
            if (!moving.isSimilar(source.getItem(slot))) continue;
            // Paper restores the source count after a cancelled transfer. Recheck the slot next tick.
            event.setCancelled(true);
            int index = slot;
            ItemStack expected = moving.asOne();
            Block hopper = source.getHolder(false) instanceof Hopper holder ? holder.getBlock() : null;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!enabled || !event.isCancelled() || !accepting(block)) return;
                if (hopper != null && (!hopper.getWorld().isChunkLoaded(hopper.getX() >> 4, hopper.getZ() >> 4)
                        || !(hopper.getState(false) instanceof Hopper live)
                        || !live.getInventory().equals(source))) return;
                attempt(block, source, index, expected, null);
            });
            return;
        }
    }

    private static boolean accepting(Block block) {
        return block != null && block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                && block.getType() == Material.COMPOSTER && block.getBlockData() instanceof Levelled level
                && level.getLevel() < FULL;
    }

    private void attempt(Block block, Inventory source, int slot, ItemStack expected, Player player) {
        if (!expected.isSimilar(source.getItem(slot))) return;
        int rolled = ThreadLocalRandom.current().nextDouble() < chance ? 1 : 0;
        CompostItemEvent compost = player == null
                ? new CompostItemEvent(block, expected.clone(), rolled)
                : new EntityCompostItemEvent(player, block, expected.clone(), rolled);
        if (!compost.callEvent() || !enabled || !accepting(block)) return;
        ItemStack current = source.getItem(slot);
        if (!expected.isSimilar(current) || current.getAmount() < 1) return;
        if (player != null && (player.getGameMode() == GameMode.SPECTATOR
                || player.getInventory().getHeldItemSlot() != slot)) return;
        if (player == null || player.getGameMode() != GameMode.CREATIVE) {
            source.setItem(slot, current.getAmount() == 1 ? null : current.asQuantity(current.getAmount() - 1));
        }
        boolean success = compost.getLevelsToRaise() > 0;
        if (success) {
            Levelled level = (Levelled) block.getBlockData();
            level.setLevel(level.getLevel() + Math.min(FULL - level.getLevel(), compost.getLevelsToRaise()));
            block.setBlockData(level);
        }
        block.getWorld().playEffect(block.getLocation(), Effect.COMPOSTER_FILL_ATTEMPT, success ? 1 : 0);
    }
}
