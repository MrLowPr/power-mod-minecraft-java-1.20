package com.reflexpower.network;

import com.reflexpower.client.ClientDodge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Dikirim server ke client supaya animasi menghindar terlihat. */
public record DodgePacket(int entityId, byte type, byte side) {
    public static final byte SIDESTEP = 0;
    public static final byte LEAN_BACK = 1;
    public static final byte DUCK = 2;
    public static final byte SPIN = 3;
    public static final byte ROLL = 4;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeByte(type);
        buf.writeByte(side);
    }

    public static DodgePacket decode(FriendlyByteBuf buf) {
        return new DodgePacket(buf.readVarInt(), buf.readByte(), buf.readByte());
    }

    public static void handle(DodgePacket msg, Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientDodge.start(msg));
    }
}
