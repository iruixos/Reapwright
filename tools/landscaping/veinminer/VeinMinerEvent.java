package de.miraculixx.veinminer;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.List;

/** Event contract fixture for disposable servers without the optional Veinminer binary. */
public final class VeinMinerEvent extends JavaPlugin {
    public static final class VeinminerEvent extends BlockBreakEvent {
        private final Location source;
        public VeinminerEvent(Block block, Player player, Location source) {
            super(block, player);
            this.source = source;
        }
        public Location getSourceLocation() {
            return source;
        }
    }
    public static final class VeinminerDropEvent extends Event implements Cancellable {
        private static final HandlerList HANDLERS = new HandlerList();
        private final Player player;
        private final BlockState state;
        private final List<ItemStack> items;
        private boolean cancelled;
        public VeinminerDropEvent(Player player, BlockState state, List<ItemStack> items) {
            this.player = player;
            this.state = state;
            this.items = items;
        }
        public Player getPlayer() {
            return player;
        }
        public BlockState getBlockState() {
            return state;
        }
        public List<ItemStack> getItems() {
            return items;
        }
        public boolean isCancelled() {
            return cancelled;
        }
        public void setCancelled(boolean value) {
            cancelled = value;
        }
        public HandlerList getHandlers() {
            return HANDLERS;
        }
        public static HandlerList getHandlerList() {
            return HANDLERS;
        }
    }
}
