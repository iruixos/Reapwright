# Reapwright 2.5.0-beta.1

This beta combines [main 2.4.3](RELEASE-NOTES-2.4.3.md) with the local Landscaping pilot from 2.4.1-dev.3. It targets Java 25 and Paper 26.4.1 build 88 beta.

## Pilot changes

- A landing record and its replacement terrain revision now commit together. Confirmed terrain changes within a tick share one transaction. The SQLite schema and existing journal records remain compatible.
- Paused reward tracking skips unnecessary tool and biome checks. A previously delivered reward still receives its acknowledgement on an idle tick.
- A journal opening uses one saved profile for the shared and owner-only views. Inventory closes check for pending journal recoveries before scheduling database work.

## Installing the pilot

Stop the server. Back up the world, player data and `plugins/Reapwright/` together, including the entire `landscaping/` folder. Replace the previous JAR with `reapwright-2.5.0-beta.1.jar`. Run one Reapwright JAR per server.

Fresh installations keep Landscaping rewards disabled. Existing files keep their settings, including an enabled pilot. Local terrain tracking runs by default even while rewards are off. Check `/reapwright landscaping status` for the active settings, history coverage and unresolved awards. Use audit mode before enabling payouts. See [Landscaping](README.md#landscaping) for the journal, configuration and older terrain policies.

The supervised Survival shovel pilot and balance review remain open. Test with a copy of your world before using the beta on a live server.

## Returning to main

Stop Paper before switching. Back up and retain all pilot files. Main has no journal protection, Landscaping commands or origin tracking. A gap in coverage can invalidate previously eligible terrain on a later beta startup. Review coverage before resuming rewards.
