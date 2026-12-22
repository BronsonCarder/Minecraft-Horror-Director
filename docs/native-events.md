# Scheduling storms, echoes and Hollow scares

The [optional rules](../examples/optional-rules.conf) can be copied into either pack's independent configuration. Each block needs its own source. Keep the file's existing `mode` line. Start with audit and inspect `/horrordirector status` before enabling enforcement. The integrations target the [reference builds](builds.json). Missing or different versions are skipped.

## Choose the timing

| Source | Permission check | When recovery starts | Example gap |
| --- | --- | --- | --- |
| `weather.storm` · Horror Weather 1.3.0 | The last clear tick before a natural Overworld storm | When the mod clears its rain flag | 600 ticks, about 30 seconds |
| `echo.events` · Echo Protocol 0.5.0-beta.2 | Successful native automatic eligibility check | Once the final registered echo is gone, or when an automatic audio residue plays successfully | 1,200 ticks, about one minute |
| `hollow.events` · The Hollow 1.3.0 | Successful native shared readiness check | At the native success notification or scheduled whisper | 1,200 ticks, about one minute |

The example gaps assume 20 game ticks per second. They are tuning values. All three blocks use `visitor`, which both pack examples already give to Fog and Distant Friends. An active storm therefore holds automatic scares, and an active visitor holds an automatic storm. Set `storm.groups=sky` to let weather overlap those visitors.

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

## Reading the diagnostics

`storm.due`, `echo.ready` and `hollow.ready` report how often a check produced each result. They can repeat on successive ticks before an event is due. Use `STARTED` and `FINISHED` to track confirmed activity. For a sound or scare with no tracked lifetime, both increment together. A storm seen in audit can appear as `storm true` without appearing in the simulated active list if its automatic start would have been denied.

Use [the live validation cases](validation.md) to check the boundaries in both packs. The automated suite uses stand-ins for optional mod classes and checks the real reference archives separately.
