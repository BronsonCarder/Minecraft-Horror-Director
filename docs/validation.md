# Horror Director · validation handoff

**Scope** — Minecraft 1.21.1 on Fabric, branch `phase-0-investigation`. Run this plan against the exact revision under review. Both full packs still need testing. Keep packaging and release work for the return pass.

## Before running Minecraft

1. Record the commit, Java version, Loader, Fabric API, mod versions, other datapacks and relevant configs. Use separate disposable copies of Ancient Builders and Survival Horror. Back up the test configs before accelerating anything. Keep the real worlds untouched.
2. Run the checks below with Java 21, Gradle 8.12.1 and Python 3.11 or later. The last command needs only the eleven reference mods in the indicated folder. Compare changes against [the known versions and hashes](builds.json) before interpreting mismatches.
3. Inspect the remapped JAR in `build/libs`. Only Horror Director should be present. The fake optional targets under `src/test` and the audio probe must be absent. Test with the real third-party JARs and their dependencies. The reference set alone cannot launch either pack.
4. Use a copy of one complete example as `config/horrordirector.conf`. Use `/horrordirector validate` and `/horrordirector reload` for Director edits. Restart for startup, persistence or mod changes. Use an operator with permission level 2. Snapshot `/horrordirector status` before and after each action. Check the server log for mixin errors or skipped sources.

```sh
gradle --no-daemon --max-workers=2 clean check remapJar
python tools/check.py
python tools/check.py /path/to/reference-mods
```

The Gradle suite checks the transformed client sound system and server classes, persistence, optional-mod absence and synthetic injection targets. Static inspection checks the real JARs without executing them. A passing build alone cannot confirm live interactions.

## Run the smallest useful comparison first

Use a fresh test world at the same location and settings for each comparison. Enable cheats for commands. Run a control without Horror Director, then with no config, then with the example in audit and enforce modes. In audit, native events can still happen even when a denial counter increments. In enforce, distinguish a denial from a permitted attempt that failed native placement. Use active entities and visible effects alongside counters.

### Ancient Builders

Use [the story example](../examples/ancient-builders.conf). For faster observations, set `guideMessageMinSeconds` and `guideMessageMaxSeconds` to 20 in the **test copy** of `config/ancientbuilders-end.json`. Enable `guideMessagesEnabled`. Stay in an integrated, single-player, pre-Ascension world. Use a fresh save for the natural progression case. Preserve a separate copy for admin tests.

| Case | Action | Expected result |
| --- | --- | --- |
| AB1 | Play through the intro. Check `/horrordirector guide get @s` after each ordinary line. | Intro and chat have no effect. Each recurring line adds one regardless of speaker text. |
| AB2 | Stop at two actual sends, save, reopen, inspect the count and trigger a sighting before the third. | Two persists. Enforce reports `fog.GUIDE_PENDING` with no new stand. Audit allows the attempt and starts a fresh simulation after reopening. |
| AB3 | Let the third ordinary line arrive. With no active visitor or recovery, retry the same sighting. | A native attempt is allowed. A surviving stand produces `STARTED`. A placement failure produces `FAILED` without recovery. No encounter is forced by the third line. |
| AB4 | On the admin copy, use `/horrordirector guide set @s 2` and then `3`. Repeat on a legacy save with a saved manual flag. | The count changes without sending chat or altering story progress. A saved flag cannot bypass the automatic condition. Audit counts never transfer to enforce. |
| AB5 | Try a second world and a dedicated server. For a two-player test seed two and one sends, then three for one recipient. | Worlds are independent. Counts never pool. The first qualifying recipient unlocks the shared world. A dedicated server warns about automatic progress. |
| AB6 | Enter Release on a separate copy with native aftermath and Fog integration enabled. Wait at least 40 ending ticks. Try an eligible start and reopen the save. | The native veto and cleanup still win. No revived manifestation. A native veto can precede Director counters. |

### From The Fog

Exercise the four ordinary starts by running the following commands one at a time. Reset between cases or wait out the previous encounter and recovery. Repeat with natural starts and sleep so the calling context is covered.

```mcfunction
/function watching:events/sightings/creeping
/function watching:events/sightings/stalking
/function watching:events/sightings/lurking
/function watching:events/sightings/nightmare
```

| Case | Action | Expected result |
| --- | --- | --- |
| F1 | Hold the story gate. Sleep twice and attempt all four starts. | No new manifestation, darkness or stale player tags from the blocked starts. Sleep can rearm. |
| F2 | With shrine surprise enabled, light a real valid shrine before unlock, including a repeat near a second shrine. Inspect markers before and after. | No direct summon, warning or shrine lightning. The new trace becomes logged. No orphan trace. Adjacent markers stay intact. |
| F3 | Unlock and activate a new shrine. Test both native surprise settings. | The native outcome remains possible. A direct shrine stand replacing a creeping stand should count once. Capture both UUIDs if it fails. |
| F4 | Check door ghosts, footstep starts, shrine relighting and the five daily effects while held. Repeat after unlock. | Blocked actions leave the world unchanged. Native daily roll flags advance, then reset normally. No repeated deferred bursts. |
| F5 | Start a ghost miner, then lower the count. Repeat with footsteps. | Existing scheduled callbacks finish and clean up. A fresh player-sourced start waits. No stranded miner or sound marker. |
| F6 | Reload datapacks and then save during an active sighting and again during recovery. | Schedules remain armed. A restored anchor gets up to 100 ticks to load. Closing the gate never deletes it. Recovery deadlines survive restart. |

Useful selectors include `@e[type=minecraft:armor_stand,tag=herobrineEntity]` and `@e[type=minecraft:marker,tag=fireTrace,tag=onShrine,tag=!logged]`. Check them in the relevant dimension after the function chain finishes. A structure generated by the world seed can exist even with every managed start held.

### Survival Horror and optional rules

Use [the independent survival example](../examples/survival-horror.conf) without Ancient Builders. Copy selected [optional blocks](../examples/optional-rules.conf) into the test config for the applicable mods. Keep an unchanged copy for comparison.

| Case | Action | Expected result |
| --- | --- | --- |
| S1 | Let Distant Friends spawn naturally, then try Fog. Reverse the order. Repeat with distinct groups. | Shared groups exclude both ways through recovery. Distinct groups allow overlap. Commands and eggs cannot demonstrate natural spawn control. |
| S2 | Force a failed placement and an ordinary chunk unload. Rejoin during recovery. | Failed attempts release the reservation by tick end. Confirmed unloads start recovery. No permanent block. |
| S3 | In the test instance set `white_enderman_chance` to 1.0. First disable the conversion rule with `white.enabled=false`, then enable it. Compare vanilla and converted entity IDs. | A denied roll leaves one original Enderman. An allowed successful conversion leaves one replacement and one tracked UUID. Check failed placements, commands and chunk reload separately. |
| S4 | Exercise natural mutant creeper, enderman, skeleton and zombie spawns with a busy group and then a free group. | Only the configured natural types are managed. Existing mobs, transformations and unrelated types stay native. |
| S5 | Remove one optional source at a time. Check a malformed config on a separate copy. | Unavailable sources are skipped. Invalid config leaves scheduling off and logs the error. An unmet Guide threshold still applies when its rule is present and the story provider is missing. |

### Horror Weather, Echo Protocol and The Hollow

Start with the example storm rule. For W1–W3 use `storm.chanceByDay=0:100` to isolate gates and cleanup. Add [the optional Echo and Hollow blocks](../examples/optional-rules.conf) for those cases. Test each in isolation before combining the three. Use shared `visitor` groups for conflicts. Assign the storm to `sky` in a second run to allow weather overlap. Read [the timing notes](native-events.md) before interpreting large readiness counts.

| Case | Action | Expected result |
| --- | --- | --- |
| W1 | Start `/weather blood_rain` in the Overworld, change to `/weather broken_thunder`, save during the storm, reopen and use `/weather clear`. Check native visuals, damage and player rejoin. | One continuous active period. Only the final clear starts recovery. No duplicate start on a type change, no stale hold after clearing. |
| W2 | Add `storm.gate=test`. Wait for a natural storm with weather cycling on, watch `storm.due.GATE_CLOSED`, then run `/horrordirector gate test open`. Close the gate during rain. Repeat in audit. | Enforce waits just before onset, then permits the native transition. Active rain can expire normally. Audit leaves the timing alone. A command start alone cannot test this case. |
| W3 | Compare vanilla rain and a mod storm in another dimension against Overworld Horror Weather. Change the Overworld storm group to `sky` and retry a Fog start. | Only the Overworld mod storm occupies the group. Distinct groups allow overlap. |
| E1 | Use the pack's automatic event settings. Close an `echo.gate=test` gate before a due event. Check ongoing recording and memory activity, then reopen. Exercise directed, memory thread and Original routes. | No new automatic event through the held check. Recording and cleanup continue. A ready check without a spawn costs no cooldown. Forced commands do not demonstrate suppression. |
| E2 | Trigger a paired contradiction. Check `tracked echoes`, remove one, then let the second finish. Try a visitor during both stages and during recovery. Repeat across restart and during Ancient Builders Release. | One occupied group through both entities. One deadline from the final disappearance. Missing echoes release on reconciliation. Native Release retains control. |
| E3 | Exercise rejected and successful automatic audio residue, then a forced audio preview. | Only successful unforced playback initiates an audio gap. No permanent active echo. |
| H1 | In the test copy enable Hollow director logging. Exercise ordinary door peek, starter and periodic attempts with `hollow.gate=test` closed, then open. Include a missed roll. | A native veto remains a veto. No gap for eligibility alone. Each confirmed success starts recovery from that tick. |
| H2 | Set `whisperJumpscareChance` to 0 and then 1 in separate test runs. Let a scheduled whisper fire in each, without forcing the debug path. | Both the whisper alone and the whisper with a jumpscare add exactly one start each. Audio returns to its normal level. |
| H3 | Compare an armed or forced scare and an unrelated sleep or cave event with the automatic cases. Change the day clock during recovery. | Paths bypassing EventGate stay native. Day changes never skip the Director's game-tick deadline. |
| X1 | Run all three with both profiles. Remove each optional mod, then try an unsupported version in a disposable instance when available. | Absent or mismatched sources warn and skip. Remaining rules still operate. No missing-class or injection errors. |

### Server-Side Horror and Claustrophobia

Run these in each pack that contains the corresponding mod. Use the optional blocks unchanged for the first audit run. Repeat in enforce mode with the indicated test gates. The Server-Side Horror commands share the same entry points as natural events. Use command completion for arguments and verify results in the world, since feedback can report an attempt that was denied.

| Case | Action | Expected result |
| --- | --- | --- |
| V1 | Close `visitors.gate=test`. Try `/addFakeJoiner` and `/spawnFakePlayer`. Open the gate and retry separately. Include one automatic talking join. | No new visitor while held. Each admitted visitor occupies its group even if no entity UUID is visible. Check chat, tab, `/listFakeJoiner` and status. |
| V2 | Close the gate after admission. Allow natural departure, try `/removeFakeJoiner`, then repeat with Ancient Builders Release. Save and reopen while occupied. | Cleanup stays native. The final departure starts one gap. After restart an empty map cannot leave a permanent hold. Release remains authoritative. |
| V3 | Try `/fakeMining` and `/fakeSteps` with and without a valid path. Use `/breakTorches` and `/replaceTorches` in a disposable torch-lined room. Shut the gate halfway through a queue. | Empty attempts cost nothing. Accepted work finishes. No additional queue starts during the hold. Recovery begins after the final queued action. |
| V4 | Test lightning, particle scares, fire, signs, heads and scary sounds with `scares.gate=test` closed. Open it after a denied strike, then try a fresh strike. Compare a failed sign placement and a successful sound. | Denied lightning cannot accumulate or fire on unlock. A failed native check costs nothing. A successful instant effect creates one gap. Verify traps and leaf removal remain independent. |
| V5 | Allow effects and close only the visitor gate. Trigger a torch action with a secondary appearance. Repeat with both gates open. | A held visitor does not cancel the torch edits. An admitted secondary appearance may coexist with its parent. A subsequent unrelated visitor waits for both recoveries. |
| C1 | Set `cave.gate=test`. Exercise both native underground scare requests with the gate closed, then open. Compare against a direct summon and a failed request. | Only packet-driven head and miner starts are gated. Only the matching actor surviving to tick end is tracked. A command summon and failed request cannot start a gap. |
| C2 | Keep `cave.includeEffects=false` first. Then set it to `true`, restart, close the gate and play the four [listed cues](native-events.md) with `/playsound`. Compare `minecraft:ambient.cave`, `claustrophobia:jumpscare` and an already playing sample. Repeat in audit. | Only new matching sounds on a cooperating client are skipped during an enforced hold. Check normal FOV recovery. Admitted actors keep their cues. Verify the same with the replacement packs enabled. |
| C3 | Join during a hold, then open the gate. Reconnect or enter another world with no rule. Where possible, compare with a client lacking Horror Director on a dedicated server. | Supported clients receive current state, recover after unlock and retain no stale hold after disconnect. Other clients continue hearing local cues. The server still controls the requests. |
| X2 | In Ancient Builders only, add `cave.guideMessages=3`. Compare two and three sends, then run Survival Horror with no Guide condition. In both packs check a busy storm or Fog group. | The story threshold and group availability must both pass. Survival Horror works without a story provider. |
| X3 | With Echoes of Antiquity installed, operate a Gravity Anchor, sift, interact with the Void Pedestal and use a Chorus Husk egg while another group is busy. | Gameplay and feedback match the control. These interactions have no scheduler rule. |

### Escalation and shared names

In a disposable copy, use the examples in [the pacing and cast guide](native-events.md). Use the same test name across all three paths, picked from accounts you intend to use. Verify the name in game and on the stored Distant Friend profile when available. A missing skin alone is inconclusive.

| Case | Action | Expected result |
| --- | --- | --- |
| W4 | Use `storm.chanceByDay=0:0` in enforce. Let a natural start come due. Check the next ticks and activate a command storm. Repeat in audit. | Each eligible miss causes one `storm.roll.MISSED`. Enforce starts a fresh dry interval without charging a gap. Commands still work. Audit lets the real storm through and leaves the simulated group free. |
| W5 | Use `0:0,1:100` and a manual gate on a new save. Sleep and change daylight. Let 24,000 game ticks elapse, reopen, then open the gate on a due storm. | The percentage follows elapsed time across reload. A held storm cannot accumulate rolls. After unlock the next eligible onset passes once at 100%. |
| W6 | Run `python tools/check.py --weather examples/ancient-builders.conf` and repeat for Survival Horror. Change just one copy to `0:0` and try again. | Initial projections agree. Zero percent produces no starts. The other file stays independent. |
| N1 | Assign one name to all three rules. Compare audit and enforce. Trigger a natural Distant Friend with a matching custom texture. Test an egg, refresh the cache and repeat. | Only the natural choice in enforce uses the list. Matching texture data survives. The underlying list and native egg behavior remain unchanged. |
| N2 | Test an automatic scripted fake join with recognizable dialogue. Compare a previously seen player join and a manually named `/addFakeJoiner`. | The scripted event uses the chosen name with its original speech. The other two paths keep their native names. |
| N3 | Leave `impostorName` blank in The Hollow. Observe one complete impostor event. Set an explicit name and retry. | Every enabled tab, join, chat and departure reference agrees. An explicit name wins on the second run. |
| N4 | Try multiple names including one online player, a separate pool for one source, all names online, and a world without assignments. | Chat selections skip busy pool entries. With no available candidate the mod resumes native choice. No cross-world leakage, stale name overrides or edits to other mods’ configs. |

### Phase 6 curator tools

Run the [curator example](curator-tools.md) in disposable copies of both packs. Record the first and last history lines, active rules and tick deadlines before each reload.

| Case | Action | Expected result |
| --- | --- | --- |
| P1 | With a closed Fog gate, two of three Guide sends and a busy storm, run `explain fog` twice. Clear the storm and retry. | Both hard conditions and the storm appear together. Recovery shows remaining ticks. Inspections create no reservations, rolls, history rows or count changes. |
| P2 | Exercise a rejected, failed and confirmed start in audit and enforce. Run `history` and `history rule fog 5`. Wait on a repeatedly denied storm. | Audit reports prospective denials. The trace distinguishes attempts from confirmations. Consecutive identical checks collapse. Filtering and newest-first ordering work. |
| P3 | Save malformed values, contradictory name windows, duplicate rules and an empty file in turn. Try validate and reload. Restore a good file. | Errors leave the previous session running. Only reload applies the corrected file. No Director edit changes the pack file. |
| P4 | Remove a mod in a test copy. Include an unused pool and a rule that unlocks after its assigned name retires. Try a Guide condition without a provider. | Validation reports the skipped source and configuration conflicts. Other usable rules can run. A missing provider never grants Guide progress. |
| P5 | Rename an active rule, change a cooling rule's duration and reload during a tick with a pending start. Check an Echo pair, virtual visitor and active storm. | Pending work settles once. Retained sources stay occupied until normal cleanup. Existing deadlines and chapter progress survive. Future recoveries use new settings. |
| P6 | Set temporary Guide progress in audit, reload audit, switch to enforce, then disable during a held cave sound. Rejoin and re-enable. | Audit retains its own progress only until a mode switch. Enforce resumes its own save. The client hold clears without a reconnect. |
| P7 | Run the example cast in each pack. Toggle `quarry` and `departure`, cross day and Guide boundaries, then lower the Guide count. | Only eligible names enter new draws. Current actors keep their identity. The Survival Horror example requires no Guide source. |
| P8 | Temporarily remove the always-available member and test a chapter with an empty list. Repeat in audit. | Enforce holds natural Friends and scripted joins. Other visitor paths and Hollow's fallback remain usable. Audit permits native behavior without reserving a group for an empty choice. |

## What to return

For each case report pass, fail or untested, the exact input and observed result. Include the revision, pack versions, changed test settings, relevant counter deltas and minimal log excerpts. For a failure, provide a short repeatable sequence and identify the smallest set of mods that reproduces it. Flag any instance of an extra or lost entity, persistent suppression after unlock, stuck cleanup, incorrect story count or a Release override. Restore accelerated settings before judging pacing.

Keep [audio probe checks](../probe/README.md) separate and use the actual Analog Horror Music and Ambiance packs if available.
