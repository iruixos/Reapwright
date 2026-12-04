# Reapwright 1.4.46-dev — Mangrove and Nether huge fungi (experimental)

- Added bounded single-tree planning for MANGROVE_LOG, CRIMSON_STEM and WARPED_STEM.
- Mangrove foliage, roots, hanging propagules and vines included. Muddy roots become mud; waterlogged roots restore water.
- Huge Nether fungi: wart blocks, shroomlights and weeping vines included in explicitly selected canopies.
- Protects independent nearby trunks by nearest-root ownership comparisons; does not enable Domino for exotic trees.
- Attempts one propagule or appropriate fungus replant where soil is safe, using harvested planting items/inventory fallback.
- Existing bonus rewards and Mangrove leaf-drop rates remain unchanged.

## Limitations

- Trigger harvesting using logs/stems, not Mangrove roots.
- Replanting is best-effort, particularly on raised/waterlogged Mangrove roots or Nether fungi generated on netherrack.
- Root and canopy ownership in dense/overlapping forests remains experimental; test in a disposable world first.
- No full Paper runtime or Java 25 Maven build was completed.
