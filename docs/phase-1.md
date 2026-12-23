# Scheduling encounters · 0.6.0-dev

## What the examples do

Survival Horror lets either visitor appear first with no story gate. Both examples also schedule natural Overworld Horror Weather on the same group. Once a visitor is confirmed, the other waits until the encounter ends and the shared recovery period expires. The example gives a Fog sighting 2,400 ticks of recovery and a Distant Friend 1,200 ticks. At 20 ticks per second these are two minutes and one minute.

The Ancient Builders example holds four Fog sightings and ten other effects until one player reaches three recurring Guide sends. It gives a sighting 6,000 ticks of recovery and a Distant Friend 3,600 ticks. Native Ancient Builders Release suppression remains separate and can still veto events.

All durations and groups are starting points for testing. Neither example imports settings from the other.

## Configuration

One UTF-8 file at `config/horrordirector.conf`. Use one assignment per line. Blank lines and lines beginning with `#` are ignored. Read at server start, including opening an integrated world, and on `/horrordirector reload`. An invalid file disables scheduling on startup. A rejected live edit keeps the current session. See [curator tools](curator-tools.md) for validation, explanations, history and name conditions. Check status before relying on a restriction.

| Setting | Meaning |
| --- | --- |
| `mode=off` | Default. Leave encounters alone. |
| `mode=audit` | Simulate rules, return permission for every request and keep temporary counters. A would-be denial creates no simulated reservation. |
| `mode=enforce` | Apply decisions and save confirmed UUIDs, observed activity, recovery deadlines, Guide counts and open gates in the overworld's persistent state. |
| `fog.source=fog.sightings` | Manage stalking, creeping, lurking and nightmare starts as one encounter type. Requires the Fabric mod ID watching at 1.9.4. |
| `fog.includeEffects=true` | Also check the ten Fog effects below. Defaults to false. |
| `fog.guideMessages=3` | Require one player to reach this many ordinary Guide sends. Available on any rule. Zero or omission removes the requirement. |
| `storm.source=weather.storm` | Hold automatic Overworld Horror Weather starts and observe storms through the clear transition. |
| `storm.chanceByDay=0:5,7:15,14:35,28:65,42:100` | Percent of eligible storm opportunities admitted by elapsed game day. Omit for native frequency. Only valid on `weather.storm`. |
| `namePool.cast=AshVale,OldMason,RedQuarry` | Define a named list once in this pack. No change until assigned. |
| `friend.namePool=cast` | Assign the list by ID. Also available to `visitors` and `hollow`. See [timing and names](native-events.md) for supported paths. |
| `echo.source=echo.events` | Gate automatic Echo Protocol eligibility. Recover after the final registered echo or a successful automatic audio residue. |
| `hollow.source=hollow.events` | Gate The Hollow’s shared readiness checks. Apply a gap from the success notification or a scheduled whisper. |
| `visitors.source=serversidehorror.visitors` | Check fake player appearances and both fake join paths. Track virtual visitors until native cleanup. |
| `scares.source=serversidehorror.effects` | Check torch edits, fake mining and steps, particle scares, fire, lightning, signs, heads and scary sounds. |
| `cave.source=claustrophobia.events` | Check the server handlers for new head and miner requests. Track one confirmed, living actor. |
| `cave.includeEffects=true` | Also hold four custom audio cues on cooperating clients. Defaults to false. Only Fog and Claustrophobia accept `includeEffects`, each independently. |
| `white.source=whiteenderman.conversion` | Manage the approved conversion roll in White Enderman 0. The original Enderman can proceed if the conversion is blocked. |
| `friend.source=natural:distantfriends:friend` | Manage this exact registered entity type at SpawnHelper's natural validity check. Other exact entity IDs are possible. Validate each one in its own pack. |
| `fog.groups=visitor,major` | A shared group prevents overlap and applies the prior encounter's recovery. Remove the groups setting from both rules for independent scheduling. A rule always excludes a second instance of itself. |
| `fog.cooldownTicks=2400` | Nonnegative game ticks after the last confirmed entity leaves. Defaults to zero. |
| `fog.enabled=false` | Deny new attempts even when every group is free. Defaults to true. Remove a rule entirely to stop managing it. |
| `fog.gate=guide_ready` | Optional condition. A new gate starts closed. A grant only permits an attempt. |

Use names beginning with a lowercase letter and up to 47 more lowercase letters, digits, underscores or hyphens. Each source can appear once. Rule names and gate names are saved identifiers, so avoid reusing them for unrelated events. Unsupported adapter versions and missing entity types are skipped with a warning. See [timing for optional events](native-events.md) for the supported versions and manual exceptions.

The storm block is now in each complete example. Existing 0.4 configs can add just `storm.chanceByDay` to a storm rule. Use your own rule name in place of `storm`. Either pack can omit the rule. Neither pack changes the other.

## Guide milestones and existing worlds

Ancient Builders 0.5.2-dev saves a countdown. Horror Director starts a separate per-player count at zero when a Guide rule is active. It counts completed ordinary sends through `GuideVoice.sendGuideLine`. Intro dialogue, displayed names, chat text, advancement scores and elapsed time never add to this count. The server cannot tell whether a human read a message.

The example uses the highest individual count in the save. Two sends to one player plus one to another leave a three-message condition closed. A qualifying count unlocks eligibility world-wide until an operator lowers that count or a curator raises the target. Each new start still has to pass other rules and native requirements. A separate manual gate and a message threshold on the same rule must both pass.

The recurring path requires solo play with messages enabled before Ascension. On a dedicated server, with an unsupported provider or after that story phase, a new world may never reach the threshold automatically. Existing enforcement counts still apply. Check the player count and seed it explicitly when appropriate. Audit starts at zero and discards its counts on restart. Switching from audit to enforce never imports the simulated values.

The 0.1.0 example's `fog.gate=guide_ready` still works as a manual control. Replace that setting with `fog.guideMessages=3` to opt into the automatic condition. A saved open flag cannot bypass it. To opt into the additional effects add `fog.includeEffects=true`. Updates never rewrite local configs.

## Operator controls

Commands require permission level 2. Datapack functions with the same permission can drive the gates.

```mcfunction
horrordirector status
horrordirector guide get @s
horrordirector guide set @s 2
horrordirector gate guide_ready open
horrordirector gate guide_ready close
```

Guide commands accept a single online player. Use a name in place of `@s` from the console. The set command replaces the selected count without sending dialogue or editing Ancient Builders. A manual gate can belong to a rule or to an assigned pool member.

Status shows the world tick, adapter availability, active rules, pending count, recovery deadlines, open gates and per-rule session counts. The audit counters explain which rules would have intervened. Readiness and due counters report checks, which can repeat every tick. Use STARTED to count confirmed activity. They are a simulation since a denied event in audit can still affect what a native mod tries next.

| Counter | Interpretation |
| --- | --- |
| DISABLED / GATE_CLOSED | A hard condition prevents this start. |
| NO_NAMES | A natural Friend or a scripted fake join has no eligible candidate. |
| GUIDE_PENDING | No player has reached this rule’s message threshold. |
| RESERVED | Another attempt already holds a conflicting group within this tick. |
| ACTIVE | A confirmed encounter is still present. |
| COOLDOWN | Earlier activity is still in recovery. |
| roll.PASSED / roll.MISSED | Eligible storm chances that passed or missed. A missed roll restarts the dry interval in enforce mode. |
| PERMITTED | A check passed. Entity attempts reserve their groups until tick end. Simple permission checks do not. |
| STARTED / FAILED | The Director confirmed activity, or a reserved attempt failed to produce a living anchor by tick end. A failed reservation costs no cooldown. |
| FINISHED | A tracked encounter ended or a single effect fired. Recovery begins now. |

## From The Fog 1.9.4

The default rule manages stalking, creeping, lurking and nightmare. Direct operator calls to the four starts also pass through the rule. Only a matching tagged stand still present at tick end confirms a sighting.

With `includeEffects=true`, ten more paths consult the same conditions, occupied groups and recovery deadlines. Separate counters such as `fog.shrine.GUIDE_PENDING` identify them. A secondary `PERMITTED` records permission, without reserving a group or starting a cooldown by itself.

| Effect | Behavior |
| --- | --- |
| Shrine detection | A denial marks the nearby new fire trace as logged. It skips that activation, including the warning and built-shrine advancement. Successful direct shrine stands can start a tracked sighting. A shrine that replaces its own creeping stand counts once. |
| Ghost miner | Check player-sourced starts. Server-scheduled continuations can run. |
| Footsteps, door ghost and shrine relighting | Check entry to each effect. Already scheduled steps and cleanup remain native. |
| Burning base, chilled candles, crimson curse, dreadful donation and torch breaking | Check the action after the roll. Preserve native daily bookkeeping even when a successful roll is denied. |

Denied effects are skipped. The Director never replays a backlog. World generation, existing structures, player advancements outside the intercepted path and unrelated sounds can still provide clues. Pack overrides can change function behavior.

## Boundaries to test

* Scope is the entire save across players and dimensions. Only tracked starts are covered. The Director observes an existing Overworld horror storm when its saved data is read. It does not adopt existing mobs without a prior record. Closing a gate does not remove any active mob.
* White Enderman uses a dedicated conversion hook. It checks after the chance roll, before allocation. A successful load of the registered replacement with the original UUID and survival through tick end are both required to count it. The mod's own failed-spawn handling remains unchanged.
* The natural hook observes candidates that have already passed the native validity check. Existing mobs, summons, spawn eggs, conversions, custom spawners and calls that bypass SpawnHelper are outside that hook. Avoid using it as a generic way to control scripted or replacement mobs.
* A tracked UUID missing after ordinary chunk unload ends the encounter. Loading the same entity later does not count as a new natural attempt. Restored UUIDs receive up to 100 server ticks to appear after startup. The engine never loads chunks or kills entities. Time uses overworld game ticks, independent of the day/night clock.
* Audit starts with a fresh simulation and never writes scheduler state. Enforce resumes the last saved enforcement state. These rules affect new starts only. Missing or invalid configuration at startup leaves scheduling off. An unavailable encounter source is skipped. A missing Guide provider does not waive an explicit threshold on a supported source.

See the [validation handoff](validation.md) for in-game cases and expected evidence.
