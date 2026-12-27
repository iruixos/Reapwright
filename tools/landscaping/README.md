# Landscaping checks for Paper 26.4.1 build 88 beta

Run `mvn clean verify` in the project root using JDK 25. The suite includes tests for persisted block origins, restart and coverage gaps, mixed falling blocks and pistons, historical imports, drop math, duplicate awards and journal records. The timed test interleaves 4,096 excavations across 16 owners and reports local database times for tracking alone and tracking with profile commits.

The files in this directory build a **disposable test plugin**. The probe temporarily changes the Landscaping configuration to deterministic loot, generates test terrain, drives two simulated Survival players through Paper's native gameplay code, and shuts down the server when it finishes. Use a fresh test world and data directory.

Dev.8's payout checks wait for the ledger to finish the inventory handoff before comparing inventory and journal totals. The legacy falling-sand fixture waits for Paper to start ticking entities in the chunk before releasing the sand.

1. Build Reapwright. Compile the Java sources in this directory with Java 25 against the Mojang-mapped Paper build 88 server, its runtime libraries and the WorldGuard and WorldEdit API JARs.
2. Package the classes and this directory's `plugin.yml` in a separate JAR. Add `paperweight-mappings-namespace: mojang` to its manifest. Install it alongside Reapwright on the disposable server.
3. Install compatible companion plugins to exercise their checks. The CoreProtect test uses the local CoreProtect 25.0 JAR reporting API 13 and waits for a recorded placement in the disposable world. The WorldGuard test uses a region with block breaking denied. With a compatible WorldEdit adapter the probe performs a real edit. For event-only verification use the JVM property `-Dreapwright.probe.worldedit-contract=true` to exercise the real event bus with an in-memory test extent.
4. To check the mixed-vein event contract, compile `veinminer/VeinMinerEvent.java` against Paper and package it with `veinminer/plugin.yml` in its own test JAR. Give the fixture its own run, separate from the actual Veinminer distribution.
5. Read the individual `PASS` lines and the final `LANDSCAPING PROBE COMPLETE` in the server log. The probe also shuts down on a failed assertion and then prints `LANDSCAPING PROBE FAILED`.

For the inventory and crafting-table recipe-book check, start with `-Dreapwright.probe.recipe-book=true`. Two simulated Survival players receive the journal’s named recipe display. The check reads the outgoing recipe-book payload, validates its ingredient requirements, and sends native recipe selection and result-slot clicks through both crafting menus. It checks owner tags, consumption, join, permissions, and recipe removal and restoration when settings change.

For the native crop check, add `-Dreapwright.probe.crops=true`. It runs the standard right-click interaction with a non-OP player, both supported hoes and all five default crops with Landscaping switched off and on. Supply the stock crop configuration, including the one-cell area and per-cell durability.

For the production Veinminer check, install Veinminer 2.14.0 and Veinminer_Enchantment 2.14.0 with their runtime libraries in the disposable server. Add a group for `minecraft:dirt` and `minecraft:diamond_shovel` in Veinminer's `groups.json`, using its default settings. Start with `-Dreapwright.probe.production-veinminer=true`. The control shovel mines a single block. The enchanted shovel breaks a three-block vein and the test checks the natural starter, natural extra and player-placed extra independently.

The treasure checks use the default Fortune III chance multiplier of 2 on independent 50% and 100% entries. Every roll succeeds. Each item retains its configured quantity, including single tridents, filled bundles, a fixed stack of three sticks and a random stack of two to three prismarine shards. The plain-shovel control uses 100% rolls and a full inventory. Both checks inspect serialized items, the playable horn, the map marker at the seeded chest, the fisher fallback after chest removal, and the journal totals.

## Existing worlds without CoreProtect

These checks use three boots of the same disposable Paper world. The first boot finds actual vanilla beach sand and plains grass above natural substrates. It records their coordinates in `plugins/LandscapingProbe/legacy.yml` and creates one isolated sand block on a plank as a negative control.

1. Install the probe in a fresh disposable server. Leave Reapwright and CoreProtect out of the plugins folder. Start with `-Dreapwright.probe.prepare-legacy=true` and wait for the server to save and stop.
2. Install Reapwright, keeping CoreProtect absent. Start with `-Dreapwright.probe.legacy=true`. A simulated player runs the actual inspection command under the recorded-only and sample policies, then digs each pre-existing site using a 100% test table. The probe checks inventory, journal, spent coordinates and player-placed sand that falls back onto the beach.
3. Start with `-Dreapwright.probe.legacy-restart=true` and verify the previously recorded placement and journal survived a clean stop. This pass invalidates prior positive coverage, checks that the old soil stops qualifying, and reviews its chunk through the actual console command to resume sampling without CoreProtect. A final player placement replaces one of the supporting blocks with stone and verifies that this newly placed support disqualifies the sample. Both verification boots restore the config they loaded. Their logs end with `LANDSCAPING PROBE COMPLETE`.

In the standard CoreProtect-enabled run, the historical import seeds a recorded player placement surrounded by eligible soil. The inspection and native dig both verify that this exclusion overrides the local terrain shape.

## Reproducing the mature potato click

Run the disposable probe with `-Dreapwright.probe.crops-only=true` and stock harvest settings. The player carries a Fortune III netherite hoe and an offhand shield. At a 30-degree downward angle the native block-use packet hits a mature potato, then the item-use packet sees the ripe plant behind it. The probe requires a denied follow-up, one replant, one durability point, no edit to the second plant and an empty action bar. A new immature click must still deliver the growth message. The probe also checks the default crop matrix and WorldGuard denial when present.

Use `-Dreapwright.probe.crops=true` instead for the full Landscaping run with both module states. These tests change a disposable world and shut it down.
