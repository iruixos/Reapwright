# Reapwright 2.5.1-beta.1

![Reapwright 2.5.1-beta.1 Pre-release](assets/releases/reapwright-2.5.1-beta.1.png)

**Landscaping pre-release for Paper 26.4.1 and Java 25.** Tested on Paper build 88.

## Changes

- Hoe harvesting checks current player state, permissions, spawn protection and world borders, including after other plugins handle a harvest event. Adventure and Spectator players cannot replant crops through this shortcut.
- Tree Feller and harvesting pause when a required check from an installed WorldGuard or CoreProtect cannot run. Servers without those plugins can keep using Reapwright.
- Hearthkeeper checks both the water cauldron and its campfire. Invalid saved meals cannot grant servings or consume ingredients.
- Landscaping checks player eligibility again before awarding delayed loot. Leaving the world, losing permission, leaving Survival or reloading the module invalidates an outstanding award.

**Landscaping remains a beta.** New installs leave bonus rewards off. Existing settings still apply. Terrain tracking can continue while rewards are off. Test on a world copy and keep the matching journals and backups. Run one Reapwright branch at a time. Stable builds do not track Landscaping history.

## Manual update

1. Stop Paper and back up the worlds, player data, plugin data and current JAR together.
2. Verify `reapwright-2.5.1-beta.1.jar` and its signature. Replace the previous Reapwright JAR and keep `reapwright-2.5.1-beta.1.jar.sig` beside the new JAR in `plugins/`. Keep the existing data folder.
3. Restart Paper and check for `Reapwright v2.5.1-beta.1` in the console. Review any protection or recovery warnings before players join.

## Verify the download

Compare the SHA-256 fingerprint with a [trusted copy of the Reapwright public key](https://github.com/iruixos/Courier/blob/9c3acd9e72a48994c1e4bde52da1ad06f9e169a1/src/main/resources/com/iruixos/courier/keys/Reapwright.pem). The expected fingerprint of the DER key is `1ee7f5c50e38c866d10fa1f78e1adacd184517ca8ea785595c86f4276d23414c`. Use OpenSSL 3 for these checks.

```sh
openssl pkey -pubin -in Reapwright.pem -outform DER | openssl dgst -sha256
openssl pkeyutl -verify -rawin -pubin -inkey Reapwright.pem -sigfile reapwright-2.5.1-beta.1.jar.sig -in reapwright-2.5.1-beta.1.jar
```
