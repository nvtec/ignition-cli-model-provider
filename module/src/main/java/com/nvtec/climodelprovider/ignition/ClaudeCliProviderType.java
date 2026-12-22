package com.nvtec.climodelprovider.ignition;

import com.inductiveautomation.ai.common.ModelProvider;
import com.inductiveautomation.ai.gateway.config.ModelProviderExtensionPoint;
import com.inductiveautomation.ai.gateway.config.ModelProviderProfileConfig;
import com.inductiveautomation.ignition.gateway.config.DecodedResource;
import com.inductiveautomation.ignition.gateway.config.ExtensionPointConfig;
import com.inductiveautomation.ignition.gateway.config.ValidationErrors;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import com.inductiveautomation.ignition.gateway.secrets.SecretReferenceProperty;

import java.util.Optional;

/** The "CLI Model Provider" choice in Catalyst's list of model provider types. */
public class ClaudeCliProviderType extends ModelProviderExtensionPoint<ClaudeCliSettings> {

    public static final String TYPE_ID = "CliModelProvider";

    public ClaudeCliProviderType() {
        super(TYPE_ID, "CliModelProvider.Provider.Name", "CliModelProvider.Provider.Description", ClaudeCliSettings.class);
        addReferenceProperty("oauthToken", SecretReferenceProperty.<ClaudeCliSettings>builder()
                .setGetSecretConfigFunction(ClaudeCliSettings::oauthToken)
                .setUpdateSecretConfigFunction(ClaudeCliSettings::withOauthToken)
                .build());
    }

    @Override
    public ModelProvider createNewProvider(GatewayContext context,
                                           DecodedResource<ExtensionPointConfig<ModelProviderProfileConfig, ?>> resource,
                                           ClaudeCliSettings settings) {
        Integer timeout = resource.config().profile().requestTimeoutSeconds();
        return new ClaudeCliModelProvider(resource.name(), context, settings, timeout);
    }

    @Override
    public ModelProvider createProviderPreview(GatewayContext context, ClaudeCliSettings settings) {
        return new ClaudeCliModelProvider("__preview__", context, settings, null);
    }

    @Override
    public Optional<ClaudeCliSettings> defaultSettings() {
        return Optional.of(new ClaudeCliSettings("", "", null, "sonnet", "sonnet, opus, haiku", "", 300, true,
                com.nvtec.climodelprovider.core.ClaudeCli.DEFAULT_MAX_CONCURRENT));
    }

    @Override
    protected void validate(ClaudeCliSettings settings, ValidationErrors.Builder errors) {
        if (settings == null) {
            errors.addMessage("Settings cannot be null");
            return;
        }
        if (settings.timeoutSeconds() != null && settings.timeoutSeconds() <= 0) {
            errors.addFieldMessage("timeoutSeconds", "'timeoutSeconds' must be greater than zero");
        }
        if (settings.maxConcurrentRequests() != null
                && (settings.maxConcurrentRequests() < 1 || settings.maxConcurrentRequests() > 16)) {
            errors.addFieldMessage("maxConcurrentRequests", "'maxConcurrentRequests' must be between 1 and 16");
        }
        String effort = settings.effort() == null ? "" : settings.effort().trim().toLowerCase();
        if (!effort.isEmpty() && !java.util.Set.of("low", "medium", "high", "xhigh", "max").contains(effort)) {
            errors.addFieldMessage("effort", "'effort' must be blank, low, medium, high, xhigh or max");
        }
        String exe = settings.claudeExecutable() == null ? "" : settings.claudeExecutable().trim();
        if (!exe.isEmpty() && !exe.toLowerCase().matches(".*[\\\\/]?claude(\\.exe|\\.cmd)?$")) {
            errors.addFieldMessage("claudeExecutable", "'claudeExecutable' must be the full path of the claude program (claude.exe on Windows, claude on Linux and macOS)");
        }
    }
}
