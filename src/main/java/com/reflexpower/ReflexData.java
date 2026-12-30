package com.reflexpower;

import com.reflexpower.network.ModNetwork;
import com.reflexpower.network.StatusPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.PacketDistributor;

/** Status kekuatan disimpan di data pemain, jadi tetap ada setelah keluar lalu masuk lagi. */
public final class ReflexData {
    public static final String REFLEX = "reflexpower_active";
    public static final String ARCHIMED = "archimedpower_active";
    public static final String INFINITY = "infinity_active";

    private ReflexData() {}

    public static boolean get(Player player, String key) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(key);
    }

    public static boolean reflex(Player player) {
        return get(player, REFLEX);
    }

    public static boolean archimed(Player player) {
        return get(player, ARCHIMED);
    }

    /** Pasif penghalang tak hingga (tombol V). */
    public static boolean infinity(Player player) {
        return get(player, INFINITY);
    }

    /** Punya kekuatan yang menahan serangan sebelum sampai. */
    public static boolean hasField(Player player) {
        return archimed(player) || infinity(player);
    }

    public static boolean isProtected(Player player) {
        return reflex(player) || hasField(player);
    }

    public static void set(ServerPlayer player, String key, boolean value) {
        CompoundTag data = player.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean(key, value);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        sync(player);
    }

    /** Beri tahu client (diri sendiri dan pemain di sekitar) supaya aura dan bayangan tampil. */
    public static void sync(ServerPlayer player) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new StatusPacket(player.getId(), powers(player)));
    }

    /** Kekuatan yang aktif, dikemas dalam satu byte untuk dikirim ke client. */
    public static byte powers(Player player) {
        int flags = 0;
        if (reflex(player)) flags |= StatusPacket.REFLEX;
        if (archimed(player)) flags |= StatusPacket.ARCHIMED;
        if (infinity(player)) flags |= StatusPacket.INFINITY;
        return (byte) flags;
    }
}
