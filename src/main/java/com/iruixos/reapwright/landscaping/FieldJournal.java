package com.iruixos.reapwright.landscaping;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Supplier;

final class FieldJournal implements Listener {
    static final String TITLE = "Landscaper's Field Journal";
    private static final Component DISPLAY_NAME = Component.text(TITLE, NamedTextColor.DARK_GREEN);
    static final String PERMISSION = "reapwright.landscaping.journal";
    record Identity(UUID owner, UUID copy, String name) {}
    private final JavaPlugin plugin;
    private final LandStore db;
    private final FieldRecords records;
    private final Supplier<LandscapeConfig> settings;
    private final NamespacedKey recipe, ownerKey, copyKey, schema;
    // Only this listener writes recoveries. Rebuild the pending-owner index on each server start.
    private final Set<String> recoveryOwners = new HashSet<>();
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.getDefault()).withZone(ZoneId.systemDefault());
    FieldJournal(JavaPlugin plugin, LandStore db, Supplier<LandscapeConfig> settings) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.records = new FieldRecords(db);
        recipe = new NamespacedKey(plugin, "landscapers_field_journal");
        ownerKey = new NamespacedKey(plugin, "field_journal_owner");
        copyKey = new NamespacedKey(plugin, "field_journal_copy");
        schema = new NamespacedKey(plugin, "field_journal_version");
        if (db != null && db.healthy()) {
            recoveryOwners.addAll(db.rows(
                    "SELECT DISTINCT owner FROM recoveries WHERE state IN ('pending','delivering')", r -> r.getString(1)));
        }
    }
    boolean active() {
        var c = settings.get();
        return c != null && c.enabled && c.journal && db != null && db.healthy();
    }
    private boolean mayCraft(Player p) {
        return active() && settings.get().crafting && p.hasPermission(PERMISSION);
    }
    void refreshRecipe() {
        if (!active() || !settings.get().crafting) {
            stop();
            return;
        }
        if (!Bukkit.hasRecipe(recipe)) {
            var preview = ItemStack.of(Material.WRITTEN_BOOK);
            preview.editMeta(meta -> meta.displayName(DISPLAY_NAME));
            Bukkit.addRecipe(new ShapelessRecipe(recipe, preview).addIngredient(Material.BOOK).addIngredient(Material.FLINT));
        }
        Bukkit.getOnlinePlayers().forEach(this::syncRecipe);
    }
    private void syncRecipe(Player player) {
        boolean allowed = mayCraft(player);
        if (allowed == player.hasDiscoveredRecipe(recipe))
            return;
        if (allowed)
            player.discoverRecipe(recipe);
        else
            player.undiscoverRecipe(recipe);
    }
    void stop() {
        if (Bukkit.hasRecipe(recipe)) {
            for (Player player : Bukkit.getOnlinePlayers())
                if (player.hasDiscoveredRecipe(recipe))
                    player.undiscoverRecipe(recipe);
            Bukkit.removeRecipe(recipe);
        }
    }
    private boolean ours(Recipe r) {
        return r instanceof Keyed k && recipe.equals(k.getKey());
    }
    Identity identity(ItemStack book) {
        if (book == null || book.getType() != Material.WRITTEN_BOOK
                || !(book.getItemMeta() instanceof BookMeta meta))
            return null;
        var p = meta.getPersistentDataContainer();
        try {
            if (p.getOrDefault(schema, PersistentDataType.INTEGER, 0) != 1)
                return null;
            String owner = p.get(ownerKey, PersistentDataType.STRING),
                   copy = p.get(copyKey, PersistentDataType.STRING);
            if (owner == null || copy == null)
                return null;
            return new Identity(UUID.fromString(owner), UUID.fromString(copy),
                    meta.getAuthor() == null ? "Explorer" : meta.getAuthor());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
    private ItemStack sharedBook(Identity id) {
        return book(id, false, active() ? records.read(id.owner) : null);
    }
    private ItemStack book(Identity id, boolean exact, FieldRecords.BookData data) {
        var out = ItemStack.of(Material.WRITTEN_BOOK);
        out.editMeta(BookMeta.class, meta -> {
            var p = meta.getPersistentDataContainer();
            p.set(schema, PersistentDataType.INTEGER, 1);
            p.set(ownerKey, PersistentDataType.STRING, id.owner.toString());
            p.set(copyKey, PersistentDataType.STRING, id.copy.toString());
            meta.title(Component.text(TITLE));
            meta.author(Component.text(id.name));
            meta.displayName(DISPLAY_NAME);
            meta.setGeneration(BookMeta.Generation.TATTERED);
            meta.setMaxStackSize(1);
            meta.pages(pages(id, exact, data));
        });
        return out;
    }
    private static Component heading(String s) {
        return Component.text(s, NamedTextColor.DARK_GREEN).append(Component.newline());
    }
    private static Component link(String label, int page) {
        return Component.text(label, NamedTextColor.DARK_AQUA)
                .clickEvent(ClickEvent.changePage(page))
                .append(Component.newline());
    }
    private List<Component> pages(Identity id, boolean exact, FieldRecords.BookData data) {
        var cfg = settings.get();
        if (data == null)
            return List.of(heading(TITLE).append(Component.text(id.name)));
        var pages = new ArrayList<Component>();
        pages.add(Component.empty());
        long events = data.finds().stream().mapToLong(FieldRecords.Finding::events).sum();
        long units = data.finds().stream().mapToLong(FieldRecords.Finding::units).sum();
        pages.add(heading("Field statistics")
                        .append(Component.text("Excavations: " + data.excavations() + "\nDiscoveries: " + events
                                + "\nItems found: " + units + "\nUnique finds: " + data.finds().size())));
        int terrain = pages.size() + 1;
        var terrainLines = new ArrayList<String>();
        for (var v : data.visits())
            if (v.category().equals("terrain") || v.category().equals("biome"))
                terrainLines.add(FieldRecords.label(v.name()) + " · " + v.count());
        long worlds = data.visits().stream().filter(v -> v.category().equals("world")).count();
        terrainLines.add("Worlds explored: " + worlds);
        listPages(pages, "Terrain records", terrainLines, 10);
        int findings = pages.size() + 1;
        for (var f : data.finds()) {
            if (pages.size() >= 73)
                break;
            String loc = switch (cfg.privacy) {
                case "approximate" -> "\nChunk " + (f.x() >> 4) + ", " + (f.z() >> 4);
                case "owner-only-exact" -> exact ? "\n" + f.x() + ", " + f.y() + ", " + f.z() : "";
                default -> "";
            };
            pages.add(heading(FieldRecords.label(f.item()))
                            .append(Component.text(f.rarity() + "\n" + f.events() + " discoveries\n" + f.units()
                                    + " items\n\n" + DATE.format(Instant.ofEpochSecond(f.utc())) + "\n"
                                    + f.world() + "\n" + FieldRecords.label(f.terrain()) + " · "
                                    + FieldRecords.label(f.biome()) + loc)));
        }
        if (data.finds().isEmpty())
            pages.add(heading("Findings catalogue")
                            .append(Component.text("Your first discovery will appear here.")));
        if (!cfg.hidden) {
            var missing = new TreeSet<>(cfg.catalogue());
            data.finds().forEach(f -> missing.remove(f.item()));
            if (!missing.isEmpty())
                // Preserve room for the milestone section within the vanilla 100-page book.
                listPages(pages, "Still to discover", missing.stream().map(FieldRecords::label).toList(),
                        100 - pages.size() - 10);
        }
        int milestones = pages.size() + 1;
        var goals = new ArrayList<>(data.milestones());
        long families = data.visits().stream().filter(v -> v.category().equals("family")).count();
        next(goals, "Excavations", cfg.blockGoals, data.excavations());
        next(goals, "Unique finds", cfg.findGoals, data.finds().size());
        next(goals, "Terrain families", cfg.terrainGoals, families);
        listPages(pages, "Milestones", goals, 10);
        pages.set(0,
                heading(TITLE)
                        .append(Component.text(id.name + "'s notes\n\n"))
                        .append(link("Field statistics", 2))
                        .append(link("Terrain records", terrain))
                        .append(link("Findings", findings))
                        .append(link("Milestones", milestones)));
        return pages;
    }
    private static void next(List<String> lines, String label, List<Integer> goals, long n) {
        goals.stream().filter(g -> g > n).findFirst().ifPresent(g -> lines.add(label + ": " + n + "/" + g));
    }
    private static void listPages(List<Component> pages, String title, List<String> lines, int cap) {
        if (lines.isEmpty()) {
            pages.add(heading(title).append(Component.text("No entries yet.")));
            return;
        }
        for (int i = 0; i < lines.size() && i < cap * 5; i += 5)
            pages.add(heading(title).append(
                    Component.text(String.join("\n", lines.subList(i, Math.min(i + 5, lines.size()))))));
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void prepare(PrepareItemCraftEvent e) {
        var inv = e.getInventory();
        if (Arrays.stream(inv.getMatrix()).anyMatch(i -> identity(i) != null)) {
            inv.setResult(null);
            return;
        }
        if (!ours(e.getRecipe()))
            return;
        if (!(e.getView().getPlayer() instanceof Player player) || !mayCraft(player)) {
            inv.setResult(null);
            return;
        }
        inv.setResult(sharedBook(new Identity(player.getUniqueId(), UUID.randomUUID(), player.getName())));
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void craft(CraftItemEvent e) {
        if (Arrays.stream(e.getInventory().getMatrix()).anyMatch(i -> identity(i) != null)) {
            e.setCancelled(true);
            return;
        }
        if (!ours(e.getRecipe()))
            return;
        if (!(e.getWhoClicked() instanceof Player p) || !mayCraft(p)) {
            e.setCancelled(true);
            return;
        }
        Identity preview = identity(e.getCurrentItem());
        if (preview == null || !preview.owner.equals(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        // Paper recomputes the tagged preview for each craft, including each repetition of a shift-click.
        // Leaving consumption and delivery to the native menu also honors later cancellation.
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void crafter(CrafterCraftEvent e) {
        if (ours(e.getRecipe())
                || e.getBlock().getState() instanceof Crafter c
                        && Arrays.stream(c.getInventory().getContents()).anyMatch(i -> identity(i) != null))
            e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void anvil(PrepareAnvilEvent e) {
        if (identity(e.getInventory().getItem(0)) != null || identity(e.getInventory().getItem(1)) != null)
            e.setResult(null);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void grind(PrepareGrindstoneEvent e) {
        if (identity(e.getInventory().getItem(0)) != null || identity(e.getInventory().getItem(1)) != null)
            e.setResult(null);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick() || e.useItemInHand() == Event.Result.DENY)
            return;
        var id = identity(e.getItem());
        if (id == null)
            return;
        Player p = e.getPlayer();
        if (!p.hasPermission(PERMISSION)) {
            e.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (!active())
            return;
        var block = e.getClickedBlock();
        var hand = e.getHand();
        if (hand == null || !e.getItem().equals(p.getInventory().getItem(hand))) return;
        // Only the temporary owner view may contain exact coordinates. Read one profile for both views.
        var data = records.read(id.owner);
        var shared = book(id, false, data);
        p.getInventory().setItem(hand, shared);
        // Let the native interaction decide between opening the block and reading the shared edition.
        if (block != null && !p.isSneaking())
            return;
        e.setUseItemInHand(Event.Result.DENY);
        p.openBook(id.owner.equals(p.getUniqueId()) && settings.get().privacy.equals("owner-only-exact")
                        ? book(id, true, data)
                        : shared);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void lectern(InventoryOpenEvent e) {
        if (!(e.getInventory() instanceof LecternInventory inv))
            return;
        var id = identity(inv.getItem(0));
        if (id == null)
            return;
        if (!e.getPlayer().hasPermission(PERMISSION)) {
            e.setCancelled(true);
            return;
        }
        if (active())
            inv.setItem(0, sharedBook(id));
    }
    private List<Identity> contents(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return List.of();
        var found = new ArrayList<Identity>();
        collect(item, found, 0);
        return found;
    }
    private void collect(ItemStack item, List<Identity> found, int depth) {
        if (item == null || depth > 16 || (depth > 0 && !item.hasItemMeta())) return;
        if (item.getType() == Material.WRITTEN_BOOK) {
            var id = identity(item);
            if (id != null) found.add(id);
            return;
        }
        var meta = item.getItemMeta();
        if (meta instanceof BundleMeta bundle)
            for (var entry : bundle.getItems()) collect(entry, found, depth + 1);
        if (meta instanceof BlockStateMeta block && block.hasBlockState()
                && block.getBlockState() instanceof Container container)
            for (var entry : container.getSnapshotInventory().getContents()) collect(entry, found, depth + 1);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spawn(ItemSpawnEvent e) {
        Item i = e.getEntity();
        if (!contents(i.getItemStack()).isEmpty()) {
            i.setUnlimitedLifetime(true);
            i.setInvulnerable(true);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Item item))
            return;
        var ids = contents(item.getItemStack());
        if (ids.isEmpty())
            return;
        e.setCancelled(true);
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID && lost(ids))
            item.remove();
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void despawn(ItemDespawnEvent e) {
        if (!contents(e.getEntity().getItemStack()).isEmpty())
            e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void merge(ItemMergeEvent e) {
        if (!contents(e.getEntity().getItemStack()).isEmpty() || !contents(e.getTarget().getItemStack()).isEmpty())
            e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void removed(EntityRemoveEvent e) {
        if (e.getCause() == EntityRemoveEvent.Cause.OUT_OF_WORLD && e.getEntity() instanceof Item i)
            lost(contents(i.getItemStack()));
    }
    private boolean lost(List<Identity> ids) {
        if (ids.isEmpty() || db == null || !db.healthy())
            return false;
        db.atomic(() -> {
            for (var id : ids)
                db.update("INSERT INTO recoveries VALUES(?,?,?,'pending') ON CONFLICT(copy) DO UPDATE SET "
                          + "state='pending' WHERE state='returned'",
                        id.copy, id.owner, id.name);
            return null;
        });
        for (var owner : ids.stream().map(Identity::owner).distinct().toList()) {
            recoveryOwners.add(owner.toString());
            Player p = Bukkit.getPlayer(owner);
            if (p != null)
                Bukkit.getScheduler().runTask(plugin, () -> recover(p));
        }
        return true;
    }
    @EventHandler
    public void join(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline())
                return;
            if (Bukkit.hasRecipe(recipe))
                syncRecipe(player);
            recover(player);
        });
    }
    @EventHandler
    public void respawn(PlayerRespawnEvent e) {
        Player player = e.getPlayer();
        if (awaitingRecovery(player)) Bukkit.getScheduler().runTask(plugin, () -> recover(player));
    }
    @EventHandler
    public void closed(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p && awaitingRecovery(p))
            Bukkit.getScheduler().runTask(plugin, () -> recover(p));
    }
    private boolean awaitingRecovery(Player p) {
        return !recoveryOwners.isEmpty() && recoveryOwners.contains(p.getUniqueId().toString());
    }
    void recover(Player p) {
        if (!awaitingRecovery(p) || db == null || !db.healthy() || !p.isOnline() || p.isDead())
            return;
        var entries = db.rows(
                "SELECT copy,name,state FROM recoveries WHERE owner=? AND state IN ('pending','delivering')",
                r -> List.of(r.getString(1), r.getString(2), r.getString(3)), p.getUniqueId());
        if (entries.isEmpty()) {
            recoveryOwners.remove(p.getUniqueId().toString());
            return;
        }
        var held = new HashSet<UUID>();
        for (var stack : p.getInventory().getContents())
            for (var id : contents(stack)) held.add(id.copy);
        boolean complete = true;
        for (var row : entries) {
            UUID copy = UUID.fromString(row.get(0));
            if (held.contains(copy)) {
                p.saveData();
                db.update("UPDATE recoveries SET state='returned' WHERE copy=?", copy);
                continue;
            }
            int slot = p.getInventory().firstEmpty();
            if (slot < 0 || slot >= 36 || !row.get(2).equals("pending")) {
                complete = false;
                continue;
            }
            ItemStack item = sharedBook(new Identity(p.getUniqueId(), copy, row.get(1)));
            if (db.update("UPDATE recoveries SET state='delivering' WHERE copy=? AND state='pending'", copy) != 1) {
                complete = false;
                continue;
            }
            p.getInventory().setItem(slot, item);
            p.saveData();
            db.update("UPDATE recoveries SET state='returned' WHERE copy=?", copy);
            p.sendMessage("Your field journal was recovered from the void.");
        }
        if (complete) recoveryOwners.remove(p.getUniqueId().toString());
    }
}
