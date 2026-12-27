# Reapwright 2.4.3

This main build targets Java 25 and Paper 26.4.1 build 88 beta. It follows the local 2.4.2 fixes and the published 2.3.2 release.

- Mature crops no longer show a false blocked-harvest message when Paper sends a denied follow-up for the same click. Real denials still leave the crop untouched.
- Landscaping runs only on the beta branch. Main does not register its listeners, commands, permissions or recipes. It leaves existing Landscaping files untouched.

Stop Paper and back up the world, player data and Reapwright folder together. Replace the previous JAR with `reapwright-2.4.3.jar`. Keep the existing data folder and install one Reapwright JAR. A server on 26.3 needs the earlier compatible build.
