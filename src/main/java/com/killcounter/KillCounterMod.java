package com.killcounter;

import com.killcounter.network.Network;
import net.minecraftforge.fml.common.Mod;

@Mod(KillCounterMod.MODID)
public class KillCounterMod {
    public static final String MODID = "killcounter";

    public KillCounterMod() {
        Network.register();
    }
}
