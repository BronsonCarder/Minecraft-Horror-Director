# Phase 0 findings

**Target** — Minecraft Java Edition 1.21.1, Fabric, Java 21. [Reference builds](builds.json) were inspected as archives and Java bytecode. The names below identify places to test. No conclusion here establishes in-game compatibility.

## Design decisions

Use a small shared decision engine with optional adapters. Each pack supplies its own complete rule set. No inheritance or assumed membership of either pack. With no rule, leave the original behavior alone. Start with observation and count attempts, outcomes, unknown paths and active duration. Avoid logging every maintenance tick.

* Ask for permission at the point a new encounter could start. An allowed attempt can still fail the mod's own checks. Record a reservation during the attempt, confirm a start on success and release failed reservations. Charge a cooldown only for a confirmed encounter.
* Keep active behavior and cleanup running during a temporary hold. A terminal story transition can request explicit teardown where an adapter supports it. Never reactivate something another mod has disabled.
* Scope the decision to the real audience. Local effects can be per player. Changes to blocks, shared manifestations and weather can affect several players. A player origin alone cannot guarantee isolation.
* A client can select audio for a server-authorized scene. The client does not decide progression. The experimental [audio probe](../probe/README.md) currently uses a manual switch or time of day as a stand-in.

## Reference builds and risks

| Mod and declared version | Evidence in this build | First implementation or test |
| --- | --- | --- |
| From The Fog 1.9.4 | Fabric ID `watching`, plus `fromthefog` functions. Uses tagged vanilla entities, scheduled commands, advancements and world generation. | Start with the four sightings below. Verify shrine, mining and traces separately. |
| Ancient Builders 0.5.2-dev | `GuideVoice`, `EndState`, `ReleaseAftermath`, existing compatibility mixins. | Optional state provider. Count actual line sends and defer to native Release. |
| Distant Friends 0.9.5 | `DistantFriendsFabric.addFriendSpawn`, `DistantFriend.checkFriendSpawn`, `distantfriends:friend`. | Good first natural-spawn case. Verify spawn reason, saved entities, commands and overlap with player imitations. |
| White Enderman 0 | `PersistentEntitySectionManagerMixin` calls `WhiteEnderman.onEntityJoinLevel`. The replacement spawn result is discarded before returning true to cancel the original. | Decline the conversion early to preserve the vanilla Enderman. A late spawn veto can lose both. Check chunk reload. |
| Mutant Monsters 21.1.1 | `BiomeModificationsHandler` registers four mutant biome spawn entries. `SpawningPreventionHandler.onEntitySpawn` applies its own restrictions. | Opt in selected natural hostile encounters. Exclude projectiles, existing entities and player-driven transformations unless explicitly requested. Verify original spawn rates. |
| Server-Side Horror 5.3 | `CommonClass` manages fake players, footsteps, mining, jumpscares, lightning, torches and other effects. Several server mixins participate. | Gate event creation or enqueueing. Let removals and pending cleanup run. Test fake joins and block edits separately. |
| Echo Protocol 0.5.0-beta.2 | `EchoEventDirector` has a decision path, directed events, memory threads and audio residue. It also cleans up active echoes and records history. | Observe `canRunEvent`, `prepareEvent`, `spawnDirectedEvent` and `spawnThreadEvent`. Check manual events and sound-only effects. Avoid freezing recording and cleanup on a hold. |
| The Hollow 1.3.0 | `EventGate.ready/note` appears in Starter, Peek, Whisperer and PeriodicSpawner. Other directors and client audio exist independently. `SoundEngineVolumeMixin` multiplies volume by the native duck factor. | Check other starts including sleep, door and cave effects. Let native ducking run. Verify that heartbeat and world levels recover. |
| Horror Weather 1.3.0 | `HorrorWeatherSavedData.tickWeather` changes state automatically. `HorrorWeatherController.start/stop` and network sync support separate transitions. | Treat weather as shared state. Observe natural and command changes, expiry and rejoin. Prefer postponing other encounters during a storm initially. |
| Claustrophobia 1.0.3b | File says 1.0.1. Fabric metadata reports 1.0.3b. `PlayerMixin` handles local sounds and requests head/miner spawns through client packets received by `ModPackets`. | Gate local effects and authoritative spawns separately. Check FOV and visual recovery. Never identify it by filename alone. |
| Echoes of Antiquity 1.1.0 | `GravityAnchorSounds.startHum`, `GravityAnchorManager`, `VoidPedestalManager` and progression content. | Leave content alone by default. Identify a specific unwanted effect before scheduling it. Preserve item, crafting and world interactions. |

Use the project's independent pack rules to say whether an effect should count as an encounter. A mod can be a context provider, an encounter source, or both. The combined sample includes Fabric Loader minimums up to 0.19.3 from The Hollow and Fabric API 0.116.17+1.21.1 from Ancient Builders. Separate dependencies include Cloth Config, Deimos, Puzzles Lib, Forge Config API Port and GeckoLib. These archives alone are not a launchable installation.

## From The Fog 1.9.4

The scanner identifies 239 functions under `watching` and 14 under `fromthefog`. It finds 393 direct call or schedule sites and 67 advancement reward entries targeting 11 distinct functions. All scanned targets resolve. There are 160 functions reachable by literal edges from load, tick or advancement rewards. Commands, click events, saved callbacks and selectors can introduce additional behavior. The model does not simulate predicates or entity state.

| Primary role | Count | Policy to investigate |
| --- | ---: | --- |
| Config and admin | 131 | Preserve settings and maintenance. Operator sightings can invoke ordinary encounter functions. |
| Initialization and self-scheduling | 10 | Preserve setup and rearming. |
| Tracking, dispatch or state | 22 | Keep observation, native start-delay state, advancement resets and trace bookkeeping. |
| Selection | 3 | Leave native probabilities intact. |
| Start candidates | 12 | Request permission here, distinguish attempt from success. |
| Shrine and miner | 2 | Require context or selective changes. |
| Continuations and effects | 59 | Allow existing encounters to drain under a temporary hold. |
| Cleanup | 8 | Preserve removal and resets. |
| Structure helpers and diagnostics | 6 | Separate from ordinary encounter scheduling. |

### Entry points

* The three chance functions call `watching:events/sightings/{stalking,creeping,lurking}`. Sleep calls `watching:events/general/slept`, which revokes its trigger before it may call `watching:events/sightings/nightmare`. Gate the four individual starts. Blocking only a resulting armor stand misses effects such as darkness and player tags.
* The other eight candidates under `watching:events/` are `sounds/footsteps`, `door_open/create_door_ghost`, `relighting_shrine/relight`, `burning_base/try_burn`, `chilled_candles/try_douse`, `crimson_curse/try_curse`, `dreadful_donation/try_donate` and `torch_break/try_break`. Some attempts consume a daily flag even on a native probability miss. Check for repeated attempts after a denial and aggregate audit messages.
* The fire advancement leads through raycasting to `events/block_detection/technical/placed_fire/found_shrine`. This function logs a marker and can directly summon a manifestation, flash lightning and play a warning as well as invoking creeping. Keep trigger reset and marker cleanup while holding the effects. Simply skipping the entire function can strand an unlogged marker.
* `events/ghost_miner/start_mining` runs from the one-second loop and from a scheduled continuation. Trace the initiating call and existing ghostMiner marker. Unconditional cancellation could interrupt the sequence. Scheduled commands can lose their player origin.
* `main/reload` establishes configuration, schedules three short loops and five daily resets. A sixth daily loop is started separately by auto-configuration. The 40- and 600-tick loops currently only reschedule themselves. Keep all nine intact. Several marker-driven events have no startedEvents check. Changing that score alone is insufficient.
* Structure templates, worldgen definitions and structure helpers can leave evidence before any active sighting. A story requiring a pristine world needs separate worldgen review. The pack also replaces four vanilla armor-stand break files. Keep unrelated audio layers in their existing priority order.

## Ancient Builders 0.5.2-dev

The ordinary line path is `AncientBuildersMod → GuideVoice.tick → GuideVoice.sendGuideLine → ServerPlayerEntity.method_43496(Text)`. The last invocation occurs once at bytecode offset 159. The visible speaker can change with clarity. Counting by rendered chat text would be fragile. The intro uses a separate `GuideIntroScene.say` path.

`GuideCadence.due` tests for one tick remaining. The timer is reset for the next interval. `EndState` saves this countdown per player as `guideTicks`. There is no historical send tally on this path. Observe a completed ordinary send and persist the count by world and player UUID. This indicates a server send, never proof a human saw it. Do not count the intro, arbitrary chat or ticks. A future provider callback can replace the version-specific hook.

A new world can start at zero. For an existing world, offer an explicit seed or a separate milestone. Never invent a historical count. The recurring path requires `EndContent.singlePlayer`, enabled Guide messages and pre-Ascension state. Warn on unreachable gates, including dedicated servers or worlds already past the recurring phase. Survival Horror must run with the provider absent.

For terminal suppression, read `ReleaseAftermath.active(server)` when configured. It checks the enabled flag and any saved player in RELEASE at 40 or more ending ticks. Existing function and spawn mixins use `class_8862.method_54851` and `class_3218.method_14175` per the packaged refmap. These establish interception candidates only. Existing suppression covers both Fog namespaces and specific manifestations. Preserve its authority and cleanup for Echo Protocol and Server-Side Horror. Temporary scheduling must never undo Release.

## In-game checks still open

1. Run the unconfigured baseline with no story provider. Observe attempts without intercepting them. Compare counts against an equivalent control world.
2. In a disposable world, hold sightings through sleep, shrine creation and repeated block placement. Confirm no manifestations, stale tags, orphaned markers or lost trigger resets. Reopen, repeat and test a resource/data reload. Check native settings and all timers.
3. Confirm cleanup when a hold begins during an encounter. Check miner callbacks and the active sighting's delayed model setup.
4. Gate on the first N ordinary sends in a fresh single-player story world. Save at N−1, reload, cross N, trigger Release, save and reopen. Test a missing provider and an unreachable threshold separately.
5. Run the client audio checks with real replacement packs and the other audio systems enabled. Verify a second player or a second world does not inherit the first player's state.

Phase 0 does not install gameplay hooks. The next implementation target is an opt-in, observable permission check with deterministic tests for simultaneous attempts, failed attempts, exclusivity, coexistence, cooldowns and reload.
