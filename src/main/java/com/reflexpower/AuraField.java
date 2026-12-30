package com.reflexpower;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Aura Penindas. Level 1 dan 2: mob kabur menjauh. Level 3 (maksimal): mob yang masuk
 * radius dekat mati seketika, yang lebih jauh kabur. Hewan peliharaan sendiri tidak kena.
 */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID)
public final class AuraField {
    private static final double KILL_RADIUS = 8.0;

    private AuraField() {}

    private static double fleeRadius(int level) {
        return level == 1 ? 8.0 : level == 2 ? 14.0 : 16.0;
    }

    /** Radius yang ditandai partikel merah: batas mati di level 3, batas kabur di level lain. */
    public static double areaRadius(int level) {
        return level >= 3 ? KILL_RADIUS : fleeRadius(level);
    }

    private static boolean isAlly(Mob mob, ServerPlayer player) {
        return mob == player.getVehicle() || mob.getVehicle() == player
                || mob instanceof OwnableEntity pet && player.getUUID().equals(pet.getOwnerUUID());
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;

        for (ServerPlayer player : level.players()) {
            int aura = ReflexData.auraLevel(player);
            if (aura == 0 || player.isSpectator() || !player.isAlive()) continue;

            double radius = fleeRadius(aura);
            for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius))) {
                if (!mob.isAlive() || isAlly(mob, player)) continue;
                double distance = mob.distanceTo(player);
                if (distance > radius) continue;
                if (aura >= 3 && distance <= KILL_RADIUS) {
                    execute(level, player, mob);
                } else {
                    repel(player, mob, aura, distance, radius);
                }
            }
        }
    }

    private static void execute(ServerLevel level, ServerPlayer player, Mob mob) {
        level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
                10, 0.2, 0.3, 0.2, 0.04);
        mob.hurt(player.damageSources().playerAttack(player), Float.MAX_VALUE);
        if (mob.isAlive()) mob.kill(); // untuk mob yang menolak damage biasa (mis. Ender Dragon)
    }

    private static void repel(ServerPlayer player, Mob mob, int aura, double distance, double radius) {
        mob.setTarget(null);
        mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);

        if (mob instanceof PathfinderMob walker
                && (mob.tickCount % 10 == 0 || walker.getNavigation().isDone())) {
            Vec3 away = DefaultRandomPos.getPosAway(walker, 16, 7, player.position());
            if (away != null) walker.getNavigation().moveTo(away.x, away.y, away.z, 1.2 + 0.2 * aura);
        }

        // Dorongan tambahan untuk yang terlalu dekat, atau yang tidak bisa berjalan mencari jalan.
        if (mob instanceof PathfinderMob && distance > radius * 0.6) return;
        Vec3 direction = mob.position().subtract(player.position());
        if (mob instanceof PathfinderMob) direction = new Vec3(direction.x, 0, direction.z);
        direction = direction.normalize();

        double maxSpeed = 0.2 + 0.12 * aura;
        if (mob.getDeltaMovement().dot(direction) < maxSpeed) {
            double strength = 0.04 + 0.08 * (1 - distance / radius);
            mob.setDeltaMovement(mob.getDeltaMovement().add(direction.scale(strength)));
            mob.hurtMarked = true;
        }
    }

    /** Mob di dalam area tidak berani menjadikan pengguna aura sebagai target. */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof ServerPlayer player && event.getEntity() instanceof Mob mob) {
            int aura = ReflexData.auraLevel(player);
            if (aura > 0 && !isAlly(mob, player) && mob.distanceTo(player) <= fleeRadius(aura)) {
                event.setCanceled(true);
            }
        }
    }
}
