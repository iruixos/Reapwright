# Reapwright 2.4.5

![Reapwright 2.4.5 Release](assets/releases/reapwright-2.4.5.png)

**Security update for Paper 26.4.1 and Java 25.** Tested on Paper build 88.

## Changes

- Hoe harvesting checks current player state, permissions, spawn protection and world borders, including after other plugins handle a harvest event. Adventure and Spectator players cannot replant crops through this shortcut.
- Tree Feller and harvesting pause when a required check from an installed WorldGuard or CoreProtect cannot run. Servers without those plugins can keep using Reapwright.
- Hearthkeeper checks both the water cauldron and its campfire. Invalid saved meals cannot grant servings or consume ingredients.

This is the stable branch. It leaves Landscaping settings, journals and history files untouched.

## Manual update

1. Stop Paper and back up the worlds, player data, plugin data and current JAR together.
2. Verify `reapwright-2.4.5.jar` and its signature. Replace the previous Reapwright JAR and keep `reapwright-2.4.5.jar.sig` beside the new JAR in `plugins/`. Keep the existing data folder.
3. Restart Paper and check for `Reapwright v2.4.5` in the console. Review any protection or recovery warnings before players join.

## Verify the download

Compare the SHA-256 fingerprint with a [trusted copy of the Reapwright public key](https://github.com/iruixos/Courier/blob/9c3acd9e72a48994c1e4bde52da1ad06f9e169a1/src/main/resources/com/iruixos/courier/keys/Reapwright.pem). The expected fingerprint of the DER key is `1ee7f5c50e38c866d10fa1f78e1adacd184517ca8ea785595c86f4276d23414c`. Use OpenSSL 3 for these checks.

```sh
openssl pkey -pubin -in Reapwright.pem -outform DER | openssl dgst -sha256
openssl pkeyutl -verify -rawin -pubin -inkey Reapwright.pem -sigfile reapwright-2.4.5.jar.sig -in reapwright-2.4.5.jar
```
