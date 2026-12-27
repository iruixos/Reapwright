# Reapwright 2.0.0-RC1

First release candidate of the expanded near-vanilla harvesting plugin.

## Highlights
- Optional Tree Feller with support for all vanilla axe tiers, Overworld natural trees, huge mushrooms, Nether fungi, and safe replanting heuristics.
- Bee Nest/Behive honey-and-bee preservation with Silk Touch, enchantment-aware Creaking Hearts, and growth-state-aware natural decorations.
- Diamond and Netherite axe bonus loot with configurable Fortune quantity scaling; custom species loot and sapling rates retained.
- Durability/Unbreaking safeguards and explicit clickable consent to break an axe for a partial harvest.
- Consistent chat prefix, concise warnings, 10-second repeat-message cooldown by default.
- **New RC safeguard:** WorldGuard and CoreProtect Tree Feller integrations require explicit opt-in if installed; harvesting refuses to run if either installed integration is not enabled.

## Important limitations
- Partial failure rollback is not implemented.
- WorldGuard and CoreProtect integrations remain experimental and unverified in live server tests.
- The release requires a clean JDK 25 Maven build and Paper 26.3 runtime smoke test before publication.

## Upgrade notes
- Version updated to `2.0.0-RC1` in Maven and `plugin.yml`.
- Existing custom configuration settings and bonus loot tables were retained. New config defaults `tree-feller.integrations.worldguard: false` and `coreprotect: false`.
- Existing server `config.yml` files may not automatically receive newly added commented keys. To opt in, add `tree-feller.integrations` manually, or generate a fresh configuration and transfer customized values.
- Remove old plugin JARs before installation; restart, and keep a world backup.
