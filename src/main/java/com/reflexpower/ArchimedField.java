package com.reflexpower;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Archimed Power: proyektil yang mengarah ke pemain melambat, diam di tempat sebelum menyentuh
 * (tidak mengikuti pemain), lalu hilang setelah 1 menit. Mob musuh mendekat makin lambat.
 * Penghalang tak hingga memakai cara yang sama, tapi lebih rapat, dan proyektilnya jatuh.
 */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID)
public final class ArchimedField {
    private static final double RADIUS = 10.0;        // jarak tangkap proyektil dan mob
    private static final double BARRIER = 1.8;        // proyektil berhenti sejauh ini dari pemain
    private static final double CLOSE_RATE = 0.2;     // proyektil menutup 20% sisa jarak per tick
    private static final double STILL = 0.0005;       // nyaris nol, supaya arah panah tidak berputar
    private static final double AIM_MARGIN = 2.5;     // seberapa dekat lintasan agar dianggap mengarah
    private static final int LIFETIME = 20 * 60;      // 1 menit (dalam tick)
    private static final String TAG = "reflexpower_held";
    private static final double INFINITY_BARRIER = 1.3;    // lebih dekat ke badan
    private static final double INFINITY_CLOSE_RATE = 0.45; // berhenti hampir seketika
    private static final double INFINITY_MOB_KEEP = 0.75;
    private static final int INFINITY_HOLD = 20 * 3;       // 3 detik, lalu jatuh
    private static final double MOB_KEEP = 0.92;      // mob menyisakan 92% jarak per tick
    private static final double MAX_STEP = 1.2;       // kecepatan maksimum saat melambat (blok per tick)
    private static final int MAX_HELD = 48;           // per pemain, supaya tidak lag

    private static final class Held {
        final Projectile projectile;
        final UUID target;
        final boolean hadNoGravity;
        final Vec3 anchor;       // posisi pemain saat proyektil tertangkap, tidak ikut bergerak
        final Vec3 heading;      // arah terbang proyektil
        final long expiresAt;
        final boolean infinity;  // ditahan oleh penghalang tak hingga
        final double barrier;
        Vec3 rest;               // titik diam, null selama masih melambat

        Held(Projectile projectile, ServerPlayer player) {
            this.projectile = projectile;
            this.target = player.getUUID();
            this.hadNoGravity = projectile.isNoGravity();
            this.anchor = center(player);
            Vec3 toAnchor = anchor.subtract(projectile.position());
            this.heading = toAnchor.lengthSqr() < 1.0E-8 ? player.getLookAngle().scale(-1) : toAnchor.normalize();
            this.infinity = ReflexData.infinity(player);
            this.barrier = infinity ? INFINITY_BARRIER : BARRIER;
            this.expiresAt = player.serverLevel().getGameTime() + (infinity ? INFINITY_HOLD : LIFETIME);
            if (toAnchor.length() <= barrier) {
                this.rest = anchor.subtract(heading.scale(barrier));
            }
        }
    }

    private static final Map<UUID, Held> HELD = new LinkedHashMap<>();
    private static final Map<UUID, Map<UUID, Double>> MOB_DISTANCE = new HashMap<>();
    private static final Set<UUID> DODGED = new HashSet<>();

    private ArchimedField() {}

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;

        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            if (ReflexData.hasField(player)) {
                catchProjectiles(level, player);
                holdMobs(level, player);
            } else {
                releaseAll(player);
                if (ReflexData.reflex(player)) preDodge(level, player);
            }
        }
        steer(level);
        if (level.getGameTime() % 200 == 0) DODGED.clear();
    }

    private static boolean isIncoming(Projectile projectile, ServerPlayer player) {
        if (projectile instanceof FishingHook || projectile.getOwner() == player) return false;
        // Panah yang sudah menancap tidak bergerak lagi, jadi diabaikan.
        double moved = projectile.position().distanceToSqr(projectile.xOld, projectile.yOld, projectile.zOld);
        return moved > 0.04 && projectile.getDeltaMovement().lengthSqr() > 0.04;
    }

    // ---------- Refleks: mulai menghindar sebelum proyektil sampai ----------

    private static void preDodge(ServerLevel level, ServerPlayer player) {
        for (Projectile projectile : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(RADIUS))) {
            if (DODGED.contains(projectile.getUUID()) || !isIncoming(projectile, player)) continue;
            Vec3 start = projectile.position();
            Vec3 end = start.add(projectile.getDeltaMovement().scale(3));
            if (player.getBoundingBox().inflate(0.5).clip(start, end).isPresent()) {
                DODGED.add(projectile.getUUID());
                ReflexEvents.dodge(player, start, ReflexEvents.randomType(player), 1);
            }
        }
    }

    static boolean alreadyDodged(Projectile projectile) {
        return DODGED.contains(projectile.getUUID());
    }

    // ---------- Proyektil ----------

    private static Vec3 center(ServerPlayer player) {
        return player.position().add(0, player.getBbHeight() * 0.5, 0);
    }

    private static void catchProjectiles(ServerLevel level, ServerPlayer player) {
        for (Projectile projectile : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(RADIUS))) {
            if (!HELD.containsKey(projectile.getUUID()) && isIncoming(projectile, player)
                    && headsToward(projectile, player)) {
                hold(projectile, player);
            }
        }
    }

    private static boolean headsToward(Projectile projectile, ServerPlayer player) {
        Vec3 direction = projectile.getDeltaMovement().normalize();
        Vec3 toPlayer = center(player).subtract(projectile.position());
        double ahead = toPlayer.dot(direction);
        return ahead > 0 && toPlayer.subtract(direction.scale(ahead)).length() < AIM_MARGIN;
    }

    static void hold(Projectile projectile, ServerPlayer player) {
        if (HELD.containsKey(projectile.getUUID())) return; // sudah diam, jangan dipindah lagi

        UUID oldest = null;
        int count = 0;
        for (Map.Entry<UUID, Held> entry : HELD.entrySet()) {
            if (entry.getValue().target.equals(player.getUUID())) {
                if (oldest == null) oldest = entry.getKey();
                count++;
            }
        }
        if (count >= MAX_HELD) expire(HELD.remove(oldest), player);

        Held held = new Held(projectile, player);
        HELD.put(projectile.getUUID(), held);
        projectile.getPersistentData().putBoolean(TAG, true);
        slow(held);
    }

    private static void slow(Held held) {
        Projectile projectile = held.projectile;
        projectile.setNoGravity(true);
        if (held.rest == null) {
            double gap = projectile.position().distanceTo(held.anchor) - held.barrier;
            if (gap <= 0.05) {
                held.rest = projectile.position();
            } else {
                projectile.setDeltaMovement(held.heading.scale(Math.min(gap * (held.infinity ? INFINITY_CLOSE_RATE : CLOSE_RATE), MAX_STEP)));
            }
        }
        if (held.rest != null) {
            projectile.setPos(held.rest.x, held.rest.y, held.rest.z);
            projectile.setDeltaMovement(held.heading.scale(STILL));
        }
        projectile.hasImpulse = true;  // paksa posisi dan kecepatan dikirim ke client
        projectile.hurtMarked = true;
    }

    private static void steer(ServerLevel level) {
        Iterator<Held> iterator = HELD.values().iterator();
        while (iterator.hasNext()) {
            Held held = iterator.next();
            Projectile projectile = held.projectile;
            if (projectile.isRemoved()) {
                iterator.remove();
                continue;
            }
            if (projectile.level() != level) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(held.target);
            if (player == null || !ReflexData.hasField(player)) {
                release(held, player);
                iterator.remove();
                continue;
            }
            if (level.getGameTime() >= held.expiresAt) {
                expire(held, player);
                iterator.remove();
                continue;
            }
            slow(held);
            if (projectile.tickCount % 8 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, projectile.getX(), projectile.getY(), projectile.getZ(),
                        1, 0.05, 0.05, 0.05, 0.0);
            }
        }
    }

    /** Waktu habis: proyektil hilang. Trisula dijatuhkan saja supaya senjata pemain lain tidak musnah. */
    private static void expire(Held held, ServerPlayer player) {
        Projectile projectile = held.projectile;
        if (held.infinity || projectile instanceof ThrownTrident) {
            release(held, player);
            return;
        }
        if (projectile.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.POOF, projectile.getX(), projectile.getY(), projectile.getZ(),
                    6, 0.1, 0.1, 0.1, 0.01);
        }
        projectile.discard();
    }

    /** Proyektil diam yang chunk-nya sempat tidak termuat: buang saat dimuat lagi. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() || !event.getEntity().getPersistentData().getBoolean(TAG)) return;
        if (event.getEntity() instanceof ThrownTrident trident) {
            trident.setNoGravity(false);
            trident.getPersistentData().remove(TAG);
        } else {
            event.setCanceled(true);
        }
    }

    /** Panah dijatuhkan menjauhi pemain, proyektil lain (bola api, dll.) dihilangkan. */
    private static void release(Held held, ServerPlayer player) {
        Projectile projectile = held.projectile;
        projectile.getPersistentData().remove(TAG);
        if (projectile instanceof AbstractArrow) {
            Vec3 away = player == null ? Vec3.ZERO
                    : projectile.position().subtract(center(player)).normalize().scale(0.15);
            projectile.setNoGravity(held.hadNoGravity);
            projectile.setDeltaMovement(away);
            projectile.hasImpulse = true;
            projectile.hurtMarked = true;
        } else {
            projectile.discard();
        }
    }

    static void releaseAll(ServerPlayer player) {
        MOB_DISTANCE.remove(player.getUUID());
        Iterator<Held> iterator = HELD.values().iterator();
        while (iterator.hasNext()) {
            Held held = iterator.next();
            if (held.target.equals(player.getUUID())) {
                release(held, player);
                iterator.remove();
            }
        }
    }

    // ---------- Mob jarak dekat ----------

    private static void holdMobs(ServerLevel level, ServerPlayer player) {
        Map<UUID, Double> previous = MOB_DISTANCE.getOrDefault(player.getUUID(), Map.of());
        Map<UUID, Double> current = new HashMap<>();

        for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RADIUS))) {
            if (mob instanceof EnderDragon || mob.isPassenger()) continue;
            if (!(mob instanceof Enemy) && mob.getTarget() != player) continue;

            Vec3 offset = mob.position().subtract(player.position());
            if (Math.abs(offset.y) < 2.5) offset = new Vec3(offset.x, 0, offset.z);
            double distance = offset.length();
            double barrier = mob.getBbWidth() + 1.6;
            double last = previous.getOrDefault(mob.getUUID(), distance);
            double keep = ReflexData.infinity(player) ? INFINITY_MOB_KEEP : MOB_KEEP;
            double allowed = barrier + Math.max(0, last - barrier) * keep;

            if (distance < allowed) {
                Vec3 direction = distance < 1.0E-4 ? player.getLookAngle() : offset.scale(1 / distance);
                mob.move(MoverType.SELF, direction.scale(allowed - distance));
                mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
                mob.hasImpulse = true;
                distance = allowed;
            }
            current.put(mob.getUUID(), distance);
        }
        MOB_DISTANCE.put(player.getUUID(), current);
    }

    /** Serangan instan (pukulan, sonic boom): tampilkan riak di titik tempat serangan berhenti. */
    static void ripple(ServerPlayer player, Vec3 from) {
        if (player.tickCount % 4 != 0) return;
        Vec3 center = center(player);
        Vec3 direction = from.add(0, 1, 0).subtract(center).normalize();
        Vec3 point = center.add(direction.scale(1.2));
        player.serverLevel().sendParticles(ParticleTypes.ENCHANTED_HIT, point.x, point.y, point.z,
                10, 0.2, 0.3, 0.2, 0.0);
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        HELD.clear();
        MOB_DISTANCE.clear();
        DODGED.clear();
    }
}
