package com.reflexpower;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * /reflexpower   [on|off]   atau   /reflexpower   <pemain> [on|off]
 * /archimedpower [on|off]   atau   /archimedpower <pemain> [on|off]
 * /aurapower [off|1|2|3]    atau   /aurapower <pemain> off|1|2|3
 */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID)
public final class ReflexCommand {
    private ReflexCommand() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(command("reflexpower", "§b⚡ Reflex Power", ReflexData.REFLEX));
        event.getDispatcher().register(command("archimedpower", "§d∞ Archimed Power", ReflexData.ARCHIMED));
        event.getDispatcher().register(auraCommand());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> auraCommand() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("aurapower")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cycleAura(ctx.getSource().getPlayerOrException());
                    return 1;
                });
        var targets = Commands.argument("targets", EntityArgument.players());
        String[] names = {"off", "1", "2", "3"};
        for (int i = 0; i < names.length; i++) {
            int level = i;
            root.then(Commands.literal(names[i]).executes(ctx -> setAura(self(ctx), level)));
            targets.then(Commands.literal(names[i]).executes(ctx -> setAura(targets(ctx), level)));
        }
        return root.then(targets);
    }

    private static int setAura(Collection<ServerPlayer> players, int level) {
        for (ServerPlayer player : players) {
            ReflexData.setAuraLevel(player, level);
            String status = switch (level) {
                case 1 -> "LEVEL 1 (mob menjauh)";
                case 2 -> "LEVEL 2 (mob menjauh, area luas)";
                case 3 -> "LEVEL MAKS (mob dekat mati instan)";
                default -> "NONAKTIF";
            };
            player.displayClientMessage(Component.literal("§4☠ Aura Penindas " + status), true);
        }
        return players.size();
    }

    /** Tombol B atau /aurapower: mati -> 1 -> 2 -> 3 -> mati. */
    public static void cycleAura(ServerPlayer player) {
        if (!player.hasPermissions(2)) {
            player.displayClientMessage(Component.literal("§cButuh OP atau cheat aktif"), true);
            return;
        }
        setAura(List.of(player), (ReflexData.auraLevel(player) + 1) % 4);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command(String name, String title, String key) {
        return Commands.literal(name)
                .requires(source -> source.hasPermission(2)) // hanya OP / cheat aktif
                .executes(ctx -> apply(ctx, self(ctx), title, key, null))
                .then(Commands.literal("on").executes(ctx -> apply(ctx, self(ctx), title, key, true)))
                .then(Commands.literal("off").executes(ctx -> apply(ctx, self(ctx), title, key, false)))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> apply(ctx, targets(ctx), title, key, null))
                        .then(Commands.literal("on")
                                .executes(ctx -> apply(ctx, targets(ctx), title, key, true)))
                        .then(Commands.literal("off")
                                .executes(ctx -> apply(ctx, targets(ctx), title, key, false))));
    }

    private static Collection<ServerPlayer> self(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return List.of(ctx.getSource().getPlayerOrException());
    }

    private static Collection<ServerPlayer> targets(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return EntityArgument.getPlayers(ctx, "targets");
    }

    private static int apply(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> players,
                             String title, String key, Boolean value) {
        for (ServerPlayer player : players) {
            boolean enabled = value != null ? value : !ReflexData.get(player, key);
            ReflexData.set(player, key, enabled);
            if (enabled) {
                cleanse(player);
            }
            String status = enabled ? " AKTIF" : " NONAKTIF";
            player.displayClientMessage(Component.literal(title + status), true);
            ctx.getSource().sendSuccess(() -> Component.literal(
                    title + status + " §runtuk " + player.getGameProfile().getName()), true);
        }
        return players.size();
    }

    /** Dipanggil lewat tombol, bukan command. Tetap hanya untuk OP / cheat aktif. */
    public static void toggleInfinity(ServerPlayer player) {
        if (!player.hasPermissions(2)) {
            player.displayClientMessage(Component.literal("§cButuh OP atau cheat aktif"), true);
            return;
        }
        boolean enabled = !ReflexData.infinity(player);
        ReflexData.set(player, ReflexData.INFINITY, enabled);
        if (enabled) {
            cleanse(player);
        }
        player.displayClientMessage(Component.literal(
                "§9∞ Penghalang Tak Hingga " + (enabled ? "AKTIF" : "NONAKTIF")), true);
    }

    /** Buang api dan efek buruk yang sudah menempel sebelum kekuatan dinyalakan. */
    private static void cleanse(ServerPlayer player) {
        player.clearFire();
        for (MobEffectInstance effect : new ArrayList<>(player.getActiveEffects())) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                player.removeEffect(effect.getEffect());
            }
        }
    }
}
