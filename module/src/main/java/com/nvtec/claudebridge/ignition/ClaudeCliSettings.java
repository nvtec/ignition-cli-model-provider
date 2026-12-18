package com.nvtec.claudebridge.ignition;

import com.inductiveautomation.ignition.gateway.secrets.SecretConfig;

/**
 * Settings of a "Claude Subscription (CLI)" model provider, shown as a form in the gateway's web pages.
 *
 * @param claudeExecutable      full path of the claude program; blank finds it, also in people's profiles
 *                              (e.g. C:\Users\you\.local\bin\claude.exe) when the gateway runs as a service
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
public record ClaudeCliSettings(String claudeExecutable, String userProfileFolder, SecretConfig oauthToken,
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
