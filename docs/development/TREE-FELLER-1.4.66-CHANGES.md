# Reapwright 1.4.66-dev — All Axe Types

- Tree Feller now accepts all seven vanilla axe materials: Wooden, Stone, Copper, Iron, Golden, Diamond and Netherite.
- The existing planned-wear Unbreaking pre-roll and last-durability-point protection apply to every axe tier; a tool without sufficient durability cannot automatically fell the tree.
- **Bonus loot eligibility is unchanged:** Diamond Axe with Fortune III, or any Netherite Axe, subject to existing `tree-feller.bonus-loot.eligible-tools` configuration. Other axes receive ordinary tree drops only.
- No changes to tree detection, sapling drops, free Silk Touch replanting, WorldGuard/CoreProtect hooks, or configured bonus loot tables.

## Validation

Source inspection confirms the harvest eligibility gate is independent from the bonus-loot gate. Source and configuration files parsed; full Java 25 Maven compilation and live server testing have not been performed in this environment.
