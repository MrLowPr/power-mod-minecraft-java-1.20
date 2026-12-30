package com.reflexpower.network;

import com.reflexpower.ReflexCommand;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client ke server: sebuah tombol kekuatan ditekan. Izin dicek di server. */
public record TogglePacket(byte key) {
    public static final byte INFINITY = 0;
    public static final byte AURA = 1;

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(key);
    }

    public static TogglePacket decode(FriendlyByteBuf buf) {
        return new TogglePacket(buf.readByte());
    }

    public static void handle(TogglePacket msg, Supplier<NetworkEvent.Context> context) {
        ServerPlayer sender = context.get().getSender();
        if (sender == null) return;
        if (msg.key() == INFINITY) ReflexCommand.toggleInfinity(sender);
        if (msg.key() == AURA) ReflexCommand.cycleAura(sender);
    }
}
