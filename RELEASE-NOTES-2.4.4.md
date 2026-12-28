# Reapwright 2.4.4

![Reapwright 2.4.4 Release](assets/releases/reapwright-2.4.4.png)

**Signed release.** [iruixos Courier](https://github.com/iruixos/Courier) can verify this JAR with Reapwright’s public key before staging it. Gameplay, commands, settings and saved data are unchanged from 2.4.3.

## Installation

For **Paper 26.4.1** on **Java 25**. Back up your server and stop Paper before a manual update. Replace the previous JAR with `reapwright-2.4.4.jar` and keep `reapwright-2.4.4.jar.sig` beside it in `plugins/`. Keep your existing data and configuration. Start Paper and check `/version Reapwright`.

The detached signature covers the exact JAR. The release includes the public key `Reapwright.pem` and `SHA256SUMS`. Keep the public key, source ZIP and checksum file outside the plugin directory.

## Verify the download

Compare the public key’s SHA-256 fingerprint in DER format with a [trusted copy of the Reapwright public key](https://github.com/iruixos/Courier/blob/9c3acd9e72a48994c1e4bde52da1ad06f9e169a1/src/main/resources/com/iruixos/courier/keys/Reapwright.pem). The expected fingerprint is `1ee7f5c50e38c866d10fa1f78e1adacd184517ca8ea785595c86f4276d23414c`.

```sh
openssl pkey -pubin -in Reapwright.pem -outform DER | openssl dgst -sha256
openssl pkeyutl -verify -rawin -pubin -inkey Reapwright.pem -sigfile reapwright-2.4.4.jar.sig -in reapwright-2.4.4.jar
```
