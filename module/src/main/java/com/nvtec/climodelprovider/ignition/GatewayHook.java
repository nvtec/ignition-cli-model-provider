package com.nvtec.climodelprovider.ignition;

import com.nvtec.climodelprovider.core.BridgeServer;
import com.nvtec.climodelprovider.core.ClaudeCli;
import com.nvtec.climodelprovider.core.Models;
import com.inductiveautomation.ignition.common.BundleUtil;
import com.inductiveautomation.ignition.common.licensing.LicenseState;
import com.inductiveautomation.ignition.gateway.config.ExtensionPoint;
import com.inductiveautomation.ignition.gateway.model.AbstractGatewayModuleHook;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Gateway side of the "CLI Model Provider" module.
 *
 * <ul>
 *   <li>Adds the "CLI Model Provider" provider type to Catalyst (Connections &gt; Catalyst &gt;
 *   Model Providers).</li>
 *   <li>Optionally serves a local OpenAI/Anthropic-compatible bridge inside the gateway, when started with
 *   {@code -Dclimodelprovider.port=18790} (then point Catalyst's Anthropic provider at http://127.0.0.1:18790/v1).</li>
 * </ul>
 */
public class GatewayHook extends AbstractGatewayModuleHook {

    private static final Logger LOG = LoggerFactory.getLogger("CliModelProvider");
    private BridgeServer server;

    @Override
    public void setup(GatewayContext context) {
        BundleUtil.get().addBundle("CliModelProvider", GatewayHook.class, "CliModelProvider");
        LOG.info("CLI Model Provider set up; by default runs {}",
                new ClaudeCli(ClaudeCli.Settings.defaults()).describe());
    }

    @Override
    public void startup(LicenseState licenseState) {
        String port = System.getProperty("climodelprovider.port");
        if (port == null || port.isBlank()) {
            return;
        }
        try {
            ClaudeCli cli = new ClaudeCli(new ClaudeCli.Settings(System.getProperty("climodelprovider.claude"),
                    System.getProperty("climodelprovider.model", "sonnet"), 300, System.getenv("CLAUDE_CODE_OAUTH_TOKEN"),
                    null));
            server = new BridgeServer(cli, Integer.parseInt(port.trim()), false,
                    System.getProperty("climodelprovider.key"), Models.CATALOG,
                    a -> LOG.debug("{} {} {} ms ok={} {}", a.api(), a.model(), a.millis(), a.ok(), a.summary()));
            server.start();
            LOG.info("Local bridge listening on http://127.0.0.1:{}/v1", server.port());
        } catch (Throwable t) {
            LOG.warn("Couldn't start the built-in local bridge: {}", t.toString());
        }
    }

    @Override
    public void shutdown() {
        if (server != null) {
            server.stop();
            server = null;
        }
        BundleUtil.get().removeBundle("CliModelProvider");
    }

    @Override
    public List<? extends ExtensionPoint<?>> getExtensionPoints() {
        return List.of(new ClaudeCliProviderType());
    }

    @Override
    public boolean isFreeModule() {
        return true;
    }

    @Override
    public boolean isMakerEditionCompatible() {
        return true;
    }
}
