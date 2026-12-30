package com.reflexpower.network;

import com.reflexpower.client.ClientDodge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Memberi tahu client kekuatan apa saja yang sedang aktif pada seorang pemain. */
public record StatusPacket(int entityId, byte powers, byte auraLevel) {
    public static final byte REFLEX = 1;
    public static final byte ARCHIMED = 2;
    public static final byte INFINITY = 4;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeByte(powers);
        buf.writeByte(auraLevel);
    }

    public static StatusPacket decode(FriendlyByteBuf buf) {
        return new StatusPacket(buf.readVarInt(), buf.readByte(), buf.readByte());
    }

    public static void handle(StatusPacket msg, Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientDodge.setStatus(msg));
    }
}
