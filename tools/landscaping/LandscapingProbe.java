package com.iruixos.reapwright.check;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.generator.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.function.Consumer;

/** Disposable-server integration probe. Never install in a player world. */
public final class LandscapingProbe extends JavaPlugin implements Listener {
    private World world;
    private int cx, base;
    private final int cz = 120, z = cz * 16 + 5;
    private ServerPlayer miner, builder;
    private final List<String> actionBars = new ArrayList<>();
    private Path data;
    private String stock;
    private boolean cancelBreak, suppressDrops, cancelDrops;
    private UUID minerId;
    private final List<String> inspectReplies = new ArrayList<>();
    private String recoveringCopy;
    private int historyX;
    private final Map<Path, byte[]> previousConfigs = new HashMap<>();
    private static void check(boolean condition, String why) {
        if (!condition)
            throw new AssertionError(why);
    }
    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskLater(this, () -> step(this::setup), 8);
    }
    @FunctionalInterface
    interface Task {
        void run() throws Exception;
    }
    private void step(Task task) {
        try {
            task.run();
        } catch (Throwable failure) {
            getLogger().log(java.util.logging.Level.SEVERE, "LANDSCAPING PROBE FAILED", failure);
            Bukkit.shutdown();
        }
    }
    void later(long delay, Task task) {
        Bukkit.getScheduler().runTaskLater(this, () -> step(task), delay);
    }
    // The status command reads the ledger after outstanding commits. Wait for successful
    // item handoffs to be acknowledged before comparing inventory with the journal.
    private void afterBreaks(Task next) {
        later(2, () -> awaitDeliveries(next, 100));
    }
    private void awaitDeliveries(Task next, int remaining) throws Exception {
        var output = new ArrayList<String>();
        var sender = Bukkit.getServer().createCommandSender(
                line -> output.add(PlainTextComponentSerializer.plainText().serialize(line)));
        Bukkit.dispatchCommand(sender, "reapwright landscaping status");
        if (output.stream().anyMatch(line -> line.contains("unresolved awards 0,"))) {
            next.run();
            return;
        }
        check(remaining > 0, "Landscaping deliveries did not settle: " + output);
        later(1, () -> awaitDeliveries(next, remaining - 1));
    }
    private void awaitEntityTicking(Chunk chunk, int remaining, Task next) throws Exception {
        Chunk.LoadLevel level = chunk.getLoadLevel();
        if (level == Chunk.LoadLevel.ENTITY_TICKING) {
            next.run();
            return;
        }
        check(remaining > 0, "Chunk " + chunk.getX() + "," + chunk.getZ()
                + " did not become entity-ticking for the gravity check; load level " + level);
        later(1, () -> awaitEntityTicking(chunk, remaining - 1, next));
    }
    private void ok(String label) {
        getLogger().info("PASS " + label);
    }
    private Path config() {
        return data.resolve("config-landscaping.yml");
    }
    List<String> override(String yaml) throws Exception {
        Files.writeString(config(), yaml);
        var messages = new ArrayList<String>();
        var sender = Bukkit.getServer().createCommandSender(
                line -> messages.add(PlainTextComponentSerializer.plainText().serialize(line)));
        Bukkit.dispatchCommand(sender, "reapwright reload");
        return messages;
    }
    private String fixture(boolean audit) {
        int from = stock.indexOf("\ndrops:\n"), to = stock.indexOf("\nworld-drops:", from);
        StringBuilder table = new StringBuilder("\ndrops:\n  overworld:\n");
        for (String mat : List.of("GRASS_BLOCK", "DIRT", "COARSE_DIRT", "ROOTED_DIRT", "PODZOL", "SAND",
                     "RED_SAND", "GRAVEL", "MUD"))
            table.append("    ").append(mat).append(": {probe: {item: EMERALD, chance: 100, min: 1, max: 1}}\n");
        return (stock.substring(0, from) + table + stock.substring(to))
                .replaceFirst("(?m)^enabled: false", "enabled: true")
                .replace("mode: enforce", "mode: " + (audit ? "audit" : "enforce"));
    }
    private void setup() throws Exception {
        if (Boolean.getBoolean("reapwright.probe.prepare-legacy")) {
            LegacyTerrainFixture.prepare(Bukkit.getWorlds().getFirst(), getDataFolder().toPath().resolve("legacy.yml"));
            ok("saved vanilla beach and plains deposits before Reapwright installation");
            Bukkit.shutdown();
            return;
        }
        var r = Bukkit.getPluginManager().getPlugin("Reapwright");
        check(r != null && r.isEnabled(), "Reapwright enabled");
        data = r.getDataFolder().toPath();
        stock = Files.readString(config());
        for (String file :
                List.of("config.yml", "config-mining.yml", "config-treefeller.yml", "config-hearthkeeper.yml")) {
            Path path = data.resolve(file);
            previousConfigs.put(path, Files.readAllBytes(path));
        }
        // Each invocation uses a previously ungenerated chunk in this disposable world.
        world = Bukkit.getWorlds().getFirst();
        if (Boolean.getBoolean("reapwright.probe.recipe-book")) {
            new RecipeBookProbe(this, stock, fixture(false)).run();
            return;
        }
        if (Boolean.getBoolean("reapwright.probe.legacy") || Boolean.getBoolean("reapwright.probe.legacy-restart")) {
            legacy();
            return;
        }
        cx = 120;
        while (world.isChunkGenerated(cx, cz)) cx += 64;
        base = cx * 16 + 2;
        if (Boolean.getBoolean("reapwright.probe.crops-only")) {
            check(stock.lines().anyMatch("enabled: false"::equals), "Landscaping disabled at startup");
            world.setChunkForceLoaded(cx, cz, true);
            world.getChunkAt(cx, cz);
            miner = player("FieldReader");
            later(4, () -> {
                CropProbe.run(this, miner, actionBars, world.getBlockAt(base + 4, 208, z));
                check(stock.equals(Files.readString(config())), "stock configuration unchanged");
                ok("two-packet mature potato click without a false warning, five crops with both hoes, exact drops, replant, wear, immature and offhand clicks with Landscaping disabled throughout");
                world.setChunkForceLoaded(cx, cz, false);
                getLogger().info("LANDSCAPING PROBE COMPLETE");
                Bukkit.shutdown();
            });
            return;
        }
        override(fixture(false));
        world.getPopulators().add(new BlockPopulator() {
            @Override
            public void populate(WorldInfo info, Random random, int x, int zz, LimitedRegion chunk) {
                if (x != cx || zz != cz)
                    return;
                for (int i = 0; i < 12; i++)
                    for (int row = 0; row < 4; row++) {
                        chunk.setType(base + i, 193, z + row, Material.STONE);
                        chunk.setType(base + i, 197, z + row, Material.STONE);
                        chunk.setType(base + i, 198, z + row, Material.DIRT);
                    }
                if (Boolean.getBoolean("reapwright.probe.production-veinminer")) {
                    for (int i : new int[] {0, 1, 2, 5, 6}) {
                        chunk.setType(base + i, 201, z, Material.STONE);
                        if (i != 2) chunk.setType(base + i, 202, z, Material.DIRT);
                    }
                }
                var all = List.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT,
                        Material.PODZOL, Material.SAND, Material.RED_SAND, Material.GRAVEL, Material.MUD);
                for (int i = 0; i < all.size(); i++) chunk.setType(base + i, 198, z + 1, all.get(i));
                for (int i = 0; i < 3; i++) {
                    Material mat = List.of(Material.SAND, Material.RED_SAND, Material.GRAVEL).get(i);
                    chunk.setType(base + i, 198, z + 2, mat);
                }
            }
        });
        world.setChunkForceLoaded(cx, cz, true);
        world.getChunkAt(cx, cz);
        miner = player("FieldReader");
        builder = player("FieldBuilder");
        minerId = miner.getUUID();
        check(miner.getBukkitEntity().isOnline(), "native survival player available");
        later(4, () -> {
            if (Boolean.getBoolean("reapwright.probe.crops")) {
                var cell = world.getBlockAt(base + 4, 208, z);
                override(stock);
                CropProbe.run(this, miner, actionBars, cell);
                ok("normal non-OP right-click harvest with default Landscaping disabled, five crops, both hoes, exact drops and one replant and wear, immature, offhand and protected clicks");
                override(fixture(false));
                CropProbe.run(this, miner, actionBars, cell);
                ok("same normal right-click harvest cases with Landscaping enabled");
                miner.snapTo(base + .5, 198, z + 1.5, 0, 0);
            }
            natural();
        });
    }
    private ServerPlayer player(String name) throws Exception {
        return player(name, ignored -> {});
    }
    @SuppressWarnings("unchecked")
    ServerPlayer player(String name, Consumer<net.minecraft.network.protocol.Packet<?>> outgoing) throws Exception {
        var level = ((CraftWorld) world).getHandle();
        var server = level.getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var p = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        conn.channel = new EmbeddedChannel();
        conn.address = new java.net.InetSocketAddress("127.0.0.1", 0);
        p.connection = new ServerGamePacketListenerImpl(
                server, conn, p, CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(net.minecraft.network.protocol.Packet<?> packet, io.netty.channel.ChannelFutureListener callback) {
                if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat)
                    inspectReplies.add(chat.content().getString());
                CropProbe.captureActionBar(packet, actionBars);
                outgoing.accept(packet);
                super.send(packet, callback);
            }
        };
        var byId = PlayerList.class.getDeclaredField("playersByUUID");
        byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(p.getUUID(), p);
        p.snapTo(base + .5, 198, z + 1.5, 0, 0);
        var player = p.getBukkitEntity();
        player.setGameMode(GameMode.SURVIVAL);
        player.getInventory().setItemInMainHand(ItemStack.of(Material.DIAMOND_SHOVEL));
        return p;
    }
    private void dig(int x, int y, int zz) {
        check(miner.gameMode.destroyBlock(new BlockPos(x, y, zz)), "native break at " + x + "," + y + "," + zz);
    }
    private void hand(Material tool, int fortune, boolean silk) {
        var i = ItemStack.of(tool);
        if (fortune > 0)
            i.addUnsafeEnchantment(Enchantment.FORTUNE, fortune);
        if (silk)
            i.addUnsafeEnchantment(Enchantment.SILK_TOUCH, 1);
        miner.getBukkitEntity().getInventory().setItemInMainHand(i);
    }
    private long units(Material mat) {
        return Arrays.stream(miner.getBukkitEntity().getInventory().getStorageContents())
                .filter(Objects::nonNull)
                .filter(i -> i.getType() == mat)
                .mapToInt(ItemStack::getAmount)
                .sum();
    }
    private long sql(String query, Object... args) throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite:" + data.resolve("landscaping/field.sqlite"));
                var s = db.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i].toString());
            try (var rs = s.executeQuery()) {
                return rs.getLong(1);
            }
        }
    }
    private void legacy() throws Exception {
        var site = LegacyTerrainFixture.load(world, getDataFolder().toPath().resolve("legacy.yml"));
        miner = player("LegacyDigger");
        builder = player("LegacyBuilder");
        minerId = miner.getUUID();
        miner.getBukkitEntity().addAttachment(this, "reapwright.admin", true);
        var profile = getDataFolder().toPath().resolve("legacy-owner.txt");
        var active = fixture(false);
        check(active.contains("legacy-terrain: sample"), "legacy test needs the stock sample policy");
        override(active);
        if (Boolean.getBoolean("reapwright.probe.legacy-restart")) {
            String owner = Files.readString(profile).trim();
            check(sql("SELECT units FROM finds WHERE owner=? AND item='EMERALD'", owner) == 2,
                    "pre-restart discovery profile");
            inspect(site.sand(), false, "PLACED");
            nativeDig(site.sand());
            afterBreaks(() -> {
                check(units(Material.EMERALD) == 0, "persisted player placement cannot pay after restart");
                Block neighbor = site.grass().getRelative(1, 0, 0);
                inspect(neighbor, true, "terrain sample");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "reapwright landscaping invalidate confirm");
                inspect(neighbor, false, "");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "reapwright landscaping reconcile "
                        + world.getName() + " " + (neighbor.getX() >> 4) + " " + (neighbor.getZ() >> 4));
                inspect(neighbor, true, "terrain sample");
                Block witness = neighbor.getRelative(0, -2, 0);
                witness.setType(Material.AIR, false);
                builder.snapTo(witness.getX() + .5, witness.getY(), witness.getZ() + 1.5, 180, 45);
                place(witness.getX(), witness.getY() - 1, witness.getZ(), Material.STONE);
                later(2, () -> {
                    check(witness.getType() == Material.STONE, "new player-placed geological support");
                    inspect(neighbor, false, "UNKNOWN");
                    ok("legacy profile and placement veto survive restart, review resumes sampling, and player-placed stone cannot serve as geological evidence");
                    finishLegacy(site);
                });
            });
            return;
        }
        for (Block block : List.of(site.sand(), site.grass())) {
            check(sql("SELECT COUNT(*) FROM chunks WHERE w=? AND cx=? AND cz=? AND kind='NATURAL'",
                    world.getUID(), block.getX() >> 4, block.getZ() >> 4) == 0,
                    "test chunk predates observed generation");
        }
        override(active.replace("legacy-terrain: sample", "legacy-terrain: recorded-only"));
        inspect(site.sand(), false, "UNKNOWN");
        inspect(site.grass(), false, "UNKNOWN");
        override(active);
        inspect(site.sand(), true, "terrain sample");
        inspect(site.grass(), true, "terrain sample");
        inspect(site.isolated(), false, "UNKNOWN");
        nativeDig(site.sand());
        nativeDig(site.grass());
        nativeDig(site.isolated());
        afterBreaks(() -> {
            check(units(Material.EMERALD) == 2 && sql("SELECT units FROM finds WHERE owner=? AND item='EMERALD'",
                    minerId) == 2, "sampled deposits pay once and the artificial island pays nothing");
            Files.writeString(profile, minerId.toString());
            // Simulate an unobserved replacement: the saved spent position must override its matching surroundings.
            site.sand().setType(Material.SAND, false);
            inspect(site.sand(), false, "");
            nativeDig(site.sand());
            afterBreaks(() -> {
                check(units(Material.EMERALD) == 2, "spent site cannot pay again");
                placeSandAbove(site.sand().getRelative(org.bukkit.block.BlockFace.DOWN));
                afterBreaks(() -> legacyFalling(site));
            });
        });
    }

    private void inspect(Block block, boolean eligible, String evidence) {
        miner.snapTo(block.getX() + .5, block.getY() + 1.05, block.getZ() + .5, 0, 90);
        check(block.equals(miner.getBukkitEntity().getTargetBlockExact(12)), "player targeting " + block);
        inspectReplies.clear();
        Bukkit.dispatchCommand(miner.getBukkitEntity(), "reapwright landscaping inspect");
        String output = String.join(" ", inspectReplies);
        check(output.contains("Unspent eligible origin: " + eligible) && output.contains(evidence),
                "inspect expected eligible=" + eligible + " and " + evidence + ", received " + output);
        getLogger().info(output);
    }

    private void nativeDig(Block block) {
        miner.snapTo(block.getX() + .5, block.getY() + 1.05, block.getZ() + .5, 0, 90);
        dig(block.getX(), block.getY(), block.getZ());
    }

    private void placeSandAbove(Block support) {
        builder.snapTo(support.getX() + .5, support.getY() + 1.1, support.getZ() + 1.5, 180, 45);
        place(support.getX(), support.getY(), support.getZ(), Material.SAND);
    }

    private void legacyFalling(LegacyTerrainFixture site) throws Exception {
        inspect(site.sand(), false, "PLACED");
        Block ground = site.sand().getRelative(1, 0, 0);
        Block support = ground.getRelative(0, 3, 0);
        support.setType(Material.STONE);
        // The nearby player requests simulation. Paper promotes a cold chunk asynchronously.
        builder.snapTo(support.getX() + .5, support.getY() + 1.1, support.getZ() + 1.5, 180, 45);
        ((CraftWorld) world).getHandle().addNewPlayer(builder);
        placeSandAbove(support);
        afterBreaks(() -> awaitEntityTicking(ground.getChunk(), 600, () -> {
            support.setType(Material.AIR);
            later(45, () -> {
                Block landed = ground.getRelative(0, 1, 0);
                check(landed.getType() == Material.SAND, "placed sand landed on the matching old deposit; found "
                        + landed.getType() + ", nearby falling entities " + world.getNearbyEntitiesByType(
                                org.bukkit.entity.FallingBlock.class, landed.getLocation(), 8).stream()
                                .map(entity -> entity.getLocation().toVector().toString()).toList());
                inspect(landed, false, "PLACED");
                nativeDig(landed);
                afterBreaks(() -> {
                    check(units(Material.EMERALD) == 2, "falling player sand cannot pay");
                    var messages = new ArrayList<String>();
                    var sender = Bukkit.getServer().createCommandSender(
                            line -> messages.add(PlainTextComponentSerializer.plainText().serialize(line)));
                    Bukkit.dispatchCommand(sender, "reapwright landscaping status");
                    check(messages.stream().anyMatch(line -> line.contains("manual/accepted terrain sample=2")),
                            "status counts both accepted samples: " + messages);
                    messages.forEach(line -> getLogger().info(line));
                    ok("old beach and soil, recorded-only policy, sample diagnostics, spent, replacement and gravity");
                    finishLegacy(site);
                });
            });
        }));
    }

    private void finishLegacy(LegacyTerrainFixture site) throws Exception {
        override(stock);
        for (Block block : List.of(site.sand(), site.grass(), site.isolated()))
            world.setChunkForceLoaded(block.getX() >> 4, block.getZ() >> 4, false);
        getLogger().info("LANDSCAPING PROBE COMPLETE");
        Bukkit.shutdown();
    }

    private void natural() throws Exception {
        check(sql("SELECT count(*) FROM chunks WHERE w=? AND cx=? AND cz=? AND kind='NATURAL'", world.getUID(), cx,
                      cz)
                        == 1,
                "fresh populated coverage");
        check(world.getBlockAt(base, 198, z).getType() == Material.DIRT,
                "worldgen fixture at " + base + ", " + z + " was " + world.getBlockAt(base, 198, z).getType());
        hand(Material.DIAMOND_SHOVEL, 0, false);
        dig(base, 198, z);
        check(((org.bukkit.inventory.meta.Damageable) miner.getBukkitEntity()
                              .getInventory()
                              .getItemInMainHand()
                              .getItemMeta())
                                .getDamage()
                        == 1,
                "vanilla shovel damage exactly once");
        hand(Material.NETHERITE_SHOVEL, 3, false);
        dig(base + 1, 198, z);
        hand(Material.DIAMOND_SHOVEL, 5, true);
        dig(base + 2, 198, z);
        hand(Material.IRON_SHOVEL, 0, false);
        dig(base + 3, 198, z);
        hand(Material.DIAMOND_SHOVEL, 0, false);
        if (Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
            Block guarded = world.getBlockAt(base + 6, 198, z + 1);
            RegionProbe.denied(guarded,
                    ()
                            -> miner.gameMode.destroyBlock(
                                    new BlockPos(guarded.getX(), guarded.getY(), guarded.getZ())));
            check(guarded.getType() == Material.RED_SAND, "WorldGuard denied a non-OP player's break");
            ok("actual WorldGuard region denies excavation");
        }
        cancelBreak = true;
        miner.gameMode.destroyBlock(new BlockPos(base + 4, 198, z));
        cancelBreak = false;
        check(world.getBlockAt(base + 4, 198, z).getType() == Material.DIRT, "cancelled break unchanged");
        suppressDrops = true;
        dig(base + 5, 198, z);
        suppressDrops = false;
        cancelDrops = true;
        dig(base + 6, 198, z);
        cancelDrops = false;
        afterBreaks(this::placed);
    }
    private void place(int x, int supportY, int zz, Material mat) {
        var p = builder;
        var level = ((CraftWorld) world).getHandle();
        var target = new BlockPos(x, supportY, zz);
        p.getBukkitEntity().getInventory().setItemInMainHand(ItemStack.of(mat));
        var hit = new BlockHitResult(new Vec3(x + .5, supportY + 1, zz + .5), Direction.UP, target, false);
        var result = p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        check(result.consumesAction(), "native placement of " + mat + " at " + target);
    }
    private void placed() throws Exception {
        check(units(Material.EMERALD) == 2, "one emerald per eligible dig, with and without Fortune, got " + units(Material.EMERALD));
        check(sql("SELECT units FROM finds WHERE owner=? AND item='EMERALD'", minerId) == 2,
                "two discovery units");
        check(sql("SELECT events FROM finds WHERE owner=? AND item='EMERALD'", minerId) == 2,
                "two discovery events");
        ok("native Survival breaks, ordinary drops, Fortune, Silk Touch, late cancellation and original shovel");
        check(!world.getNearbyEntitiesByType(org.bukkit.entity.Item.class, new Location(world, base, 198, z), 12)
                        .stream()
                        .filter(i -> i.getItemStack().getType() == Material.DIRT)
                        .toList()
                        .isEmpty(),
                "native dirt dropped");
        if (Bukkit.getPluginManager().isPluginEnabled("WorldEdit")) {
            var edited = world.getBlockAt(base + 11, 198, z);
            if (Boolean.getBoolean("reapwright.probe.worldedit-contract")) {
                RegionProbe.editEvent(edited);
                ok("WorldEdit BEFORE_CHANGE event using a test extent on Paper");
            } else {
                RegionProbe.edit(edited);
                ok("WorldEdit edit using the installed platform adapter");
            }
            check(edited.getType() == Material.COARSE_DIRT, "WorldEdit mutation");
            check(sql("SELECT COUNT(*) FROM cells WHERE w=? AND x=? AND y=? AND z=? AND kind='FORMED'",
                          world.getUID(), edited.getX(), edited.getY(), edited.getZ())
                            == 1,
                    "WorldEdit origin recorded");
            dig(base + 11, 198, z);
        }
        for (int i = 0; i < 9; i++) dig(base + i, 198, z + 1);
        place(base, 197, z, Material.DIRT);
        dig(base, 198, z);
        for (int i = 0; i < 3; i++) world.getBlockAt(base + i, 197, z + 2).setType(Material.AIR);
        // The placed gravel falls from an adjacent support; its builder and excavator differ.
        var side = world.getBlockAt(base + 4, 200, z + 2);
        side.setType(Material.STONE);
        place(base + 4, 200, z + 2, Material.GRAVEL);
        side.setType(Material.AIR);
        world.getBlockAt(base + 4, 198, z + 2).setType(Material.AIR);
        world.getBlockAt(base + 4, 197, z + 2).setType(Material.AIR);
        later(45, this::fallen);
    }
    private void fallen() throws Exception {
        check(units(Material.EMERALD) == 11, "all nine default materials pay once, placed soil withheld");
        for (int i : new int[] {0, 1, 2, 4}) {
            var b = world.getBlockAt(base + i, 194, z + 2);
            check(b.getType()
                            == List.of(Material.SAND, Material.RED_SAND, Material.GRAVEL, Material.AIR,
                                           Material.GRAVEL)
                                    .get(i),
                    "settlement " + i + " -> " + b.getType());
            dig(base + i, 194, z + 2);
        }
        afterBreaks(this::journal);
    }
    private void journal() throws Exception {
        check(units(Material.EMERALD) == 14, "only natural falls paid, got " + units(Material.EMERALD));
        ok("actual Paper gravity for sand, red sand and gravel, with a different player's placed gravel excluded");
        Player p = miner.getBukkitEntity();
        ItemStack[] grid = {ItemStack.of(Material.FLINT), null, null, null, ItemStack.of(Material.BOOK), null,
                null, null, null};
        var result = Bukkit.craftItem(grid, p.getWorld(), p);
        check(result.getType() == Material.WRITTEN_BOOK, "registered shapeless recipe");
        var meta = (BookMeta) result.getItemMeta();
        var key = NamespacedKey.fromString("reapwright:field_journal_owner");
        check(p.getUniqueId().toString().equals(
                      meta.getPersistentDataContainer().get(key, PersistentDataType.STRING)),
                "owner-bound recipe");
        check(meta.pages().size() >= 5, "personalized pages");
        var craft = (CraftingInventory) miner.inventoryMenu.getBukkitView().getTopInventory();
        craft.setMatrix(
                new ItemStack[] {ItemStack.of(Material.BOOK, 3), null, null, ItemStack.of(Material.FLINT, 3)});
        check(craft.getResult() != null && craft.getResult().getType() == Material.WRITTEN_BOOK,
                "personal 2x2 recipe");
        miner.inventoryMenu.clicked(0, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, miner);
        var copies = new HashSet<String>();
        for (var i : p.getInventory().getContents())
            if (i != null && i.getType() == Material.WRITTEN_BOOK)
                copies.add(i.getItemMeta().getPersistentDataContainer().get(
                        NamespacedKey.fromString("reapwright:field_journal_copy"), PersistentDataType.STRING));
        check(copies.size() == 3 && !copies.contains(null),
                "three different shift-crafted physical copies: " + copies.size());
        check(Arrays.stream(craft.getMatrix()).allMatch(i -> i == null || i.isEmpty()),
                "shift craft consumed exactly the ingredients");
        var other = Bukkit.craftItem(new ItemStack[] {null, ItemStack.of(Material.BOOK), null, null, null, null,
                                             ItemStack.of(Material.FLINT), null, null},
                world, builder.getBukkitEntity());
        check(!other.isSimilar(result), "different owners and copies");
        var floor = world.getBlockAt(base + 8, 199, z + 2);
        floor.setType(Material.LECTERN);
        var lectern = (org.bukkit.block.Lectern) floor.getState();
        lectern.getInventory().setItem(0, result);
        check(lectern.getInventory().getItem(0).isSimilar(result), "lectern retains copy");
        var drop = world.dropItem(p.getLocation(), other);
        check(drop.isInvulnerable() && drop.isUnlimitedLifetime(), "dropped journal protection");
        ok("actual recipe, owner and physical copy IDs, discovery pages, lectern and dropped item protection");
        ItemStack[] full = new ItemStack[36];
        Arrays.fill(full, ItemStack.of(Material.STONE, 64));
        builder.getBukkitEntity().getInventory().setStorageContents(full);
        recoveringCopy = other.getItemMeta().getPersistentDataContainer().get(
                NamespacedKey.fromString("reapwright:field_journal_copy"), PersistentDataType.STRING);
        drop.teleport(new Location(world, base, world.getMinHeight() - 140, z));
        later(8, this::voidRecovery);
    }
    private void voidRecovery() throws Exception {
        check(sql("SELECT COUNT(*) FROM recoveries WHERE copy=? AND state='pending'", recoveringCopy) == 1,
                "full inventory leaves a pending void recovery");
        Player p = builder.getBukkitEntity();
        p.getInventory().setItem(4, null);
        new org.bukkit.event.inventory.InventoryCloseEvent(p.getOpenInventory()).callEvent();
        later(3, () -> {
            check(sql("SELECT COUNT(*) FROM recoveries WHERE copy=? AND state='returned'", recoveringCopy) == 1,
                    "void recovery completed");
            check(recoveringCopy.equals(p.getInventory().getItem(4).getItemMeta().getPersistentDataContainer().get(
                          NamespacedKey.fromString("reapwright:field_journal_copy"), PersistentDataType.STRING)),
                    "same copy returned");
            ok("void displacement, full inventory and exactly one returned physical journal");
            audit();
        });
    }
    private void audit() throws Exception {
        var applied = override(fixture(true));
        check(applied.stream().filter(m -> m.startsWith("Reloaded config-landscaping.yml.")
                        && m.contains("origin mode audit")).count() == 1, "sender receives reloaded audit status once");
        dig(base + 7, 198, z);
        later(2, () -> {
            check(units(Material.EMERALD) == 14, "audit withholds rewards");
            check(sql("SELECT events FROM finds WHERE owner=? AND item='EMERALD'", minerId) == 14,
                    "audit withholds discoveries");
            var rejected = override(fixture(false).replace("chance: 100", "chance: 101"));
            check(rejected.stream().anyMatch(m -> m.startsWith("Could not reload config-landscaping.yml.")
                            && m.contains("origin mode audit")) && !rejected.contains("Reapwright configuration reloaded."),
                    "rejected reload reports the active audit settings to the sender");
            dig(base + 8, 198, z);
            later(2, () -> {
                check(units(Material.EMERALD) == 14, "invalid reload retained audit");
                ok("audit and invalid reload retains the previous configuration");
                vein();
            });
        });
    }
    private void vein() throws Exception {
        var service = Bukkit.getPluginManager().getPlugin("Veinminer");
        if (Boolean.getBoolean("reapwright.probe.production-veinminer")) {
            realVein();
            return;
        }
        if (service == null || !service.getPluginMeta().getVersion().equals("hook-fixture")) {
            treasures();
            return;
        }
        override(fixture(false));
        hand(Material.IRON_SHOVEL, 0, false);
        dig(base + 11, 198, z + 3);
        place(base + 11, 197, z + 3, Material.DIRT);
        var loader = service.getClass().getClassLoader();
        String prefix = "de.miraculixx.veinminer.VeinMinerEvent$";
        var breaking = Class.forName(prefix + "VeinminerEvent", true, loader)
                               .getConstructor(Block.class, Player.class, Location.class);
        var drops = Class.forName(prefix + "VeinminerDropEvent", true, loader)
                            .getConstructor(Player.class, org.bukkit.block.BlockState.class, List.class);
        later(2, () -> {
            long prior = units(Material.EMERALD);
            var player = miner.getBukkitEntity();
            var start = world.getBlockAt(base + 8, 198, z + 3);
            hand(Material.DIAMOND_SHOVEL, 0, false);
            dig(start.getX(), 198, z + 3);
            hand(Material.DIAMOND_SHOVEL, 3, true);
            for (int i : new int[] {9, 10, 11}) {
                var b = world.getBlockAt(base + i, 198, z + 3);
                var state = b.getState();
                var event = (BlockBreakEvent) breaking.newInstance(b, player, start.getLocation());
                check(event.callEvent(), "synthetic per-block pre-event");
                b.setType(Material.AIR, false);
                var drop = (Event) drops.newInstance(
                        player, state, new ArrayList<>(List.of(ItemStack.of(Material.DIRT))));
                if (i == 10)
                    ((Cancellable) drop).setCancelled(true);
                drop.callEvent();
            }
            later(2, () -> {
                check(units(Material.EMERALD) == prior + 2,
                        "vein starter and one verified extra with captured shovel");
                ok("Veinminer event-contract fixture, mixed natural/placed extras, cancelled drops and switched "
                        + "shovel");
                treasures();
            });
        });
    }
    private void realVein() throws Exception {
        check(Bukkit.getPluginManager().isPluginEnabled("Veinminer_Enchantment"), "Veinmine enchantment enabled");
        var enchant = Registry.ENCHANTMENT.get(NamespacedKey.fromString("veinminer_enchantment:veinminer"));
        check(enchant != null, "real Veinmine enchantment registered");
        override(fixture(false));
        builder.snapTo(base + 2.5, 202, z + 2.5);
        miner.snapTo(base + 4.5, 202, z + 2.5);
        place(base + 2, 201, z, Material.DIRT);
        hand(Material.DIAMOND_SHOVEL, 0, false);
        dig(base + 5, 202, z);
        later(4, () -> {
            check(world.getBlockAt(base + 6, 202, z).getType() == Material.DIRT, "plain shovel cannot start a vein");
            long before = units(Material.EMERALD);
            var player = miner.getBukkitEntity();
            var tool = ItemStack.of(Material.DIAMOND_SHOVEL);
            tool.addEnchantment(enchant, 1);
            player.getInventory().setItemInMainHand(tool);
            miner.snapTo(base + 0.5, 202, z + 2.5);
            dig(base, 202, z);
            later(12, () -> {
                check(world.getBlockAt(base + 1, 202, z).isEmpty() && world.getBlockAt(base + 2, 202, z).isEmpty(),
                        "Veinminer broke both adjacent blocks");
                check(units(Material.EMERALD) == before + 2, "exactly two natural blocks paid in the three-block vein");
                ok("production Veinminer with its Veinmine enchantment, ordinary shovel control, natural starter and extra, player-placed extra excluded");
                treasures();
            });
        });
    }
    private void history() throws Exception {
        if (!Bukkit.getPluginManager().isPluginEnabled("CoreProtect")) {
            complete();
            return;
        }
        override(stock.replace("track-while-disabled: true", "track-while-disabled: false"));
        historyX = cx + 20;
        world.setChunkForceLoaded(historyX, cz, true);
        int x = (historyX << 4) + 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.getBlockAt(x + dx, 197, z + dz).setType(Material.STONE);
                world.getBlockAt(x + dx, 198, z + dz).setType(Material.STONE);
                if (dx != 0 || dz != 0)
                    world.getBlockAt(x + dx, 199, z + dz).setType(Material.DIRT);
            }
        }
        builder.snapTo(x + 0.5, 199, z + 1.5);
        place(x, 198, z, Material.DIRT);
        later(55, () -> {
            override(fixture(false).replace("verified-worlds: []", "verified-worlds: [" + world.getName() + "]"));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "reapwright landscaping reconcile " + world.getName() + " " + historyX + " " + cz);
            coverage(0);
        });
    }
    private void coverage(int attempt) throws Exception {
        if (sql("SELECT count(*) FROM chunks WHERE w=? AND cx=? AND cz=? AND kind='HISTORY'", world.getUID(),
                    historyX, cz)
                == 0) {
            check(attempt < 20, "historical import completed within time limit");
            if (attempt == 8)
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "reapwright landscaping reconcile " + world.getName() + " " + historyX + " " + cz);
            later(10, () -> coverage(attempt + 1));
            return;
        }
        check(sql("SELECT count(*) FROM cells WHERE w=? AND x=? AND y=? AND z=? AND kind='PLACED'", world.getUID(),
                      (historyX << 4) + 4, 199,
                      z) == 1,
                "CoreProtect imported builder placement in old terrain");
        var placement = world.getBlockAt((historyX << 4) + 4, 199, z);
        miner.getBukkitEntity().addAttachment(this, "reapwright.admin", true);
        inspect(placement, false, "PLACED");
        long before = sql("SELECT units FROM finds WHERE owner=? AND item='EMERALD'", minerId);
        nativeDig(placement);
        later(2, () -> {
            check(sql("SELECT units FROM finds WHERE owner=? AND item='EMERALD'", minerId) == before,
                    "imported placement overrides matching soil and stone neighbors");
            ok("actual CoreProtect API 13 import denies a recorded placement in matching legacy terrain");
            world.setChunkForceLoaded(historyX, cz, false);
            complete();
        });
    }
    private void treasures() throws Exception {
        var target = world.getBlockAt(base + 4, 203, z + 3);
        TreasureProbe.seedChest(target);
        override(TreasureProbe.config(fixture(false), 50, 100));
        var inventory = miner.getBukkitEntity().getInventory();
        inventory.clear();
        miner.snapTo(base + .5, 198, z + 4.5, 0, 0);
        hand(Material.DIAMOND_SHOVEL, 3, false);
        dig(base, 198, z + 3);
        afterBreaks(() -> {
            String horn = TreasureProbe.verify(Arrays.stream(inventory.getStorageContents()).filter(Objects::nonNull).toList(),
                    target, true);
            check(sql("SELECT units FROM finds WHERE owner=? AND item=?", minerId, horn) == 1,
                    "journal records the physical instruments");
            var chest = (org.bukkit.block.Chest) target.getState();
            check(!chest.hasBeenFilled() && chest.getLootTable() != null, "charting preserves treasure for the player");
            check(sql("SELECT units FROM finds WHERE owner=? AND item='CARTOGRAPHER_BUNDLE'", minerId) == 1,
                    "one cartographer bundle journaled");
            ok("Fortune III brings 50% independent finds to certainty, preserves one of each sherd, potion, horn, trident and bundle, and preserves the configured three-stick payout");
            target.setType(Material.AIR);
            override(TreasureProbe.config(fixture(false), 100, 0));
            var full = new ItemStack[36];
            Arrays.fill(full, ItemStack.of(Material.STONE, 64));
            inventory.setStorageContents(full);
            hand(Material.DIAMOND_SHOVEL, 0, false);
            var cell = world.getBlockAt(base + 1, 198, z + 3);
            dig(cell.getX(), cell.getY(), cell.getZ());
            afterBreaks(() -> {
                var drops = world.getNearbyEntitiesByType(org.bukkit.entity.Item.class, cell.getLocation(), 3.0)
                        .stream().map(org.bukkit.entity.Item::getItemStack).toList();
                TreasureProbe.verify(drops, null, false);
                check(sql("SELECT units FROM finds WHERE owner=? AND item='FISHER_BUNDLE'", minerId) == 3,
                        "one Fortune fisher plus the two overflow fishers journaled");
                check(sql("SELECT count(*) FROM awards") == 0, "all delivered rewards settled");
                ok("full-inventory overflow preserves metadata, plain trident, fisher fallback and journal totals");
                stockRegions();
            });
        });
    }

    private void stockRegions() throws Exception {
        // Keep the stock biome rules, and make eligible trim rolls deterministic.
        try (var resource = Bukkit.getPluginManager().getPlugin("Reapwright").getResource("config-landscaping.yml")) {
            var defaults = new String(resource.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            override(defaults.replaceFirst("(?m)^enabled: false", "enabled: true")
                    .replace("_ARMOR_TRIM_SMITHING_TEMPLATE, chance: 0.001,",
                            "_ARMOR_TRIM_SMITHING_TEMPLATE, chance: 100,"));
        }
        var inventory = miner.getBukkitEntity().getInventory();
        inventory.clear();
        hand(Material.DIAMOND_SHOVEL, 0, false);
        var desert = world.getBlockAt(base + 2, 198, z + 3);
        var forest = world.getBlockAt(base + 7, 198, z + 3);
        desert.setBiome(org.bukkit.block.Biome.DESERT);
        forest.setBiome(org.bukkit.block.Biome.FOREST);
        check(desert.getBiome() == org.bukkit.block.Biome.DESERT && forest.getBiome() == org.bukkit.block.Biome.FOREST,
                "separate biome cells for regional and fallback trims");
        dig(desert.getX(), desert.getY(), desert.getZ());
        dig(forest.getX(), forest.getY(), forest.getZ());
        afterBreaks(() -> {
            var trims = Arrays.stream(inventory.getStorageContents()).filter(Objects::nonNull)
                    .filter(stack -> stack.getType().name().endsWith("_ARMOR_TRIM_SMITHING_TEMPLATE"))
                    .mapToInt(ItemStack::getAmount).sum();
            check(trims == 2 && units(Material.DUNE_ARMOR_TRIM_SMITHING_TEMPLATE) == 1
                    && units(Material.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE) == 1,
                    "one Dune trim in the desert and one fallback Wayfinder trim in the forest");
            ok("stock biome inclusion and exclusion produce exactly one region-appropriate trim per dig");
            history();
        });
    }

    private void complete() throws Exception {
        override(stock);
        world.setChunkForceLoaded(cx, cz, false);
        for (var path : previousConfigs.keySet())
            check(Arrays.equals(previousConfigs.get(path), Files.readAllBytes(path)),
                    "other module configuration preserved: " + path);
        ok("all four pre-existing config files preserved byte for byte");
        getLogger().info("LANDSCAPING PROBE COMPLETE");
        Bukkit.shutdown();
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void breaking(BlockBreakEvent e) {
        if (cancelBreak)
            e.setCancelled(true);
        if (suppressDrops)
            e.setDropItems(false);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void lateDrop(BlockDropItemEvent e) {
        if (cancelDrops)
            e.setCancelled(true);
    }
}
