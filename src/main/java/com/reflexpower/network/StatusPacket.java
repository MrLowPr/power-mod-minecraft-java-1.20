package com.reflexpower.network;

import com.reflexpower.client.ClientDodge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Memberi tahu client pemain mana yang sedang memakai Reflex Power. */
public record StatusPacket(int entityId, boolean reflex) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeBoolean(reflex);
    }

    public static StatusPacket decode(FriendlyByteBuf buf) {
        return new StatusPacket(buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(StatusPacket msg, Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientDodge.setStatus(msg));
    }
}
