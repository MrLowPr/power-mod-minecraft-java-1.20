package com.reflexpower;

import com.reflexpower.network.ModNetwork;
import net.minecraftforge.fml.common.Mod;

@Mod(ReflexPowerMod.MODID)
public class ReflexPowerMod {
    public static final String MODID = "reflexpower";

    public ReflexPowerMod() {
        ModNetwork.register();
    }
}
