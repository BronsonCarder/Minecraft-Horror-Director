package dev.horrordirector.fabric;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.horrordirector.compat.OptionalMods;
import dev.horrordirector.compat.FriendRoster;
import dev.horrordirector.core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.EntityType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class HorrorDirector implements ModInitializer {
    private static final System.Logger LOG = System.getLogger("HorrorDirector");
    private static final Map<MinecraftServer,Session> SESSIONS = new ConcurrentHashMap<>();

    private static final Map<MinecraftServer,Boolean> AUDIO_HOLDS = new ConcurrentHashMap<>();

    private record PendingReload(ConfigReview review, ServerCommandSource source) {}
    private static final Map<MinecraftServer,PendingReload> RELOADS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer,ConfigReview> REPORTS = new ConcurrentHashMap<>();

    private record Session(EncounterEngine engine, DirectorState save, boolean fog, boolean natural, boolean white,
                           Map<String,NamePool> pools, FriendRoster friends, Map<String,String> bindings) {
        void sync() { if (save != null) save.update(engine.state(),bindings); }
    }

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(HorrorDirector::start);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SESSIONS.remove(server);
            REPORTS.remove(server);
            RELOADS.remove(server);
            AUDIO_HOLDS.remove(server);
        });
        PayloadTypeRegistry.playS2C().register(CaveAudio.ID, CaveAudio.CODEC);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Session s = SESSIONS.get(server);
            if (s != null && s.engine().usesCaveSounds())
                sendAudio(handler.player, AUDIO_HOLDS.getOrDefault(server, false));
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            Session s = SESSIONS.get(world.getServer());
            if (s == null) return;
            if (s.fog() && entity.getType() == EntityType.ARMOR_STAND)
                s.engine().armorStandLoaded(entity.getUuid(),entity.getCommandTags());
            if (s.white() && Profile.WHITE_TYPE.equals(Registries.ENTITY_TYPE.getId(entity.getType()).toString()))
                s.engine().whiteLoaded(entity.getUuid());
            if (s.engine().awaitingCave())
                s.engine().caveLoaded(Registries.ENTITY_TYPE.getId(entity.getType()).toString(), entity.getUuid());
        });
        ServerTickEvents.END_SERVER_TICK.register(HorrorDirector::finishTick);
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> registerCommands(dispatcher));
    }

    static void registerCommands(com.mojang.brigadier.CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("horrordirector").requires(source -> source.hasPermissionLevel(2))
                .then(literal("status").executes(ctx -> status(ctx.getSource())))
                .then(literal("validate").executes(ctx -> configuration(ctx.getSource(),false)))
                .then(literal("reload").executes(ctx -> configuration(ctx.getSource(),true)))
                .then(literal("explain").then(argument("rule", StringArgumentType.word()).executes(ctx ->
                        explain(ctx.getSource(),StringArgumentType.getString(ctx,"rule")))))
                .then(literal("history").executes(ctx -> history(ctx.getSource(),"",10))
                    .then(argument("count",IntegerArgumentType.integer(1,50)).executes(ctx ->
                            history(ctx.getSource(),"",IntegerArgumentType.getInteger(ctx,"count"))))
                    .then(literal("rule").then(argument("rule",StringArgumentType.word())
                        .executes(ctx -> history(ctx.getSource(),StringArgumentType.getString(ctx,"rule"),10))
                        .then(argument("count",IntegerArgumentType.integer(1,50)).executes(ctx ->
                                history(ctx.getSource(),StringArgumentType.getString(ctx,"rule"),
                                        IntegerArgumentType.getInteger(ctx,"count")))))))
                .then(literal("guide")
                    .then(literal("get").then(argument("player", EntityArgumentType.player()).executes(ctx ->
                            showGuide(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player")))))
                    .then(literal("set")
                    .then(argument("player", EntityArgumentType.player())
                        .then(argument("count", IntegerArgumentType.integer(0)).executes(ctx ->
                            seedGuide(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player"),
                                    IntegerArgumentType.getInteger(ctx, "count")))))))
                .then(literal("gate").then(argument("name", StringArgumentType.word())
                    .then(literal("open").executes(ctx -> gate(ctx.getSource(), StringArgumentType.getString(ctx,"name"),true)))
                    .then(literal("close").executes(ctx -> gate(ctx.getSource(), StringArgumentType.getString(ctx,"name"),false))))));
    }

    private static void finishTick(MinecraftServer server) {
        Session current = SESSIONS.get(server);
        if (current != null) {
            current.engine().endTick(server.getOverworld().getTime(), id -> {
                for (ServerWorld world : server.getWorlds()) {
                    var entity = world.getEntity(id);
                    if (entity != null && entity.isAlive()) return true;
                }
                return false;
            });
            current.sync();
        }
        // A command may come from inside a function or a native spawn handler.
        // Commit only after this tick's reservations and observations have settled.
        PendingReload pending = RELOADS.remove(server);
        if (pending != null) {
            try {
                install(server,pending.review());
                feedback(pending.source(),"Horror Director reloaded. " + pending.review().summary());
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.ERROR,"Could not apply Horror Director settings",ex);
                pending.source().sendError(Text.literal("Reload failed. Check the server log."));
            }
        }
        Session next = SESSIONS.get(server);
        boolean audio = next != null && next.engine().usesCaveSounds();
        Boolean previous = AUDIO_HOLDS.get(server);
        if (!audio && previous == null) return;
        boolean held = audio && next.engine().holdCaveSounds(server.getOverworld().getTime());
        if (audio) AUDIO_HOLDS.put(server,held);
        else AUDIO_HOLDS.remove(server);
        if (!Objects.equals(previous,held))
            for (var player : server.getPlayerManager().getPlayerList()) sendAudio(player,held);
    }

    private static String unavailable(String id) {
        if (id.startsWith(Profile.NATURAL)) {
            var type = Identifier.tryParse(id.substring(Profile.NATURAL.length()));
            return type != null && Registries.ENTITY_TYPE.containsId(type) ? null : "Missing entity for " + id;
        }
        return switch (id) {
            case Profile.FOG -> OptionalMods.installed("watching","1.9.4") ? null : "Requires From The Fog 1.9.4";
            case Profile.WHITE -> OptionalMods.white() && Registries.ENTITY_TYPE.containsId(Identifier.of(Profile.WHITE_TYPE))
                    ? null : "Requires White Enderman 0 and its conversion entity";
            case Profile.WEATHER -> OptionalMods.weather() ? null : "Requires Horror Weather 1.3.0";
            case Profile.ECHO -> OptionalMods.echo() ? null : "Requires Echo Protocol 0.5.0-beta.2";
            case Profile.HOLLOW -> OptionalMods.hollow() ? null : "Requires The Hollow 1.3.0";
            case Profile.VISITORS, Profile.SCARES -> OptionalMods.serverHorror() ? null : "Requires Server-Side Horror 5.3";
            case Profile.CAVE -> OptionalMods.cave() ? null : "Requires Claustrophobia 1.0.3b";
            default -> "Unsupported source " + id;
        };
    }

    private static ConfigReview inspect(MinecraftServer server, boolean live) throws IOException {
        var path = FabricLoader.getInstance().getConfigDir().resolve("horrordirector.conf");
        if (Files.notExists(path)) {
            if (live) throw new IOException("Missing config/horrordirector.conf");
            return null;
        }
        return ConfigReview.inspect(Files.readAllLines(path), HorrorDirector::unavailable,
                OptionalMods.friends(), OptionalMods.guide() && !server.isDedicated(), live);
    }

    private static void start(MinecraftServer server) {
        try {
            var review = inspect(server,false);
            if (review != null) install(server,review);
        } catch (IOException | IllegalArgumentException ex) {
            LOG.log(System.Logger.Level.ERROR,"Invalid horrordirector.conf. Scheduling disabled for this session.",ex);
        }
    }

    private static void install(MinecraftServer server, ConfigReview review) {
        for (String warning : review.warnings()) LOG.log(System.Logger.Level.WARNING,warning);
        if (!review.running()) {
            SESSIONS.remove(server);
            REPORTS.put(server,review);
            return;
        }
        Profile active = review.active();
        var sources = active.sources();
        var saved = active.mode() == Schedule.Mode.ENFORCE
                ? server.getOverworld().getPersistentStateManager().getOrCreate(DirectorState.TYPE,"horrordirector")
                : null;
        var bindings = active.ruleNames();
        var prior = saved == null ? Schedule.State.EMPTY : saved.snapshot(bindings);
        Session previous = SESSIONS.get(server);
        var engine = previous == null ? new EncounterEngine(active,prior) : previous.engine().reload(active,prior);
        var pools = active.mode() == Schedule.Mode.ENFORCE ? active.namePools() : Map.<String,NamePool>of();
        var replacement = new Session(engine,saved,sources.containsKey(Profile.FOG),
                sources.keySet().stream().anyMatch(id -> id.startsWith(Profile.NATURAL)),sources.containsKey(Profile.WHITE),
                pools,FriendRoster.create(pools.get(Profile.FRIEND)),bindings);
        replacement.sync();
        SESSIONS.put(server,replacement);
        REPORTS.put(server,review);
        LOG.log(System.Logger.Level.INFO,"Horror Director " + review.summary() + " " + sources.keySet());
    }

    private static void feedback(ServerCommandSource source, String line) {
        source.sendFeedback(() -> Text.literal(line),false);
    }

    private static int configuration(ServerCommandSource source, boolean reload) {
        var server = source.getServer();
        try {
            var review = inspect(server,true);
            feedback(source,"Config on disk | " + review.summary());
            for (String warning : review.warnings()) feedback(source,warning);
            if (reload) {
                if (RELOADS.putIfAbsent(server,new PendingReload(review,source)) != null) {
                    source.sendError(Text.literal("A reload is already pending for this tick."));
                    return 0;
                }
                feedback(source,"Settings accepted for the end of this tick.");
            }
            return 1;
        } catch (IOException | IllegalArgumentException ex) {
            source.sendError(Text.literal("Configuration unchanged. " + ex.getMessage()));
            return 0;
        }
    }

    private static int explain(ServerCommandSource source, String rule) {
        var server = source.getServer();
        Session session = SESSIONS.get(server);
        ConfigReview review = REPORTS.get(server);
        if (review != null && review.skipped().containsKey(rule)) {
            feedback(source,rule + " skipped. " + review.skipped().get(rule));
            return 1;
        }
        if (session == null || !session.bindings().containsValue(rule)) {
            source.sendError(Text.literal(session == null ? "Director inactive. Try /horrordirector validate"
                    : "Unknown rule " + rule + ". Configured rules " + new TreeSet<>(session.bindings().values())));
            return 0;
        }
        for (String line : session.engine().explain(rule,server.getOverworld().getTime())) feedback(source,line);
        if (session.engine().usesGuide()) feedback(source,"Guide" + guideInfo(server,session));
        return 1;
    }

    private static int history(ServerCommandSource source, String rule, int limit) {
        Session session = SESSIONS.get(source.getServer());
        if (session == null) {
            source.sendError(Text.literal("Director inactive. Try /horrordirector validate"));
            return 0;
        }
        var rows = session.engine().history(rule,limit);
        feedback(source,session.engine().profile().mode() + " | " + rows.size() + " recent entries, newest first");
        for (String line : rows) feedback(source,line);
        return 1;
    }

    private static void sendAudio(ServerPlayerEntity player, boolean held) {
        if (ServerPlayNetworking.canSend(player, CaveAudio.ID))
            ServerPlayNetworking.send(player, new CaveAudio(held));
    }

    public static boolean beginCave(MinecraftServer server, String type) {
        Session s = SESSIONS.get(server);
        return s == null || s.engine().beginCave(type, server.getOverworld().getTime());
    }

    public static void closeCave(MinecraftServer server) {
        Session s = SESSIONS.get(server);
        if (s != null) s.engine().closeCave();
    }

    // CommonClass has a mix of server and player signatures. All its native starts
    // are synchronous. Never consult another world's state from an unrelated thread.
    public static boolean serverReady(String source, String action) {
        for (var server : SESSIONS.keySet()) {
            if (server.isOnThread()) return SESSIONS.get(server).engine().events()
                    .serverReady(source, action, server.getOverworld().getTime());
        }
        return true;
    }

    public static void serverStarted(String source, Predicate<MinecraftServer> live) {
        for (var server : SESSIONS.keySet()) {
            if (!server.isOnThread()) continue;
            SESSIONS.get(server).engine().events().serverStarted(source,
                    live == null ? null : () -> live.test(server), server.getOverworld().getTime());
            return;
        }
    }

    public static List<?> friendNames(MinecraftServer server, List<?> original) {
        Session s = SESSIONS.get(server);
        return s == null || s.friends() == null ? original : s.friends().overlay(original,
                s.engine().names(Profile.FRIEND,server.getOverworld().getTime()));
    }

    public static boolean scriptedJoinAvailable(MinecraftServer server) {
        Session s = server == null ? null : SESSIONS.get(server);
        return s == null || !server.isOnThread() || s.engine().scriptedJoinAvailable(server.getOverworld().getTime(),
                name -> server.getPlayerManager().getPlayer(name) != null);
    }

    public static String castName(MinecraftServer server, String source, String original) {
        Session s = server == null ? null : SESSIONS.get(server);
        var pool = s == null ? null : s.pools().get(source);
        if (pool == null || !server.isOnThread()) return original;
        return NamePool.pick(s.engine().names(source,server.getOverworld().getTime()),ThreadLocalRandom.current(),
                name -> server.getPlayerManager().getPlayer(name) != null, original);
    }

    public static NativeEvents.StormStart stormDue(MinecraftServer server) {
        Session s = SESSIONS.get(server);
        return s == null ? NativeEvents.StormStart.ALLOW
                : s.engine().events().stormDue(server.getOverworld().getTime(), () -> ThreadLocalRandom.current().nextInt(100));
    }

    public static void stormObserved(MinecraftServer server, boolean active) {
        Session s = SESSIONS.get(server);
        if (s != null) s.engine().events().storm(active, server.getOverworld().getTime());
    }

    public static boolean echoReady(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        Session s = server == null ? null : SESSIONS.get(server);
        return s == null || s.engine().events().echoReady(player.getUuid(), server.getOverworld().getTime());
    }

    public static void echoRegistered(ServerPlayerEntity player, UUID id) {
        MinecraftServer server = player.getServer();
        Session s = server == null ? null : SESSIONS.get(server);
        if (s != null) s.engine().events().echoRegistered(player.getUuid(), id,server.getOverworld().getTime());
    }

    public static void echoAudio(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        Session s = server == null ? null : SESSIONS.get(server);
        if (s != null) s.engine().events().echoAudio(player.getUuid(), server.getOverworld().getTime());
    }

    // The Hollow supplies only a UUID and a day clock. Resolve ownership on the current
    // server thread and use the same monotonic game clock as every other rule.
    private static MinecraftServer hollowServer(UUID player) {
        for (var entry : SESSIONS.entrySet()) {
            var server = entry.getKey();
            if (server.isOnThread() && entry.getValue().engine().events().usesHollow()
                    && server.getPlayerManager().getPlayer(player) != null) return server;
        }
        return null;
    }

    public static boolean hollowReady(UUID player) {
        var server = hollowServer(player);
        return server == null || SESSIONS.get(server).engine().events().hollowReady(player, server.getOverworld().getTime());
    }

    public static void hollowFired(UUID player) {
        var server = hollowServer(player);
        if (server != null) SESSIONS.get(server).engine().events().hollowFired(player, server.getOverworld().getTime());
    }

    public static boolean allowFunction(ServerCommandSource source, Identifier id) {
        if (!id.getNamespace().equals("watching") || !id.getPath().startsWith("events/")) return true;
        MinecraftServer server = source.getServer();
        Session s = SESSIONS.get(server);
        if (s == null || !s.fog()) return true;
        boolean allow = s.engine().function(id.getNamespace(), id.getPath(), server.getOverworld().getTime(),
                source.getPlayer() != null);
        if (!allow && id.getPath().equals(EncounterEngine.SHRINE)) logShrineMarker(source);
        return allow;
    }

    // Preserve the trace bookkeeping at the start of found_shrine. The upstream function already
    // revoked the advancement and reset the raycast. Mark only a newly detected shrine in reach.
    private static void logShrineMarker(ServerCommandSource source) {
        var pos = source.getPosition();
        source.getWorld().getEntitiesByType(EntityType.MARKER, Box.of(pos, 12.01, 12.01, 12.01),
                marker -> EncounterEngine.isShrineTrace(marker.getCommandTags(), marker.squaredDistanceTo(pos)))
                .stream().min(Comparator.comparingDouble(marker -> marker.squaredDistanceTo(pos)))
                .ifPresent(marker -> marker.addCommandTag("logged"));
    }

    public static void guideSent(ServerPlayerEntity player) {
        var server = player.getServer();
        Session s = server == null ? null : SESSIONS.get(server);
        if (s != null && s.engine().guideSent(player.getUuid())) s.sync();
    }

    public static boolean allowWhite(ServerWorld world, UUID original) {
        Session s = SESSIONS.get(world.getServer());
        return s == null || !s.white() || s.engine().whiteConversion(original, world.getServer().getOverworld().getTime());
    }

    public static boolean allowNatural(ServerWorld world, MobEntity mob) {
        Session s = SESSIONS.get(world.getServer());
        return s == null || !s.natural() || s.engine().natural(Registries.ENTITY_TYPE.getId(mob.getType()).toString(),
                mob.getUuid(), world.getServer().getOverworld().getTime());
    }

    private static int showGuide(ServerCommandSource source, ServerPlayerEntity player) {
        Session s = SESSIONS.get(source.getServer());
        if (s == null || !s.engine().usesGuide()) {
            source.sendError(Text.literal("No active Guide rule."));
            return 0;
        }
        int count = s.engine().state().guideCounts().getOrDefault(player.getUuid(), 0);
        source.sendFeedback(() -> Text.literal("Guide count for " + player.getName().getString()
                + " = " + count + (s.save() == null ? " (audit session only)" : "")), false);
        return count;
    }

    private static int seedGuide(ServerCommandSource source, ServerPlayerEntity player, int count) {
        Session s = SESSIONS.get(source.getServer());
        if (s == null || !s.engine().setGuideCount(player.getUuid(), count)) {
            source.sendError(Text.literal("No active Guide rule."));
            return 0;
        }
        s.sync();
        source.sendFeedback(() -> Text.literal("Guide count for " + player.getName().getString()
                + " set to " + count + (s.save() == null ? " (audit session only)" : "")), true);
        return 1;
    }

    private static String guideInfo(MinecraftServer server, Session s) {
        if (!s.engine().usesGuide()) return "";
        String info = !OptionalMods.guide() ? "missing or unsupported Ancient Builders"
                : server.isDedicated() ? "dedicated server, automatic lines unavailable"
                : "0.5.2-dev, needs solo play and enabled messages before Ascension";
        return " | " + info;
    }

    private static int status(ServerCommandSource source) {
        var server = source.getServer();
        Session s = SESSIONS.get(server);
        String text = s == null ? "Horror Director inactive. Check config and server log."
                : "Tick " + server.getOverworld().getTime() + " | Fog " + s.fog() + " | natural " + s.natural()
                + " | White " + s.white() + " | " + s.engine().status(server.getOverworld().getTime()) + guideInfo(server, s);
        source.sendFeedback(() -> Text.literal(text),false);
        return 1;
    }

    private static int gate(ServerCommandSource source, String name, boolean open) {
        Session s = SESSIONS.get(source.getServer());
        if (s == null || !s.engine().gate(name, open)) {
            source.sendError(Text.literal("Unknown or inactive Horror Director gate " + name));
            return 0;
        }
        s.sync();
        source.sendFeedback(() -> Text.literal(name + (open ? " open" : " closed")), false);
        return 1;
    }
}
