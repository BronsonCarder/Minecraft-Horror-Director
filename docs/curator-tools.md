# Curator tools · Phase 6

Use these commands with permission level 2 in a test world. Each instance reads its own `config/horrordirector.conf`. Leave the other pack untouched while tuning a chapter.

## Find out why a scare is missing

Run `/horrordirector explain fog` in the Ancient Builders example. If the best Guide count is two and a storm is active, the report shows both conditions. After a third send, the storm can still hold the group. On clear, the report gives its recovery deadline and the number of ticks remaining. Recheck eligibility without spending a roll, reserving a group or adding history.

| Command | Use |
| --- | --- |
| `/horrordirector validate` | Check the file on disk against the current server. Leave the running session unchanged. |
| `/horrordirector reload` | Validate again, then apply the accepted file at the end of this server tick. |
| `/horrordirector explain <rule>` | Inspect live eligibility, simultaneous blockers, groups, recovery and any name conditions or storm chances. Use the config key before `.source`, such as `fog` or `friend`. |
| `/horrordirector history` | Show the latest 10 entries for the save, newest first. |
| `/horrordirector history 25` | Request 1–50 entries from the last 128 rows in memory. |
| `/horrordirector history rule fog 5` | Filter by an exact rule name. The count is optional. |

`PERMITTED` means a check passed. A mod can still miss its own roll, reject placement or use another veto. `STARTED` means the Director saw confirmation. `FAILED` indicates an unconfirmed reservation. `FINISHED` marks departure or an instantaneous success and includes any recovery deadline. A weather roll can still miss after permission. The log shows the path and first denial reason. Use `explain` for all current blockers.

Audit keeps native behavior and records `WOULD DENY`. Adjacent identical checks within 20 ticks of each other share a row with a tick range and count. A row can represent many checks. History and counters are local to the loaded session. They survive a same-mode reload under the names used at the time, and clear on a mode change or restart.

## Introduce and retire names

Copy the [optional visitor and Hollow rules](../examples/optional-rules.conf) into an example config with `friend` already configured. Add the following assignments once. Omit assignments for absent rules. The names are illustrative. Choose the profiles you want the mods to look up.

```properties
namePool.cast=AshVale,OldMason,RedQuarry
friend.namePool=cast
visitors.namePool=cast
hollow.namePool=cast

namePool.cast.OldMason.guideMessages=3
namePool.cast.OldMason.untilGate=departure
namePool.cast.RedQuarry.fromDay=14
namePool.cast.RedQuarry.untilDay=28
namePool.cast.RedQuarry.gate=quarry
```

AshVale is available throughout. OldMason becomes eligible on the third recurring Guide send to a single player. Run `/horrordirector gate departure open` to retire OldMason. RedQuarry can appear from day 14 through day 27 while `quarry` is open. Closing that gate removes RedQuarry from new draws. Use `/horrordirector explain friend` to preview the current list even in audit.

For **Survival Horror**, replace the OldMason Guide line with `namePool.cast.OldMason.fromDay=7`. This gives that pack an independent timeline without Ancient Builders.

| Member field | Eligibility |
| --- | --- |
| `fromDay` and `untilDay` | The first day is included. The ending day is excluded. One day is 24,000 elapsed Overworld ticks. Sleeping and daylight commands leave this clock alone. |
| `guideMessages` and `untilGuideMessages` | The highest individual Guide count must reach the first value and remain below the ending value. Counts never pool across players. |
| `gate` and `untilGate` | The first gate must be open and the second must be closed. These gates work even if no encounter rule mentions them. |

All specified conditions must pass. Omitted conditions impose no limits. Member spelling and case must match the list. Conditions are checked for each new selection. Lowering a count or reversing a gate can bring a name back. Existing actors keep their identity. Each mod draws independently. A shared pool does not force repeated draws or a particular skin.

Keep one unconditional name if you want a choice in every chapter. With an empty selection, the Director holds new natural Friends and scripted fake joins in enforce mode. Other visitor types stay independent. The Hollow falls back to its native choice and always honors its fixed impostor name. The two chat paths skip online candidates. If every eligible name is online, a scripted join using a progressive pool waits for a future opportunity. A plain list keeps the previous native fallback. See [name selection paths](native-events.md) for the integration boundaries.

## Apply a change safely

1. Edit and save the pack file. Run `/horrordirector validate`. Check the warnings for absent mods, unsupported versions, unused pools, impossible rule and name combinations, disabled events, zero-chance weather or unavailable automatic Guide progress.
2. Run `/horrordirector reload`. The command reads the file again. The success message follows the tick's encounter confirmations. Check `status` and `explain` to inspect the applied settings. Minecraft's datapack `/reload` is separate.
3. Keep `mode=audit` while experimenting. To start enforcing, change it to `mode=enforce` and reload. Any simulated progress stays in audit. Use `mode=off` to disable coordination deliberately.

An invalid edit, unreadable or absent file, missing mode, or a live configuration with no usable sources leaves the current session intact. Correct the file before restarting. On a fresh launch, a missing or malformed file leaves scheduling inactive. Unsupported optional sources are skipped with warnings when others are usable. Validation cannot determine whether a story will actually trigger a gate or whether the player has already passed a dialogue sequence.

During a same-mode reload, the Director carries over Guide counts, open gates, tracked actors, storm state, native queues and existing deadlines for retained sources. Renaming a rule keeps that source's state. An already running cooldown retains its deadline. New settings govern future recoveries. Removing a source drops its tracking without killing actors or cancelling native work. Old saves without source bindings use the previous rule names on first load, so load once with the existing config before renaming rules.

Changing modes starts a fresh audit or resumes saved enforcement state. Existing managed client audio holds clear when the setting is removed or enforcement ends. The Director never writes another mod's configuration.
