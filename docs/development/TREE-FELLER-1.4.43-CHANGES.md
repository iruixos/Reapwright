# Reapwright 1.4.43-dev — Customized loot defaults

- Updated fresh-install `config.yml` to the user-supplied sapling percentages: 5.0% for every listed species, including Jungle and Mangrove.
- Replaced species-specific bonus loot defaults with the user-supplied entries, chances and inclusive quantities, with widened, consistent inline YAML alignment.
- No changes to sapling drop calculations, bonus reward selection, tree detection, or harvesting in this revision.
- Verified `TreeSaplingDrops.adjust` removes matching vanilla saplings from calculated leaf drops before applying the configured roll, preserving other vanilla leaf drops; this applies to Tree Feller-harvested leaves only.
- Missing sapling-rate entries retain vanilla drops. Mangrove uses an extra propagule roll since vanilla leaves don't drop them.
- Existing `config.yml` files are not overwritten by a plugin update; copy values manually or regenerate as needed.
