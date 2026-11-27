package pro.erez.ntmcompat;

import net.neoforged.fml.common.Mod;
import org.slf4j.LoggerFactory;

@Mod("erez_ntm_compat")
public final class NtmCompat {
    public NtmCompat() {
        LoggerFactory.getLogger("EREZ NTM Compatibility").info("Radiation FMA path: {}",ExactFma.HARDWARE?"hardware (unchanged)":"conservative exact software");
    }
}
