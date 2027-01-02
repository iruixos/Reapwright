# Reapwright

**Reapwright 2.5.1-beta.1** runs on **Paper 26.4.1** with **Java 25**. Harvest and replant mature crops with a hoe. Landscaping, Tree Feller, Mining rewards and Hearthkeeper cooking are optional. [Release notes](RELEASE-NOTES-2.5.1-beta.1.md)

**Security update.** Crop harvesting requires Survival or Creative mode. Reapwright checks the current build permissions before changing crops or trees and checks access to both the cauldron and the campfire when players use a kitchen. Landscaping also checks a delayed reward against the current world, mode, permission and active settings.

This is the **Landscaping beta**. It carries the local 2.4.1-dev.3 pilot forward from main 2.4.3. Fresh installs keep rewards disabled. Existing settings still apply. Beta tracks terrain and manages journals even while rewards are off. Keep a matching backup of the world, player data and plugin folder before changing branches.

## Build and installation

Use JDK 25 and Maven 3.9 or later. From the project root run

```bash
mvn clean verify
```

Stop the server and back up the world and plugin data. Replace the old JAR with `target/reapwright-2.5.1-beta.1.jar`. Keep `reapwright-2.5.1-beta.1.jar.sig` beside it. Keep the existing `plugins/Reapwright/` folder. Start Paper with only one Reapwright JAR installed.

For a release, run this from a clean Git checkout with Python 3.9 or later.

```bash
python3 tools/verify-release.py --build --tag beta-2.5.1-1
```

The command exports the current commit as a source ZIP, runs Maven tests and packaging from that ZIP and verifies the JAR. Both files go into `target/` with SHA-256 checksums printed to the terminal. Omit `--build` to check an existing Maven build, including one made from an extracted ZIP.

The version in `pom.xml` supplies the JAR name, plugin version and config headers. The check compares the proposed tag, branch, packaged resources, Maven metadata and module contents. An existing local tag must point to the checked commit. Tagging and publication are separate steps.

The build targets Paper API `26.4.1.build.88-beta`. WorldEdit 7.4.4, WorldGuard 7.0.20 and CoreProtect 24.1 are compile-time dependencies. All three integrations are optional on the server.

## Landscaping

A Survival player using a main-hand diamond or netherite shovel can uncover extra items by excavating original terrain. Each qualifying block gets one opportunity. The shovel and the block's normal drops and experience follow the server's ordinary break rules. Silk Touch excludes the shovel. Fortune multiplies each eligible entry’s base chance. A success awards the configured quantity from `min` through `max`.

Reapwright records the spent block and the exact rolled items together before delivering a bonus. A find may arrive a few ticks after the dig while this write finishes. Items go to the player or the excavation site according to the delivery settings. Reapwright records the journal entry after delivery. The unresolved award count in `/reapwright landscaping status` can briefly include those handoffs. If an interruption leaves a count after digging has stopped, the stored award is available for administrator review.

Landscaping ships **disabled**. On first startup Reapwright creates `plugins/Reapwright/config-landscaping.yml`. To evaluate a world, change the top-level `enabled` to `true`, set `origin.mode` to `audit`, and run `/reapwright reload`. Audit counts proposed decisions without awarding items or discoveries. Switch to `enforce` and reload to start awarding finds. Local origin tracking begins at installation by default, including while rewards are off.

The console reports whether Landscaping loaded or reloaded, its active settings, and the world names it verified for CoreProtect history. An admin running the reload in game sees the same summary. If the file is invalid, the log identifies the error and shows which settings are still active.

### Where to dig

Each applicable entry rolls independently at the broken block's biome, including underground and underwater. One desert sand block can pay both Archer and Miner sherds. With Fortune III each of those sherds has a 0.20% chance and gives one sherd on a hit. Both can still turn up on the same dig.

| Shovel enchantment | Stock chance multiplier | Chance for a 0.10% sherd entry |
| --- | ---: | ---: |
| No Fortune | 1× | 0.10% |
| Fortune I | 1.333× | 0.1333% |
| Fortune II | 1.667× | 0.1667% |
| Fortune III | 2× | 0.20% |

The final chance caps at 100%. Levels above III use the level III setting. The table below and the odds that follow give base chances before Fortune.

| Terrain | Discoveries in the stock Overworld table |
| --- | --- |
| Desert sand and badlands red sand | Archer and Miner sherds in desert sand, Skull and Prize sherds in badlands red sand. Each design has its own 1 in 1,000 roll. Desert sand can also yield a water bottle and badlands red sand can yield an armadillo scute. |
| Coastal sand and gravel | Nautilus shells, prismarine shards and crystals, and tridents. Coastal sand can yield Explorer and Plenty sherds or a Heart of the Sea. Beach sand adds empty bottles and Nautilus Armor. Warm-ocean sand adds sniffer eggs. |
| River, mountain, and underground gravel | River gravel can yield an Angler sherd or an empty bottle. Windswept gravelly hills can yield a playable goat horn, Deep Dark gravel a Disc Fragment (5), and dripstone cave gravel a Potion of Night Vision. Ocean gravel can yield a Potion of Water Breathing. |
| Grass, dirt, and podzol | Soil still yields wheat seeds, bone, and clay. Plains and meadow grass add banner patterns, savanna grass adds armadillo scutes, and savanna coarse dirt can yield water bottles. Jungle dirt and rooted dirt can yield torchflower seeds. Old-growth taiga podzol can yield the Relic music disc. |
| Swamp and mangrove mud | Pitcher pods and Splash Potions of Weakness. Mud can also yield clay balls. |
| Any enabled stock Overworld terrain | One armor trim template roll per block at 1 in 100,000. The available design follows the biome, with Wayfinder in biomes outside the named groups. |

A beach armor roll succeeds 1 in 12,500 times and picks copper (60%), iron (25%), golden (12%), or diamond (3%). Hearts of the Sea and sniffer eggs each have a 1 in 50,000 chance on their respective terrain. A trident succeeds 1 in 100,000 times. One in five trident finds carries Loyalty III or Impaling IV. With Fortune III the trident chance becomes 1 in 50,000, making an enchanted trident a 1-in-250,000 find. The enchantment roll, armor tier weights and horn call selection use their usual distributions.

Forest or plains dirt and coarse dirt can turn up a **Fisher’s Bundle** (1 in 1,000) with bread, a nautilus shell, three sticks and two string. Coastal gravel can turn up a **Cartographer’s Bundle** (1 in 10,000) with bread, a compass and a filled map. The map marks a real unopened buried-treasure chest with a red X. Reapwright searches loaded chunks within eight chunks on each axis. If it cannot chart a chest there, the roll awards a Fisher’s Bundle. The roll gives the player the actual bundle and its contents, including when it drops on the ground.

Chances in the YAML are percentages. For instance, `0.04` means 1 in 2,500 eligible blocks on average. Exact-name entries in `world-drops` replace that world's entire table. An empty world mapping disables finds there. Nether and End tables start empty. Clay, mycelium, snow layers and snow blocks have trim entries if enabled. Suspicious sand and gravel remain available for vanilla brushing. [Complete loot table and settings](src/main/resources/config-landscaping.yml)

### Upgrading from earlier development builds

The 2.4.0-dev.6 migration adds `origin.legacy-terrain: sample` to `config-landscaping.yml`. An enabled server can begin awarding finds in older terrain after upgrading. For the 2.4.0-dev.5 eligibility rules, set `legacy-terrain: recorded-only` under the existing `origin` section and reload. A fresh installation still starts with Landscaping disabled.

In `config-landscaping.yml`, Reapwright reads `fortune-chance-multipliers`. On upgrade it carries forward the old `fortune-quantity-multipliers` values when the new key is absent and saves a backup before rewriting the file. If both keys exist, the chance settings take precedence. An entry with `fortune-scaled: false` keeps its base chance at every level. Existing Field Journal totals remain a record of the items previously found.

On startup Reapwright upgrades the three stock loot sections together when the old tables, pools and biome groups match the 2.4.0-dev.3 defaults and the world overrides are empty. It saves a sibling backup before writing the new configuration. The module switch, origin mode, verified worlds, and journal settings keep their configured values.

An installation with edited loot sections or named-world overrides keeps its tables. To adopt the new finds there, use the bundled `config-landscaping.yml` as a reference and merge the desired entries and their referenced groups or pools into the server file. Apply edits with `/reapwright reload` and read the active-settings summary. The existing Landscaping database continues to hold terrain history and player discoveries.

### Origin and older worlds

A chunk generated and populated under Landscaping tracking can supply original terrain. Placements by any player, generated or converted material, known previous breaks, and unresolved changes withhold the bonus. A falling sand, red sand or gravel block carries its recorded origin to its landing position. A fall alone awards nothing. An attributable natural block can qualify after landing. Placed, itemized, untracked or ambiguously moved material cannot qualify. Pistons also transfer recorded origins. A cancelled break preserves the opportunity.

**For a server without CoreProtect**, enable Landscaping and use the default `origin.legacy-terrain: sample`. Aim at untouched sand and run `/reapwright landscaping inspect` before digging. On a matching old beach, look for `Origin PRESUMED_NATURAL (terrain sample)` and `Unspent eligible origin: true`. The chunk itself can still show `Coverage UNKNOWN`. Reapwright checks its record for each position. Known placements, previous digs and ambiguous moves take precedence. Terrain tracked from world generation continues to use its recorded origin.

For an old block that has no record, Reapwright checks the two blocks directly beneath it for ground such as soil, stone or sandstone. At least two of the four adjacent columns must also contain the same material family, level with the target or one block lower, with suitable ground underneath. The check uses loaded chunks and consults Reapwright’s records for those supporting blocks. A continuous bed of sand on sandstone can pass. A lone sand block perched on planks fails. Sandstone that Reapwright saw a player place cannot corroborate a deposit. The decision applies to the single block being inspected or excavated.

A terrain match is a **presumption**. A thick player-built beach made before tracking began can look identical to a natural deposit. An isolated natural pocket can also lack enough supporting evidence. Operators who require recorded evidence can select `recorded-only`. Sampling does not grant a second roll for a previously spent position.

If inspection reports a tracking gap, review the area, stand in the target chunk and run `/reapwright landscaping reconcile`. That allows Reapwright to sample unrecorded positions in this chunk. Previously spent and placed blocks keep their records.

**For a server with CoreProtect**, optional background lookups add recorded edits to the local evidence. In a configured verified world, Reapwright waits for any required lookup before accepting a sample. Inspect again once it finishes. A completed empty lookup can permit a local terrain check. A verified history with retained changes can also establish presumed origin for static terrain. Gravity blocks in older chunks use the same local sample available on other servers. [CoreProtect API 13](https://docs.coreprotect.net/api/version/v13/)

| Operator command | Purpose |
| --- | --- |
| `/reapwright landscaping status` | Show tracking, imported coverage, integrations, award and journal recovery counts, and break decisions since startup. |
| `/reapwright landscaping inspect` | Look at a block within 12 blocks to see its origin, coverage and potential eligibility. |
| `/reapwright landscaping reconcile` | Review the current loaded chunk for local sampling after a tracking gap. When available, queue optional CoreProtect history too. From console or for another loaded chunk, append the world name and **chunk** X and Z. |
| `/reapwright landscaping invalidate confirm` | Retire existing positive coverage after an offline edit, rollback or known logging gap. Player discovery records are retained. |

The operator commands require `reapwright.admin` (OP by default). Players receive `reapwright.landscaping` for excavation and `reapwright.landscaping.journal` for crafting and reading by default.

### Landscaper's Field Journal

When Landscaping and journal crafting are enabled, players with the journal permission learn the recipe when they join. Open the green recipe book in your inventory or at a crafting table and search for **journal**. Select **Landscaper's Field Journal** to fill the grid. With the craftable-only filter on, the recipe appears when you have both ingredients. Reloading Reapwright updates recipe availability for online players.

Combine **one ordinary book and one flint** in any crafting grid. Each physical copy belongs to its crafter and shows their discoveries, quantities, first-find details, terrain records and milestones. Players accrue records without carrying a book. A replacement shows the same history. The shared book and lectern view hide undiscovered entries and exact coordinates by default. With `owner-only-exact` set, the owner can right-click the air with the book to read private coordinates.

A dropped journal resists ordinary damage and despawn. If it falls into the void, Reapwright queues the same copy for its owner and returns it when inventory space is available. Normal chest, lectern, death-storage and keep-inventory transfers retain ownership. The protection also recognizes journals inside dropped bundles and portable containers. Book cloning, renaming and automated crafting of a player's journal are blocked.

The configuration and the SQLite records in `plugins/Reapwright/landscaping/` belong together. Back them up with the world and player data while the server is stopped. A rejected reload keeps the last valid settings. An unclean shutdown or an observed gap in tracking suspends prior positive coverage. If a crash interrupts delivery of a find or journal, the status command shows unresolved transactions for administrator review. Restoring the matching backup preserves consistent world, discovery and inventory records. Main leaves the pilot files untouched. Store journals safely before returning to main because they have no special protection there.

### Testing the pilot

Use a disposable world for the [Paper test probes](tools/landscaping/README.md). The probes change test data and shut down the server. The supervised Survival shovel trial and balance review remain open.

## Crop harvesting

Hold a diamond or netherite hoe in your main hand and right-click fully grown wheat, carrots, potatoes, beetroot or nether wart. Both hoes work with Fortune and Mending. Each harvest pays for replanting from plain drops first, then from ordinary storage slots if enabled. Named and customized seeds or saplings are preserved. Previously denied follow-up clicks stay silent. An immature crop or a failed harvest check can display a reason above your hotbar.

Configure the tools, crops, effects, Fortune bonus and harvest area in `config.yml`. The default area is one block and can be increased up to 9×9. Odd widths center on the clicked crop. Even widths choose the best connected square. Poisonous potatoes can optionally be composted by hand or hopper, or used in a brewing stand. The composter stops accepting deposits at level seven while the contents ripen. Tree Feller settings live in `config-treefeller.yml`, and mining reward tables live in `config-mining.yml`.

On servers with LWC, Reapwright checks the lock at each crop directly. Mark & Mantle still protects guild and bounty sites. WorldGuard region rules, registered WayBridge and Nexora blocks, CoreProtect auditing and other plugins' harvest cancellations also apply.

## Hearthkeeper cooking

Set `enabled: true` in `plugins/Reapwright/config-hearthkeeper.yml` and run `/reapwright reload`. Hearthkeeper is **off by default**. Players with `reapwright.hearthkeeper` (granted by default) can cook and serve from a shared pot using a vanilla Java client.

1. Put a cauldron directly on a campfire or soul campfire, light the fire, and fill the cauldron with water. Any water level works.
2. Use `/reapwright recipes` to see the configured ingredients. Right-click the cauldron with a plain ingredient in your main hand to add one. The pot accepts ingredients in any order, one item per click. A complete recipe starts simmering automatically.
3. Right-click with an empty main hand to inspect the pot. While preparing ingredients, sneak and right-click with an empty main hand to take them back. On an empty pot, that gesture shows the recipes.
4. Once ready, right-click with an empty bowl in your main hand to draw one serving. Anyone with access can serve a bowl, including after the cook logs off. The final serving empties the cauldron. Refill it for the next batch. A full inventory drops any overflow at the player's feet.

| Recipe | Ingredients per batch | Cook time | Servings |
| --- | --- | ---: | ---: |
| Harvest Stew | 2 carrots, 3 potatoes, 3 beetroot | 40 seconds | 4 |
| Mushroom Hotpot | 2 brown mushrooms, 2 red mushrooms, 3 potatoes | 35 seconds | 3 |
| Fisherman's Chowder | 3 raw cod, 2 potatoes, 2 carrots | 50 seconds | 4 |

Each meal uses its configured vanilla soup or stew item, with its usual hunger, saturation and bowl return. Ingredients may come from any farm or inventory. Named and other modified ingredients and bowls stay in your hand.

Cooking time advances in loaded chunks while the fire is lit and the module is enabled. Partial ingredients, simmering batches and remaining servings are saved with the campfire. A recipe edit applies to future batches. Players can reclaim an unfinished mix if a recipe changes. Breaking the cauldron or its campfire discards the pot's contents. An occupied pot reserves its water while Hearthkeeper is enabled.

Configure each recipe's name, ingredient quantities, cook time, servings and vanilla bowl item in `config-hearthkeeper.yml`. Use `MUSHROOM_STEW`, `BEETROOT_SOUP` or `RABBIT_STEW` as the bowl item. Each ingredient quantity is 1–64, with at most 256 total ingredients per batch. Cook time is 1–86,400 seconds and servings are 1–64. A complete recipe cannot be a subset of another recipe. A rejected reload keeps the previous Hearthkeeper settings. Existing protection-plugin interaction denials are honored. With WorldGuard installed, the region's build/use policy applies to the cauldron.

## Tree Feller

Tree Feller is **disabled by default**. To enable on a test server, set `tree-feller.enabled: true` in `config-treefeller.yml` and run `/reapwright reload` or restart. Permission: `reapwright.treefeller` (default granted).

It supports the seven axe types (Wooden, Stone, Copper, Iron, Golden, Diamond and Netherite), natural Overworld trees, huge mushrooms and Nether fungi, and the previously established foliage and attachment handling. Includes optional Domino mode and auto-replanting subject to terrain/planting checks.

- **Player-made attachments:** When Tree Feller warns about nearby construction, break the same block again within 15 seconds (the default window) to let Paper break it normally. Automatic felling is skipped for that attempt.
- **Axe wear:** one Unbreaking roll per successfully removed log/stem. When a planned harvest would break the axe, the clickable **Break Axe Anyway** confirmation allows deliberate partial harvesting; a partial harvest grants no complete-tree bonus loot or replanting.
- **Bonus loot:** independent per-entry rolls once per completely felled tree, only for eligible Diamond or Netherite axes. Fortune increases the *amount* of successful bonus drops by 25% per level by default, not their probability. All existing species-specific loot tables are retained.
- **Saplings:** configurable leaf drop rates (including 1.0% Mangrove), separate from mature hanging propagule drops. Silk Touch axes can place eligible replacement saplings for free when enabled (default `true`). Nether fungi have their separate free replanting behavior.
- **Special blocks:** Silk Touch Bee Nests/Beehives preserve resident bees and honey level; non-Silk Touch harvesting releases bees with honeycomb drops. Associated nearby bees are angered. Creaking Hearts use Silk Touch/Fortune-aware handling. Cocoa, Shelf Mushrooms and Mangrove Propagules use growth-state-aware drops.
- **Chat:** white brackets / light-green `Reapwright` prefix, concise durability messages, and a configurable 10-second per-player repeat-warning cooldown. Technical diagnostics are off by default.

## WorldGuard and CoreProtect

WayBridge and Nexora can protect registered sign supports and portal blocks from automatic tree harvesting. Use compatible integration APIs when running the plugins together.

Tree Feller integration remains **experimental**. On a disposable Paper build 88 server, WorldGuard 7.0.22 stopped a queued harvest when a region began protecting the top log. CoreProtect 25.0 (local build, API 13) rolled back an allowed harvest, restoring five logs and 66 leaves in place of the sapling. Test region boundaries, logging and rollback with your own settings before enabling it in a player world.

```yaml
tree-feller:
  integrations:
    worldguard: false
    coreprotect: false
```

If WorldGuard or CoreProtect is installed and its relevant opt-in remains `false`, Tree Feller **refuses automatic harvesting** rather than bypassing protection or logging. To test the integrations with an installed plugin, set the matching toggle to `true` **after backing up your world**, then reload Reapwright. If neither is installed, no opt-in is necessary. These toggles control Tree Feller. Crop harvesting independently checks WorldGuard and records accepted crop changes in CoreProtect when available. Each crop also emits a cancellable PlayerHarvestBlockEvent. Unavailable chunks are skipped.

Do **not** enable Tree Feller in a protected player world with these integrations unverified.

## Known limitations

- No atomic or best-effort rollback for an unexpected failure mid-harvest; an incomplete tree may remain.
- Intentional axe-break acknowledgement can produce an incomplete tree by design.
- CoreProtect rollback was checked on a simple oak. Verify special blocks, inventories and your own region rules separately.
- Detection uses conservative heuristics for adjacent trees, player attachments and unusual growth forms; no perfect ownership guarantee is implied.

## Commands and permissions

`/reapwright reload` reloads configuration (`reapwright.admin`, default OP). `reapwright.use` permits normal crop harvesting; `reapwright.treefeller` permits Tree Feller when globally enabled. Consult `src/main/resources/config-treefeller.yml` for Tree Feller defaults and `src/main/resources/config.yml` for crop and poisonous-potato settings.

Older development change notes are under [`docs/development/`](docs/development/). The earlier release candidate is summarized in [`RELEASE-NOTES-2.0.0-RC1.md`](RELEASE-NOTES-2.0.0-RC1.md).


## Experimental Mining module

Mining is disabled by default. To opt in, set `enabled: true` in `plugins/Reapwright/config-mining.yml` and run `/reapwright reload`. Existing installs keep their saved settings. Permission `reapwright.mining` (default granted) is checked for each player. Set `bonus-loot.enabled: false` to turn off rewards while leaving the module enabled.

- Eligible diamond and netherite pickaxes earn bonuses only when they lack Silk Touch. A qualifying final hit can still earn a reward when the pickaxe breaks.
- Independent per-block, per-item percentage rolls with `chance`, `min`, `max`, and configurable successful-quantity Fortune scaling. Set `fortune-quantity-multipliers` in `config-mining.yml` to tune each tier. Defaults are I ×1.333, II ×1.667, and III ×2.0. Configs with only the old `fortune-quantity-bonus-per-level` setting keep their linear scaling.
- Worlds use `drops.overworld`, `drops.nether`, or `drops.end` by environment. Netherrack and End Stone have empty bonus tables until a reward is configured.
- Use `ore-drops.overworld` for ordinary and deepslate ores and `ore-drops.nether` for Nether Gold Ore, Nether Quartz Ore and Ancient Debris. Ancient Debris bonuses are suspended, including entries in existing configs, during this development rollout. The other bundled ores use a 5% bonus chance per block. Ore bonuses require the block to be listed under `enabled-blocks`.
- Use `world-drops` with an exact world name to replace both environment tables for that world. The replacement can contain stone and ore entries. Use an empty mapping to disable bonus loot in that world. Custom environments require a named table.
- All tables share the `enabled-blocks` list of allowed blocks. Each reward uses inline `{chance: ..., min: ..., max: ...}` settings.

### Player-placed block detection

`origin-tracking.mode` defaults to `audit`. In this mode every otherwise eligible block keeps its existing bonus chances. Reapwright counts the candidate blocks by origin and by mining method. To apply the decisions, set `mode: enforce` under `origin-tracking` in `config-mining.yml` and run `/reapwright reload`. The Mining module and bonus loot must also be enabled for any bonus roll.

| Origin shown by Reapwright | What Reapwright observed | Bonus in enforce mode |
| --- | --- | --- |
| `natural` | A block in a chunk generated under tracking, or a piston move that preserved this origin | Eligible |
| `presumed-natural` | A completed CoreProtect lookup for older terrain with trusted day-one coverage and no evidence of a change at this block | Eligible |
| `placed` | A placement by any player, including someone other than the miner | Withheld |
| `formed` | A formation observed by Paper, such as a stone or basalt generator | Withheld |
| `disturbed` | A previously broken, replaced or edited block, or evidence of another historical change | Withheld |
| `unknown` | Pending, unavailable or ambiguous history, including some historical piston moves or rollbacks | Withheld |

Use `/reapwright mining inspect` while looking at a supported block within 12 blocks to see its origin and proposed decision. Use `/reapwright mining status` from the console or in game for the active mode, history provider, read queue, manual and Veinminer counts, and the number of bonus opportunities withheld since startup. Both commands use `reapwright.admin`. Counts apply to qualifying breaks before the random roll. An eligible roll can still pay nothing.

New placements, physical generator output and confirmed removals are stored with the affected chunks and survive restarts. Tracking continues when Mining rewards are disabled. A piston moving a known block carries its origin, including across chunk borders. Standard WorldEdit edit sessions mark changed mining materials as disturbed. Offline region edits and third-party writers that bypass these events and CoreProtect can leave no evidence.

For chunks that predate this release, Reapwright can consult CoreProtect through its public API. Reapwright reads nearby history in the background and checks the broken block's coordinates and material. The first break can arrive before the lookup finishes. Completely empty responses, conflicting edits and unresolved piston destinations get ordinary drops and XP in enforce mode. The same rule applies without CoreProtect in older chunks. Reapwright does not issue delayed bonuses.

Leave `trust-day-one-history: true` only if the relevant worlds have continuous, retained CoreProtect block logging from creation. Set it to `false` for partial or purged histories. Recorded placements are still recognized, and older blocks without affirmative evidence receive ordinary drops. `max-history-rows` bounds each read. Busy areas are retried in smaller sections. Reapwright uses no direct SQL and requires no database migration, credentials or client mod.

**Veinminer (Paper):** Reapwright automatically hooks Veinminer 2.14.0's per-block drop event when its Paper plugin is installed. The first block uses Paper's normal drop event. The same event routing applies to stone and ore. Each additional block is checked for origin independently and, when eligible, gets its own rolls, using the starting pickaxe's Fortune and Veinminer's configured drop location. The Veinmine enchantment add-on still controls which tools can start a vein. Add the desired rock types to Veinminer's block settings as well as Reapwright's `enabled-blocks` list. Extra-block bonuses require an identifiable starting break within the previous five minutes of server ticks.

**Integration note:** Mining compatibility with WorldGuard is untested. Use at your own risk. Reapwright follows the normal drop event for manual mining and Veinminer's successful drop event for extra blocks. Bonuses are not part of CoreProtect's block rollback and do not currently inherit all custom region/economy plugin reward policies.

## Module configuration files and migration

Reapwright separates module settings into five files under `plugins/Reapwright/`:

| File | Purpose |
| --- | --- |
| `config.yml` | Crop harvesting and poisonous-potato composting/brewing |
| `config-treefeller.yml` | All Tree Feller settings, detection limits, sapling rates, bonus loot, integration safeguards and debug controls |
| `config-landscaping.yml` | Shovels, terrain, loot tables, origin coverage, journal settings and milestones |
| `config-hearthkeeper.yml` | Cooking enable switch, recipe ingredients, cook times, servings and bowl items |
| `config-mining.yml` | Mining enable switch, player-placed block detection, pickaxe eligibility, Fortune quantity multiplier, allowed block types and separate stone and ore bonus tables |

At startup or reload, Reapwright moves a legacy `tree-feller:` section out of `config.yml` and into `config-treefeller.yml`. It saves the original main config as `config.yml.before-treefeller-migration.bak` before removing the section. Existing values in the dedicated Tree Feller file take precedence. If the dedicated file is missing, Reapwright also recognizes `reapwright-module-treefeller.yml` and leaves that file in place.

Reapwright writes missing Tree Feller settings using the bundled defaults. It preserves existing settings and treats explicitly configured sapling-rate and bonus-loot tables, including empty tables, as complete. A file that is already up to date is left as-is. A failed initial migration leaves Tree Feller disabled. A failed reload keeps the last working Tree Feller settings.

On upgrade, Reapwright adds a missing `origin-tracking` section in audit mode and retains existing custom drop tables and module settings. Mining can still migrate from `reapwright-module-mining.yml` or `mining-drops.yml` when its dedicated config is missing. The original files are kept.

Legacy flat mining tables still load. Basalt, Blackstone, and Netherrack entries are routed to the Nether, End Stone to the End, and the other supported rocks to the Overworld. To use the bundled defaults on an existing install, copy the bundled `config-mining.yml` to `plugins/Reapwright/`.

Each configuration starts with the Reapwright version that created it and the version that last wrote it. Older files without a recorded creation version show `unknown (legacy file)`. The modification version tracks plugin writes, including metadata added to an old file. Manual edits do not update it.

`/reapwright reload` reloads all five configuration files. A failed load reports the affected files and retains the last working settings for those modules. Other valid modules can still reload. A successful Tree Feller reload cancels pending harvest plans. Restart after replacing the plugin JAR.
