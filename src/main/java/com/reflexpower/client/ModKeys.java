package com.reflexpower.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.reflexpower.ReflexPowerMod;
import com.reflexpower.network.ModNetwork;
import com.reflexpower.network.TogglePacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Tombol V: nyalakan atau matikan pasif penghalang tak hingga. */
@Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID, value = Dist.CLIENT)
public final class ModKeys {
    public static final KeyMapping INFINITY = new KeyMapping("key.reflexpower.infinity",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V,
            "key.categories.reflexpower");

    private ModKeys() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || Minecraft.getInstance().player == null) return;
        while (INFINITY.consumeClick()) {
            ModNetwork.CHANNEL.sendToServer(new TogglePacket());
        }
    }

    /** Pendaftaran tombol berjalan di event bus milik mod. */
    @Mod.EventBusSubscriber(modid = ReflexPowerMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(INFINITY);
        }
    }
}
