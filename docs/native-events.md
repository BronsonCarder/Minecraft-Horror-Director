# Scheduling weather and optional events

Each complete pack example includes its own weather settings. Copy selected [optional rules](../examples/optional-rules.conf) into either one. Each block needs its own source. Keep the file's existing `mode` line. Start with audit and inspect `/horrordirector status` before enabling enforcement. The integrations target the [reference builds](builds.json). Missing or different versions are skipped.

## Choose the timing

| Source | Permission check | When recovery starts | Example gap |
| --- | --- | --- | --- |
| `serversidehorror.visitors` · Server-Side Horror 5.3 | Before a fake player or fake join starts | After the last virtual visitor leaves the mod’s two maps | 1,200 ticks |
| `serversidehorror.effects` · Server-Side Horror 5.3 | Before one of the listed actions or queue builders runs | When the final queued action drains, or at the native success signal for an individual effect | 600 ticks |
| `claustrophobia.events` · Claustrophobia 1.0.3b | Before handling a head or miner spawn packet | After the confirmed actor dies or unloads | 600 ticks |
| `weather.storm` · Horror Weather 1.3.0 | The last clear tick before a natural Overworld storm | When the mod clears its rain flag | 600 ticks, about 30 seconds |
| `echo.events` · Echo Protocol 0.5.0-beta.2 | Successful native automatic eligibility check | Once the final registered echo is gone, or when an automatic audio residue plays successfully | 1,200 ticks, about one minute |
| `hollow.events` · The Hollow 1.3.0 | Successful native shared readiness check | At the native success notification or scheduled whisper | 1,200 ticks, about one minute |

The example gaps assume 20 game ticks per second. They are tuning values. All six blocks use `visitor`, which both pack examples already give to Fog and Distant Friends. An active storm therefore holds automatic scares, and an active visitor holds an automatic storm. Set `storm.groups=sky` to let weather overlap those visitors.

For a story scene where echoes can happen during storms but Fog and Hollow scares must wait for both, assign two different groups to the latter rules.

```properties
storm.groups=storm_scene
echo.groups=echo_scene
fog.groups=storm_scene,echo_scene,visitor
hollow.groups=storm_scene,echo_scene,visitor
```

Replace the existing group lines in the relevant blocks. A rule can also have a manual gate or a Guide threshold. Only the rules with that condition wait for it. A general hold affects new automatic starts. Native updates and cleanup continue.

## Escalate storm frequency

The two examples use the same initial curve. Edit each pack independently. If the storm block is already present, change the values in place.

```properties
storm.source=weather.storm
storm.groups=visitor
storm.cooldownTicks=600
storm.chanceByDay=0:5,7:15,14:35,28:65,42:100
```

| Elapsed game days | Chance at an eligible natural onset |
| --- | --- |
| 0–6 | 5% |
| 7–13 | 15% |
| 14–27 | 35% |
| 28–41 | 65% |
| 42 onward | 100% |

Each entry gives the first day and percent for that stage. The first day must be 0. Days must increase. Percentages are whole numbers from 0 through 100, and may also decrease for a quieter chapter. A day is 24,000 elapsed Overworld ticks, about 20 minutes at 20 TPS. Skipping night or changing the daylight clock does not advance the curve. Older saves enter at their existing age. Status shows the current day, chance and next change.

The native timer must first come due. A closed gate or busy group holds the timer at one tick. Once eligible, the Director checks the chance once. A miss sends Horror Weather back through its own dry delay of 12,000–180,000 ticks. It occupies no group and costs no recovery. At 100% the normal timer and other scheduler conditions still apply. Duration, thunder and storm family stay native. Audit records the simulated roll while letting the real weather proceed. A simulated miss keeps the simulated group free.

### Preview a curve

```sh
python tools/check.py --weather examples/ancient-builders.conf
```

Substitute your own config path to estimate how often storms will appear. The preview uses a fixed seed, 100,000 fresh worlds, the 1.3.0 timer ranges and the real Director decision code. It assumes enforce mode, continuous weather cycling, all gates satisfied and no competing encounters or commands. Only the storm rule runs. Your actual pack can differ, especially with frequent visitors.

With the example settings, 6.9% of simulated worlds had a storm before day 7, 29.4% before day 14 and 65.0% before day 21. From day 42 the mean was about 1.5 starts per seven days. The preview estimates a distribution. It cannot predict a particular save.

## Share a cast

After copying the `visitors` and `hollow` blocks, add these four lines to the pack config. Both complete examples already have `friend`. Omit the assignment for any rule you leave out.

```properties
namePool.cast=AshVale,OldMason,RedQuarry
friend.namePool=cast
visitors.namePool=cast
hollow.namePool=cast
```

The names above are illustrative. Use names you intend the mods to look up. A single entry gives the story one recurring identity. With several names, each event draws independently. To keep one mod separate, give it a different pool or omit its assignment. A pool ID follows the usual rule naming convention. Each player name takes 1–16 ASCII letters, digits or underscores. Duplicate spellings, including case variants, unknown lists and assignments to unsupported sources are config errors.

| Source | What the shared list affects | What stays native |
| --- | --- | --- |
| Distant Friends 0.9.5 | Profile candidates during natural friend initialization. A matching cached record retains its custom texture. | Spawn eggs, commands, existing entities, native random choice within the list, skin resolution and the shared cache. |
| Server-Side Horror 5.3 | The name in a random scripted `random_fake_joiner_list` event. Keep this feature enabled with usable name and dialogue entries. | Dialogue, named commands, joins based on previously seen players, starers, heads and fixed appearances. |
| The Hollow 1.3.0 | The dynamic impostor name. The mod reuses one choice for tab, join, chat and departure. | A nonblank `impostorName` wins. Native settings still control the event, skin, tab visibility and messages. |

These are name selections only. They never summon an encounter. A pool assigned to The Hollow also applies to a forced event if it uses the same dynamic chooser. The two chat paths exclude online player names from pool draws. For a plain pool, if every entry is busy they fall back to the native choice. Distant Friends and Server-Side Horror can perform their normal external profile lookups. The Director does not resolve accounts itself. A repeated name does not guarantee the same skin, nametag or UUID. Custom dialogue that mentions a particular person by name remains unchanged.

The override runs only in enforce mode. Status lists assigned pool IDs and sizes even during audit. Missing or unsupported Distant Friends versions disable only that name override when the natural entity is still registered. Removing an assignment restores native selection after `/horrordirector reload` or restart. See [progressive name pools](curator-tools.md) for per-character conditions and the special handling of empty lists. No external mod configs are rewritten.

## Boundaries

**Weather.** Every dimension has its own saved weather. Only the Overworld's horror weather occupies a group across the save. A held onset retries on the next weather tick. The thunder clock and native storm selection remain with Horror Weather. Commands can start, change or clear a storm, even during a hold. An existing or commanded storm is observed when its saved data is read. Switching storm family without clearing keeps the group occupied. Recovery starts at clear, so include any desired fade time in the gap. Ordinary vanilla rain remains independent.

**Echo Protocol.** The automatic Original, memory thread and directed paths consult `canRunEvent`. A hold leaves recording, memory maintenance, existing actors and cleanup with Echo Protocol. The Director watches successful registrations, including multiple actors for a contradiction, and checks their loaded, living UUIDs across the server. Unload counts as departure. A saved active flag without newly registered echoes releases on the first tick after restart. Forced or admin calls bypassing the automatic check remain possible. Registered entities can still occupy the group. Forced sound previews incur no gap. The audio hook here concerns Echo Protocol residue only. The separate replacement soundpack experiment is unchanged.

**The Hollow.** Starter, ordinary door peeks, scheduled whispers and the directors using PeriodicSpawner share `EventGate`. Readiness can precede a missed roll or failed placement. Only a subsequent `note` or completed scheduled whisper for the same player starts recovery. A whisper followed by a jumpscare counts once. These paths have no common completion signal. Set a gap long enough to cover the intended scare and breathing room. With zero ticks, these notifications add no separation. Forced or armed paths, independent directors and client sound ducking can operate outside this gate.

### Server-Side Horror

Virtual players can be visible in the tab list or chat without a living world entity. The visitor rule watches `FAKE_PLAYERS` and `FAKE_JOINERS` for the current server after a successful appearance. Both fake join overloads are covered. Failed placement and rejected names leave the group free. Removal, departure, talker updates and Ancient Builders Release cleanup stay under their original owners.

The effect rule covers two kinds of work.

* Torch breaking, torch replacement, fake mining and fake steps occupy a group from a successful enqueue until all four queues for this server drain. The Director never clears these queues. A queue that stops draining can keep the group busy. A saved flag with no new native activity is released on the first tick after restart.
* Particle jumpscares and fire count at the final return. Lightning, placed signs, heads and scary sounds count when the method reports success. Recovery starts immediately. Choose a gap long enough for the effect. A blocked lightning request is consumed so the native retry loop cannot deliver a backlog after unlock.

A torch or lightning event can include a fake player. That visitor checks its own rule during the native call, before the parent event reports success. If both qualify, they can appear together as parts of one scare, even in a shared group. A closed visitor gate suppresses the appearance independently. Later unrelated starts must wait for both deadlines. Commands using these same functions also pass through the checks. Command feedback can still announce the attempt. Check the actual effect and counters.

Leaf removal, traps, long nights, structure changes outside the listed methods and other independent behavior remain native. Neither rule freezes a server or player tick.

### Claustrophobia

The supplied `claustrophobia-1.0.1.jar` declares `1.0.3b` in its Fabric metadata. This integration uses the metadata version. It covers `head_jumpscare` and `miner_ghost` requests. A matching actor must load inside that packet handler and survive through tick end. A failed spawn, an unrelated load or a later summon cannot confirm it. Closing a gate after admission leaves the actor running. Client rolls, camera and FOV changes, and local timers can still occur when a request is denied.

With `cave.includeEffects=true`, the server sends one hold flag on join and when its value changes. The client skips new `claustrophobia:ambient`, `claustrophobia:whispers`, `claustrophobia:shhhh` and `claustrophobia:behind_you` sounds while the rule is blocked. A live or pending Claustrophobia actor keeps its cues. This is a world-wide filter by sound ID. It cannot distinguish two simultaneous uses of the same ID. It never stops a playing sample, blocks `claustrophobia:jumpscare`, changes vanilla sounds or charges a cooldown for audio. A cue can start before an updated flag arrives.

Only clients with the Director and supported Claustrophobia version can filter sounds. Audit sends no hold, a client without the channel is skipped, and disconnect clears the flag. The Analog Horror soundpack [routing experiment](../probe/README.md) remains a separate client project.

### Echoes of Antiquity

In 1.1.0 the two custom sound registrations, `gravity_anchor_active` and `sifting`, provide gameplay feedback. Neither gets a scheduling rule. The Chorus Husk has an entity registration, but this build did not show a standalone scare trigger to gate. The Director leaves its spawn egg, the Gravity Anchor, the Void Pedestal and progression intact.

## Reading the diagnostics

`storm.due`, `echo.ready` and `hollow.ready` report how often a check produced each result. They can repeat on successive ticks before an event is due. Use `STARTED` and `FINISHED` to track confirmed activity. For a sound or scare with no tracked lifetime, both increment together. A storm seen in audit can appear as `storm true` without appearing in the simulated active list if its automatic start would have been denied.

For Server-Side Horror, look for the rule name followed by the method and decision, such as `visitors.addFakeJoiner.GATE_CLOSED`. For Claustrophobia, compare `cave.PERMITTED` with `cave.STARTED` and `cave.FAILED`. The status text `cave audio sync enabled` indicates a server feature. It cannot establish whether a particular client heard a cue.

Use [the live validation cases](validation.md) to check the boundaries in both packs. The automated suite uses stand-ins for optional mod classes and checks the real reference archives separately.
