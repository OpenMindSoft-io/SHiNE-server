import blockchain.*;
import utils.config.ServerEnvironment;
import java.nio.file.*;
import java.util.HexFormat;
import java.util.List;
public class ServerEnvironmentCheck {
    public static void main(String[] args) throws Exception {
        boolean test = Boolean.parseBoolean(args[0]);
        if (ServerEnvironment.TEST_MODE != test || !ServerEnvironment.PROTOCOL_NAMESPACE.equals(test ? "test5511" : "SHiNE") || !ServerEnvironment.SOLANA_CLUSTER.equals(test ? "devnet" : "mainnet-beta")) throw new AssertionError("wrong environment");
        for (String x : new String[]{null,"true","False","invalid",""}) if (!ServerEnvironment.isTestMode(x)) throw new AssertionError("unsafe default");
        if (ServerEnvironment.isTestMode("false")) throw new AssertionError("explicit production ignored");
        var row = Files.readAllLines(Path.of(args[1])).get(1);
        var item = CoreContentContainer.unpack(java.util.Base64.getDecoder().decode(row)).core();
        try { CoreContentTransport.requireApp(item); if (test) throw new AssertionError("SHiNE CORE accepted in test mode"); }
        catch (CoreContentTransport.WrongAppNamespace e) { if (!test) throw e; }
        System.out.println("PASS environment=" + ServerEnvironment.PROTOCOL_NAMESPACE + ", cluster=" + ServerEnvironment.SOLANA_CLUSTER);
    }
}
