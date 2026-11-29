package net.mcreator.justinity;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

public class JustinityPrueba {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static void saludar(String origen) {
        LOGGER.info("[Justinity] Codigo Java propio funcionando desde: {}", origen);
    }
}