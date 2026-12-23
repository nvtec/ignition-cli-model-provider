package com.nvtec.climodelprovider.ignition;

import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.DescriptionKey;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.FormCategoryKey;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.FormField;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.IsNullable;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.Label;
import com.inductiveautomation.ignition.gateway.secrets.SecretConfig;
import com.inductiveautomation.ignition.gateway.web.nav.FormFieldType;

/**
 * Settings of a "CLI Model Provider" provider. The gateway builds the provider's web form from
 * the annotated ones ("Claude program", and "OAuth token" under Advanced); the others keep their defaults.
 *
 * @param claudeExecutable      full path of the claude program; blank finds it, also in people's profiles
 *                              (e.g. C:\Users\you\.local\bin\claude.exe or /usr/local/bin/claude) when the gateway runs as a service
 * @param userProfileFolder     whose Claude Code sign-in to use (e.g. C:\Users\you); blank uses the profile the
 *                              claude program is in, or the most recently signed-in one
 * @param oauthToken            long-lived token from {@code claude setup-token}; used instead of a profile's sign-in
 * @param defaultModel          model used when Catalyst doesn't pick one (sonnet, opus, haiku, fable or a full name)
 * @param models                comma-separated models offered to Catalyst
 * @param effort                optional thinking effort (low, medium, high, xhigh, max)
 * @param timeoutSeconds        longest wait for one answer
 * @param limitNoticeAsAnswer   when the subscription's usage limit is reached, answer chats and summaries with a
 *                              short notice saying when it resets (true, the default) instead of only an error
 *                              ("is rate limiting requests"); requests that need JSON always get the error
 * @param maxConcurrentRequests most claude programs this provider runs at once (default 3); more requests wait
 *                              their turn, up to the timeout, then get "is rate limiting requests"
 */
public record ClaudeCliSettings(@IsNullable
                                @FormCategoryKey("CliModelProvider.Provider.connection")
                                @Label("Claude program (optional)")
                                @DescriptionKey("CliModelProvider.Provider.claudeExecutable.desc")
                                @FormField(FormFieldType.TEXT)
                                String claudeExecutable,
                                String userProfileFolder,
                                @IsNullable
                                @FormCategoryKey("CliModelProvider.Provider.advanced")
                                @Label("OAuth token (not recommended, last resort only)")
                                @DescriptionKey("CliModelProvider.Provider.oauthToken.desc")
                                @FormField(FormFieldType.SECRET)
                                SecretConfig oauthToken,
                                String defaultModel, String models, String effort, Integer timeoutSeconds,
                                Boolean limitNoticeAsAnswer, Integer maxConcurrentRequests) {

    public ClaudeCliSettings withOauthToken(SecretConfig token) {
        return new ClaudeCliSettings(claudeExecutable, userProfileFolder, token, defaultModel, models, effort,
                timeoutSeconds, limitNoticeAsAnswer, maxConcurrentRequests);
    }

    public boolean noticeAsAnswer() {
        return limitNoticeAsAnswer == null || limitNoticeAsAnswer;
    }
}
