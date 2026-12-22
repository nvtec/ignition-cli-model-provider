package com.nvtec.climodelprovider.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns a chat (with tools, tool results and structured-output requests) into a single prompt for
 * {@code claude -p}, and the plain-text answer back into a reply. The command line runs with no tools of its
 * own, so tool use is a small JSON protocol: Claude names the tools to call and Ignition runs them.
 */
public final class PromptBuilder {
    private PromptBuilder() {
    }

    /** The system prompt, the conversation as text, and the pictures in the order the text numbers them. */
    public record Prompt(String system, String user, List<Conversation.Image> images) {
        public Prompt(String system, String user) {
            this(system, user, List.of());
        }
    }

    static final String BASE_SYSTEM =
            "You are Claude, answering through an API bridge for Ignition by Inductive Automation. "
                    + "Answer the conversation's last message directly. You have no file, shell or web access here.";

    public static Prompt build(Conversation c) {
        StringBuilder sys = new StringBuilder();
        sys.append(c.system == null || c.system.isBlank() ? BASE_SYSTEM : c.system.trim());
        boolean tools = !c.tools.isEmpty();
        if (tools) {
            sys.append("\n\n# Tools\n")
                    .append("The application can run these tools for you. You can't run them yourself: ask for them ")
                    .append("and the results come back in the conversation as [tool result] entries.\n\n");
            for (Conversation.ToolDef t : c.tools) {
                sys.append("## ").append(t.name()).append('\n');
                if (t.description() != null && !t.description().isBlank()) {
                    sys.append(t.description().trim()).append('\n');
                }
                sys.append("Arguments (JSON schema): ")
                        .append(t.parameters() == null ? "{}" : Json.write(t.parameters())).append("\n\n");
            }
            sys.append("# How to answer\n")
                    .append("Reply with exactly ONE JSON object and nothing else (no prose, no code fences), either\n")
                    .append("{\"action\":\"call_tools\",\"tool_calls\":[{\"name\":\"<tool name>\",\"arguments\":{...}}]}\n")
                    .append("to run one or more tools, or\n");
            if (c.responseSchema != null) {
                sys.append("{\"action\":\"reply\",\"json\":<an object matching the response schema below>}\n")
                        .append("when you have the final answer.\n");
            } else {
                sys.append("{\"action\":\"reply\",\"text\":\"<your final answer, in Markdown if useful>\"}\n")
                        .append("when you can answer.\n");
            }
            sys.append("Only call tools listed above, with arguments that match their schema.\n");
        }
        if (c.responseSchema != null) {
            sys.append("\n# Response format\nYour final answer must be JSON matching this schema");
            if (!tools) {
                sys.append(" (reply with the JSON object only, no prose, no code fences)");
            }
            sys.append(":\n").append(Json.write(c.responseSchema)).append('\n');
        }

        String user;
        List<Conversation.Image> images = new java.util.ArrayList<>();
        boolean simple = !tools && c.turns.size() == 1 && c.turns.get(0).role == Conversation.Role.USER;
        if (simple) {
            user = c.turns.get(0).text;
            images.addAll(c.turns.get(0).images);
        } else {
            StringBuilder u = new StringBuilder("<conversation>\n");
            for (Conversation.Turn t : c.turns) {
                // Pictures travel after the text, numbered; the transcript says where each one was sent.
                StringBuilder marks = new StringBuilder();
                for (Conversation.Image img : t.images) {
                    images.add(img);
                    marks.append("[picture ").append(images.size()).append(" attached here]\n");
                }
                switch (t.role) {
                    case USER -> u.append("[user]\n").append(t.text).append('\n').append(marks).append('\n');
                    case ASSISTANT -> {
                        if (!t.text.isBlank()) {
                            u.append("[assistant]\n").append(t.text).append("\n\n");
                        }
                        for (Conversation.ToolCall call : t.toolCalls) {
                            u.append("[assistant called tool] id=").append(call.id()).append(" name=")
                                    .append(call.name()).append(" arguments=")
                                    .append(Json.write(call.arguments() == null ? Map.of() : call.arguments()))
                                    .append("\n\n");
                        }
                    }
                    case TOOL_RESULT -> u.append("[tool result] id=").append(t.toolCallId)
                            .append(t.toolName == null ? "" : " name=" + t.toolName).append('\n')
                            .append(t.text).append('\n').append(marks).append('\n');
                }
            }
            u.append("</conversation>\n\nContinue as the assistant: answer the last entry");
            u.append(tools ? " with one JSON object as described in your instructions." : ".");
            user = u.toString();
        }
        return new Prompt(sys.toString(), user, images);
    }

    /** Reads Claude's plain answer back into text or tool calls. */
    public static Conversation.Reply parse(Conversation c, String answer) {
        if (c.tools.isEmpty()) {
            String text = answer;
            if (c.responseSchema != null) {
                Map<String, Object> obj = Json.findObject(answer);
                if (obj != null) {
                    text = Json.write(obj);
                }
            }
            return new Conversation.Reply(text, List.of(), 0, 0, null, 0);
        }
        Map<String, Object> obj = Json.findObject(answer);
        if (obj == null) {
            return new Conversation.Reply(answer, List.of(), 0, 0, null, 0);
        }
        String action = Json.str(obj.get("action"));
        List<Object> calls = Json.list(obj.get("tool_calls"));
        if ("call_tools".equals(action) || (!calls.isEmpty() && action == null)) {
            List<Conversation.ToolCall> out = new ArrayList<>();
            for (Object o : calls) {
                Map<String, Object> m = Json.map(o);
                if (m == null) {
                    continue;
                }
                String name = Json.str(m.get("name"));
                if (name == null || c.tools.stream().noneMatch(t -> t.name().equals(name))) {
                    continue;
                }
                Map<String, Object> args = Json.map(m.get("arguments"));
                if (args == null && m.get("arguments") instanceof String s) {
                    try {
                        args = Json.parseObject(s);
                    } catch (RuntimeException ignored) {
                        args = Map.of();
                    }
                }
                out.add(new Conversation.ToolCall("toolu_" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 24), name, args == null ? Map.of() : args));
            }
            if (!out.isEmpty()) {
                return new Conversation.Reply("", out, 0, 0, null, 0);
            }
        }
        Object json = obj.get("json");
        if (json != null) {
            return new Conversation.Reply(Json.write(json), List.of(), 0, 0, null, 0);
        }
        String text = Json.str(obj.get("text"));
        return new Conversation.Reply(text == null ? answer : text, List.of(), 0, 0, null, 0);
    }
}
