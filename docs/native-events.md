# Scheduling optional events

The [optional rules](../examples/optional-rules.conf) can be copied into either pack's independent configuration. Each block needs its own source. Keep the file's existing `mode` line. Start with audit and inspect `/horrordirector status` before enabling enforcement. The integrations target the [reference builds](builds.json). Missing or different versions are skipped.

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
