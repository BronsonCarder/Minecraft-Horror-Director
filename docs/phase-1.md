# Phase 1 · Scheduling encounters

## What the examples do

Survival Horror lets either visitor appear first. Once a visitor is confirmed, the other waits until the encounter ends and the shared recovery period expires. The example gives a Fog sighting 2,400 ticks of recovery and a Distant Friend 1,200 ticks. At 20 ticks per second these are two minutes and one minute.

The Ancient Builders example uses its own values. It also holds the four ordinary Fog sightings until a named gate opens. The gate is manual in this build. No story mod is required. Automatic Guide counting and handling established saves are future work. Native Ancient Builders Release suppression remains separate and can still veto events.

All durations and groups are starting points for testing. Neither example imports settings from the other.

## Configuration

One UTF-8 file at `config/horrordirector.conf`. Use one assignment per line. Blank lines and lines beginning with `#` are ignored. Read at server start, including opening an integrated world. A datapack reload does not read this file. Invalid syntax disables scheduling and logs an error without rewriting the file. Check status before relying on a restriction.

| Setting | Meaning |
| --- | --- |
| `mode=off` | Default. Leave encounters alone. |
| `mode=audit` | Simulate rules, return permission for every request and keep temporary counters. A would-be denial creates no simulated reservation. |
| `mode=enforce` | Apply decisions and save confirmed UUIDs, recovery deadlines and open gates in the overworld's persistent state. |
| `fog.source=fog.sightings` | Manage stalking, creeping, lurking and nightmare starts as one encounter type. Requires the Fabric mod ID watching at 1.9.4. |
| `friend.source=natural:distantfriends:friend` | Manage this exact registered entity type at SpawnHelper's natural validity check. Other exact entity IDs are possible. Validate each one in its own pack. |
| `fog.groups=visitor,major` | A shared group prevents overlap and applies the prior encounter's recovery. Remove the groups setting from both rules for independent scheduling. A rule always excludes a second instance of itself. |
| `fog.cooldownTicks=2400` | Nonnegative game ticks after the last confirmed entity leaves. Defaults to zero. |
| `fog.enabled=false` | Deny new attempts even when every group is free. Defaults to true. Remove a rule entirely to stop managing it. |
| `fog.gate=guide_ready` | Optional condition. A new gate starts closed. A grant only permits an attempt. |

Use names beginning with a lowercase letter and up to 47 more lowercase letters, digits, underscores or hyphens. Each source can appear once. Rule names and gate names are saved identifiers, so avoid reusing them for unrelated events. Unsupported Fog versions and missing entity types are skipped with a warning.

## Operator controls

Commands require permission level 2. Datapack functions with the same permission can drive the gates.

```mcfunction
horrordirector status
horrordirector gate guide_ready open
horrordirector gate guide_ready close
```

Status shows the world tick, adapter availability, active rules, pending count, recovery deadlines, open gates and per-rule session counts. The audit counters explain which rules would have intervened. They are a simulation since a denied event in audit can still affect what a native mod tries next.

| Counter | Interpretation |
| --- | --- |
| DISABLED / GATE_CLOSED | A hard condition prevents this start. |
| RESERVED | Another attempt already holds a conflicting group within this tick. |
| ACTIVE | A confirmed encounter is still present. |
| COOLDOWN | Earlier activity is still in recovery. |
| PERMITTED / STARTED / FAILED | An attempt received a reservation, then either produced a living anchor by tick end or failed without consuming cooldown. |
| FINISHED | An active anchor disappeared or unloaded. Recovery begins now. |

## Boundaries to test

* Scope is the entire save across players and dimensions. Only tracked starts are covered. Installing the mod during an existing encounter does not adopt it. Closing a gate does not remove any active mob.
* The Fog adapter intercepts four exact function IDs before their effects start. It watches for matching tagged armor stands. It does not intercept general tick functions, chance rolls, sleep advancement resets, cleanup, ghost mining, shrine-specific direct summons, footsteps, block edits or world generation. Admin calls into the four regular starts are also gated. Resource packs or datapacks can change native behavior.
* The natural hook observes candidates that have already passed the native validity check. Existing mobs, summons, spawn eggs, conversions, custom spawners and calls that bypass SpawnHelper are outside that hook. Avoid using it as a generic way to control scripted or replacement mobs.
* A tracked UUID missing after ordinary chunk unload ends the encounter. Loading the same entity later does not count as a new natural attempt. Restored UUIDs receive up to 100 server ticks to appear after startup. The engine never loads chunks or kills entities. Time uses overworld game ticks, independent of the day/night clock.
* Audit starts with a fresh simulation and never writes scheduler state. Enforce resumes the last saved enforcement state. These rules affect new starts only. A missing configuration, unavailable integration or invalid file allows native behavior.

## Short in-game validation

1. In a test world with both mods installed, use the story example in audit mode. With the gate closed, invoke `/function watching:events/sightings/creeping` as a player. Check for `fog.GATE_CLOSED` while the original function can still run.
2. Switch to enforce and reopen the world. Repeat with the gate closed. Check the counter and absence of a new sighting. Open the gate and try again. A bad native placement can yield `FAILED`. A sighting that survives should yield `STARTED`.
3. Close the gate while the sighting is active and verify its own cleanup can finish. Save during recovery and reopen. Check the deadline. Reopen the gate, let recovery expire, then retry.
4. Use the Survival Horror example without Ancient Builders. Confirm a natural Distant Friend and a Fog start exclude one another in both orders. Remove their common group and check coexistence. Summoning a Friend with a command does not test the natural spawn hook.
5. Compare behavior with no profile. Test both optional mods independently and without either installed. Check logs for other mixins affecting the same targets.

The Gradle smoke tests check transformed classes and an NBT round trip. Actual encounter behavior still requires a running modpack.
