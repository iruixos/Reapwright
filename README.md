<p align="center">
  <img src="assets/icon2.png" alt="Reapwright icon" width="180" height="180" />
</p>

<h1 align="center">Reapwright</h1>

<p align="center">
  <strong>Harvest and replant crops with one right-click.</strong>
</p>

<p align="center">
  <a href="https://iruixos.com/#plugins/reapwright"><img src="https://flat.badgen.net/badge/website/iruixos.com/00a884" alt="Visit Reapwright on iruixos.com" /></a>
  <a href="https://github.com/iruixos/Reapwright/releases/latest"><img src="https://flat.badgen.net/github/release/iruixos/Reapwright/latest?color=00a884&amp;label=release" alt="Latest Reapwright release" /></a>
  <a href="LICENSE"><img src="https://flat.badgen.net/github/license/iruixos/Reapwright?color=f07832" alt="MIT license" /></a>
  <a href="https://github.com/iruixos/Reapwright/releases"><img src="https://flat.badgen.net/github/assets-dl/iruixos/Reapwright/total?color=00a884&amp;label=downloads" alt="GitHub release asset downloads" /></a>
</p>

<p align="center">
  <img src="assets/reapwright-header.png" alt="Reapwright farm with ripe wheat, newly planted rows, stacked logs, a mine and a Hearthkeeper pot simmering over a campfire." width="100%" />
</p>

Use a diamond or netherite hoe to harvest one ripe crop or a patch up to 9×9. Reapwright replants from the drops or your inventory. [Tree Feller](#tree-feller), [Mining rewards](#experimental-mining-module) and [Hearthkeeper cooking](#hearthkeeper-cooking) are optional.

**Reapwright 2.4.5** runs on **Paper 26.4.1** (tested on build 88) with **Java 25**. Players can join with a vanilla **Minecraft Java Edition 26.4.1** client.

[Published downloads](https://github.com/iruixos/Reapwright/releases) · [Install](#build-and-installation) · [Release notes](RELEASE-NOTES-2.4.5.md)

**Security update.** Crop harvesting requires Survival or Creative mode. Reapwright checks the current build permissions before changing crops or trees and checks access to both the cauldron and the campfire when players use a kitchen.

This is the main branch. Landscaping is available separately on `beta`. Main leaves existing Landscaping settings, journals and history files untouched. Keep a matching backup of the world, player data and plugin folder before changing branches.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Build and installation

This release includes a detached Ed25519 signature. For a manual install, keep `reapwright-2.4.5.jar.sig` beside `reapwright-2.4.5.jar` in `plugins/` for VanillaPlusSuite’s verified plugin list. [iruixos Courier](https://github.com/iruixos/Courier) verifies and retains the signature when it stages an update.

Use JDK 25 and Maven 3.9 or later. From the project root run

```bash
mvn clean verify
```

Stop the server and back up the world and plugin data. Replace the old JAR with `target/reapwright-2.4.5.jar`. Keep the existing `plugins/Reapwright/` folder. Start Paper with only one Reapwright JAR installed.

For a release, run this from a clean Git checkout with Python 3.9 or later.

```bash
python3 tools/verify-release.py --build --tag release-2.4.5
```

The command exports the current commit as a source ZIP, runs Maven tests and packaging from that ZIP and verifies the JAR. Both files go into `target/` with SHA-256 checksums printed to the terminal. Omit `--build` to check an existing Maven build, including one made from an extracted ZIP.

The version in `pom.xml` supplies the JAR name, plugin version and config headers. The check compares the proposed tag, branch, packaged resources, Maven metadata and module contents. An existing local tag must point to the checked commit. Tagging and publication are separate steps.

The build targets Paper API `26.4.1.build.88-beta`. WorldEdit 7.4.4, WorldGuard 7.0.20 and CoreProtect 24.1 are compile-time dependencies. All three integrations are optional on the server.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Crop harvesting

Hold a diamond or netherite hoe in your main hand and right-click fully grown wheat, carrots, potatoes, beetroot or nether wart. Both hoes work with Fortune and Mending. Each harvest pays for replanting from plain drops first, then from ordinary storage slots if enabled. Named and customized seeds or saplings are preserved. Previously denied follow-up clicks stay silent. An immature crop or a failed harvest check can display a reason above your hotbar.

Configure the tools, crops, effects, Fortune bonus and harvest area in `config.yml`. The default area is one block and can be increased up to 9×9. Odd widths center on the clicked crop. Even widths choose the best connected square. Poisonous potatoes can optionally be composted by hand or hopper, or used in a brewing stand. The composter stops accepting deposits at level seven while the contents ripen. Tree Feller settings live in `config-treefeller.yml`, and mining reward tables live in `config-mining.yml`.

On servers with LWC, Reapwright checks the lock at each crop directly. Mark & Mantle still protects guild and bounty sites. WorldGuard region rules, registered WayBridge and Nexora blocks, CoreProtect auditing and other plugins' harvest cancellations also apply.

<img src="assets/section-divider.svg" alt="" width="100%" />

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

<img src="assets/section-divider.svg" alt="" width="100%" />

## Tree Feller

Tree Feller is **disabled by default**. To enable on a test server, set `tree-feller.enabled: true` in `config-treefeller.yml` and run `/reapwright reload` or restart. Permission: `reapwright.treefeller` (default granted).

It supports the seven axe types (Wooden, Stone, Copper, Iron, Golden, Diamond and Netherite), natural Overworld trees, huge mushrooms and Nether fungi, and the previously established foliage and attachment handling. Includes optional Domino mode and auto-replanting subject to terrain/planting checks.

- **Player-made attachments:** When Tree Feller warns about nearby construction, break the same block again within 15 seconds (the default window) to let Paper break it normally. Automatic felling is skipped for that attempt.
- **Axe wear:** one Unbreaking roll per successfully removed log/stem. When a planned harvest would break the axe, the clickable **Break Axe Anyway** confirmation allows deliberate partial harvesting; a partial harvest grants no complete-tree bonus loot or replanting.
- **Bonus loot:** independent per-entry rolls once per completely felled tree, only for eligible Diamond or Netherite axes. Fortune increases the *amount* of successful bonus drops by 25% per level by default, not their probability. All existing species-specific loot tables are retained.
- **Saplings:** configurable leaf drop rates (including 1.0% Mangrove), separate from mature hanging propagule drops. Silk Touch axes can place eligible replacement saplings for free when enabled (default `true`). Nether fungi have their separate free replanting behavior.
- **Special blocks:** Silk Touch Bee Nests/Beehives preserve resident bees and honey level; non-Silk Touch harvesting releases bees with honeycomb drops. Associated nearby bees are angered. Creaking Hearts use Silk Touch/Fortune-aware handling. Cocoa, Shelf Mushrooms and Mangrove Propagules use growth-state-aware drops.
- **Chat:** white brackets / light-green `Reapwright` prefix, concise durability messages, and a configurable 10-second per-player repeat-warning cooldown. Technical diagnostics are off by default.

<img src="assets/section-divider.svg" alt="" width="100%" />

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

<img src="assets/section-divider.svg" alt="" width="100%" />

## Known limitations

- No atomic or best-effort rollback for an unexpected failure mid-harvest; an incomplete tree may remain.
- Intentional axe-break acknowledgement can produce an incomplete tree by design.
- CoreProtect rollback was checked on a simple oak. Verify special blocks, inventories and your own region rules separately.
- Detection uses conservative heuristics for adjacent trees, player attachments and unusual growth forms; no perfect ownership guarantee is implied.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Commands and permissions

`/reapwright reload` reloads configuration (`reapwright.admin`, default OP). `reapwright.use` permits normal crop harvesting; `reapwright.treefeller` permits Tree Feller when globally enabled. Consult `src/main/resources/config-treefeller.yml` for Tree Feller defaults and `src/main/resources/config.yml` for crop and poisonous-potato settings.

Older development change notes are under [`docs/development/`](docs/development/). The earlier release candidate is summarized in [`RELEASE-NOTES-2.0.0-RC1.md`](RELEASE-NOTES-2.0.0-RC1.md).


<img src="assets/section-divider.svg" alt="" width="100%" />

## Experimental Mining module

Mining is disabled by default. To opt in, set `enabled: true` in `plugins/Reapwright/config-mining.yml` and run `/reapwright reload`. Existing installs keep their saved settings. Permission `reapwright.mining` (default granted) is checked for each player. Set `bonus-loot.enabled: false` to turn off rewards while leaving the module enabled.

- Eligible diamond and netherite pickaxes earn bonuses only when they lack Silk Touch. A qualifying final hit can still earn a reward when the pickaxe breaks.
- Independent per-block, per-item percentage rolls with `chance`, `min`, `max`, and configurable successful-quantity Fortune scaling. Set `fortune-quantity-multipliers` in `config-mining.yml` to tune each tier. Defaults are I ×1.333, II ×1.667, and III ×2.0. Configs with only the old `fortune-quantity-bonus-per-level` setting keep their linear scaling.
- Worlds use `drops.overworld`, `drops.nether`, or `drops.end` by environment. Netherrack and End Stone have empty bonus tables until a reward is configured.
- Use `ore-drops.overworld` for ordinary and deepslate ores and `ore-drops.nether` for Nether Gold Ore, Nether Quartz Ore and Ancient Debris. Ancient Debris bonuses are suspended, including entries in existing configs, during this development rollout. The other bundled ores use a 5% bonus chance per block. Ore bonuses require the block to be listed under `enabled-blocks`.
- Use `world-drops` with an exact world name to replace both environment tables for that world. The replacement can contain stone and ore entries. Use an empty mapping to disable bonus loot in that world. Custom environments require a named table.
- All tables share the `enabled-blocks` list of allowed blocks. Each reward uses inline `{chance: ..., min: ..., max: ...}` settings.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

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

<img src="assets/section-divider.svg" alt="" width="100%" />

## Module configuration files and migration

Reapwright separates module settings into four files under `plugins/Reapwright/`:

| File | Purpose |
| --- | --- |
| `config.yml` | Crop harvesting and poisonous-potato composting/brewing |
| `config-treefeller.yml` | All Tree Feller settings, detection limits, sapling rates, bonus loot, integration safeguards and debug controls |
| `config-hearthkeeper.yml` | Cooking enable switch, recipe ingredients, cook times, servings and bowl items |
| `config-mining.yml` | Mining enable switch, player-placed block detection, pickaxe eligibility, Fortune quantity multiplier, allowed block types and separate stone and ore bonus tables |

At startup or reload, Reapwright moves a legacy `tree-feller:` section out of `config.yml` and into `config-treefeller.yml`. It saves the original main config as `config.yml.before-treefeller-migration.bak` before removing the section. Existing values in the dedicated Tree Feller file take precedence. If the dedicated file is missing, Reapwright also recognizes `reapwright-module-treefeller.yml` and leaves that file in place.

Reapwright writes missing Tree Feller settings using the bundled defaults. It preserves existing settings and treats explicitly configured sapling-rate and bonus-loot tables, including empty tables, as complete. A file that is already up to date is left as-is. A failed initial migration leaves Tree Feller disabled. A failed reload keeps the last working Tree Feller settings.

On upgrade, Reapwright adds a missing `origin-tracking` section in audit mode and retains existing custom drop tables and module settings. Mining can still migrate from `reapwright-module-mining.yml` or `mining-drops.yml` when its dedicated config is missing. The original files are kept.

Legacy flat mining tables still load. Basalt, Blackstone, and Netherrack entries are routed to the Nether, End Stone to the End, and the other supported rocks to the Overworld. To use the bundled defaults on an existing install, copy the bundled `config-mining.yml` to `plugins/Reapwright/`.

Each configuration starts with the Reapwright version that created it and the version that last wrote it. Older files without a recorded creation version show `unknown (legacy file)`. The modification version tracks plugin writes, including metadata added to an old file. Manual edits do not update it.

`/reapwright reload` reloads all four configuration files. A failed load reports the affected files and retains the last working settings for those modules. Other valid modules can still reload. A successful Tree Feller reload cancels pending harvest plans. Restart after replacing the plugin JAR.
