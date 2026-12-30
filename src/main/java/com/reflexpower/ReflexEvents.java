package com.reflexpower;

import com.reflexpower.network.DodgePacket;
import com.reflexpower.network.ModNetwork;
import com.reflexpower.network.StatusPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Logika server: menghindar, kebal, dan tidak bisa mati. */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID)
public final class ReflexEvents {
    private record SafeSpot(ResourceKey<Level> dimension, Vec3 pos) {}

    private static final Map<UUID, Long> NEXT_DODGE = new HashMap<>();
    private static final Map<UUID, SafeSpot> SAFE_SPOTS = new HashMap<>();

    private ReflexEvents() {}

    /** Pemain yang punya salah satu kekuatan, atau null. */
    private static ServerPlayer powered(Entity entity) {
        return entity instanceof ServerPlayer player && ReflexData.isProtected(player) ? player : null;
    }

    // ---------- Serangan dan damage ----------

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        ServerPlayer player = powered(event.getEntity());
        if (player == null) return;
        event.setCanceled(true);

        DamageSource source = event.getSource();
        // Bahaya yang tidak masuk akal untuk "dihindari": cukup diabaikan tanpa animasi.
        if (source.is(DamageTypes.STARVE) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FREEZE)
                || source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.FELL_OUT_OF_WORLD)) {
            return;
        }
        Entity direct = source.getDirectEntity();
        // Penghalang tak hingga: serangan tidak pernah sampai, jadi tidak perlu menghindar.
        if (ReflexData.infinity(player)) {
            if (direct instanceof ServerPlayer other && other != player) {
                other.knockback(0.6, player.getX() - other.getX(), player.getZ() - other.getZ());
                other.hurtMarked = true;
            }
            Vec3 origin = direct != null ? direct.position() : source.getSourcePosition();
            if (origin != null) ArchimedField.ripple(player, origin);
            return;
        }
        if (source.is(DamageTypes.FALL)) {
            dodge(player, null, DodgePacket.ROLL, 6);
            return;
        }
        Entity attacker = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
        Vec3 from = attacker != null ? attacker.position() : source.getSourcePosition();
        if (ReflexData.reflex(player)) {
            dodge(player, from, randomType(player), attacker != null ? 2 : 20);
        } else if (from != null) {
            ArchimedField.ripple(player, from);
        }
    }

    // Cadangan kalau ada mod lain yang melewati LivingAttackEvent.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (powered(event.getEntity()) != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (powered(event.getEntity()) != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        ServerPlayer player = powered(event.getEntity());
        if (player == null) return;
        event.setCanceled(true);
        player.setHealth(player.getMaxHealth());
    }

    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        if (powered(event.getEntity()) != null) event.setCanceled(true);
    }

    /** Proyektil: ditahan (Archimed) atau lewat begitu saja (Reflex). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onProjectile(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        ServerPlayer player = powered(hit.getEntity());
        Projectile projectile = event.getProjectile();
        if (player == null || projectile.getOwner() == player) return;
        event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        if (ReflexData.hasField(player)) {
            ArchimedField.hold(projectile, player);
        } else if (!ArchimedField.alreadyDodged(projectile)) {
            dodge(player, projectile.position(), randomType(player), 2);
        }
    }

    /** Ledakan: pemain dikeluarkan dari daftar korban, jadi tidak kena damage maupun terpental. */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        Vec3 center = event.getExplosion().getPosition();
        event.getAffectedEntities().removeIf(entity -> {
            ServerPlayer player = powered(entity);
            if (player == null) return false;
            dodge(player, center, DodgePacket.LEAN_BACK, 2);
            return true;
        });
    }

    @SubscribeEvent
    public static void onEffect(MobEffectEvent.Applicable event) {
        if (powered(event.getEntity()) != null
                && event.getEffectInstance().getEffect().getCategory() == MobEffectCategory.HARMFUL) {
            event.setResult(Event.Result.DENY);
        }
    }

    // ---------- Perlindungan tiap tick ----------

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ServerPlayer player = powered(event.player);
        if (player == null) return;

        if (player.getHealth() < 1.0F) player.setHealth(player.getMaxHealth());
        player.clearFire();
        player.setTicksFrozen(0);
        player.setAirSupply(player.getMaxAirSupply());

        ServerLevel level = player.serverLevel();
        if (player.getY() < level.getMinBuildHeight() - 16) {
            rescueFromVoid(player);
        } else if (player.onGround() && !player.isInLava()) {
            SAFE_SPOTS.put(player.getUUID(), new SafeSpot(level.dimension(), player.position()));
        }
    }

    private static void rescueFromVoid(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        SafeSpot spot = SAFE_SPOTS.get(player.getUUID());
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        if (spot != null && spot.dimension().equals(level.dimension())) {
            player.teleportTo(level, spot.pos().x, spot.pos().y, spot.pos().z, player.getYRot(), player.getXRot());
        } else {
            ServerLevel overworld = player.server.overworld();
            BlockPos spawn = overworld.getSharedSpawnPos();
            player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 0.5,
                    player.getYRot(), player.getXRot());
        }
        player.fallDistance = 0;
    }

    // ---------- Sinkronisasi status ke client ----------

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ReflexData.sync(player);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ReflexData.sync(player);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ReflexData.sync(player);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer),
                    new StatusPacket(target.getId(), ReflexData.powers(target),
                            (byte) ReflexData.auraLevel(target)));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ArchimedField.releaseAll(player);
        UUID id = event.getEntity().getUUID();
        NEXT_DODGE.remove(id);
        SAFE_SPOTS.remove(id);
    }

    // ---------- Animasi, suara, partikel ----------

    static byte randomType(LivingEntity entity) {
        return (byte) entity.getRandom().nextInt(4); // SIDESTEP, LEAN_BACK, DUCK, SPIN
    }

    static void dodge(ServerPlayer player, Vec3 from, byte type, int cooldown) {
        if (!ReflexData.reflex(player) || ReflexData.infinity(player)) return;
        ServerLevel level = player.serverLevel();
        long now = level.getServer().getTickCount();
        if (now < NEXT_DODGE.getOrDefault(player.getUUID(), 0L)) return;
        NEXT_DODGE.put(player.getUUID(), now + cooldown);

        // +1 = menghindar ke kanan, -1 = ke kiri (menjauhi asal serangan).
        byte side = (byte) (player.getRandom().nextBoolean() ? 1 : -1);
        if (from != null) {
            double yaw = Math.toRadians(player.yBodyRot);
            double dot = (from.x - player.getX()) * -Math.cos(yaw) + (from.z - player.getZ()) * -Math.sin(yaw);
            if (Math.abs(dot) > 0.3) side = (byte) (dot > 0 ? -1 : 1);
        }

        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new DodgePacket(player.getId(), type, side));
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.8F);
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(),
                6, 0.3, 0.05, 0.3, 0.02);
    }
}
