package com.iruixos.reapwright;

import com.iruixos.reapwright.treefeller.TreeProtectionAudit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.BoundingBox;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class CropHarvestProtectionTest {
    // Earlier guild builds expose the area query without the later LWC index.
    public interface Guild extends Plugin { boolean hasProtectedBlocks(World world, BoundingBox box); }
    public interface IndexedGuild extends Guild { boolean hasLockedBlock(Block block); }
    public interface Locks extends Plugin { LockDatabase getLWC(); }
    public static class LockDatabase {
        public static boolean ENABLED = true;
        public LockDatabase getPhysicalDatabase() { return this; }
        public boolean isConnectionUsable() { return true; }
        public Object loadProtection(String world, int x, int y, int z) { return null; }
    }

    private final ReapwrightPlugin plugin = mock(ReapwrightPlugin.class, CALLS_REAL_METHODS);
    private final PluginManager plugins = mock(PluginManager.class);
    private final Guild guild = mock(Guild.class);
    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final ItemStack hoe = mock(ItemStack.class);
    private final Block block = mock(Block.class);
    private final Ageable ripe = mock(Ageable.class);
    private final Ageable replanted = mock(Ageable.class);
    private MockedStatic<Bukkit> bukkit;

    @Before public void setUp() throws Exception {
        Server server = mock(Server.class);
        when(server.getPluginManager()).thenReturn(plugins);
        doReturn(server).when(plugin).getServer();
        YamlConfiguration config = new YamlConfiguration();
        config.set("fortune-boost-produce", false);
        config.set("use-inventory-for-replanting", false);
        doReturn(config).when(plugin).getConfig();
        setField("allowedTools", Set.of(Material.DIAMOND_HOE, Material.NETHERITE_HOE));
        setField("enabledCrops", Set.of(Material.CARROTS));
        setField("harvestWidth", 1);
        setField("cropProtection", new TreeProtectionAudit(plugin));
        World world = mock(World.class);
        var border = mock(org.bukkit.WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isInside(any())).thenReturn(true);
        when(block.getLocation()).thenReturn(new org.bukkit.Location(world, 0, 64, 0));
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(block.getWorld()).thenReturn(world);
        when(world.getName()).thenReturn("farm");
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        when(block.getRelative(0, 0, 0)).thenReturn(block);
        when(block.getType()).thenReturn(Material.CARROTS);
        when(block.getBlockData()).thenReturn(ripe);
        when(ripe.getAge()).thenReturn(7);
        when(ripe.getMaximumAge()).thenReturn(7);
        when(ripe.clone()).thenReturn(replanted);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.hasPermission("reapwright.use")).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItemInMainHand()).thenReturn(hoe);
        when(hoe.getType()).thenReturn(Material.NETHERITE_HOE);
        when(hoe.isSimilar(hoe)).thenReturn(true);
        ItemStack carrots = mock(ItemStack.class);
        when(carrots.clone()).thenReturn(carrots);
        when(carrots.getType()).thenReturn(Material.CARROT);
        when(carrots.getAmount()).thenReturn(3);
        when(block.getDrops(hoe, player)).thenReturn(List.of(carrots));
        when(plugins.getPlugin("MarkAndMantle")).thenReturn(guild);
        when(guild.isEnabled()).thenReturn(true);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
    }

    private void setField(String name, Object value) throws ReflectiveOperationException {
        var field = ReapwrightPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }

    @After public void close() { bukkit.close(); }

    private PlayerInteractEvent click() {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, hoe, block, BlockFace.UP, EquipmentSlot.HAND);
    }

    private void verifyUntouched() {
        verify(block, never()).setBlockData(any(), anyBoolean());
        verify(inventory, never()).addItem(any(ItemStack[].class));
        verify(player, never()).damageItemStack(any(EquipmentSlot.class), anyInt());
    }

    @Test public void legacyGuildAllowsClearCropWithoutLwc() {
        var click = click();
        plugin.onInteract(click);
        verify(replanted).setAge(0);
        verify(block).setBlockData(replanted, true);
        verify(player).damageItemStack(EquipmentSlot.HAND, 1);
        assertEquals(Event.Result.DENY, click.useInteractedBlock());
        verify(player, never()).sendActionBar(any(Component.class));
    }

    @Test public void bothDefaultHoesReplantEveryDefaultCrop() throws Exception {
        YamlConfiguration defaults;
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            defaults = YamlConfiguration.loadConfiguration(reader);
        }
        setField("allowedTools", materials(defaults, "allowed-tools"));
        setField("enabledCrops", materials(defaults, "enabled-crops"));
        var seeds = Map.of(Material.WHEAT, Material.WHEAT_SEEDS, Material.CARROTS, Material.CARROT,
                Material.POTATOES, Material.POTATO, Material.BEETROOTS, Material.BEETROOT_SEEDS,
                Material.NETHER_WART, Material.NETHER_WART);
        for (Material tool : List.of(Material.DIAMOND_HOE, Material.NETHERITE_HOE)) {
            when(hoe.getType()).thenReturn(tool);
            for (var crop : seeds.entrySet()) {
                when(block.getType()).thenReturn(crop.getKey());
                ItemStack drop = mock(ItemStack.class);
                when(drop.clone()).thenReturn(drop);
                when(drop.getType()).thenReturn(crop.getValue());
                when(drop.getAmount()).thenReturn(3);
                when(block.getDrops(hoe, player)).thenReturn(List.of(drop));
                var event = click();
                plugin.onInteract(event);
                assertEquals(tool + " harvesting " + crop.getKey(), Event.Result.DENY, event.useInteractedBlock());
                verify(drop).setAmount(2);
            }
        }
        verify(block, times(10)).setBlockData(replanted, true);
        verify(player, times(10)).damageItemStack(EquipmentSlot.HAND, 1);
    }

    private static Set<Material> materials(YamlConfiguration config, String key) {
        Set<Material> result = EnumSet.noneOf(Material.class);
        for (String name : config.getStringList(key)) result.add(Material.valueOf(name));
        return result;
    }

    @Test public void lateGuildReservationPreventsPaymentAndNamesTheProvider() {
        when(guild.hasProtectedBlocks(any(), any())).thenReturn(false, true);
        plugin.onInteract(click());
        verify(plugins).callEvent(any(PlayerHarvestBlockEvent.class));
        verify(player).sendActionBar(Component.text("MarkAndMantle has not cleared this crop for harvesting."));
        verifyUntouched();
    }

    @Test public void installedLwcControlsTheExactCellAndBlocksOnAnOutage() {
        IndexedGuild indexing = mock(IndexedGuild.class);
        when(indexing.isEnabled()).thenReturn(true);
        // The guild's bulk lock index can be busy even when LWC can read this cell.
        when(indexing.hasLockedBlock(block)).thenReturn(true);
        when(plugins.getPlugin("MarkAndMantle")).thenReturn(indexing);
        Locks locks = mock(Locks.class);
        LockDatabase db = spy(new LockDatabase());
        when(plugins.getPlugin("LWC")).thenReturn(locks);
        when(locks.isEnabled()).thenReturn(true);
        when(locks.getLWC()).thenReturn(db);
        TreeProtectionAudit audit = new TreeProtectionAudit(plugin);
        assertTrue(audit.canHarvestCrop(player, block));
        doReturn(new Object()).when(db).loadProtection("farm", 0, 0, 0);
        assertFalse(audit.canHarvestCrop(player, block));
        doReturn(null).when(db).loadProtection("farm", 0, 0, 0);
        doReturn(false).when(db).isConnectionUsable();
        assertFalse(audit.canHarvestCrop(player, block));
        when(locks.isEnabled()).thenReturn(false);
        assertFalse(audit.canHarvestCrop(player, block));
    }

    @Test public void lockedStateIsReadAgainEvenWhenTheGuildApiIsCached() {
        var indexed = mock(IndexedGuild.class);
        when(indexed.isEnabled()).thenReturn(true);
        when(plugins.getPlugin("MarkAndMantle")).thenReturn(indexed);
        when(indexed.hasLockedBlock(block)).thenReturn(false, true, false);
        var structures = new ManagedStructures(plugin);
        assertNull(structures.ownerOf(block));
        assertEquals("LWC", structures.ownerOf(block));
        assertNull(structures.ownerOf(block));
        when(plugins.getPlugin("MarkAndMantle")).thenReturn(guild);
        assertEquals("LWC", structures.ownerOf(block));
    }

    @Test public void worldGuardMustAllowBreakingTheCropForThisPlayer() {
        var worldGuard = mock(WorldGuard.class, RETURNS_DEEP_STUBS);
        var wgPlugin = mock(WorldGuardPlugin.class);
        when(plugins.getPlugin("WorldGuard")).thenReturn(wgPlugin);
        when(wgPlugin.isEnabled()).thenReturn(true);
        LocalPlayer local = mock(LocalPlayer.class);
        when(wgPlugin.wrapPlayer(player)).thenReturn(local);
        var location = new org.bukkit.Location(block.getWorld(), 0, 0, 0);
        when(block.getLocation()).thenReturn(location);
        var farm = mock(com.sk89q.worldedit.util.Location.class);
        // Denied initially, then revoked between the second interaction and its
        // harvest event. The third click is allowed on both checks.
        var decisions = new java.util.ArrayDeque<>(List.of(false, true, false, true, true));
        try (var wg = mockStatic(WorldGuard.class); var bridge = mockStatic(WorldGuardPlugin.class);
                var adapt = mockStatic(BukkitAdapter.class);
                var queries = mockConstruction(RegionQuery.class, (query, context) ->
                        when(query.testBuild(farm, local, Flags.BLOCK_BREAK)).thenReturn(decisions.removeFirst()))) {
            wg.when(WorldGuard::getInstance).thenReturn(worldGuard);
            bridge.when(WorldGuardPlugin::inst).thenReturn(wgPlugin);
            adapt.when(() -> BukkitAdapter.adapt(location)).thenReturn(farm);
            plugin.onInteract(click());
            verify(player).sendActionBar(Component.text("WorldGuard has not allowed harvesting here."));
            verifyUntouched();
            plugin.onInteract(click());
            verifyUntouched();
            plugin.onInteract(click());
            verify(block).setBlockData(replanted, true);
            assertTrue(decisions.isEmpty());
        }
    }

    @Test public void unavailableCoreProtectStopsTheEditBeforeTheHarvestEvent() {
        when(plugins.getPlugin("CoreProtect")).thenReturn(mock(Plugin.class));
        plugin.onInteract(click());
        verify(player).sendActionBar(Component.text("Crop harvesting is waiting for CoreProtect. Try again shortly."));
        verify(plugins, never()).callEvent(any());
        verifyUntouched();
    }

    @Test public void installedButDisabledWorldGuardStopsCrops() {
        var guard = mock(Plugin.class);
        when(plugins.getPlugin("WorldGuard")).thenReturn(guard);
        var audit = new TreeProtectionAudit(plugin);
        assertNotNull(audit.cropDenial(player, block));
        plugin.onInteract(click());
        verify(plugins, never()).callEvent(any());
        verifyUntouched();
    }

    @Test public void adventureAndRevokedHarvestPermissionsDoNotConsumeOrReplant() {
        when(player.getGameMode()).thenReturn(GameMode.ADVENTURE);
        plugin.onInteract(click());
        verify(plugins, never()).callEvent(any());
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.hasPermission("reapwright.use")).thenReturn(true, false);
        plugin.onInteract(click());
        verify(plugins).callEvent(any(org.bukkit.event.player.PlayerHarvestBlockEvent.class));
        verifyUntouched();
    }

    @Test public void deniedFollowUpAfterHarvestIsSilentAndDoesNotConsumeAnotherClick() {
        // Replanting can move the server's second ray trace onto a different mature crop.
        plugin.onInteract(click());
        var followUp = click();
        followUp.setUseInteractedBlock(Event.Result.DENY);
        followUp.setUseItemInHand(Event.Result.DEFAULT);
        plugin.onInteract(followUp);
        assertEquals(Event.Result.DENY, followUp.useInteractedBlock());
        assertEquals(Event.Result.DEFAULT, followUp.useItemInHand());
        verify(block).setBlockData(replanted, true);
        verify(player).damageItemStack(EquipmentSlot.HAND, 1);
        verify(player, never()).sendActionBar(any(Component.class));

        // A separate, valid click on a mature crop must still work immediately.
        plugin.onInteract(click());
        verify(block, times(2)).setBlockData(replanted, true);
        verify(player, times(2)).damageItemStack(EquipmentSlot.HAND, 1);
    }

    @Test public void explicitBlockAndItemDenialsEachStopHarvesting() {
        var deniedBlock = click();
        deniedBlock.setUseInteractedBlock(Event.Result.DENY);
        deniedBlock.setUseItemInHand(Event.Result.ALLOW);
        plugin.onInteract(deniedBlock);
        var deniedTool = click();
        deniedTool.setUseInteractedBlock(Event.Result.ALLOW);
        deniedTool.setUseItemInHand(Event.Result.DENY);
        plugin.onInteract(deniedTool);
        var cancelled = click();
        cancelled.setCancelled(true);
        plugin.onInteract(cancelled);
        assertEquals(Event.Result.DENY, cancelled.useInteractedBlock());
        assertEquals(Event.Result.DENY, cancelled.useItemInHand());
        verify(player, never()).sendActionBar(any(Component.class));
        verify(plugins, never()).callEvent(any());
        verifyUntouched();
    }

    @Test public void unauthorizedPlayersAndImmatureCropsReceiveFeedback() {
        when(player.hasPermission("reapwright.use")).thenReturn(false);
        plugin.onInteract(click());
        verify(player).sendActionBar(Component.text("You do not have permission to harvest with a hoe."));
        when(player.hasPermission("reapwright.use")).thenReturn(true);
        when(ripe.getAge()).thenReturn(2);
        plugin.onInteract(click());
        verify(player).sendActionBar(Component.text("This crop is still growing."));
        verify(plugins, never()).callEvent(any());
        verifyUntouched();
    }

    @Test public void aCustomCropDropIsKeptWhenNoPlainReplantIsAvailable() {
        ItemStack named = mock(ItemStack.class);
        when(named.getType()).thenReturn(Material.CARROT);
        when(named.getAmount()).thenReturn(2);
        when(named.hasItemMeta()).thenReturn(true);
        when(named.clone()).thenReturn(named);
        when(block.getDrops(hoe, player)).thenReturn(List.of(named));
        plugin.onInteract(click());
        verifyUntouched();
        verify(named, never()).setAmount(anyInt());
    }

    @Test public void theSingleCellDefaultAvoidsAnAreaScan() {
        plugin.onInteract(click());
        verify(block, never()).getRelative(anyInt(), anyInt(), anyInt());
        verify(block).setBlockData(replanted, true);
    }
}
