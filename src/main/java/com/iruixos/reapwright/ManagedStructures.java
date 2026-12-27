package com.iruixos.reapwright;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;

/** The owning plugin decides which locations it manages, including suspended registrations. */
public final class ManagedStructures {
    private static final String[] SIGNS = {"isRegisteredSignOrSupport"};
    private static final String[] GATES = {"isGateInterior", "isGateFrame"};
    private record Queries(Plugin owner, Method[] exact, Method area) {}
    private final Map<String, Queries> cache = new HashMap<>();
    private final Plugin plugin;
    public ManagedStructures(Plugin plugin) { this.plugin = plugin; }

    private static final ClassValue<Optional<Method>> GUILD_GENERATED = blockQuery("isGeneratedBlock");
    private static final ClassValue<Optional<Method>> GUILD_LOCKED = blockQuery("hasLockedBlock");

    private static ClassValue<Optional<Method>> blockQuery(String name) {
        return new ClassValue<>() {
            @Override protected Optional<Method> computeValue(Class<?> owner) {
                try { return Optional.of(owner.getMethod(name, Block.class)); }
                catch (NoSuchMethodException missing) { return Optional.empty(); }
            }
        };
    }

    /** Cache API resolution per plugin class, never the result at a block. */
    private static boolean guarded(Plugin guild, Block block, ClassValue<Optional<Method>> query) {
        if (!guild.isEnabled()) return true;
        try {
            Method method = query.get(guild.getClass()).orElse(null);
            return method == null || !Boolean.FALSE.equals(method.invoke(guild, block));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return true;
        }
    }

    /** The local guild plugin owns the provenance of its journalled world edits. */
    public static boolean guildGenerated(Block block) {
        Plugin guild = Bukkit.getPluginManager().getPlugin("MarkAndMantle");
        return guild != null && guarded(guild, block, GUILD_GENERATED);
    }

    private static boolean locked(Block block) {
        Plugin guild = Bukkit.getPluginManager().getPlugin("MarkAndMantle");
        return guild == null ? lockedAt(block) : guarded(guild, block, GUILD_LOCKED);
    }

    private static boolean lockedAt(Block block) {
        Plugin locks = Bukkit.getPluginManager().getPlugin("LWC");
        if (locks == null) return false;
        if (!locks.isEnabled()) return true;
        try {
            Object lwc = locks.getClass().getMethod("getLWC").invoke(locks);
            if (!lwc.getClass().getField("ENABLED").getBoolean(null)) return true;
            Object db = lwc.getClass().getMethod("getPhysicalDatabase").invoke(lwc);
            if (!Boolean.TRUE.equals(db.getClass().getMethod("isConnectionUsable").invoke(db))) return true;
            // The physical lookup includes explicit locks at coordinates whose material has changed.
            // It uses LWC's cache and propagates SQL errors on a standalone cache miss.
            return db.getClass().getMethod("loadProtection", String.class, int.class, int.class, int.class)
                    .invoke(db, block.getWorld().getName(), block.getX(), block.getY(), block.getZ()) != null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return true;
        }
    }

    public String ownerOf(Block block) {
        if (locked(block)) return "LWC";
        return registeredOwner(block);
    }

    /** Age-only harvests need the LWC record at this cell, including any existing coordinate lock. */
    public String cropOwnerOf(Block block) {
        if (lockedAt(block)) return "LWC";
        return registeredOwner(block);
    }

    private String registeredOwner(Block block) {
        if (protects("MarkAndMantle", block, null, "hasProtectedBlocks", 0)) return "MarkAndMantle";
        if (protects("WayBridge", block, SIGNS, "hasRegisteredSigns", 1)) return "WayBridge";
        if (protects("Nexora", block, GATES, "hasRegisteredGates", 0)) return "Nexora";
        return null;
    }

    private boolean protects(String name, Block block, String[] exactNames, String areaName, int margin) {
        Plugin owner = Bukkit.getPluginManager().getPlugin(name);
        if (owner == null) return false;
        if (!owner.isEnabled()) return true;
        Queries queries = cache.get(name);
        if (queries == null || queries.owner != owner) {
            queries = resolve(owner, exactNames, areaName);
            cache.put(name, queries);
        }
        try {
            if (queries.exact != null) {
                for (Method query : queries.exact) if (!Boolean.FALSE.equals(query.invoke(owner, block))) return true;
                return false;
            }
            if (queries.area == null) return true;
            // Older builds publish only a bounding-box query. Include adjacent sign supports.
            BoundingBox box = BoundingBox.of(block).expand(margin);
            return !Boolean.FALSE.equals(queries.area.invoke(owner, block.getWorld(), box));
        } catch (ReflectiveOperationException | RuntimeException error) {
            plugin.getLogger().warning(name + " registered-block query failed: " + error);
            return true;
        }
    }

    private Queries resolve(Plugin owner, String[] names, String areaName) {
        try {
            if (names == null) return new Queries(owner, null, owner.getClass().getMethod(areaName, World.class, BoundingBox.class));
            Method[] exact = new Method[names.length];
            for (int i = 0; i < names.length; i++) exact[i] = owner.getClass().getMethod(names[i], Block.class);
            return new Queries(owner, exact, null);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            try {
                Method area = owner.getClass().getMethod(areaName, World.class, BoundingBox.class);
                return new Queries(owner, null, area);
            } catch (ReflectiveOperationException | LinkageError failure) {
                plugin.getLogger().warning(owner.getName() + " lacks a registered-block API. Crop and tree edits require a compatible version.");
                return new Queries(owner, null, null);
            }
        }
    }
}
