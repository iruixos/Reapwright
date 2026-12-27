package com.iruixos.reapwright.check;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.Plugin;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Exercises the normal Survival use-item-on-block path with the installed protection plugins. */
final class CropProbe implements Listener {
    private final ServerPlayer farmer;
    private Block cell;
    private int harvests;
    private int followUps;
    private Map<Material, Integer> delivered;

    private CropProbe(ServerPlayer farmer, Block cell) {
        this.farmer = farmer;
        this.cell = cell;
    }

    static void run(Plugin probe, ServerPlayer farmer, List<String> actionBars, Block cell) {
        var check = new CropProbe(farmer, cell);
        Bukkit.getPluginManager().registerEvents(check, probe);
        try {
            check.test(actionBars);
        } finally {
            HandlerList.unregisterAll(check);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void record(PlayerHarvestBlockEvent event) {
        if (!cell.equals(event.getHarvestedBlock()) || !event.getPlayer().equals(farmer.getBukkitEntity())) return;
        harvests++;
        delivered = contents(event.getItemsHarvested());
    }

    private static Map<Material, Integer> contents(Iterable<ItemStack> items) {
        var totals = new EnumMap<Material, Integer>(Material.class);
        for (var item : items) {
            if (item != null && !item.isEmpty()) totals.merge(item.getType(), item.getAmount(), Integer::sum);
        }
        return totals;
    }

    private Map<Material, Integer> inventory() {
        return contents(java.util.Arrays.asList(farmer.getBukkitEntity().getInventory().getStorageContents()));
    }

    private void click(InteractionHand hand) {
        var hit = new BlockHitResult(new Vec3(cell.getX() + .5, cell.getY() + .4, cell.getZ() + .5),
                Direction.UP, new BlockPos(cell.getX(), cell.getY(), cell.getZ()), false);
        farmer.gameMode.useItemOn(farmer, ((CraftWorld)cell.getWorld()).getHandle(), farmer.getItemInHand(hand), hand, hit);
    }

    private void plant(Material crop, boolean ripe) {
        cell.getRelative(0, -1, 0).setType(crop == Material.NETHER_WART ? Material.SOUL_SAND : Material.FARMLAND, false);
        var age = (Ageable) crop.createBlockData();
        age.setAge(ripe ? age.getMaximumAge() : 1);
        cell.setBlockData(age, false);
    }

    private int wear() {
        return ((Damageable)farmer.getBukkitEntity().getInventory().getItemInMainHand().getItemMeta()).getDamage();
    }

    static void captureActionBar(Packet<?> packet, List<String> messages) {
        if (packet instanceof ClientboundSetActionBarTextPacket bar) messages.add(bar.text().getString());
        if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) messages.add(chat.content().getString());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void followUp(PlayerInteractEvent event) {
        if (farmer.getBukkitEntity().equals(event.getPlayer()) && cell.getRelative(0, 0, -1).equals(event.getClickedBlock())
                && event.useInteractedBlock() == Event.Result.DENY && event.useItemInHand() == Event.Result.DEFAULT) {
            followUps++;
        }
    }

    private void testFollowUp(List<String> actionBars) {
        var inv = farmer.getBukkitEntity().getInventory();
        inv.clear();
        var hoe = ItemStack.of(Material.NETHERITE_HOE);
        hoe.addEnchantment(Enchantment.FORTUNE, 3);
        inv.setItemInMainHand(hoe);
        inv.setItemInOffHand(ItemStack.of(Material.SHIELD));
        plant(Material.POTATOES, true);
        var behind = cell.getRelative(0, 0, -1);
        behind.getRelative(0, -1, 0).setType(Material.FARMLAND, false);
        behind.setBlockData(cell.getBlockData(), false);
        try {
            // The replanted crop is shorter. The second packet now points at the next ripe potato.
            farmer.snapTo(cell.getX() + .5, cell.getY(), cell.getZ() + 2.5, 180, 30);
            // Packet handlers reject simulated players until they are added to a level.
            if (!farmer.getBukkitEntity().isValid()) {
                ((CraftWorld) cell.getWorld()).getHandle().addNewPlayer(farmer);
                farmer.setNoGravity(true);
            }
            var listener = farmer.connection;
            if (!listener.hasClientLoaded()) listener.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            var hit = (BlockHitResult) farmer.pick(4.5, 1.0f, false);
            actionBars.clear();
            listener.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 1));
            listener.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 2, 180, 30));
            check(followUps == 1, "Paper issued exactly one denied follow-up at the second potato");
            check(harvests == 1 && wear() == 1 && ((Ageable) cell.getBlockData()).getAge() == 0,
                    "one harvest, one replant and one wear");
            var next = (Ageable) behind.getBlockData();
            check(next.getAge() == next.getMaximumAge(), "second potato untouched");
            check(actionBars.isEmpty(), "unexpected action bar after harvest: " + actionBars);
            click(InteractionHand.MAIN_HAND);
            check(actionBars.equals(List.of("This crop is still growing.")), "a new immature click still gives feedback");
        } finally {
            behind.setType(Material.AIR, false);
        }
    }

    private void test(List<String> actionBars) {
        var player = farmer.getBukkitEntity();
        var inv = player.getInventory();
        var original = inv.getContents();
        check(!player.isOp() && player.hasPermission("reapwright.use"), "ordinary player has harvest permission");
        try {
            testFollowUp(actionBars);
            farmer.snapTo(cell.getX() + .5, cell.getY(), cell.getZ() + 2, 180, 0);
            for (var hoe : List.of(Material.DIAMOND_HOE, Material.NETHERITE_HOE)) {
                for (var crop : List.of(Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART)) {
                    var seed = switch (crop) {
                        case WHEAT -> Material.WHEAT_SEEDS;
                        case CARROTS -> Material.CARROT;
                        case POTATOES -> Material.POTATO;
                        case BEETROOTS -> Material.BEETROOT_SEEDS;
                        case NETHER_WART -> Material.NETHER_WART;
                        default -> throw new AssertionError(crop);
                    };
                    inv.clear();
                    var tool = ItemStack.of(hoe);
                    if (hoe == Material.NETHERITE_HOE) tool.addEnchantment(Enchantment.FORTUNE, 3);
                    inv.setItemInMainHand(tool);
                    inv.setItem(12, ItemStack.of(seed, 2));
                    plant(crop, true);
                    var expected = inventory();
                    int previous = harvests;
                    click(InteractionHand.MAIN_HAND);
                    String label = crop + " with " + hoe;
                    check(harvests == previous + 1, "exactly one harvest event for " + label + " (seen " + (harvests-previous) + ")");
                    delivered.forEach((type, amount) -> expected.merge(type, amount, Integer::sum));
                    expected.merge(seed, -1, Integer::sum);
                    expected.values().removeIf(amount -> amount == 0);
                    check(cell.getType() == crop && ((Ageable)cell.getBlockData()).getAge() == 0, "crop replanted: " + label);
                    check(expected.equals(inventory()) && wear() == 1, "exact drop, replant and durability accounting: " + label);
                    click(InteractionHand.MAIN_HAND);
                    check(harvests == previous + 1 && expected.equals(inventory()) && wear() == 1, "immature repeat ignored: " + label);
                }
            }
            plant(Material.WHEAT, true);
            inv.setItemInOffHand(ItemStack.of(Material.DIAMOND_HOE));
            var before = inventory();
            int previous = harvests, damage = wear();
            click(InteractionHand.OFF_HAND);
            var age = (Ageable) cell.getBlockData();
            check(harvests == previous && wear() == damage && before.equals(inventory()) && age.getAge() == age.getMaximumAge(),
                    "offhand ignored; harvest count " + harvests + "/" + previous + ", damage " + wear() + "/" + damage);
            cell.setType(Material.AIR, false);
            if (Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
                // A fresh site avoids WorldGuard's short-lived query cache for the previously unprotected crop.
                cell = cell.getRelative(0, 0, 8);
                plant(Material.WHEAT, true);
                farmer.snapTo(cell.getX()+.5, cell.getY(), cell.getZ()+2, 180, 0);
                RegionProbe.denied(cell, () -> click(InteractionHand.MAIN_HAND));
                age = (Ageable) cell.getBlockData();
                check(harvests == previous && wear() == damage && before.equals(inventory()) && age.getAge() == age.getMaximumAge(),
                        "region denial preserves crop, hoe and drops; harvest count " + harvests + "/" + previous + ", damage " + wear() + "/" + damage);
            }
        } finally {
            inv.setContents(original);
            cell.setType(Material.AIR, false);
        }
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
