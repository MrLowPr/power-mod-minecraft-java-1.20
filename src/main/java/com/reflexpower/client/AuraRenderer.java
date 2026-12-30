package com.reflexpower.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.reflexpower.AuraField;
import com.reflexpower.ReflexPowerMod;
import com.reflexpower.network.StatusPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Aura gaya anime: selubung api bergradasi, cincin di tanah, percikan, dan pendar layar. */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID, value = Dist.CLIENT)
public final class AuraRenderer {
    /** Gradasi tiap aura: warna inti (bawah), tengah, dan ujung. Urutan = prioritas tampil. */
    private enum Style {
        PENINDAS((byte) 0, 0xFFEB96, 0xEB1428, 0x46003C),             // emas -> merah darah -> ungu gelap
        INFINITY(StatusPacket.INFINITY, 0xF5FCFF, 0x50AAFF, 0x3C1EDC), // putih -> biru langit -> nila
        ARCHIMED(StatusPacket.ARCHIMED, 0xFFE6FF, 0xEB32EB, 0x5000BE), // merah muda -> magenta -> ungu
        REFLEX(StatusPacket.REFLEX, 0xEBFFFF, 0x00E1FF, 0x1446FF);     // putih -> sian -> biru

        final byte flag;
        final int core, mid, edge;

        Style(byte flag, int core, int mid, int edge) {
            this.flag = flag;
            this.core = core;
            this.mid = mid;
            this.edge = edge;
        }
    }

    private static final ResourceLocation FLAME = texture("flame");
    private static final ResourceLocation FLAME_GLOW = texture("flame_glow");
    private static final ResourceLocation RING = texture("ring");
    private static final ResourceLocation RING_GLOW = texture("ring_glow");
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final int FRAMES = 8;

    private AuraRenderer() {}

    private static ResourceLocation texture(String name) {
        return new ResourceLocation(ReflexPowerMod.MODID, "textures/aura/" + name + ".png");
    }

    private static List<Style> styles(byte powers, int auraLevel) {
        List<Style> active = new ArrayList<>();
        if (auraLevel > 0) active.add(Style.PENINDAS);
        for (Style style : Style.values()) {
            if (style.flag != 0 && (powers & style.flag) != 0) active.add(style);
        }
        return active;
    }

    /** Level 3 membuat apinya jauh lebih besar. */
    private static float size(int auraLevel) {
        return switch (auraLevel) {
            case 1 -> 1.1F;
            case 2 -> 1.3F;
            case 3 -> 1.6F;
            default -> 1.0F;
        };
    }

    static void render(RenderPlayerEvent.Post event, byte powers, int auraLevel) {
        List<Style> active = styles(powers, auraLevel);
        if (active.isEmpty()) return;

        Player player = event.getEntity();
        float partial = event.getPartialTick();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 position = player.getPosition(partial);
        double dx = camera.x - position.x;
        double dz = camera.z - position.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        float forwardX = length < 1.0E-3 ? 0 : (float) (dx / length); // arah ke kamera
        float forwardZ = length < 1.0E-3 ? 1 : (float) (dz / length);

        float age = player.tickCount + partial;
        float size = size(auraLevel) * (1.0F + 0.035F * Mth.sin(age * 0.35F)); // berdenyut
        int frame = ((int) (age * 0.6F) + player.getId()) % FRAMES;
        PoseStack pose = event.getPoseStack();

        if (player.onGround()) {
            ring(event, pose, active.get(0), 1.15F * size, age * 0.06F);
        }
        // Lapisan utama di belakang badan, supaya pemain tetap jelas terlihat.
        flame(event, pose, active.get(0), forwardX, forwardZ, -0.3F, 0.9F * size, 2.55F * size, frame);
        // Kekuatan kedua jadi lapisan dalam dengan warnanya sendiri.
        if (active.size() > 1) {
            flame(event, pose, active.get(1), forwardX, forwardZ, -0.2F,
                    0.68F * size, 2.15F * size, (frame + 3) % FRAMES);
        }
    }

    private static void flame(RenderPlayerEvent.Post event, PoseStack pose, Style style,
                              float forwardX, float forwardZ, float depth,
                              float halfWidth, float height, int frame) {
        VertexConsumer body = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucentEmissive(FLAME));
        flameStrip(body, pose, style, forwardX, forwardZ, depth, halfWidth, height, frame, 1.0F, 0.75F, false);
        VertexConsumer glow = event.getMultiBufferSource().getBuffer(RenderType.eyes(FLAME_GLOW));
        flameStrip(glow, pose, style, forwardX, forwardZ, depth, halfWidth, height, frame, 0.4F, 1.0F, true);
    }

    private static void flameStrip(VertexConsumer buffer, PoseStack pose, Style style,
                                   float forwardX, float forwardZ, float depth, float halfWidth, float height,
                                   int frame, float brightness, float alpha, boolean bothSides) {
        float u0 = (frame * 128 + 0.5F) / (FRAMES * 128);
        float u1 = ((frame + 1) * 128 - 0.5F) / (FRAMES * 128);
        float rightX = forwardZ * halfWidth;
        float rightZ = -forwardX * halfWidth;
        float cx = forwardX * depth;
        float cz = forwardZ * depth;

        float[] stops = {0.0F, 0.35F, 1.0F};
        int[] colors = {style.core, style.mid, style.edge};
        for (int i = 0; i < 2; i++) {
            float y0 = -0.05F + stops[i] * height;
            float y1 = -0.05F + stops[i + 1] * height;
            float[][] corners = {
                    {cx - rightX, y0, cz - rightZ, u0, 1 - stops[i], 0},
                    {cx + rightX, y0, cz + rightZ, u1, 1 - stops[i], 0},
                    {cx + rightX, y1, cz + rightZ, u1, 1 - stops[i + 1], 1},
                    {cx - rightX, y1, cz - rightZ, u0, 1 - stops[i + 1], 1}};
            quad(buffer, pose, corners, colors[i], colors[i + 1], brightness, alpha, bothSides);
        }
    }

    private static void ring(RenderPlayerEvent.Post event, PoseStack pose, Style style, float radius, float angle) {
        float ax = Mth.cos(angle) * radius;
        float az = Mth.sin(angle) * radius;
        float[][] corners = {
                {-ax, 0.03F, -az, 0, 0, 0},
                {az, 0.03F, -ax, 0, 1, 0},
                {ax, 0.03F, az, 1, 1, 0},
                {-az, 0.03F, ax, 1, 0, 0}};
        VertexConsumer body = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucentEmissive(RING));
        quad(body, pose, corners, style.mid, style.mid, 1.0F, 0.8F, false);
        VertexConsumer glow = event.getMultiBufferSource().getBuffer(RenderType.eyes(RING_GLOW));
        quad(glow, pose, corners, style.mid, style.mid, 0.6F, 1.0F, true);
    }

    /** Tiap sudut: x, y, z, u, v, dan 0/1 untuk memilih warna bawah atau atas. */
    private static void quad(VertexConsumer buffer, PoseStack pose, float[][] corners, int bottom, int top,
                             float brightness, float alpha, boolean bothSides) {
        Matrix4f matrix = pose.last().pose();
        Matrix3f normal = pose.last().normal();
        for (int side = 0; side < (bothSides ? 2 : 1); side++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[side == 0 ? i : 3 - i];
                int color = c[5] == 0 ? bottom : top;
                buffer.vertex(matrix, c[0], c[1], c[2])
                        .color(((color >> 16) & 255) / 255.0F * brightness,
                                ((color >> 8) & 255) / 255.0F * brightness,
                                (color & 255) / 255.0F * brightness, alpha)
                        .uv(c[3], c[4])
                        .overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(FULL_BRIGHT)
                        .normal(normal, 0, 1, 0)
                        .endVertex();
            }
        }
    }

    /** Percikan yang naik, kilat untuk aura level tinggi, dan titik batas area aura. */
    static void spawnParticles(Minecraft mc, Player player, byte powers, int auraLevel) {
        if (player.isInvisible() || player.isSpectator() || player.isSleeping()) return;
        List<Style> active = styles(powers, auraLevel);
        if (active.isEmpty()) return;
        boolean firstPerson = player == mc.player && mc.options.getCameraType().isFirstPerson();

        if (!firstPerson && player.tickCount % 4 == 0) {
            mc.level.addParticle(ParticleTypes.END_ROD,
                    player.getRandomX(1.6), player.getY() + 0.2, player.getRandomZ(1.6), 0, 0.09, 0);
        }
        if (!firstPerson && auraLevel >= 2 && player.tickCount % (auraLevel == 3 ? 2 : 6) == 0) {
            mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                    player.getRandomX(1.5), player.getRandomY(), player.getRandomZ(1.5), 0, 0.1, 0);
        }
        if (auraLevel > 0) {
            double radius = AuraField.areaRadius(auraLevel);
            DustParticleOptions dust = new DustParticleOptions(new Vector3f(0.9F, 0.08F, 0.16F), 1.4F);
            for (int i = 0; i < 4; i++) {
                double angle = player.getRandom().nextDouble() * Math.PI * 2;
                mc.level.addParticle(dust, player.getX() + Math.cos(angle) * radius, player.getY() + 0.15,
                        player.getZ() + Math.sin(angle) * radius, 0, 0, 0);
            }
        }
    }

    /** Orang pertama: pendar lembut bergradasi di bagian bawah layar. */
    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
        List<Style> active = styles(ClientDodge.powers(mc.player), ClientDodge.auraLevel(mc.player));
        if (active.isEmpty()) return;

        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();
        int color = active.get(0).mid;
        int alpha = 58 + (int) (14 * Mth.sin(mc.player.tickCount * 0.25F));
        event.getGuiGraphics().fillGradient(0, height - height / 4, width, height, color, alpha << 24 | color);
    }
}
