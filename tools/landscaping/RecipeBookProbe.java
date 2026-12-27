package com.iruixos.reapwright.check;

import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.*;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** Exercises the recipe-book messages and clicks used by a vanilla Survival client. */
final class RecipeBookProbe {
    private static final NamespacedKey RECIPE = NamespacedKey.fromString("reapwright:landscapers_field_journal");
    private static final NamespacedKey OWNER = NamespacedKey.fromString("reapwright:field_journal_owner");
    private static final String TITLE = "Landscaper's Field Journal";
    private static final String PERMISSION = "reapwright.landscaping.journal";

    private final LandscapingProbe probe;
    private final String stock, enabled;
    private final List<RecipeDisplayEntry> added = new ArrayList<>();
    private final List<RecipeDisplayId> removed = new ArrayList<>();

    RecipeBookProbe(LandscapingProbe probe, String stock, String enabled) {
        this.probe = probe;
        this.stock = stock;
        this.enabled = enabled;
    }

    void run() throws Exception {
        probe.override(enabled.replace("crafting-enabled: true", "crafting-enabled: false"));
        var existing = probe.player("BookCrafter", this::capture);
        var denied = probe.player("NoJournal", ignored -> {});
        var list = existing.level().getServer().getPlayerList().getPlayers();
        existing.level().addNewPlayer(existing);
        list.add(existing);
        list.add(denied);
        denied.getBukkitEntity().addAttachment(probe, PERMISSION, false);
        check(!known(existing) && !known(denied), "fresh players with crafting disabled");

        probe.override(enabled);
        var display = findDisplay(existing);
        check(known(existing) && !known(denied), "eligible online player unlocks on reload");
        craft(existing, display);
        probe.override(enabled.replace("crafting-enabled: true", "crafting-enabled: false"));
        check(!known(existing) && Bukkit.getRecipe(RECIPE) == null, "disabled recipe forgotten and unregistered");
        check(removed.contains(display.id()), "matching client removal for disabled recipe");

        added.clear();
        probe.override(enabled);
        check(known(existing), "same player rediscovers after enabling crafting");
        findDisplay(existing);
        added.clear();
        probe.override(enabled);
        check(added.isEmpty(), "unchanged config avoids duplicate journal unlock");
        var newcomer = probe.player("JournalNewcomer", this::capture);
        newcomer.level().addNewPlayer(newcomer);
        list.add(newcomer);
        new PlayerJoinEvent(newcomer.getBukkitEntity(), net.kyori.adventure.text.Component.empty()).callEvent();
        probe.later(2, () -> {
            check(known(newcomer), "newcomer unlocks on join");
            // Open the second player’s 3x3 menu at a real crafting table.
            var table = newcomer.getBukkitEntity().getLocation().getBlock();
            table.setType(Material.CRAFTING_TABLE);
            newcomer.getBukkitEntity().openWorkbench(table.getLocation(), false);
            check(newcomer.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu,
                    "native crafting table open");
            craft(newcomer, findDisplay(newcomer));
            probe.override(stock);
            list.removeAll(List.of(existing, denied, newcomer));
            probe.getLogger().info("PASS recipe book registration, named display with book and flint, 2x2 and 3x3 recipe selection and owner-bound craft, join, online reload, permission and disable/enable");
            probe.getLogger().info("LANDSCAPING PROBE COMPLETE");
            Bukkit.shutdown();
        });
    }

    private static boolean known(ServerPlayer player) {
        return player.getBukkitEntity().hasDiscoveredRecipe(RECIPE);
    }

    private void capture(Packet<?> packet) {
        if (packet instanceof ClientboundRecipeBookAddPacket update)
            update.entries().forEach(entry -> added.add(entry.contents()));
        if (packet instanceof ClientboundRecipeBookRemovePacket update)
            removed.addAll(update.recipes());
    }

    private RecipeDisplayEntry findDisplay(ServerPlayer player) {
        var context = SlotDisplayContext.fromLevel(player.level());
        var manager = player.level().getServer().getRecipeManager();
        for (var entry : added) {
            var serverDisplay = manager.getRecipeFromDisplay(entry.id());
            if (serverDisplay == null || !serverDisplay.parent().id().identifier().toString().equals(RECIPE.toString()))
                continue;
            var display = (ShapelessCraftingRecipeDisplay) entry.display();
            var result = display.result().resolveForFirstStack(context);
            check(result.is(Items.WRITTEN_BOOK) && TITLE.equals(result.getHoverName().getString()),
                    "named written-book recipe preview: " + result.getHoverName().getString());
            var ingredients = display.ingredients().stream()
                    .map(slot -> slot.resolveForFirstStack(context).getItem()).toList();
            check(ingredients.size() == 2 && ingredients.containsAll(List.of(Items.BOOK, Items.FLINT)),
                    "book and flint in client recipe display");
            var contents = new StackedItemContents();
            contents.accountStack(Items.BOOK.getDefaultInstance());
            check(!entry.canCraft(contents), "recipe-book craftable filter rejects missing flint");
            contents.accountStack(Items.FLINT.getDefaultInstance());
            check(entry.canCraft(contents), "recipe-book craftable filter accepts both ingredients");
            return entry;
        }
        throw new AssertionError("Missing journal in outgoing recipe-book entries: " + added.size());
    }

    private static void craft(ServerPlayer player, RecipeDisplayEntry recipe) {
        var inv = player.getBukkitEntity().getInventory();
        inv.clear();
        inv.addItem(ItemStack.of(Material.BOOK), ItemStack.of(Material.FLINT));
        var menu = player.containerMenu;
        player.connection.handlePlaceRecipe(new ServerboundPlaceRecipePacket(menu.containerId, recipe.id(), false));
        var grid = (CraftingInventory) menu.getBukkitView().getTopInventory();
        var placed = Arrays.stream(grid.getMatrix()).filter(Objects::nonNull)
                .filter(stack -> !stack.isEmpty()).map(ItemStack::getType).toList();
        check(placed.size() == 2 && placed.containsAll(List.of(Material.BOOK, Material.FLINT)),
                "recipe-book click placed book and flint in the crafting grid: " + placed);
        ItemStack preview = grid.getResult();
        check(preview != null && preview.getType() == Material.WRITTEN_BOOK
                && player.getUUID().toString().equals(preview.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING)),
                "personalized recipe-book grid result: " + preview);
        check(!player.isImmobile(), "test player can interact with result slot");
        player.connection.handleContainerClick(new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(),
                (short) 0, (byte) 0, ContainerInput.QUICK_MOVE, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
        var books = Arrays.stream(inv.getContents()).filter(Objects::nonNull)
                .filter(item -> item.getType() == Material.WRITTEN_BOOK).toList();
        check(books.size() == 1 && player.getUUID().toString().equals(
                books.getFirst().getPersistentDataContainer().get(OWNER, PersistentDataType.STRING)),
                "result-slot click delivered the owner's journal: " + books + ", remaining result " + grid.getResult());
        check(Arrays.stream(grid.getMatrix()).allMatch(item -> item == null || item.isEmpty()),
                "journal consumed both ingredients");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
