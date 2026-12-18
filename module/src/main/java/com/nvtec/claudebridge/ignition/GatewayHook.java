package com.nvtec.claudebridge.ignition;

import com.nvtec.claudebridge.core.BridgeServer;
import com.nvtec.claudebridge.core.ClaudeCli;
import com.nvtec.claudebridge.core.Models;
import com.inductiveautomation.ignition.common.BundleUtil;
import com.inductiveautomation.ignition.common.licensing.LicenseState;
import com.inductiveautomation.ignition.gateway.config.ExtensionPoint;
import com.inductiveautomation.ignition.gateway.model.AbstractGatewayModuleHook;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Gateway side of the "Claude Subscription Provider" module.
 *
 * <ul>
 *   <li>Adds the "Claude Subscription (CLI)" model provider type to Catalyst (Connections &gt; Catalyst &gt;
 *   Model Providers).</li>
 *   <li>Optionally serves a local OpenAI/Anthropic-compatible bridge inside the gateway, when started with
 *   {@code -Dclaudebridge.port=18790} (then point Catalyst's Anthropic provider at http://127.0.0.1:18790/v1).</li>
 * </ul>
 */
public class GatewayHook extends AbstractGatewayModuleHook {

    private static final Logger LOG = LoggerFactory.getLogger("ClaudeSubscription");
    private BridgeServer server;

    @Override
    public void setup(GatewayContext context) {
        BundleUtil.get().addBundle("ClaudeCli", GatewayHook.class, "ClaudeCli");
        LOG.info("Claude Subscription Provider set up; by default runs {}",
                new ClaudeCli(ClaudeCli.Settings.defaults()).describe());
    }

    @Override
    public void startup(LicenseState licenseState) {
        String port = System.getProperty("claudebridge.port");
        if (port == null || port.isBlank()) {
            return;
        }
        try {
            ClaudeCli cli = new ClaudeCli(new ClaudeCli.Settings(System.getProperty("claudebridge.claude"),
                    System.getProperty("claudebridge.model", "sonnet"), 300, System.getenv("CLAUDE_CODE_OAUTH_TOKEN"),
                    null));
            server = new BridgeServer(cli, Integer.parseInt(port.trim()), false,
                    System.getProperty("claudebridge.key"), Models.CATALOG,
                    a -> LOG.debug("{} {} {} ms ok={} {}", a.api(), a.model(), a.millis(), a.ok(), a.summary()));
            server.start();
            LOG.info("Claude bridge listening on http://127.0.0.1:{}/v1", server.port());
        } catch (Throwable t) {
            LOG.warn("Couldn't start the built-in Claude bridge: {}", t.toString());
        }
    }

    @Override
    public void shutdown() {
        if (server != null) {
            server.stop();
            server = null;
        }
        BundleUtil.get().removeBundle("ClaudeCli");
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
