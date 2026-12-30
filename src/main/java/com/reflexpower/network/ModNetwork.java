package com.reflexpower.network;

import com.reflexpower.ReflexPowerMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
    private static final String VERSION = "4";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ReflexPowerMod.MODID, "main"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    private ModNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(DodgePacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DodgePacket::encode)
                .decoder(DodgePacket::decode)
                .consumerMainThread(DodgePacket::handle)
                .add();
        CHANNEL.messageBuilder(StatusPacket.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StatusPacket::encode)
                .decoder(StatusPacket::decode)
                .consumerMainThread(StatusPacket::handle)
                .add();
        CHANNEL.messageBuilder(TogglePacket.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder(TogglePacket::encode)
                .decoder(TogglePacket::decode)
                .consumerMainThread(TogglePacket::handle)
                .add();
    }
}
