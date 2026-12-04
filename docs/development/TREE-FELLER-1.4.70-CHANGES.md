# Tree Feller 1.4.70-dev — quieter axe-break interaction

- Combined the durability warning and clickable acknowledgement into a single chat message.
- Removed the redundant acknowledgement confirmation message.
- Combined axe-break and partial-harvest notifications into one outcome with harvested/total logs.
- Preserved click expiry, permission and tool checks, debug diagnostics, harvesting logic, and protection integrations.
- Existing `tree-feller.debug-messages: false` default unchanged.

Build using Java 25 with `mvn clean package`. Live runtime verification still required.
