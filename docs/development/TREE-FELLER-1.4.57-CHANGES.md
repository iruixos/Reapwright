# Reapwright 1.4.57-dev — Restore Nether Nylium even without a planting item

- Fixes the 1.4.56-dev resource-gating bug: the substrate repair previously ran only after a Crimson/Warped Fungus item was available.
- When the original, recorded huge-fungus base is Netherrack and harvesting finishes successfully, restore just that block to the corresponding Crimson or Warped Nylium, even if replanting must subsequently be skipped for lack of a fungus item.
- Preserve the resource requirement for actual fungus planting; no free fungus is generated.
- Do not convert any surrounding terrain, unrelated ground, or substrate changed since inspection.
- If fungus placement fails, remove only the attempted planted fungus and retain correctly restored Nylium.
- Preserve root and tree ownership logic, custom loot, sapling rates and all other harvesting behaviour.

**Testing:** Build and test with Paper 26.3 and Java 25 before production; no full Maven compile or in-game run was performed here.
