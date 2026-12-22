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

    private record Session(EncounterEngine engine, DirectorState save, boolean fog, boolean natural, boolean white,
                           Map<String,NamePool> pools, FriendRoster friends) {
        void sync() { if (save != null) save.update(engine.state()); }
    }

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(HorrorDirector::start);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SESSIONS.remove(server);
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
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Session s = SESSIONS.get(server);
            if (s == null) return;
            s.engine().endTick(server.getOverworld().getTime(), id -> {
                for (ServerWorld world : server.getWorlds()) {
                    var entity = world.getEntity(id);
                    if (entity != null && entity.isAlive()) return true;
                }
                return false;
            });
            s.sync();
            if (s.engine().usesCaveSounds()) {
                boolean held = s.engine().holdCaveSounds(server.getOverworld().getTime());
                if (!Objects.equals(AUDIO_HOLDS.get(server), held)) {
                    AUDIO_HOLDS.put(server, held);
                    for (var player : server.getPlayerManager().getPlayerList()) sendAudio(player, held);
                }
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
            dispatcher.register(literal("horrordirector").requires(source -> source.hasPermissionLevel(2))
                .then(literal("status").executes(ctx -> status(ctx.getSource())))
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
                    .then(literal("close").executes(ctx -> gate(ctx.getSource(), StringArgumentType.getString(ctx,"name"),false)))))));
    }

    private static void start(MinecraftServer server) {
        var loader = FabricLoader.getInstance();
        var path = loader.getConfigDir().resolve("horrordirector.conf");
        if (Files.notExists(path)) return;
        Profile profile;
        try {
            profile = Profile.parse(Files.readAllLines(path));
        } catch (IOException | IllegalArgumentException ex) {
            LOG.log(System.Logger.Level.ERROR, "Invalid " + path + ". Scheduling disabled for this session.", ex);
            return;
        }
        if (profile.mode() == Schedule.Mode.OFF || profile.sources().isEmpty()) return;
        var sources = new HashMap<>(profile.sources());
        boolean fog = sources.containsKey(Profile.FOG);
        if (fog && !OptionalMods.installed("watching", "1.9.4")) {
            LOG.log(System.Logger.Level.WARNING, "From The Fog 1.9.4 missing or different. Skipping its rule.");
            sources.remove(Profile.FOG);
            fog = false;
        }
        sources.keySet().removeIf(id -> {
            if (!id.startsWith(Profile.NATURAL)) return false;
            var type = Identifier.tryParse(id.substring(Profile.NATURAL.length()));
            if (type != null && Registries.ENTITY_TYPE.containsId(type)) return false;
            LOG.log(System.Logger.Level.WARNING, "Missing entity for " + id + ". Skipping its rule.");
            return true;
        });
        boolean natural = sources.keySet().stream().anyMatch(id -> id.startsWith(Profile.NATURAL));
        boolean white = sources.containsKey(Profile.WHITE);
        if (white && (!OptionalMods.white() ||
                !Registries.ENTITY_TYPE.containsId(Identifier.of(Profile.WHITE_TYPE)))) {
            LOG.log(System.Logger.Level.WARNING, "White Enderman 0 missing or different. Skipping conversion rule.");
            sources.remove(Profile.WHITE);
            white = false;
        }
        if (sources.containsKey(Profile.WEATHER) && !OptionalMods.weather())
            skip(sources, Profile.WEATHER, "Horror Weather 1.3.0");
        if (sources.containsKey(Profile.ECHO) && !OptionalMods.echo())
            skip(sources, Profile.ECHO, "Echo Protocol 0.5.0-beta.2");
        if (sources.containsKey(Profile.HOLLOW) && !OptionalMods.hollow())
            skip(sources, Profile.HOLLOW, "The Hollow 1.3.0");
        for (String id : List.of(Profile.VISITORS, Profile.SCARES))
            if (sources.containsKey(id) && !OptionalMods.serverHorror())
                skip(sources, id, "Server-Side Horror 5.3");
        if (sources.containsKey(Profile.CAVE) && !OptionalMods.cave())
            skip(sources, Profile.CAVE, "Claustrophobia 1.0.3b");
        if (sources.isEmpty()) return;
        var saved = profile.mode() == Schedule.Mode.ENFORCE
                ? server.getOverworld().getPersistentStateManager().getOrCreate(DirectorState.TYPE, "horrordirector")
                : null;
        boolean friendNames = OptionalMods.friends();
        if (!friendNames && profile.namePools().containsKey(Profile.FRIEND))
            LOG.log(System.Logger.Level.WARNING, "Distant Friends 0.9.5 missing or different. Skipping name override.");
        var active = profile.withSources(sources, friendNames);
        var engine = new EncounterEngine(active, saved == null ? Schedule.State.EMPTY : saved.snapshot());
        if (engine.usesGuide() && (!OptionalMods.guide() || server.isDedicated()))
            LOG.log(System.Logger.Level.WARNING, "Automatic Guide progress needs Ancient Builders 0.5.2-dev in single player. "
                    + "Unsatisfied thresholds stay closed. Check /horrordirector status.");
        var pools = active.mode() == Schedule.Mode.ENFORCE ? active.namePools() : Map.<String,NamePool>of();
        SESSIONS.put(server, new Session(engine, saved, fog, natural, white,
                pools, FriendRoster.create(pools.get(Profile.FRIEND))));
        LOG.log(System.Logger.Level.INFO, "Horror Director " + profile.mode() + " sources " + sources.keySet());
    }

    private static void skip(Map<String, Schedule.Rule> sources, String id, String required) {
        LOG.log(System.Logger.Level.WARNING, required + " missing or different. Skipping " + id);
        sources.remove(id);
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
        return s == null || s.friends() == null ? original : s.friends().overlay(original);
    }

    public static String castName(MinecraftServer server, String source, String original) {
        Session s = server == null ? null : SESSIONS.get(server);
        var pool = s == null ? null : s.pools().get(source);
        if (pool == null || !server.isOnThread()) return original;
        return pool.pick(ThreadLocalRandom.current(),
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
        if (s != null) s.engine().events().echoRegistered(player.getUuid(), id);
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
