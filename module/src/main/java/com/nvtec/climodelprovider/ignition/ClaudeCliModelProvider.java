package com.nvtec.climodelprovider.ignition;

import com.nvtec.climodelprovider.core.ClaudeCli;
import com.nvtec.climodelprovider.core.Models;
import com.inductiveautomation.ai.common.ModelProvider;
import com.inductiveautomation.ai.gateway.headers.HeaderUtils;
import com.inductiveautomation.ignition.common.ai.ModelCapability;
import com.inductiveautomation.ignition.common.ai.ModelMetadata;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** One configured "CLI Model Provider" provider: lists the models and hands out chat models. */
public class ClaudeCliModelProvider implements ModelProvider {

    private final String name;
    private final GatewayContext context;
    private final ClaudeCliSettings settings;
    private final Integer profileTimeout;

    public ClaudeCliModelProvider(String name, GatewayContext context, ClaudeCliSettings settings,
                                  Integer profileTimeout) {
        this.name = name;
        this.context = context;
        this.settings = settings;
        this.profileTimeout = profileTimeout;
        if (!"__preview__".equals(name)) {
            org.slf4j.LoggerFactory.getLogger("CliModelProvider").info("Model provider '{}' runs {}", name,
                    new ClaudeCli(cliSettings()).describe());
        }
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getBaseUrl() {
        return "claude-cli://" + new ClaudeCli(new ClaudeCli.Settings(settings.claudeExecutable(), null, 0, null, null))
                .executable().replace('\\', '/');
    }

    @Override
    public String getApiType() {
        return "CLAUDE_CODE_CLI";
    }

    @Override
    public Optional<String> getTypeId() {
        return Optional.of(ClaudeCliProviderType.TYPE_ID);
    }

    @Override
    public Credentials getCredentials() {
        return Credentials.None.INSTANCE;
    }

    @Override
    public List<ModelMetadata> getModels() {
        List<ModelMetadata> out = new ArrayList<>();
        for (Models.Model m : Models.parse(settings.models())) {
            out.add(new ModelMetadata(m.id(), m.contextTokens(), m.maxOutputTokens(),
                    Set.of(ModelCapability.STRUCTURED_OUTPUT)));
        }
        return out;
    }

    @Override
    public Optional<String> getDefaultModel() {
        String d = settings.defaultModel();
        return Optional.of(d == null || d.isBlank() ? "sonnet" : d.trim());
    }

    @Override
    public ChatModel createChatModel(ModelMetadata model, ChatModelListener listener) {
        return new ClaudeCliChatModel(new ClaudeCli(cliSettings()), model == null ? null : model.name(), listener,
                settings.noticeAsAnswer());
    }

    ClaudeCli.Settings cliSettings() {
        String token = null;
        if (settings.oauthToken() != null && context != null) {
            token = HeaderUtils.resolveHeaderSecret(context, settings.oauthToken()).orElse(null);
        }
        int timeout = settings.timeoutSeconds() != null && settings.timeoutSeconds() > 0 ? settings.timeoutSeconds()
                : profileTimeout != null && profileTimeout > 0 ? profileTimeout : 300;
        return new ClaudeCli.Settings(settings.claudeExecutable(), getDefaultModel().orElse("sonnet"), timeout, token,
                settings.effort(), settings.userProfileFolder(),
                settings.maxConcurrentRequests() == null ? 0 : settings.maxConcurrentRequests(), "provider:" + name);
    }
}
