package com.reflexpower.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.reflexpower.ReflexPowerMod;
import com.reflexpower.network.DodgePacket;
import com.reflexpower.network.StatusPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Aura, animasi menghindar super cepat, bayangan saat menghindar, dan efek kamera. */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID, value = Dist.CLIENT)
public final class ClientDodge {
    private static final float DURATION = 4.0F;   // dalam tick, 4 = 0,2 detik
    private static final int GHOSTS = 5;          // jumlah bayangan
    private static final float GHOST_DELAY = 0.8F; // jeda antar bayangan (tick)
    private static final int HISTORY = 12;

    private record State(byte type, int side, int startTick) {}

    /** Warna aura tiap kekuatan. */
    private enum Aura {
        REFLEX(StatusPacket.REFLEX, 0.2F, 0.95F, 1.0F),       // biru muda
        ARCHIMED(StatusPacket.ARCHIMED, 0.75F, 0.25F, 1.0F),  // ungu
        INFINITY(StatusPacket.INFINITY, 0.25F, 0.45F, 1.0F);  // biru tua

        final byte flag;
        final float red, green, blue;

        Aura(byte flag, float red, float green, float blue) {
            this.flag = flag;
            this.red = red;
            this.green = green;
            this.blue = blue;
        }
    }

    // Tekstur pusaran listrik bawaan game (yang dipakai creeper tersambar petir).
    private static final ResourceLocation SWIRL =
            new ResourceLocation("minecraft", "textures/entity/creeper/creeper_armor.png");
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final Map<Integer, State> ACTIVE = new HashMap<>();
    private static final Map<Integer, Byte> POWERS = new HashMap<>();
    private static final Map<Integer, ArrayDeque<Vec3>> TRAILS = new HashMap<>();
    private static boolean pushed = false;

    private ClientDodge() {}

    public static void start(DodgePacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(msg.entityId()) instanceof Player player) {
            ACTIVE.put(msg.entityId(), new State(msg.type(), msg.side(), player.tickCount));
        }
    }

    public static void setStatus(StatusPacket msg) {
        if (msg.powers() == 0) {
            POWERS.remove(msg.entityId());
        } else {
            POWERS.put(msg.entityId(), msg.powers());
        }
        if ((msg.powers() & StatusPacket.REFLEX) == 0) {
            TRAILS.remove(msg.entityId());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        POWERS.clear();
        TRAILS.clear();
    }

    /** Catat posisi beberapa tick terakhir untuk jejak bayangan. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.level == null || mc.isPaused()) return;
        for (Player player : mc.level.players()) {
            byte powers = powers(player);
            if (powers == 0) continue;
            spawnAura(mc, player, powers);
            if ((powers & StatusPacket.REFLEX) == 0) continue;
            ArrayDeque<Vec3> trail = TRAILS.computeIfAbsent(player.getId(), id -> new ArrayDeque<>());
            Vec3 last = trail.peekFirst();
            if (last != null && last.distanceToSqr(player.position()) > 64) trail.clear(); // teleport
            trail.addFirst(player.position());
            while (trail.size() > HISTORY) trail.removeLast();
        }
    }

    static byte powers(Player player) {
        return POWERS.getOrDefault(player.getId(), (byte) 0);
    }

    /** Partikel aura yang berputar naik mengelilingi badan. */
    private static void spawnAura(Minecraft mc, Player player, byte powers) {
        if (player.isInvisible() || player.isSpectator() || player.isSleeping()) return;
        // Di orang pertama partikel dibatasi di sekitar kaki supaya tidak menutupi layar.
        boolean firstPerson = player == mc.player && mc.options.getCameraType().isFirstPerson();
        double height = firstPerson ? 0.7 : 2.1;
        double radius = firstPerson ? 0.9 : 0.7;

        int index = 0;
        for (Aura aura : Aura.values()) {
            if ((powers & aura.flag) == 0) continue;
            DustParticleOptions dust = new DustParticleOptions(new Vector3f(aura.red, aura.green, aura.blue), 0.9F);
            for (int strand = 0; strand < 3; strand++) {
                double angle = player.tickCount * 0.4 + strand * (Math.PI * 2 / 3) + index * 0.7;
                double y = (player.tickCount * 0.09 + strand * 0.7 + index * 0.35) % height;
                mc.level.addParticle(dust,
                        player.getX() + Math.cos(angle) * radius,
                        player.getY() + y,
                        player.getZ() + Math.sin(angle) * radius,
                        0, 0, 0);
            }
            index++;
        }
        if (!firstPerson && player.tickCount % 3 == 0) {
            mc.level.addParticle(ParticleTypes.END_ROD,
                    player.getRandomX(1.2), player.getRandomY(), player.getRandomZ(1.2),
                    0, 0.04, 0);
        }
    }

    /** Selubung energi bergerak di sekeliling badan, satu lapis untuk tiap kekuatan. */
    private static void renderAura(RenderPlayerEvent.Post event, byte powers) {
        Player player = event.getEntity();
        float partial = event.getPartialTick();
        float age = player.tickCount + partial;
        float yaw = bodyYaw(player, partial);
        float time = elapsed(player, partial);
        State state = ACTIVE.get(player.getId());

        float scale = 1.12F;
        for (Aura aura : Aura.values()) {
            if ((powers & aura.flag) == 0) continue;
            float pulse = scale + 0.025F * Mth.sin(age * 0.25F);
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            if (time >= 0 && state != null) applyDodge(pose, state, time / DURATION, yaw); // ikut menghindar
            // Perbesar dari tengah badan supaya selubungnya membungkus merata.
            pose.translate(0, 0.9F, 0);
            pose.scale(pulse, pulse, pulse);
            pose.translate(0, -0.9F, 0);
            pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            pose.scale(-0.9375F, -0.9375F, 0.9375F);
            pose.translate(0, -1.501F, 0);
            VertexConsumer buffer = event.getMultiBufferSource().getBuffer(RenderType.energySwirl(
                    SWIRL, (age * 0.01F) % 1.0F, (age * 0.015F) % 1.0F));
            event.getRenderer().getModel().renderToBuffer(pose, buffer, FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, aura.red * 0.8F, aura.green * 0.8F, aura.blue * 0.8F, 1.0F);
            pose.popPose();
            scale += 0.08F;
        }
    }

    /** Berapa tick animasi sudah berjalan, atau -1 kalau tidak ada. */
    private static float elapsed(Player player, float partialTick) {
        State state = ACTIVE.get(player.getId());
        if (state == null) return -1;
        float time = player.tickCount - state.startTick() + partialTick;
        // Disimpan lebih lama dari DURATION supaya bayangan sempat menyusul.
        if (time < -1 || time > DURATION + GHOSTS * GHOST_DELAY) {
            ACTIVE.remove(player.getId());
            return -1;
        }
        return Math.max(0, time);
    }

    /** Sentakan: melesat keluar sangat cepat, tahan sebentar, lalu balik. */
    private static float snap(float p) {
        if (p <= 0 || p >= 1) return 0;
        if (p < 0.2F) return p / 0.2F;
        if (p < 0.6F) return 1;
        return (1 - p) / 0.4F;
    }

    private static float bodyYaw(Player player, float partialTick) {
        return Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
    }

    private static void applyDodge(PoseStack pose, State state, float p, float yaw) {
        if (p <= 0 || p >= 1) return;
        float k = snap(p);
        int side = state.side();
        // Masuk ke ruang lokal pemain: +X = kiri, +Z = depan.
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        switch (state.type()) {
            case DodgePacket.LEAN_BACK -> {
                pose.translate(-side * 0.35F * k, 0.6F, 0);
                pose.mulPose(Axis.XP.rotationDegrees(-75 * k));
                pose.translate(0, -0.6F, 0);
            }
            case DodgePacket.DUCK -> {
                pose.translate(-side * 0.7F * k, 0, 0);
                pose.mulPose(Axis.XP.rotationDegrees(30 * k));
                pose.scale(1.0F, 1.0F - 0.45F * k, 1.0F);
            }
            case DodgePacket.SPIN -> {
                pose.translate(-side * 1.2F * k, 0, 0);
                pose.mulPose(Axis.YP.rotationDegrees(side * 360 * p));
            }
            case DodgePacket.ROLL -> {
                pose.translate(0, 0.9F, 0);
                pose.mulPose(Axis.XP.rotationDegrees(360 * p));
                pose.translate(0, -0.9F, 0);
            }
            default -> { // SIDESTEP
                pose.translate(-side * 1.4F * k, 0, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(side * 32 * k));
            }
        }
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        float time = elapsed(player, event.getPartialTick());
        if (time < 0) return;

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pushed = true;
        applyDodge(pose, ACTIVE.get(player.getId()), time / DURATION,
                bodyYaw(player, event.getPartialTick()));
    }

    @SubscribeEvent
    public static void onRenderPost(RenderPlayerEvent.Post event) {
        if (pushed) {
            pushed = false;
            event.getPoseStack().popPose();
        }

        Player player = event.getEntity();
        if (player.isInvisible() || player.isSleeping() || player.isVisuallySwimming() || player.isFallFlying()) return;
        byte powers = powers(player);
        if (powers != 0) renderAura(event, powers);
        if (Minecraft.getInstance().screen instanceof EffectRenderingInventoryScreen) return;

        float partial = event.getPartialTick();
        float time = elapsed(player, partial);
        State state = ACTIVE.get(player.getId());
        // Bayangan hanya muncul ketika ada serangan masuk (sedang menghindar).
        if (time < 0 || state == null) return;

        ArrayDeque<Vec3> deque = TRAILS.get(player.getId());
        List<Vec3> trail = deque == null ? List.of() : new ArrayList<>(deque);
        Vec3 now = player.getPosition(partial);
        float yaw = bodyYaw(player, partial);

        for (int i = 1; i <= GHOSTS; i++) {
            float delay = i * GHOST_DELAY;
            Vec3 offset = positionAgo(trail, delay, partial, now).subtract(now);
            float p = (time - delay) / DURATION;
            boolean moved = offset.lengthSqr() > 0.04;
            if (!moved && (p <= 0 || p >= 1)) continue; // diam: tidak perlu bayangan

            float alpha = 0.5F * (1.0F - (i - 1) / (float) GHOSTS);
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(offset.x, offset.y, offset.z);
            applyDodge(pose, state, p, yaw);
            renderGhost(event, yaw, alpha);
            pose.popPose();
        }
    }

    private static Vec3 positionAgo(List<Vec3> trail, float ticksAgo, float partial, Vec3 fallback) {
        float index = ticksAgo + (1 - partial);
        int i = (int) index;
        if (i + 1 >= trail.size()) return fallback;
        Vec3 newer = trail.get(i);
        return newer.add(trail.get(i + 1).subtract(newer).scale(index - i));
    }

    private static void renderGhost(RenderPlayerEvent.Post event, float yaw, float alpha) {
        AbstractClientPlayer player = (AbstractClientPlayer) event.getEntity();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(-0.9375F, -0.9375F, 0.9375F);
        pose.translate(0, -1.501F, 0);
        VertexConsumer buffer = event.getMultiBufferSource().getBuffer(
                RenderType.entityTranslucent(event.getRenderer().getTextureLocation(player)));
        event.getRenderer().getModel().renderToBuffer(pose, buffer, event.getPackedLight(),
                OverlayTexture.NO_OVERLAY, 0.45F, 0.75F, 1.0F, alpha);
        pose.popPose();
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson()) return;
        float time = elapsed(mc.player, (float) event.getPartialTick());
        if (time < 0 || time >= DURATION) return;

        State state = ACTIVE.get(mc.player.getId());
        float k = snap(time / DURATION);
        event.setRoll(event.getRoll() + state.side() * 16 * k);
        if (state.type() == DodgePacket.LEAN_BACK) event.setPitch(event.getPitch() - 18 * k);
        if (state.type() == DodgePacket.DUCK || state.type() == DodgePacket.ROLL) {
            event.setPitch(event.getPitch() + 15 * k);
        }
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float time = elapsed(mc.player, event.getPartialTick());
        if (time < 0 || time >= DURATION) return;
        float k = snap(time / DURATION);
        int side = ACTIVE.get(mc.player.getId()).side();
        event.getPoseStack().translate(-side * 0.25F * k, -0.14F * k, 0);
    }
}
