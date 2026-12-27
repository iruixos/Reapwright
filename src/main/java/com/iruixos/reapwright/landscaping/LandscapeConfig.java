package com.iruixos.reapwright.landscaping;

import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionType;
import org.bukkit.NamespacedKey;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

final class LandscapeConfig {
    static final String FILE = "config-landscaping.yml";
    static final Set<Material> SUPPORTED = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT,
            Material.ROOTED_DIRT, Material.PODZOL, Material.SAND, Material.RED_SAND, Material.GRAVEL, Material.MUD,
            Material.MYCELIUM, Material.CLAY, Material.SNOW, Material.SNOW_BLOCK);
    static boolean gravity(Material m) {
        return m == Material.SAND || m == Material.RED_SAND || m == Material.GRAVEL;
    }
    static String family(Material m) {
        return switch (m) {
            case SAND, RED_SAND -> "sand";
            case GRAVEL -> "gravel";
            case MUD, CLAY -> "wetland";
            case SNOW, SNOW_BLOCK -> "snow";
            default -> "soil";
        };
    }
    record Member(Material item, int weight) {}
    record Find(Material item, int quantity, String rarity, String discovery, ItemStack prototype) {
        Find(Material item, int quantity, String rarity) {
            this(item, quantity, rarity, item.name(), null);
        }
        ItemStack stack(int count) {
            return prototype == null ? ItemStack.of(item, count) : prototype.asQuantity(count);
        }
        int stackLimit() {
            return prototype == null ? item.getMaxStackSize() : prototype.getMaxStackSize();
        }
    }
    record Entry(List<Member> pool, int weight, double chance, int min, int max, boolean scaled,
            Set<String> biomes, String rarity, Set<String> excluded, RewardVariant variant) {
        Entry(List<Member> pool, int weight, double chance, int min, int max, boolean scaled,
                Set<String> biomes, String rarity) {
            this(pool, weight, chance, min, max, scaled, biomes, rarity, Set.of(), null);
        }
        boolean applies(String biome) {
            return chance > 0 && (biomes == null || biomes.contains(biome)) && !excluded.contains(biome);
        }
        Find roll(double multiplier, RandomGenerator random) {
            return roll(multiplier, random, null, null);
        }
        Find roll(double multiplier, RandomGenerator random, Location location, TreasureMaps maps) {
            double effectiveChance = scaled ? Math.min(100, chance * multiplier) : chance;
            if (random.nextDouble(100) >= effectiveChance)
                return null;
            int choice = random.nextInt(weight);
            for (Member member : pool) {
                if (choice < member.weight()) {
                    int count = random.nextInt(min, max + 1);
                    if (variant == null)
                        return new Find(member.item(), count, rarity);
                    return variant.create(member.item(), count, rarity, random, location, maps);
                }
                choice -= member.weight();
            }
            throw new IllegalStateException("Invalid pool weight");
        }
    }
    final boolean enabled, bonus, insert, diamond, netherite, audit, track, history, reconcile;
    final boolean sampleLegacy;
    final boolean journal, crafting, hidden, announce, sound, particles, rare;
    final String privacy;
    final Set<String> verified;
    final Set<Material> blocks;
    final List<Integer> blockGoals, findGoals, terrainGoals;
    final Map<String, Map<Material, List<Entry>>> environments, worlds;
    private final double[] multipliers;
    private static final Set<String> OWNED =
            Set.of("drops", "world-drops", "biome-groups", "reward-pools", "journal.milestones");

    static LandscapeConfig load(JavaPlugin plugin) throws IOException {
        Path path = plugin.getDataFolder().toPath().resolve(FILE);
        if (Files.notExists(path))
            plugin.saveResource(FILE, false);
        String original = Files.readString(path);
        Map<String, Object> values = yaml(original);
        boolean renamed = values.containsKey(LootDefaultsMigration.OLD_FORTUNE) && !values.containsKey(LootDefaultsMigration.FORTUNE);
        if (renamed) {
            original = LootDefaultsMigration.renameFortuneMultipliers(original);
            values = yaml(original);
        }
        String bundled = resourceText(plugin, FILE);
        var defaults = yaml(bundled);
        boolean firstReview = !values.containsKey(LootDefaultsMigration.REVISION);
        boolean upgraded = firstReview && LootDefaultsMigration.replaceStock(values, defaults,
                yaml(resourceText(plugin, LootDefaultsMigration.REFERENCE)));
        boolean addLegacyMode = values.get("origin") instanceof Map<?,?> origin && !origin.containsKey("legacy-terrain");
        boolean changed = merge(values, defaults, "");
        var candidate = new LandscapeConfig(values);
        if (renamed || changed || upgraded) {
            if (addLegacyMode)
                original = insertLegacyMode(original);
            String next = LootDefaultsMigration.render(original, bundled, values, firstReview, upgraded,
                    plugin.getPluginMeta().getVersion());
            Path backup = Files.createTempFile(path.getParent(), FILE + ".", ".bak");
            Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
            Path temp = Files.createTempFile(path.getParent(), FILE, ".tmp");
            try {
                Files.writeString(temp, next);
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        return candidate;
    }
    // Preserve operator comments and shared loot anchors on the common block-style upgrade.
    // Other layouts use the existing value-checked YAML renderer.
    private static final Pattern ORIGIN_BLOCK = Pattern.compile(
            "(?m)^origin:[ \t]*(?:#[^\r\n]*)?(\r?\n)(?=(?:[ ]*(?:#[^\r\n]*)?\r?\n)*([ ]+)\\S)");
    private static String insertLegacyMode(String text) {
        var block = ORIGIN_BLOCK.matcher(text);
        if (!block.find())
            return text;
        String newline = block.group(1), indent = block.group(2);
        String setting = indent + "# Sample unrecorded terrain using nearby blocks. Set recorded-only to disable sampling."
                + newline + indent + "legacy-terrain: sample" + newline;
        return text.substring(0, block.end()) + setting + text.substring(block.end());
    }
    private static String resourceText(JavaPlugin plugin, String name) throws IOException {
        try (var resource = plugin.getResource(name)) {
            if (resource == null)
                throw new IOException("Missing bundled " + name);
            return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
    static Map<String, Object> yaml(String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        return mapping(new Yaml(new SafeConstructor(options)).load(text), FILE);
    }
    static boolean merge(Map<String, Object> target, Map<String, Object> source, String root) {
        boolean changed = false;
        for (var e : source.entrySet()) {
            String key = e.getKey(), path = root.isEmpty() ? key : root + "." + key;
            if (!target.containsKey(key)) {
                target.put(key, e.getValue());
                changed = true;
            } else if (!OWNED.contains(path) && e.getValue() instanceof Map && target.get(key) instanceof Map) {
                // A YAML anchor can also be used by an operator-owned section.
                var nested = new LinkedHashMap<>(mapping(target.get(key), path));
                if (merge(nested, mapping(e.getValue(), path), path)) {
                    target.put(key, nested);
                    changed = true;
                }
            }
        }
        return changed;
    }
    LandscapeConfig(Map<String, Object> root) {
        var cfg = new Section("", root);
        enabled = cfg.flag("enabled");
        var loot = cfg.section("bonus-loot");
        bonus = loot.flag("enabled");
        insert = loot.flag("insert-drops-into-inventory");
        var tools = cfg.section("eligible-tools");
        diamond = tools.flag("diamond");
        netherite = tools.flag("netherite");
        var fortune = cfg.section(LootDefaultsMigration.FORTUNE);
        multipliers = new double[] {
                1, fortune.number("I", 1, 16), fortune.number("II", 1, 16), fortune.number("III", 1, 16)};
        var origin = cfg.section("origin");
        sampleLegacy = origin.choice("legacy-terrain", "sample", "recorded-only").equals("sample");
        audit = origin.choice("mode", "enforce", "audit").equals("audit");
        track = origin.flag("track-while-disabled");
        var cp = origin.section("coreprotect");
        history = cp.flag("enabled");
        reconcile = cp.flag("historical-reconciliation");
        verified = Set.copyOf(cp.strings("verified-worlds"));
        var allowed = EnumSet.noneOf(Material.class);
        for (String id : cfg.strings("enabled-blocks")) allowed.add(block(id, "enabled-blocks"));
        blocks = Set.copyOf(allowed);
        var groups = new HashMap<String, Set<String>>();
        var group = cfg.section("biome-groups");
        for (String key : group.data.keySet()) {
            var biomes = new HashSet<String>();
            for (String biome : group.strings(key)) {
                var id = NamespacedKey.fromString(biome);
                if (id == null || RegistryAccess.registryAccess().getRegistry(RegistryKey.BIOME).get(id) == null)
                    throw bad(group.path(key), "unknown biome " + biome);
                biomes.add(id.toString());
            }
            groups.put(key, Set.copyOf(biomes));
        }
        var pools = new HashMap<String, List<Member>>();
        var poolSection = cfg.section("reward-pools");
        for (String key : poolSection.data.keySet()) {
            var pool = poolSection.section(key);
            List<Member> members = new ArrayList<>();
            if (pool.data.size() > 512)
                throw bad(pool.name, "at most 512 members");
            for (String id : pool.data.keySet())
                members.add(new Member(item(id, pool.path(id)), pool.integer(id, 1, 1_000_000)));
            pools.put(key, List.copyOf(members));
        }
        environments = tables(cfg.section("drops"), groups, pools);
        for (String key : environments.keySet())
            if (!Set.of("overworld", "nether", "end", "custom").contains(key))
                throw bad("drops." + key, "unknown environment");
        worlds = tables(cfg.section("world-drops"), groups, pools);
        var j = cfg.section("journal");
        journal = j.flag("enabled");
        crafting = j.flag("crafting-enabled");
        hidden = j.flag("hide-undiscovered");
        privacy = j.choice("coordinates", "hidden", "approximate", "owner-only-exact");
        announce = j.flag("first-discovery-message");
        var notes = j.section("notifications");
        sound = notes.flag("sound");
        particles = notes.flag("particles");
        rare = notes.flag("rarity-announcements");
        var goals = j.section("milestones");
        blockGoals = goals.thresholds("excavated-blocks");
        findGoals = goals.thresholds("unique-finds");
        terrainGoals = goals.thresholds("terrain-families");
    }
    private Map<String, Map<Material, List<Entry>>> tables(
            Section tables, Map<String, Set<String>> groups, Map<String, List<Member>> pools) {
        var result = new HashMap<String, Map<Material, List<Entry>>>();
        for (String tableName : tables.data.keySet()) {
            var table = tables.section(tableName);
            var materials = new EnumMap<Material, List<Entry>>(Material.class);
            for (String id : table.data.keySet()) {
                Material mat = block(id, table.path(id));
                var rewards = table.section(id);
                List<Entry> entries = new ArrayList<>();
                long limit = 0;
                for (String key : rewards.data.keySet()) {
                    var e = rewards.section(key);
                    if (e.data.containsKey("item") == e.data.containsKey("pool"))
                        throw bad(e.name, "choose exactly one item or pool");
                    List<Member> members = e.data.containsKey("item")
                            ? List.of(new Member(item(e.string("item"), e.path("item")), 1))
                            : pools.get(e.string("pool"));
                    if (members == null || members.isEmpty())
                        throw bad(e.path("pool"), "missing or empty pool");
                    int min = e.integer("min", 1, 2304), max = e.integer("max", min, 2304);
                    boolean scaled = !e.data.containsKey("fortune-scaled") || e.flag("fortune-scaled");
                    double chance = e.number("chance", 0, 100);
                    if (chance > 0)
                        limit += max;
                    if (limit > 9216)
                        throw bad(e.name, "combined possible payout exceeds 9,216 items per block");
                    Set<String> biomes = null;
                    if (e.data.containsKey("biome-group")) {
                        biomes = groups.get(e.string("biome-group"));
                        if (biomes == null)
                            throw bad(e.path("biome-group"), "unknown biome group");
                    }
                    var excluded = new HashSet<String>();
                    if (e.data.containsKey("exclude-biome-groups")) {
                        for (String name : e.strings("exclude-biome-groups")) {
                            var group = groups.get(name);
                            if (group == null)
                                throw bad(e.path("exclude-biome-groups"), "unknown biome group " + name);
                            excluded.addAll(group);
                        }
                    }
                    entries.add(new Entry(members, members.stream().mapToInt(Member::weight).sum(), chance, min,
                            max, scaled, biomes,
                            e.data.containsKey("rarity") ? e.string("rarity")
                                    : chance <= 0.1      ? "Rare"
                                                         : "Field find", Set.copyOf(excluded), variant(e, members)));
                }
                if (materials.put(mat, List.copyOf(entries)) != null)
                    throw bad(rewards.name, "duplicate material");
            }
            result.put(tableName, Map.copyOf(materials));
        }
        return Map.copyOf(result);
    }
    private static RewardVariant variant(Section entry, List<Member> members) {
        if (!entry.data.containsKey("variant")) {
            if (entry.data.containsKey("enchant-chance") || entry.data.containsKey("potion-type"))
                throw bad(entry.name, "choose a variant to set its options");
            return null;
        }
        if (!entry.data.containsKey("item"))
            throw bad(entry.path("variant"), "variants require a direct item");
        String kind = entry.choice("variant", "fisher-bundle", "cartographer-bundle", "goat-horn", "potion", "trident");
        Material item = members.getFirst().item();
        boolean valid = switch (kind) {
            case "fisher-bundle", "cartographer-bundle" -> item == Material.BUNDLE;
            case "goat-horn" -> item == Material.GOAT_HORN;
            case "potion" -> item == Material.POTION || item == Material.SPLASH_POTION;
            case "trident" -> item == Material.TRIDENT;
            default -> false;
        };
        if (!valid)
            throw bad(entry.path("variant"), kind + " cannot be used with " + item);
        if (!kind.equals("potion") && entry.data.containsKey("potion-type"))
            throw bad(entry.path("potion-type"), "requires the potion variant");
        if (!kind.equals("trident") && entry.data.containsKey("enchant-chance"))
            throw bad(entry.path("enchant-chance"), "requires the trident variant");

        PotionType potion = null;
        if (kind.equals("potion")) {
            String key = entry.string("potion-type").toLowerCase(Locale.ROOT);
            String name = key.startsWith("minecraft:") ? key.substring("minecraft:".length()) : key;
            try {
                potion = PotionType.valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw bad(entry.path("potion-type"), "unknown vanilla potion " + key);
            }
        }
        double chance = entry.data.containsKey("enchant-chance") ? entry.number("enchant-chance", 0, 100) : 20;
        return new RewardVariant(kind, potion, chance);
    }
    double multiplier(int level) {
        return multipliers[Math.clamp(level, 0, 3)];
    }
    Map<Material, List<Entry>> table(String world, World.Environment environment) {
        String group = switch (environment) {
            case NORMAL -> "overworld";
            case NETHER -> "nether";
            case THE_END -> "end";
            default -> "custom";
        };
        return worlds.getOrDefault(world, environments.getOrDefault(group, Map.of()));
    }
    Set<String> catalogue() {
        var items = new TreeSet<String>();
        for (var tables : List.of(environments, worlds))
            for (var table : tables.values())
                for (var entries : table.values())
                    for (var e : entries)
                        if (e.chance > 0)
                            for (var member : e.pool) {
                                if (e.variant == null)
                                    items.add(member.item.name());
                                else
                                    e.variant.catalogue(member.item(), items);
                            }
        return items;
    }
    private static Material item(String id, String path) {
        Material mat = Material.matchMaterial(id);
        if (mat == null || mat.isAir() || !mat.isItem())
            throw bad(path, "invalid item " + id);
        return mat;
    }
    private static Material block(String id, String path) {
        Material mat = Material.matchMaterial(id);
        if (mat == null || !SUPPORTED.contains(mat))
            throw bad(path, "unsupported block " + id);
        return mat;
    }
    private static IllegalArgumentException bad(String path, String why) {
        return new IllegalArgumentException(path + ": " + why);
    }
    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapping(Object o, String path) {
        if (!(o instanceof Map<?,?> map) || !map.keySet().stream().allMatch(k -> k instanceof String s && !s.isBlank()))
            throw bad(path, "expected named mapping");
        return (Map<String, Object>) map;
    }
    private record Section(String name, Map<String, Object> data) {
        String path(String k) {
            return name.isEmpty() ? k : name + "." + k;
        }
        Section section(String k) {
            return new Section(path(k), mapping(data.get(k), path(k)));
        }
        String string(String k) {
            if (data.get(k) instanceof String s && !s.isBlank())
                return s;
            throw bad(path(k), "expected text");
        }
        String choice(String k, String... values) {
            String s = string(k);
            if (!List.of(values).contains(s))
                throw bad(path(k), "expected one of " + List.of(values));
            return s;
        }
        boolean flag(String k) {
            if (data.get(k) instanceof Boolean b)
                return b;
            throw bad(path(k), "expected true or false");
        }
        double number(String k, double low, double high) {
            if (data.get(k) instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue() >= low
                    && n.doubleValue() <= high)
                return n.doubleValue();
            throw bad(path(k), "expected number from " + low + " to " + high);
        }
        int integer(String k, int low, int high) {
            double v = number(k, low, high);
            if (v != Math.rint(v))
                throw bad(path(k), "expected whole number");
            return (int) v;
        }
        List<String> strings(String k) {
            if (!(data.get(k) instanceof List<?> l)
                    || !l.stream().allMatch(i -> i instanceof String s && !s.isBlank()))
                throw bad(path(k), "expected list of names");
            return l.stream().map(String.class ::cast).toList();
        }
        List<Integer> thresholds(String k) {
            if (!data.containsKey(k))
                return List.of();
            if (!(data.get(k) instanceof List<?> values) || values.size() > 100)
                throw bad(path(k), "expected up to 100 milestones");
            var result = new ArrayList<Integer>();
            int previous = 0;
            for (var v : values) {
                if (!(v instanceof Number n) || n.doubleValue() != n.intValue() || n.intValue() <= previous)
                    throw bad(path(k), "use positive increasing whole numbers");
                result.add(previous = n.intValue());
            }
            return List.copyOf(result);
        }
    }
}
