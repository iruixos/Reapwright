# Reapwright 1.4.24-dev — mushroom cluster prototype

This is a **limited development revision** based on 1.4.23-dev. It does not implement
all previously discussed connected-tree or biome-specific features.

## Implemented

- A clean-room, bounded three-dimensional huge-mushroom cluster inspector.
- Red and brown mushroom caps may touch or intersect. Matching cap blocks are
  collected once, with connected extra mushroom stems discovered from the caps.
- Scan limits are mushroom-specific rather than hard-coded to a 5-block stem box.
- Both red and brown cap types are validated and harvested if found in one cluster.
- Strict abort on unloaded chunks, bounds/quota overflow, Creaking Hearts,
  sensitive containers, player beehives or adjacent player-built structures.
- Existing single-tree harvesting, vanilla block drops, and supported replanting
  logic are left unchanged.

## Not yet implemented

- Full connected multi-tree harvesting (currently rejects ambiguous connected
  grounded trunks; this must use a multi-tree harvest plan with multiple planting
  sites, protection checks, and deduplication before enabling).
- CoreProtect/WorldGuard integration, protected-region audit/rollback, bee nests.
- Huge mushroom replanting, fungus support, or custom/modded trees.

## New config defaults

```yaml
 tree-feller:
   detection:
     mushrooms:
       max-cap-radius: 12
       max-cap-blocks: 768
       max-stem-blocks: 128
       max-stems: 4
```

## Tests required on a disposable Paper 26.3 world

1. Single red and brown mushrooms, small and wide caps.
2. Two same-colour overlapping caps; mixed red/brown contacting caps.
3. Caps partially in hillsides, and caps near player-built structures.
4. Validate actual stem/cap removal counts, no duplicate drops,
   no unrelated blocks, and scan-bound rejection without partial removal.

**Build status:** Source archive only; Java 25 and Maven unavailable in this environment.
