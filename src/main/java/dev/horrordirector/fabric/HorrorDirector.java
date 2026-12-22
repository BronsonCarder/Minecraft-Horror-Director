package dev.horrordirector.fabric;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.horrordirector.compat.OptionalMods;
import dev.horrordirector.core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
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

    private record Session(EncounterEngine engine, DirectorState save, boolean fog, boolean natural, boolean white) {
        void sync() { if (save != null) save.update(engine.state()); }
    }

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(HorrorDirector::start);
        ServerLifecycleEvents.SERVER_STOPPED.register(SESSIONS::remove);
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            Session s = SESSIONS.get(world.getServer());
            if (s == null) return;
            if (s.fog() && entity.getType() == EntityType.ARMOR_STAND)
                s.engine().armorStandLoaded(entity.getUuid(),entity.getCommandTags());
            if (s.white() && Profile.WHITE_TYPE.equals(Registries.ENTITY_TYPE.getId(entity.getType()).toString()))
                s.engine().whiteLoaded(entity.getUuid());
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
        if (sources.isEmpty()) return;
        var saved = profile.mode() == Schedule.Mode.ENFORCE
                ? server.getOverworld().getPersistentStateManager().getOrCreate(DirectorState.TYPE, "horrordirector")
                : null;
        var engine = new EncounterEngine(new Profile(profile.mode(), sources, profile.includeFogEffects()),
                saved == null ? Schedule.State.EMPTY : saved.snapshot());
        if (engine.usesGuide() && (!OptionalMods.guide() || server.isDedicated()))
            LOG.log(System.Logger.Level.WARNING, "Automatic Guide progress needs Ancient Builders 0.5.2-dev in single player. "
                    + "Unsatisfied thresholds stay closed. Check /horrordirector status.");
        SESSIONS.put(server, new Session(engine, saved, fog, natural, white));
        LOG.log(System.Logger.Level.INFO, "Horror Director " + profile.mode() + " sources " + sources.keySet());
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
                + " | White " + s.white() + " | " + s.engine().status() + guideInfo(server, s);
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
