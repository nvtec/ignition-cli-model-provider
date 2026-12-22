package com.nvtec.climodelprovider.ignition;

import com.nvtec.climodelprovider.core.ClaudeCli;
import com.nvtec.climodelprovider.core.Conversation;
import com.nvtec.climodelprovider.core.Json;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.internal.JsonSchemaElementUtils;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A LangChain4j chat model that answers through {@code claude -p} on the person's subscription. */
public class ClaudeCliChatModel implements ChatModel {

    private final ClaudeCli cli;
    private final String modelName;
    private final List<ChatModelListener> listeners;
    private final boolean limitNoticeAsAnswer;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("CliModelProvider");

    public ClaudeCliChatModel(ClaudeCli cli, String modelName, ChatModelListener listener, boolean limitNoticeAsAnswer) {
        this.cli = cli;
        this.modelName = modelName;
        this.listeners = listener == null ? List.of() : List.of(listener);
        this.limitNoticeAsAnswer = limitNoticeAsAnswer;
    }

    /**
     * Turns a Claude Code failure into the LangChain4j error Catalyst understands, so its screens say
     * "is rate limiting requests" or "rejected the credentials" instead of "could not be reached".
     */
    static RuntimeException toCatalystError(ClaudeCli.CliException e) {
        String msg = "Claude (subscription via CLI): " + e.getMessage();
        return switch (e.kind()) {
            case LIMIT, BUSY -> new dev.langchain4j.exception.RateLimitException(msg);
            case REJECTED -> new dev.langchain4j.exception.InvalidRequestException(msg);
            case AUTH -> new dev.langchain4j.exception.AuthenticationException(msg);
            case TIMEOUT -> new dev.langchain4j.exception.TimeoutException(msg);
            case NOT_FOUND -> new RuntimeException(msg, e); // carries the IOException: Catalyst shows "could not be reached"
            case ERROR -> new dev.langchain4j.exception.InternalServerException(msg);
        };
    }

    @Override
    public List<ChatModelListener> listeners() {
        return listeners;
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        Conversation c = toConversation(request);
        Conversation.Reply reply;
        try {
            reply = cli.ask(c);
        } catch (ClaudeCli.CliException e) {
            if (e.kind() == ClaudeCli.CliException.Kind.LIMIT) {
                LOG.warn("Claude subscription usage limit reached: {}", e.getMessage());
                if (limitNoticeAsAnswer && c.responseSchema == null) {
                    // Chats, Designer Ask AI and Diagnostic summaries show this text (formatted as the JSON
                    // envelope Catalyst expects when it decodes replies via ReplyGuardrail/ReplyDecoder).
                    String notice = formatLimitNotice(c, "⚠ " + e.getMessage());
                    return ChatResponse.builder()
                            .aiMessage(AiMessage.from(notice))
                            .modelName(c.model)
                            .tokenUsage(new TokenUsage(0, 0))
                            .finishReason(FinishReason.STOP)
                            .build();
                }
            } else {
                LOG.warn("Claude Code failed ({}): {}", e.kind(), e.getMessage());
            }
            throw toCatalystError(e);
        }
        AiMessage ai;
        if (reply.wantsTools()) {
            List<ToolExecutionRequest> calls = new ArrayList<>();
            for (Conversation.ToolCall call : reply.toolCalls()) {
                calls.add(ToolExecutionRequest.builder().id(call.id()).name(call.name())
                        .arguments(Json.write(call.arguments())).build());
            }
            ai = reply.text().isBlank() ? AiMessage.from(calls) : AiMessage.from(reply.text(), calls);
        } else {
            ai = AiMessage.from(reply.text());
        }
        return ChatResponse.builder()
                .aiMessage(ai)
                .modelName(reply.model() == null ? c.model : reply.model())
                .tokenUsage(new TokenUsage((int) reply.inputTokens(), (int) reply.outputTokens()))
                .finishReason(reply.wantsTools() ? FinishReason.TOOL_EXECUTION : FinishReason.STOP)
                .build();
    }

    Conversation toConversation(ChatRequest request) {
        Conversation c = new Conversation();
        c.model = request.modelName() != null ? request.modelName() : modelName;
        List<ToolSpecification> specs = request.toolSpecifications();
        if (specs != null) {
            for (ToolSpecification t : specs) {
                Map<String, Object> params = t.parameters() == null ? null : JsonSchemaElementUtils.toMap(t.parameters());
                c.tools.add(new Conversation.ToolDef(t.name(), t.description(), params));
            }
        }
        ResponseFormat rf = request.responseFormat();
        if (rf != null && rf.type() == ResponseFormatType.JSON) {
            if (rf.jsonSchema() != null && rf.jsonSchema().rootElement() != null) {
                c.responseSchema = JsonSchemaElementUtils.toMap(rf.jsonSchema().rootElement());
            } else {
                c.responseSchema = Json.obj("type", "object");
            }
        }
        for (ChatMessage m : request.messages()) {
            if (m instanceof SystemMessage s) {
                c.addSystem(s.text());
            } else if (m instanceof UserMessage u) {
                List<Conversation.Image> images = new ArrayList<>();
                c.turns.add(Conversation.Turn.user(userText(u, images), images));
            } else if (m instanceof AiMessage a) {
                List<Conversation.ToolCall> calls = new ArrayList<>();
                if (a.hasToolExecutionRequests()) {
                    for (ToolExecutionRequest r : a.toolExecutionRequests()) {
                        Map<String, Object> args;
                        try {
                            args = Json.parseObject(r.arguments() == null || r.arguments().isBlank() ? "{}"
                                    : r.arguments());
                        } catch (RuntimeException e) {
                            args = Map.of("raw", String.valueOf(r.arguments()));
                        }
                        calls.add(new Conversation.ToolCall(r.id(), r.name(), args));
                    }
                }
                c.turns.add(Conversation.Turn.assistant(a.text(), calls));
            } else if (m instanceof ToolExecutionResultMessage t) {
                c.turns.add(Conversation.Turn.toolResult(t.id(), t.toolName(), t.text()));
            }
        }
        return c;
    }

    /** The message's text; its pictures are added to {@code images} (sent to Claude after the text). */
    static String userText(UserMessage u, List<Conversation.Image> images) {
        StringBuilder b = new StringBuilder();
        if (u.name() != null && !u.name().isBlank()) {
            b.append("(from ").append(u.name()).append(") ");
        }
        for (Content content : u.contents()) {
            if (content instanceof TextContent t) {
                b.append(t.text());
            } else if (content instanceof dev.langchain4j.data.message.ImageContent ic && ic.image() != null) {
                dev.langchain4j.data.image.Image img = ic.image();
                Conversation.Image picture = img.base64Data() != null
                        ? com.nvtec.climodelprovider.core.Images.of(img.mimeType(), img.base64Data())
                        : com.nvtec.climodelprovider.core.Images.fromDataUrl(img.url() == null ? null : img.url().toString());
                if (picture != null) {
                    images.add(picture);
                } else {
                    // Web links aren't fetched: the gateway shouldn't download whatever address a chat names.
                    b.append("[picture link not fetched: ").append(img.url()).append(']');
                }
            } else {
                b.append("[").append(content.type()).append(" omitted: only text and pictures are sent]");
            }
            b.append('\n');
        }
        return b.toString().trim();
    }

    /**
     * Shapes the usage-limit notice to match Catalyst's typed reply formats when Catalyst validates
     * replies through ReplyGuardrail/ReplyDecoder instead of setting ChatRequest.responseFormat.
     */
    static String formatLimitNotice(Conversation c, String notice) {
        String sys = c.system == null ? "" : c.system;
        StringBuilder userText = new StringBuilder();
        for (Conversation.Turn t : c.turns) {
            if (t.role == Conversation.Role.USER && t.text != null) {
                userText.append(t.text).append('\n');
            }
        }
        String all = sys + "\n" + userText;

        // Gateway Diagnostic Summary (DiagnosticDigestSummary: summary, status = HEALTHY|ATTENTION)
        if (all.contains("DiagnosticDigestSummary")
                || all.contains("Generate the diagnostic-digest summary for this page.")
                || (sys.contains("HEALTHY") && sys.contains("ATTENTION")
                && sys.contains("summary") && sys.contains("status"))) {
            return Json.write(Json.obj("summary", notice, "status", "ATTENTION"));
        }
        // Gateway Diagnostic Analysis (DiagnosticDigestAnalysis: analysis, issues[])
        if (all.contains("DiagnosticDigestAnalysis")) {
            return Json.write(Json.obj("analysis", notice, "issues", List.of()));
        }
        // Designer Ask AI (ResponseEnvelopeJson: {"type":"STATEMENT","text":"..."})
        if (all.contains("ResponseEnvelope")
                || (sys.contains("\"STATEMENT\"") && sys.contains("\"SUGGESTION\""))
                || (sys.contains("STATEMENT") && sys.contains("SUGGESTION") && sys.contains("\"type\""))) {
            return Json.write(Json.obj("type", "STATEMENT", "text", notice));
        }
        return notice;
    }
}
