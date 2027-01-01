package com.groid.cine.command;

import com.groid.cine.CinematicEngine;
import com.groid.cine.film.Film;
import com.groid.cine.film.FilmCheck;
import com.groid.cine.film.Films;
import com.groid.cine.scene.ActiveScene;
import com.groid.cine.scene.SceneManager;
import com.groid.cine.scene.SceneSpec;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * {@code /cine}, for operators, command blocks and datapack functions: films by name, and the {@link SceneCommands} controls of whatever is running.
 * <pre>
 * cine play &lt;film&gt; [from &lt;tick&gt;]                 where the command is run, its front the way it faces (see execute positioned, rotated)
 * cine play &lt;film&gt; on &lt;entity&gt; [&lt;players&gt;]       about somebody, where they stand; to these players alone
 * cine play &lt;film&gt; for &lt;players&gt;                 to these players alone, wherever they are
 * cine play &lt;film&gt; [on &lt;entity&gt;] with &lt;entity&gt; [&lt;entities&gt;]   its parts ("player", "given") given to these, in order
 * cine signal &lt;name&gt; [&lt;entity&gt;]               tells the live scenes here that something has happened
 * cine record &lt;name&gt; &lt;seconds&gt; &lt;entity&gt; [&lt;entities&gt;]   writes down a real fight, for cine.py --take
 * cine check &lt;film&gt; [&lt;entity&gt;]                 what is wrong with it, filmed here among these blocks
 * cine video &lt;film&gt; [on &lt;entity&gt;] [&lt;fps&gt;]   made into an .mp4 on the operator's own computer, picture by picture
 * cine reload                                  reads the film files again (as /reload does, and nothing else)
 * cine films                                   every film
 * cine list | stop | pause | resume | step | seek | view | debug
 * </pre>
 */
@Mod.EventBusSubscriber(modid = CinematicEngine.MOD_ID)
public final class CineCommands {
    private CineCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent e) {
        var cine = Commands.literal("cine").requires(s -> s.hasPermission(2));
        cine.then(Commands.literal("play").then(film()
                .executes(ctx -> play(ctx, null, null, 0))
                .then(Commands.literal("from").then(Commands.argument("tick", IntegerArgumentType.integer(0)).executes(ctx -> play(ctx, null, null, IntegerArgumentType.getInteger(ctx, "tick")))))
                .then(Commands.literal("for").then(Commands.argument("players", EntityArgument.players()).executes(ctx -> play(ctx, null, EntityArgument.getPlayers(ctx, "players"), 0))))
                .then(Commands.literal("on").then(Commands.argument("entity", EntityArgument.entity())
                        .executes(ctx -> play(ctx, EntityArgument.getEntity(ctx, "entity"), null, 0))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(ctx -> play(ctx, EntityArgument.getEntity(ctx, "entity"), EntityArgument.getPlayers(ctx, "players"), 0)))
                        .then(with(ctx -> EntityArgument.getEntity(ctx, "entity")))))
                .then(with(ctx -> null))));
        cine.then(Commands.literal("signal").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                .executes(ctx -> signal(ctx, null))
                .then(Commands.argument("entity", EntityArgument.entity()).executes(ctx -> signal(ctx, EntityArgument.getEntity(ctx, "entity"))))));
        cine.then(Commands.literal("record").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 300)).then(Commands.argument("first", EntityArgument.entity())
                        .executes(ctx -> record(ctx, people(ctx, false)))
                        .then(Commands.argument("others", EntityArgument.entities()).executes(ctx -> record(ctx, people(ctx, true))))))));
        cine.then(Commands.literal("check").then(film().executes(ctx -> check(ctx, null))
                .then(Commands.argument("entity", EntityArgument.entity()).executes(ctx -> check(ctx, EntityArgument.getEntity(ctx, "entity"))))));
        cine.then(Commands.literal("video").then(film().executes(ctx -> video(ctx, null, 30))
                .then(Commands.argument("fps", IntegerArgumentType.integer(20, 120)).executes(ctx -> video(ctx, null, IntegerArgumentType.getInteger(ctx, "fps"))))
                .then(Commands.literal("on").then(Commands.argument("entity", EntityArgument.entity()).executes(ctx -> video(ctx, EntityArgument.getEntity(ctx, "entity"), 30))
                        .then(Commands.argument("fps", IntegerArgumentType.integer(20, 120)).executes(ctx -> video(ctx, EntityArgument.getEntity(ctx, "entity"), IntegerArgumentType.getInteger(ctx, "fps"))))))));
        cine.then(Commands.literal("reload").executes(ctx -> {
            int n = Films.reload(ctx.getSource().getServer().getResourceManager());
            ctx.getSource().sendSuccess(() -> Component.literal(n + " film(s) read."), true);
            for (String id : Films.ids()) tell(ctx.getSource(), id, Films.get(id));
            return n;
        }));
        cine.then(Commands.literal("films").executes(ctx -> {
            for (String id : Films.ids()) {
                Film f = Films.get(id);
                ctx.getSource().sendSuccess(() -> Component.literal(id + "  " + (f.ok() ? f.live() ? "live" : f.length() / 20F + " s" : "broken: cine check " + id)), false);
            }
            return Films.ids().size();
        }));
        for (var node : SceneCommands.scene().build().getChildren()) cine.then(node);
        e.getDispatcher().register(cine);
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, net.minecraft.resources.ResourceLocation> film() {
        return Commands.argument("film", ResourceLocationArgument.id()).suggests((ctx, b) -> SharedSuggestionProvider.suggest(Films.ids(), b));
    }

    private interface Who {
        @Nullable
        Entity of(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException;
    }

    /** {@code with <entity> [<entities>]}: who has the film's parts. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> with(Who on) {
        return Commands.literal("with").then(Commands.argument("first", EntityArgument.entity()).executes(ctx -> with(ctx, on.of(ctx), people(ctx, false)))
                .then(Commands.argument("others", EntityArgument.entities()).executes(ctx -> with(ctx, on.of(ctx), people(ctx, true)))));
    }

    /** The first and the others, nobody twice. */
    private static List<Entity> people(CommandContext<CommandSourceStack> ctx, boolean others) throws CommandSyntaxException {
        var l = new java.util.LinkedHashSet<Entity>();
        l.add(EntityArgument.getEntity(ctx, "first"));
        if (others) l.addAll(EntityArgument.getEntities(ctx, "others"));
        return List.copyOf(l);
    }

    private static int with(CommandContext<CommandSourceStack> ctx, @Nullable Entity on, List<Entity> people) {
        CommandSourceStack src = ctx.getSource();
        Film f = find(ctx);
        if (f == null) return 0;
        if (!f.ok()) {
            src.sendFailure(Component.literal("\"" + f.id + "\" cannot be shown:"));
            tell(src, f.id, f);
            return 0;
        }
        List<String> parts = f.parts(true);
        if (people.size() < f.parts(false).size()) {
            src.sendFailure(Component.literal("\"" + f.id + "\" has parts for " + String.join(", ", f.parts(false)) + ": name " + f.parts(false).size() + ", in that order."));
            return 0;
        }
        for (int i = 0; i < Math.min(parts.size(), people.size()); i++) if (f.playerOnly(parts.get(i)) && !(people.get(i) instanceof ServerPlayer)) {
            src.sendFailure(Component.literal("\"" + parts.get(i) + "\" is a player's part, and " + people.get(i).getName().getString() + " is none."));
            return 0;
        }
        SceneSpec spec = on == null ? Films.with(f.id, people)
                : Films.cast(Films.spec((net.minecraft.server.level.ServerLevel) on.level(), f.id, on.position(), on.getYRot(), on), f.id, people);
        spec.start();
        src.sendSuccess(() -> Component.literal("\"" + f.id + "\"" + (f.live() ? ", live." : ", " + f.length() / 20F + " s.")), true);
        return 1;
    }

    private static int signal(CommandContext<CommandSourceStack> ctx, @Nullable Entity who) {
        int n = Films.signal(ctx.getSource().getLevel(), com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name"), who);
        if (n == 0) ctx.getSource().sendFailure(Component.literal("No live scene is playing here."));
        return n;
    }

    private static int record(CommandContext<CommandSourceStack> ctx, List<Entity> people) {
        CommandSourceStack src = ctx.getSource();
        List<net.minecraft.world.entity.LivingEntity> who = people.stream().filter(e -> e instanceof net.minecraft.world.entity.LivingEntity).map(e -> (net.minecraft.world.entity.LivingEntity) e).toList();
        if (who.isEmpty()) return 0;
        int secs = IntegerArgumentType.getInteger(ctx, "seconds");
        com.groid.cine.film.Recording.start((net.minecraft.server.level.ServerLevel) who.get(0).level(), who, secs * 20, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name"),
                s -> src.sendSuccess(() -> Component.literal(s), true));
        src.sendSuccess(() -> Component.literal("Recording " + who.size() + " for " + secs + " s."), true);
        return 1;
    }

    /** A film's problems, a line each. */
    private static void tell(CommandSourceStack to, String id, Film f) {
        for (String p : f.problems()) to.sendSuccess(() -> Component.literal(id + ": " + p).withStyle(p.startsWith("ERROR") ? ChatFormatting.RED : ChatFormatting.YELLOW), false);
    }

    @Nullable
    private static Film find(CommandContext<CommandSourceStack> ctx) {
        String id = ResourceLocationArgument.getId(ctx, "film").toString();
        Film f = Films.get(id);
        if (f == null) ctx.getSource().sendFailure(Component.literal("There is no film \"" + id + "\" (cine films lists them; a new file is read by cine reload)."));
        return f;
    }

    private static int play(CommandContext<CommandSourceStack> ctx, @Nullable Entity on, @Nullable Collection<ServerPlayer> to, int from) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        Film f = find(ctx);
        if (f == null) return 0;
        if (!f.ok()) {
            src.sendFailure(Component.literal("\"" + f.id + "\" cannot be shown:"));
            tell(src, f.id, f);
            return 0;
        }
        Vec3 at = on == null ? src.getPosition() : on.position();
        SceneSpec spec = Films.spec(on == null ? src.getLevel() : (net.minecraft.server.level.ServerLevel) on.level(), f.id, at, on == null ? src.getRotation().y : on.getYRot(), on);
        if (to != null) spec.players(to);
        ActiveScene s = spec.start();
        if (from > 0) SceneManager.seek(s, Math.min(from, f.length() - 1));
        src.sendSuccess(() -> Component.literal("\"" + f.id + "\", " + f.length() / 20F + " s."), true);
        return 1;
    }

    /** Given to whoever asks to make by themselves: nobody else sees it, and the world is not touched (its commands are not run). */
    private static int video(CommandContext<CommandSourceStack> ctx, @Nullable Entity on, int fps) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer to = src.getPlayer() != null ? src.getPlayer() : src.getServer().isSingleplayer() && !src.getServer().getPlayerList().getPlayers().isEmpty() ? src.getServer().getPlayerList().getPlayers().get(0) : src.getPlayerOrException();
        Film f = find(ctx);
        if (f == null) return 0;
        Vec3 at = on == null ? src.getPosition() : on.position();
        com.groid.cine.net.CineNet.send(to, new com.groid.cine.net.CineNet.Video(f.id, f.json().toString(), on == null ? -1 : on.getId(), at, on == null ? src.getRotation().y : on.getYRot(), fps, java.util.Map.of()));
        return 1;
    }

    private static int check(CommandContext<CommandSourceStack> ctx, @Nullable Entity on) {
        CommandSourceStack src = ctx.getSource();
        Film f = find(ctx);
        if (f == null) return 0;
        tell(src, f.id, f);
        if (!f.ok()) return 0;
        if (f.live()) {
            src.sendFailure(Component.literal("\"" + f.id + "\" is live: it is rehearsed by cine.py check, on a fight of yours with cine record and --take."));
            return 0;
        }
        FilmCheck.Result r = FilmCheck.in(f, on == null ? src.getLevel() : (net.minecraft.server.level.ServerLevel) on.level(), on == null ? src.getPosition() : on.position(),
                on == null ? src.getRotation().y : on.getYRot(), on);
        List<String> lines = r.lines();
        for (String l : lines) src.sendSuccess(() -> Component.literal(l).withStyle(l.startsWith("FAIL") ? ChatFormatting.RED : l.startsWith("WARN") ? ChatFormatting.YELLOW : ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal(r.passes() ? "\"" + f.id + "\" passes here." : "\"" + f.id + "\" does not pass here."), false);
        return r.passes() ? 1 : 0;
    }
}
