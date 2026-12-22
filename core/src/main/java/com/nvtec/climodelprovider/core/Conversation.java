package com.nvtec.climodelprovider.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A provider-neutral chat request: what Ignition (or an HTTP client) asked Claude. */
public final class Conversation {

    public enum Role { USER, ASSISTANT, TOOL_RESULT }

    /** A tool call the assistant asked for. {@code arguments} is a JSON object. */
    public record ToolCall(String id, String name, Map<String, Object> arguments) {
    }

    /** A tool the host can run for Claude; {@code parameters} is a JSON schema object (may be null). */
    public record ToolDef(String name, String description, Map<String, Object> parameters) {
    }

    /** A picture sent with a message: its type (image/png, image/jpeg, image/gif, image/webp) and Base64 bytes. */
    public record Image(String mediaType, String base64) {
    }

    public static final class Turn {
        public final Role role;
        public final String text;
        public final List<ToolCall> toolCalls;
        public final String toolCallId;
        public final String toolName;
        public final List<Image> images;

        private Turn(Role role, String text, List<ToolCall> toolCalls, String toolCallId, String toolName,
                     List<Image> images) {
            this.role = role;
            this.text = text == null ? "" : text;
            this.toolCalls = toolCalls == null ? List.of() : toolCalls;
            this.toolCallId = toolCallId;
            this.toolName = toolName;
            this.images = images == null ? List.of() : List.copyOf(images);
        }

        private Turn(Role role, String text, List<ToolCall> toolCalls, String toolCallId, String toolName) {
            this(role, text, toolCalls, toolCallId, toolName, null);
        }

        public static Turn user(String text) {
            return new Turn(Role.USER, text, null, null, null);
        }

        public static Turn user(String text, List<Image> images) {
            return new Turn(Role.USER, text, null, null, null, images);
        }

        public static Turn toolResult(String callId, String toolName, String text, List<Image> images) {
            return new Turn(Role.TOOL_RESULT, text, null, callId, toolName, images);
        }

        public static Turn assistant(String text, List<ToolCall> calls) {
            return new Turn(Role.ASSISTANT, text, calls, null, null);
        }

        public static Turn toolResult(String callId, String toolName, String text) {
            return new Turn(Role.TOOL_RESULT, text, null, callId, toolName);
        }
    }

    public String system = "";
    public final List<Turn> turns = new ArrayList<>();
    public final List<ToolDef> tools = new ArrayList<>();
    /** Requested model (alias like "sonnet" or a full name); null means the bridge default. */
    public String model;
    /** When set, Claude must answer with JSON matching this schema (structured output). */
    public Map<String, Object> responseSchema;

    public Conversation addSystem(String text) {
        if (text != null && !text.isBlank()) {
            system = system.isBlank() ? text : system + "\n\n" + text;
        }
        return this;
    }

    /** What Claude answered. */
    public record Reply(String text, List<ToolCall> toolCalls, long inputTokens, long outputTokens, String model,
                        long durationMs) {
        public boolean wantsTools() {
            return toolCalls != null && !toolCalls.isEmpty();
        }
    }
}
