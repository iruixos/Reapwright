# Reapwright 1.4.67-dev — Bonus loot eligibility and Fortune scaling

- All Diamond and Netherite axes qualify for the existing species-based bonus loot rolls, regardless of Fortune level. Other axe types can fell trees but do not receive bonus loot.
- Fortune increases reward **quantity only when the configured independent per-entry chance succeeds**. Defaults: Fortune 0 = 1.00×, I = 1.25×, II = 1.50×, III = 1.75×. Fractional items use probabilistic rounding to avoid bias.
- New `tree-feller.bonus-loot.fortune-quantity-bonus-per-level` (default `0.25`, permitted 0.0–1.0). `eligible-tools.diamond` replaces the old `diamond-fortune-3` key; existing configs that only define the old key retain its boolean toggle value, **without** requiring Fortune III.
- All existing per-species item tables and chance/min/max values are unmodified. Rolls remain independent and once per successfully harvested tree.
- No changes to detectors, regular saplings, hive behavior, tool wear, WorldGuard or CoreProtect integrations.
- Compile with Java 25 / Paper 26.3. Maven compilation and runtime tests not performed in this environment.
