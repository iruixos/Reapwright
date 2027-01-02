package com.iruixos.reapwright.treefeller;

import com.iruixos.reapwright.ReapwrightPlugin;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class TreeGuardTest {
    @Test public void recognizesPlainAndPrefixedFixturesWithoutFlaggingNaturalGrowth() {
        for (var material : List.of(Material.LADDER, Material.TORCH, Material.SOUL_TORCH, Material.LEVER,
                Material.REDSTONE_WIRE, Material.RAIL, Material.OAK_SIGN, Material.OAK_BUTTON))
            assertTrue(material.name(), TreeInspector.construction(material));
        for (var material : List.of(Material.OAK_WOOD, Material.OAK_LOG, Material.MANGROVE_ROOTS,
                Material.BEE_NEST, Material.OAK_LEAVES, Material.VINE, Material.COCOA))
            assertFalse(material.name(), TreeInspector.construction(material));
    }

    @Test public void unloadedBlocksAreRejectedBeforeCallingExternalHooks() {
        var plugin = mock(ReapwrightPlugin.class);
        var audit = new TreeProtectionAudit(plugin);
        var block = mock(Block.class);
        var player = mock(Player.class);
        when(block.getWorld()).thenReturn(mock(World.class));
        assertFalse(audit.canModify(player, block));
        assertFalse(audit.canPlace(player, block));
        assertNotNull(audit.cropDenial(player, block));
        assertNotNull(audit.denyingIntegration(player, block, true));
        verify(block, never()).getType();
        verify(block, never()).getChunk();
        verifyNoInteractions(plugin);
    }

    @Test public void queuedTreeUsesANewRegionCacheWhenRecheckingItsPlan() {
        var plugin = mock(ReapwrightPlugin.class, RETURNS_DEEP_STUBS);
        var plugins = plugin.getServer().getPluginManager();
        var settings = new YamlConfiguration();
        settings.set("tree-feller.integrations.worldguard",true);
        when(plugin.getTreeFellerConfig()).thenReturn(settings);
        when(plugins.getPlugin(anyString())).thenReturn(null);
        var block = mock(Block.class);
        var world = mock(World.class);
        when(block.getWorld()).thenReturn(world);
        when(world.isChunkLoaded(0,0)).thenReturn(true);
        var where = new org.bukkit.Location(world,0,0,0);
        var border = mock(org.bukkit.WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isInside(any())).thenReturn(true);
        when(block.getLocation()).thenReturn(where);
        var target = mock(com.sk89q.worldedit.util.Location.class);
        var player = mock(Player.class);
        var local = mock(LocalPlayer.class);
        var wgPlugin = mock(WorldGuardPlugin.class);
        when(plugins.getPlugin("WorldGuard")).thenReturn(wgPlugin);
        when(wgPlugin.isEnabled()).thenReturn(true);
        when(wgPlugin.wrapPlayer(player)).thenReturn(local);
        var worldGuard = mock(WorldGuard.class, RETURNS_DEEP_STUBS);
        var caches = new java.util.ArrayList<Object>();
        try (var bukkit = mockStatic(Bukkit.class); var wg = mockStatic(WorldGuard.class);
                var bridge = mockStatic(WorldGuardPlugin.class); var adapt = mockStatic(BukkitAdapter.class);
                var queries = mockConstruction(RegionQuery.class, (query, context) -> {
                    caches.add(context.arguments().getFirst());
                    when(query.testBuild(target, local, Flags.BLOCK_BREAK)).thenReturn(caches.size() == 1);
                    when(query.testBuild(target, local, Flags.BLOCK_PLACE)).thenReturn(true);
                })) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            wg.when(WorldGuard::getInstance).thenReturn(worldGuard);
            bridge.when(WorldGuardPlugin::inst).thenReturn(wgPlugin);
            adapt.when(() -> BukkitAdapter.adapt(where)).thenReturn(target);
            var audit = new TreeProtectionAudit(plugin);
            assertTrue(audit.canHarvest(player, List.of(block), List.of(block)));
            assertFalse(audit.canHarvest(player, List.of(block), List.of(block)));
            assertEquals(2, caches.size());
            assertNotSame(caches.getFirst(), caches.getLast());
            when(wgPlugin.isEnabled()).thenReturn(false);
            assertFalse(audit.ready());
            assertFalse(audit.canHarvest(player, List.of(block), List.of()));
            when(plugins.getPlugin("WorldGuard")).thenReturn(null);
            when(plugins.getPlugin("CoreProtect")).thenReturn(mock(org.bukkit.plugin.Plugin.class));
            assertFalse(audit.ready());
        }
    }

    @Test public void cancelledCleanupNeverScansOrResumesLater() {
        for (String reason : List.of("permission", "world", "creative", "disabled", "cleanup", "offline")) {
            var plugin = mock(ReapwrightPlugin.class);
            var audit = mock(TreeProtectionAudit.class);
            var server = mock(Server.class);
            var scheduler = mock(BukkitScheduler.class);
            var ticker = mock(BukkitTask.class);
            var player = mock(Player.class);
            var world = mock(World.class);
            var log = mock(Block.class);
            var settings = new YamlConfiguration();
            settings.set("tree-feller.enabled", true);
            when(plugin.getTreeFellerConfig()).thenReturn(settings);
            when(plugin.getServer()).thenReturn(server);
            when(server.getScheduler()).thenReturn(scheduler);
            var task = ArgumentCaptor.forClass(Runnable.class);
            when(scheduler.runTaskTimer(eq(plugin), task.capture(), eq(1L), eq(1L))).thenReturn(ticker);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            when(server.getPlayer(id)).thenReturn(player);
            when(player.getWorld()).thenReturn(world);
            when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
            when(player.isOnline()).thenReturn(true);
            when(player.hasPermission("reapwright.treefeller")).thenReturn(true);
            when(log.getWorld()).thenReturn(world);
            when(log.getY()).thenReturn(64);
            when(world.getMaxHeight()).thenReturn(320);
            when(world.isChunkLoaded(anyInt(),anyInt())).thenReturn(true);
            when(audit.ready()).thenReturn(true);
            new OrphanLeafCleanup(plugin, audit).schedule(player, List.of(log), List.of());
            switch (reason) {
                case "permission" -> when(player.hasPermission("reapwright.treefeller")).thenReturn(false);
                case "world" -> when(player.getWorld()).thenReturn(mock(World.class));
                case "creative" -> when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
                case "disabled" -> settings.set("tree-feller.enabled", false);
                case "cleanup" -> settings.set("tree-feller.orphan-leaf-cleanup", false);
                case "offline" -> when(player.isOnline()).thenReturn(false);
            }
            for (int i=0; i<61; i++) task.getValue().run();
            verify(world, never()).isChunkLoaded(anyInt(),anyInt());
            verify(ticker).cancel();
        }
    }
}
