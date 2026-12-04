# Reapwright 1.4.64-dev — State-aware attachments

- Before cancelling the initiating break, capture full block-data strings for selected Cocoa Pods, Shelf Mushrooms, and Mangrove Propagules. Recheck them at the scheduled harvest tick, alongside existing block/material and protection checks; cancel before mutations if any growth stage, facing, hanging flag, or waterlogging changed.
- Cocoa drops: 1 Cocoa Bean at ages 0–1, 3 at age 2. Fortune has no effect.
- Shelf Mushroom drops: 1 at age 0, 2 at age 1.
- Hanging Mangrove Propagules: ages 0–3 drop none, age 4 drops one; non-hanging propagules drop one. This is separate from the configured 1.0% Mangrove leaf-based bonus sapling roll.
- Waterlogged Mangrove Propagules restore their water block on harvesting, including a CoreProtect placement record.
- All other attachment drops and harvest planning, protected-area checks, CoreProtect attribution, bonus loot and replanting behavior remain unchanged.

## Validation

Archive, XML and YAML validation performed; Java 25/Paper 26.3 Maven compile and live tests not performed in this environment. Suggested tests: each Cocoa age; both Shelf Mushroom ages; hanging Propagule ages 0–4 and planted/non-hanging; waterlogged propagule; recheck after changing state between plan and scheduled execution; WorldGuard boundary; CoreProtect rollback.
