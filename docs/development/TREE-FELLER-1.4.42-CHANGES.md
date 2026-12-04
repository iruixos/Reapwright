# Reapwright 1.4.42-dev — Giant Jungle / Spruce neighbour isolation

- Extend terrain-tolerant 2x2 trunk discovery and competing-root log ownership to **giant Jungle** and **giant Spruce** as well as Dark Oak and Pale Oak.
- Preserve the legacy rooted-column detection for ordinary **1x1 Jungle** and **1x1 Spruce**; a 2x2 root more than two blocks away from the clicked column is not adopted automatically.
- Make the single-tree horizontal and log budgets species-aware (Jungle default: 20 blocks / 768 logs; Spruce default: 12 blocks / 384 logs), avoiding the old 8-block / 160-log scope limit for giant Jungle trees.
- Leave the existing harvesting, leaf selection, orphan cleanup, bonus loot, sapling drops, and configuration schema otherwise unchanged.

## Audit

- **Enhanced 2x2 isolation**: Dark Oak, Pale Oak, giant Jungle, giant Spruce.
- **Existing 1x1 rooted-column isolation**: Oak, Birch, normal Jungle, normal Spruce, Acacia, Cherry, Poplar, Azalea (Oak logs). Not all of these have the same 2x2 terrain-tolerant logic, because they do not have 2x2 trunks.
- **Separate mushroom detector**: giant Red/Brown mushrooms.
- **Not active in Tree Feller**: Mangrove and Nether fungi (listed in inspector but not in the supported-harvest allowlist).

## Testing suggested

- Adjacent giant Jungle trees on uneven ground, with vines and cocoa.
- Giant Jungle touching a normal 1x1 Jungle and giant Spruce touching normal Spruce.
- Two giant Spruce trunks connected through logs or canopy.
- Dense Dark/Pale Oak remains one-tree-per-action with Domino off.

This revision does not add a manual chunk scanning command or modify other loot tables. It has not been tested against a live Paper server.
