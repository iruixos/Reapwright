package com.iruixos.reapwright.landscaping;

import org.yaml.snakeyaml.DumperOptions.FlowStyle;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In-place upgrades for Landscaping YAML and the unmodified dev.3 loot tables. */
final class LootDefaultsMigration {
    static final String OLD_FORTUNE = "fortune-quantity-multipliers";
    static final String FORTUNE = "fortune-chance-multipliers";
    static final String REVISION = "stock-loot-revision";
    static final String REFERENCE = "migration/landscaping-loot-dev3.yml";
    private static final List<String> SECTIONS = List.of("biome-groups", "reward-pools", "drops");
    private static final Pattern LOOT_BLOCK = Pattern.compile(
            "(?ms)^biome-groups:[ \\t]*\\R.*?^world-drops:[ \\t]*\\{[ \\t]*}[ \\t]*(?=\\R|\\z)");
    private static final Pattern END_DOCUMENT = Pattern.compile("(?m)^\\.\\.\\.(?=[ \\t#\\r\\n]|$)");
    private static final Pattern MODIFIED = Pattern.compile("(?m)^# Last modified by Reapwright: [^\\r\\n]*");

    private LootDefaultsMigration() {}

    static String renameFortuneMultipliers(String original) {
        var previous = LandscapeConfig.yaml(original);
        if (previous.containsKey(FORTUNE) || !previous.containsKey(OLD_FORTUNE))
            return original;

        var yaml = new Yaml();
        var root = (MappingNode) yaml.compose(new StringReader(original));
        var field = sections(root).get(OLD_FORTUNE);
        if (field != null) {
            var key = field.getKeyNode();
            int start = original.offsetByCodePoints(0, key.getStartMark().getIndex());
            int end = original.offsetByCodePoints(0, key.getEndMark().getIndex());
            String spelling = original.substring(start, end);
            // Retain quoted keys, inline comments, anchors, line endings and the original mapping layout.
            String renamed = spelling.contains(OLD_FORTUNE) ? spelling.replace(OLD_FORTUNE, FORTUNE) : FORTUNE;
            String edited = original.substring(0, start) + renamed + original.substring(end);
            var expected = new HashMap<>(previous);
            expected.put(FORTUNE, expected.remove(OLD_FORTUNE));
            if (sameValues(edited, expected))
                return updateFortuneComments(edited);
        }
        // An inherited or shared YAML key may also be in use by another section.
        // Leave that definition in place and give the root an explicit chance setting.
        String value = yaml.dumpAs(previous.get(OLD_FORTUNE), Tag.MAP, FlowStyle.FLOW).stripTrailing();
        return updateFortuneComments(addRootEntry(original, FORTUNE + ": " + value));
    }

    private static final Pattern COMMENT_LINE = Pattern.compile("(?m)^(\\h*)(#[^\\r\\n]*)");
    private static final Map<String, String> FORTUNE_COMMENTS = Map.of(
            "# Fortune scales the quantity of a successful find. The chance stays the same.",
            "# Fortune multiplies each eligible entry’s chance to succeed, up to 100%.",
            "# Fractional quantities round up at random in proportion to the fractional part.",
            "# A successful roll gives the configured min..max quantity at every Fortune level.",
            "# give the inclusive quantity before Fortune. A pool picks one weighted item.",
            "# give the inclusive quantity for a successful roll. A pool picks one weighted item.",
            "# Fortune III doubles every successful stock quantity, including armor and filled bundles.",
            "# Fortune III doubles each stock entry’s chance, up to 100%.",
            "# Add fortune-scaled: false to an individual entry to override that behavior.",
            "# Add fortune-scaled: false to keep an entry’s base chance at every level.",
            "# One in five trident finds is enchanted, before applying Fortune to quantity.",
            "# One in five successful trident finds is enchanted at every Fortune level.",
            "# max are inclusive quantities before Fortune. Set fortune-scaled: false on an",
            "# max are inclusive quantities per success. Set fortune-scaled: false on an",
            "# entry for a fixed multiplier of 1. Use either item or pool in each entry.",
            "# entry to keep its base chance. Use either item or pool in each entry.",
            "# including custom Overworld biomes. Each eligible dig has a 1 in 100,000 chance.",
            "# including custom Overworld biomes. Base chance is 1 in 100,000 per eligible dig.");

    private static String updateFortuneComments(String source) {
        String updated = COMMENT_LINE.matcher(source).replaceAll(match -> {
            String comment = match.group(2);
            return Matcher.quoteReplacement(match.group(1) + FORTUNE_COMMENTS.getOrDefault(comment, comment));
        });
        // A YAML block scalar can contain lines that look like comments.
        return source.equals(updated) || sameValues(updated, LandscapeConfig.yaml(source)) ? updated : source;
    }

    static boolean replaceStock(Map<String, Object> values, Map<String, Object> defaults, Map<String, Object> legacy) {
        if (values.containsKey(REVISION) || !matches(values, legacy))
            return false;
        for (String key : SECTIONS)
            values.put(key, defaults.get(key));
        return true;
    }

    private static boolean matches(Map<String, Object> values, Map<String, Object> stock) {
        return Map.of().equals(values.get("world-drops"))
                && SECTIONS.stream().allMatch(key -> stock.get(key).equals(values.get(key)));
    }

    static String render(String original, String bundled, Map<String, Object> values,
            boolean firstReview, boolean upgraded, String version) throws IOException {
        var stockBlock = LOOT_BLOCK.matcher(bundled);
        if (!stockBlock.find())
            throw new IOException("Bundled Landscaping config has no stock loot block");
        String edited = firstReview ? addRootEntry(original, REVISION + ": " + values.get(REVISION)) : original;
        if (upgraded) {
            var oldBlock = LOOT_BLOCK.matcher(edited);
            if (oldBlock.find())
                edited = oldBlock.replaceFirst(Matcher.quoteReplacement(stockBlock.group()));
        }
        edited = MODIFIED.matcher(edited).replaceFirst(Matcher.quoteReplacement("# Last modified by Reapwright: " + version));
        if (sameValues(edited, values))
            return edited;

        // Keep source nodes (including merge keys and their anchors) for untouched tables.
        // Dumping the fully expanded stock map can exceed SnakeYAML's alias limit on reload.
        var yaml = new Yaml();
        var previous = LandscapeConfig.yaml(original);
        var defaults = LandscapeConfig.yaml(bundled);
        var root = (MappingNode) yaml.compose(new StringReader(original));
        var currentNodes = sections(root);
        var bundledNodes = sections((MappingNode) yaml.compose(new StringReader(bundled)));
        root.getValue().clear();
        for (var field : values.entrySet()) {
            String key = field.getKey();
            NodeTuple node;
            if (currentNodes.containsKey(key) && Objects.equals(field.getValue(), previous.get(key))) {
                node = currentNodes.get(key);
            } else if (bundledNodes.containsKey(key) && Objects.equals(field.getValue(), defaults.get(key))) {
                node = bundledNodes.get(key);
            } else {
                var replacement = (MappingNode) yaml.represent(Collections.singletonMap(key, field.getValue()));
                node = replacement.getValue().getFirst();
            }
            root.getValue().add(node);
        }
        var writer = new StringWriter();
        yaml.serialize(root, writer);
        String created = original.lines().filter(line -> line.startsWith("# Created by Reapwright: "))
                .findFirst().orElse("# Created by Reapwright: " + version);
        String rendered = created + "\n# Last modified by Reapwright: " + version + "\n" + writer;
        if (!sameValues(rendered, values))
            throw new IOException("Could not preserve Landscaping settings when updating " + LandscapeConfig.FILE);
        return rendered;
    }

    private static Map<String, NodeTuple> sections(MappingNode root) {
        var result = new HashMap<String, NodeTuple>();
        for (var tuple : root.getValue()) {
            if (tuple.getKeyNode() instanceof ScalarNode key)
                result.put(key.getValue(), tuple);
        }
        return result;
    }

    private static String addRootEntry(String yaml, String entry) {
        var root = (MappingNode) new Yaml().compose(new StringReader(yaml));
        if (root.getFlowStyle() == FlowStyle.FLOW) {
            int start = yaml.offsetByCodePoints(0, root.getEndMark().getIndex() - 1);
            String before = yaml.substring(0, start);
            String separator = root.getValue().isEmpty() || before.stripTrailing().endsWith(",") ? "" : ", ";
            return before + separator + entry + yaml.substring(start);
        }
        String newline = yaml.contains("\r\n") ? "\r\n" : "\n";
        var end = END_DOCUMENT.matcher(yaml);
        int insert = end.find() ? end.start() : yaml.length();
        String before = yaml.substring(0, insert);
        return before + (before.endsWith("\n") ? "" : newline) + entry + newline + yaml.substring(insert);
    }

    private static boolean sameValues(String yaml, Map<String, Object> expected) {
        try {
            return LandscapeConfig.yaml(yaml).equals(expected);
        } catch (RuntimeException unusualLayout) {
            return false;
        }
    }
}
