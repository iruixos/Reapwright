# Reapwright 1.4.62-dev — Optional free Silk Touch replanting

- New `tree-feller.free-silk-touch-replant: true` default. An eligible Silk Touch axe replants one sapling per verified planting position without consuming a sapling from drops or inventory.
- On 2×2 trees, all four saplings are planted, subject to the existing level-ground and soil checks.
- With the option disabled, resource-backed replanting remains unchanged. This does not modify ordinary leaf drops or give bonus saplings to the player.
- `tree-feller.auto-replant: false` continues to disable planting entirely. Existing free Nether fungus replanting remains unchanged by this toggle.
- No changes to harvesting, species isolation, bee nests, Creaking Hearts, or custom loot tables.

Existing server config files are not automatically rewritten; add the new setting manually to configure it explicitly. Code defaults to enabled if absent.

Validation: source-level checks and YAML parsing performed; no full Java 25/Paper 26.3 runtime test.
