package com.reflexpower.network;

import com.reflexpower.ReflexCommand;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client ke server: tombol penghalang tak hingga ditekan. Izin dicek di server. */
public record TogglePacket() {
    public void encode(FriendlyByteBuf buf) {}

    public static TogglePacket decode(FriendlyByteBuf buf) {
        return new TogglePacket();
    }

    public static void handle(TogglePacket msg, Supplier<NetworkEvent.Context> context) {
        ServerPlayer sender = context.get().getSender();
        if (sender != null) ReflexCommand.toggleInfinity(sender);
    }
}
