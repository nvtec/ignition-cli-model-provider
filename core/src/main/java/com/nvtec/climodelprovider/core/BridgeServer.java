package com.nvtec.climodelprovider.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * A small HTTP endpoint on this computer that speaks the Anthropic Messages API ({@code /v1/messages}) and the
 * OpenAI Chat Completions API ({@code /v1/chat/completions}), answering every request through
 * {@code claude -p} on the person's subscription. Point Catalyst's built-in Anthropic or OpenAI model provider
 * at it ({@code http://127.0.0.1:<port>/v1}).
 */
public final class BridgeServer {

    /** One handled request, for the activity list. */
    public record Activity(Instant at, String api, String model, boolean ok, long millis, long inputTokens,
                           long outputTokens, String summary) {
    }

    private final ClaudeCli cli;
    private final int port;
    private final boolean allowNetwork;
    private final String accessKey;
    private final List<Models.Model> models;
    private final Consumer<Activity> listener;
    private HttpServer server;
    private ExecutorService pool;

    public BridgeServer(ClaudeCli cli, int port, boolean allowNetwork, String accessKey, List<Models.Model> models,
                        Consumer<Activity> listener) {
        this.cli = cli;
        this.port = port;
        this.allowNetwork = allowNetwork;
        this.accessKey = accessKey == null || accessKey.isBlank() ? null : accessKey.trim();
        this.models = models == null || models.isEmpty() ? Models.CATALOG : models;
        this.listener = listener == null ? a -> { } : listener;
    }

    /** Largest request body accepted (a long Catalyst conversation is well under this). */
    public static final int MAX_BODY_BYTES = 32 * 1024 * 1024;

    /** An Anthropic image block (Base64 or a data: link) into a picture; a web link is noted, never fetched. */
    private static void addAnthropicImage(Map<String, Object> block, List<Conversation.Image> images, StringBuilder text) {
        Map<String, Object> src = Json.map(block.get("source"));
        String kind = src == null ? null : Json.str(src.get("type"));
        Conversation.Image img = null;
        if ("base64".equals(kind)) {
            img = Images.of(Json.str(src.get("media_type")), Json.str(src.get("data")));
        } else if ("url".equals(kind)) {
            img = Images.fromDataUrl(Json.str(src.get("url")));
        }
        if (img != null) {
            images.add(img);
        } else {
            appendLine(text, "[picture link not fetched: only pictures sent inside the request are used]");
        }
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        if (allowNetwork && accessKey == null) {
            throw new IOException("Letting other computers use the bridge needs an access key");
        }
        InetSocketAddress addr = allowNetwork ? new InetSocketAddress(port)
                : new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
        HttpServer s = HttpServer.create(addr, 0);
        pool = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "cli-model-provider-http");
            t.setDaemon(true);
            return t;
        });
        s.setExecutor(pool);
        s.createContext("/", this::route);
        s.start();
        server = s;
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

    public synchronized boolean running() {
        return server != null;
    }

    public int port() {
        return server != null ? server.getAddress().getPort() : port;
    }

    // ---------------------------------------------------------------- routing

    private void route(HttpExchange ex) throws IOException {
        try (ex) {
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            // Web pages must not be able to use the subscription: browsers always send Origin, Ignition never does.
            // No CORS headers are sent, so a browser also blocks reading any answer.
            if ("OPTIONS".equals(method) || ex.getRequestHeaders().getFirst("Origin") != null) {
                send(ex, 403, errorBody(ex, "permission_error", "Requests from web pages are refused."));
                return;
            }
            // On this computer only, refuse other host names (stops DNS-rebinding pages from reaching it).
            if (!allowNetwork && !localHost(ex.getRequestHeaders().getFirst("Host"))) {
                send(ex, 403, errorBody(ex, "permission_error", "Unexpected host name."));
                return;
            }
            if (path.equals("/") || path.equals("/health") || path.equals("/v1") || path.equals("/v1/")) {
                send(ex, 200, Json.obj("ok", true, "service", "CLI Model Provider bridge",
                        "anthropic_base_url", base(ex), "openai_base_url", base(ex),
                        "models", models.stream().map(Models.Model::id).toList()));
                return;
            }
            if (!authorized(ex)) {
                send(ex, 401, errorBody(ex, "authentication_error", "Wrong or missing bridge access key."));
                return;
            }
            if (path.endsWith("/models") && "GET".equals(method)) {
                send(ex, 200, modelList());
            } else if (path.matches(".*/models/[^/]+") && "GET".equals(method)) {
                String id = path.substring(path.lastIndexOf('/') + 1);
                send(ex, 200, modelEntry(models.stream().filter(m -> m.id().equals(id)).findFirst()
                        .orElse(new Models.Model(id, id, 200_000, 64_000))));
            } else if (path.endsWith("/messages") && "POST".equals(method)) {
                anthropic(ex);
            } else if (path.endsWith("/chat/completions") && "POST".equals(method)) {
                openai(ex);
            } else if (path.endsWith("/messages/count_tokens") && "POST".equals(method)) {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                send(ex, 200, Json.obj("input_tokens", Math.max(1, body.length() / 4)));
            } else {
                send(ex, 404, errorBody(ex, "not_found_error", "No route for " + method + " " + path));
            }
        } catch (RuntimeException e) {
            try {
                send(ex, e instanceof TooLarge ? 413 : 400, errorBody(ex,
                        e instanceof TooLarge ? "request_too_large" : "invalid_request_error", String.valueOf(e.getMessage())));
            } catch (IOException ignored) {
                // client went away
            }
        }
    }

    private String base(HttpExchange ex) {
        return "http://127.0.0.1:" + ex.getLocalAddress().getPort() + "/v1";
    }

    private boolean authorized(HttpExchange ex) {
        if (accessKey == null) {
            return true;
        }
        String k = ex.getRequestHeaders().getFirst("x-api-key");
        if (k == null) {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            k = auth != null && auth.startsWith("Bearer ") ? auth.substring(7) : null;
        }
        return k != null && java.security.MessageDigest.isEqual(k.trim().getBytes(StandardCharsets.UTF_8),
                accessKey.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean localHost(String host) {
        if (host == null) {
            return false;
        }
        String h = host.trim().toLowerCase(java.util.Locale.ROOT);
        int colon = h.lastIndexOf(':');
        if (colon > 0 && h.indexOf(']') < colon) {
            h = h.substring(0, colon);
        }
        return h.equals("127.0.0.1") || h.equals("localhost") || h.equals("[::1]");
    }

    private Map<String, Object> modelEntry(Models.Model m) {
        return Json.obj("id", m.id(), "type", "model", "object", "model", "display_name", m.displayName(),
                "created_at", "2026-01-01T00:00:00Z", "created", 1767225600L, "owned_by", "anthropic",
                "max_input_tokens", m.contextTokens(), "max_tokens", m.maxOutputTokens(),
                "context_length", m.contextTokens());
    }

    private Map<String, Object> modelList() {
        List<Object> data = new ArrayList<>();
        for (Models.Model m : models) {
            data.add(modelEntry(m));
        }
        return Json.obj("object", "list", "data", data, "has_more", false,
                "first_id", models.get(0).id(), "last_id", models.get(models.size() - 1).id());
    }

    private static Map<String, Object> errorBody(HttpExchange ex, String type, String message) {
        // Both APIs read an "error" object with a message; Anthropic also wants type "error".
        return Json.obj("type", "error", "error", Json.obj("type", type, "message", message, "code", type));
    }

    // ---------------------------------------------------------------- Anthropic Messages API

    private void anthropic(HttpExchange ex) throws IOException {
        Map<String, Object> req = Json.parseObject(readBody(ex));
        Conversation c = new Conversation();
        c.model = Json.str(req.get("model"));
        Object system = req.get("system");
        if (system instanceof String s) {
            c.addSystem(s);
        } else {
            c.addSystem(blocksText(system));
        }
        for (Object o : Json.list(req.get("tools"))) {
            Map<String, Object> t = Json.map(o);
            if (t != null && t.get("name") != null) {
                c.tools.add(new Conversation.ToolDef(Json.str(t.get("name")), Json.str(t.get("description")),
                        Json.map(t.get("input_schema"))));
            }
        }
        c.responseSchema = anthropicSchema(req);
        for (Object o : Json.list(req.get("messages"))) {
            Map<String, Object> m = Json.map(o);
            if (m == null) {
                continue;
            }
            String role = Json.str(m.get("role"));
            Object content = m.get("content");
            if (content instanceof String s) {
                c.turns.add("assistant".equals(role) ? Conversation.Turn.assistant(s, null) : Conversation.Turn.user(s));
                continue;
            }
            StringBuilder text = new StringBuilder();
            List<Conversation.ToolCall> calls = new ArrayList<>();
            List<Conversation.Image> images = new ArrayList<>();
            for (Object bo : Json.list(content)) {
                Map<String, Object> b = Json.map(bo);
                if (b == null) {
                    continue;
                }
                String type = Json.str(b.get("type"));
                switch (type == null ? "" : type) {
                    case "text" -> appendLine(text, Json.str(b.get("text")));
                    case "tool_use" -> calls.add(new Conversation.ToolCall(Json.str(b.get("id")),
                            Json.str(b.get("name")), Json.map(b.get("input"))));
                    case "tool_result" -> {
                        if (!text.isEmpty() || !images.isEmpty()) {
                            c.turns.add(Conversation.Turn.user(text.toString(), images));
                            text.setLength(0);
                            images = new ArrayList<>();
                        }
                        Object rc = b.get("content");
                        String r = rc instanceof String s ? s : blocksText(rc);
                        List<Conversation.Image> resultImages = new ArrayList<>();
                        for (Object ro : Json.list(rc)) {
                            Map<String, Object> rb = Json.map(ro);
                            if (rb != null && "image".equals(Json.str(rb.get("type")))) {
                                addAnthropicImage(rb, resultImages, new StringBuilder());
                            }
                        }
                        if (Boolean.TRUE.equals(b.get("is_error"))) {
                            r = "ERROR: " + r;
                        }
                        c.turns.add(Conversation.Turn.toolResult(Json.str(b.get("tool_use_id")), null, r, resultImages));
                    }
                    case "image" -> addAnthropicImage(b, images, text);
                    case "document" -> appendLine(text, "[document omitted: the bridge sends text and pictures only]");
                    default -> {
                        // thinking and other blocks are not replayed
                    }
                }
            }
            if ("assistant".equals(role)) {
                c.turns.add(Conversation.Turn.assistant(text.toString(), calls));
            } else if (!text.isEmpty() || !images.isEmpty()) {
                c.turns.add(Conversation.Turn.user(text.toString(), images));
            }
        }
        boolean stream = Boolean.TRUE.equals(req.get("stream"));
        String id = "msg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        String model = c.model == null ? cli.settings().defaultModel() : c.model;

        if (stream) {
            ex.getResponseHeaders().add("Content-Type", "text/event-stream");
            ex.getResponseHeaders().add("Cache-Control", "no-cache");
            ex.sendResponseHeaders(200, 0);
            OutputStream os = ex.getResponseBody();
            sse(os, "message_start", Json.obj("type", "message_start", "message", Json.obj("id", id, "type",
                    "message", "role", "assistant", "model", model, "content", List.of(), "stop_reason", null,
                    "stop_sequence", null, "usage", Json.obj("input_tokens", 0, "output_tokens", 0))));
            sse(os, "ping", Json.obj("type", "ping"));
            Conversation.Reply r;
            try {
                r = ask(c, "Anthropic");
            } catch (ClaudeCli.CliException e) {
                sse(os, "error", Json.obj("type", "error", "error", Json.obj("type", anthropicType(e), "message",
                        e.getMessage())));
                return;
            }
            int index = 0;
            if (!r.text().isBlank()) {
                sse(os, "content_block_start", Json.obj("type", "content_block_start", "index", index,
                        "content_block", Json.obj("type", "text", "text", "")));
                for (String piece : chunks(r.text(), 400)) {
                    sse(os, "content_block_delta", Json.obj("type", "content_block_delta", "index", index,
                            "delta", Json.obj("type", "text_delta", "text", piece)));
                }
                sse(os, "content_block_stop", Json.obj("type", "content_block_stop", "index", index));
                index++;
            }
            for (Conversation.ToolCall call : r.toolCalls()) {
                sse(os, "content_block_start", Json.obj("type", "content_block_start", "index", index,
                        "content_block", Json.obj("type", "tool_use", "id", call.id(), "name", call.name(),
                                "input", Map.of())));
                sse(os, "content_block_delta", Json.obj("type", "content_block_delta", "index", index,
                        "delta", Json.obj("type", "input_json_delta", "partial_json", Json.write(call.arguments()))));
                sse(os, "content_block_stop", Json.obj("type", "content_block_stop", "index", index));
                index++;
            }
            sse(os, "message_delta", Json.obj("type", "message_delta", "delta", Json.obj("stop_reason",
                    r.wantsTools() ? "tool_use" : "end_turn", "stop_sequence", null), "usage",
                    Json.obj("input_tokens", r.inputTokens(), "output_tokens", r.outputTokens())));
            sse(os, "message_stop", Json.obj("type", "message_stop"));
            return;
        }

        Conversation.Reply r;
        try {
            r = ask(c, "Anthropic");
        } catch (ClaudeCli.CliException e) {
            retryAfter(ex, e);
            send(ex, httpStatus(e), Json.obj("type", "error", "error", Json.obj("type", anthropicType(e), "message",
                    e.getMessage())));
            return;
        }
        List<Object> content = new ArrayList<>();
        if (!r.text().isBlank() || !r.wantsTools()) {
            content.add(Json.obj("type", "text", "text", r.text()));
        }
        for (Conversation.ToolCall call : r.toolCalls()) {
            content.add(Json.obj("type", "tool_use", "id", call.id(), "name", call.name(), "input", call.arguments()));
        }
        send(ex, 200, Json.obj("id", id, "type", "message", "role", "assistant", "model", model,
                "content", content, "stop_reason", r.wantsTools() ? "tool_use" : "end_turn", "stop_sequence", null,
                "usage", Json.obj("input_tokens", r.inputTokens(), "output_tokens", r.outputTokens())));
    }

    private static Map<String, Object> anthropicSchema(Map<String, Object> req) {
        Map<String, Object> fmt = Json.map(req.get("output_format"));
        if (fmt == null) {
            Map<String, Object> cfg = Json.map(req.get("output_config"));
            fmt = cfg == null ? null : Json.map(cfg.get("format"));
        }
        if (fmt != null && "json_schema".equals(Json.str(fmt.get("type")))) {
            Map<String, Object> s = Json.map(fmt.get("schema"));
            return s == null ? Json.obj("type", "object") : s;
        }
        return null;
    }

    // ---------------------------------------------------------------- OpenAI Chat Completions API

    private void openai(HttpExchange ex) throws IOException {
        Map<String, Object> req = Json.parseObject(readBody(ex));
        Conversation c = new Conversation();
        c.model = Json.str(req.get("model"));
        for (Object o : Json.list(req.get("tools"))) {
            Map<String, Object> t = Json.map(o);
            Map<String, Object> f = t == null ? null : Json.map(t.get("function"));
            if (f != null && f.get("name") != null) {
                c.tools.add(new Conversation.ToolDef(Json.str(f.get("name")), Json.str(f.get("description")),
                        Json.map(f.get("parameters"))));
            }
        }
        Map<String, Object> rf = Json.map(req.get("response_format"));
        if (rf != null) {
            String type = Json.str(rf.get("type"));
            if ("json_schema".equals(type)) {
                Map<String, Object> js = Json.map(rf.get("json_schema"));
                Map<String, Object> schema = js == null ? null : Json.map(js.get("schema"));
                c.responseSchema = schema == null ? Json.obj("type", "object") : schema;
            } else if ("json_object".equals(type)) {
                c.responseSchema = Json.obj("type", "object");
            }
        }
        for (Object o : Json.list(req.get("messages"))) {
            Map<String, Object> m = Json.map(o);
            if (m == null) {
                continue;
            }
            String role = Json.str(m.get("role"));
            Object content = m.get("content");
            String text = content instanceof String s ? s : blocksText(content);
            List<Conversation.Image> images = new ArrayList<>();
            StringBuilder notes = new StringBuilder();
            for (Object po : Json.list(content)) {
                Map<String, Object> part = Json.map(po);
                if (part != null && "image_url".equals(Json.str(part.get("type")))) {
                    Object iu = part.get("image_url");
                    String url = iu instanceof String s ? s : Json.str(Json.map(iu) == null ? null : Json.map(iu).get("url"));
                    Conversation.Image img = Images.fromDataUrl(url);
                    if (img != null) {
                        images.add(img);
                    } else {
                        appendLine(notes, "[picture link not fetched: only pictures sent inside the request are used]");
                    }
                }
            }
            if (!notes.isEmpty()) {
                text = text.isEmpty() ? notes.toString() : text + "\n" + notes;
            }
            switch (role == null ? "user" : role) {
                case "system", "developer" -> c.addSystem(text);
                case "assistant" -> {
                    List<Conversation.ToolCall> calls = new ArrayList<>();
                    for (Object tco : Json.list(m.get("tool_calls"))) {
                        Map<String, Object> tc = Json.map(tco);
                        Map<String, Object> f = tc == null ? null : Json.map(tc.get("function"));
                        if (f == null) {
                            continue;
                        }
                        Map<String, Object> args;
                        try {
                            args = Json.parseObject(String.valueOf(f.get("arguments")));
                        } catch (RuntimeException e) {
                            args = Map.of();
                        }
                        calls.add(new Conversation.ToolCall(Json.str(tc.get("id")), Json.str(f.get("name")), args));
                    }
                    c.turns.add(Conversation.Turn.assistant(text, calls));
                }
                case "tool", "function" -> c.turns.add(Conversation.Turn.toolResult(Json.str(m.get("tool_call_id")),
                        Json.str(m.get("name")), text, images));
                default -> c.turns.add(Conversation.Turn.user(text, images));
            }
        }
        boolean stream = Boolean.TRUE.equals(req.get("stream"));
        String id = "chatcmpl-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        long created = Instant.now().getEpochSecond();
        String model = c.model == null ? cli.settings().defaultModel() : c.model;

        if (stream) {
            ex.getResponseHeaders().add("Content-Type", "text/event-stream");
            ex.getResponseHeaders().add("Cache-Control", "no-cache");
            ex.sendResponseHeaders(200, 0);
            OutputStream os = ex.getResponseBody();
            data(os, chunk(id, created, model, Json.obj("role", "assistant", "content", ""), null, null));
            Conversation.Reply r;
            try {
                r = ask(c, "OpenAI");
            } catch (ClaudeCli.CliException e) {
                data(os, Json.obj("error", Json.obj("message", e.getMessage(), "type", openAiType(e))));
                os.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (!r.text().isBlank()) {
                for (String piece : chunks(r.text(), 400)) {
                    data(os, chunk(id, created, model, Json.obj("content", piece), null, null));
                }
            }
            int i = 0;
            for (Conversation.ToolCall call : r.toolCalls()) {
                data(os, chunk(id, created, model, Json.obj("tool_calls", List.of(Json.obj("index", i++, "id",
                        call.id(), "type", "function", "function", Json.obj("name", call.name(), "arguments",
                                Json.write(call.arguments()))))), null, null));
            }
            data(os, chunk(id, created, model, Map.of(), r.wantsTools() ? "tool_calls" : "stop", usage(r)));
            os.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
            os.flush();
            return;
        }

        Conversation.Reply r;
        try {
            r = ask(c, "OpenAI");
        } catch (ClaudeCli.CliException e) {
            retryAfter(ex, e);
            send(ex, httpStatus(e), Json.obj("error", Json.obj("message", e.getMessage(), "type", openAiType(e))));
            return;
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("content", r.wantsTools() && r.text().isBlank() ? null : r.text());
        if (r.wantsTools()) {
            List<Object> calls = new ArrayList<>();
            for (Conversation.ToolCall call : r.toolCalls()) {
                calls.add(Json.obj("id", call.id(), "type", "function", "function",
                        Json.obj("name", call.name(), "arguments", Json.write(call.arguments()))));
            }
            message.put("tool_calls", calls);
        }
        send(ex, 200, Json.obj("id", id, "object", "chat.completion", "created", created, "model", model,
                "choices", List.of(Json.obj("index", 0, "message", message, "finish_reason",
                        r.wantsTools() ? "tool_calls" : "stop")), "usage", usage(r)));
    }

    private static Map<String, Object> usage(Conversation.Reply r) {
        return Json.obj("prompt_tokens", r.inputTokens(), "completion_tokens", r.outputTokens(),
                "total_tokens", r.inputTokens() + r.outputTokens());
    }

    private static Map<String, Object> chunk(String id, long created, String model, Map<String, Object> delta,
                                             String finish, Map<String, Object> usage) {
        Map<String, Object> m = Json.obj("id", id, "object", "chat.completion.chunk", "created", created,
                "model", model, "choices", List.of(Json.obj("index", 0, "delta", delta, "finish_reason", finish)));
        if (usage != null) {
            m.put("usage", usage);
        }
        return m;
    }

    // ---------------------------------------------------------------- shared

    private Conversation.Reply ask(Conversation c, String api) throws ClaudeCli.CliException {
        long start = System.currentTimeMillis();
        try {
            Conversation.Reply r = cli.ask(c);
            String summary = r.wantsTools()
                    ? "asked for " + r.toolCalls().stream().map(Conversation.ToolCall::name).toList()
                    : preview(r.text());
            listener.accept(new Activity(Instant.now(), api, r.model(), true, r.durationMs(), r.inputTokens(),
                    r.outputTokens(), summary));
            return r;
        } catch (ClaudeCli.CliException e) {
            listener.accept(new Activity(Instant.now(), api, c.model, false, System.currentTimeMillis() - start,
                    0, 0, e.getMessage()));
            throw e;
        }
    }

    private static int httpStatus(ClaudeCli.CliException e) {
        return switch (e.kind()) {
            case LIMIT, BUSY -> 429;
            case AUTH -> 401;
            case TIMEOUT -> 504;
            case REJECTED -> 400;
            case NOT_FOUND, ERROR -> 502;
        };
    }

    private static String anthropicType(ClaudeCli.CliException e) {
        return switch (e.kind()) {
            case LIMIT, BUSY -> "rate_limit_error";
            case AUTH -> "authentication_error";
            case REJECTED -> "invalid_request_error";
            default -> "api_error";
        };
    }

    private static String openAiType(ClaudeCli.CliException e) {
        return switch (e.kind()) {
            case LIMIT, BUSY -> "rate_limit_exceeded";
            case AUTH -> "invalid_api_key";
            case REJECTED -> "invalid_request_error";
            default -> "api_error";
        };
    }

    /** Tells clients how many seconds until they may try again. */
    private static void retryAfter(HttpExchange ex, ClaudeCli.CliException e) {
        if (e.kind() == ClaudeCli.CliException.Kind.BUSY) {
            ex.getResponseHeaders().set("retry-after", "5");
        }
        if (e.kind() == ClaudeCli.CliException.Kind.LIMIT && e.reset() != null && e.reset().at() != null) {
            long s = Math.max(1, java.time.Duration.between(Instant.now(), e.reset().at()).getSeconds());
            ex.getResponseHeaders().set("retry-after", String.valueOf(s));
        }
    }

    public static String preview(String s) {
        String one = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        return one.length() > 90 ? one.substring(0, 90) + "…" : one;
    }

    private static String blocksText(Object blocks) {
        StringBuilder b = new StringBuilder();
        for (Object o : Json.list(blocks)) {
            Map<String, Object> m = Json.map(o);
            if (m != null && m.get("text") != null) {
                appendLine(b, Json.str(m.get("text")));
            } else if (o instanceof String s) {
                appendLine(b, s);
            }
        }
        return b.toString();
    }

    private static void appendLine(StringBuilder b, String s) {
        if (s == null || s.isEmpty()) {
            return;
        }
        if (!b.isEmpty()) {
            b.append('\n');
        }
        b.append(s);
    }

    private static List<String> chunks(String s, int size) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < s.length(); i += size) {
            out.add(s.substring(i, Math.min(s.length(), i + size)));
        }
        return out;
    }

    /** Thrown when a request body is larger than {@link #MAX_BODY_BYTES}. */
    static final class TooLarge extends RuntimeException {
        TooLarge() {
            super("Request body over " + (MAX_BODY_BYTES / (1024 * 1024)) + " MB");
        }
    }

    private static String readBody(HttpExchange ex) throws IOException {
        String declared = ex.getRequestHeaders().getFirst("Content-Length");
        if (declared != null) {
            try {
                if (Long.parseLong(declared.trim()) > MAX_BODY_BYTES) {
                    throw new TooLarge();
                }
            } catch (NumberFormatException ignored) {
                // read and measure instead
            }
        }
        byte[] b = ex.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (b.length > MAX_BODY_BYTES) {
            throw new TooLarge();
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    private static void send(HttpExchange ex, int status, Object body) throws IOException {
        byte[] bytes = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
    }

    private static void sse(OutputStream os, String event, Object data) throws IOException {
        os.write(("event: " + event + "\ndata: " + Json.write(data) + "\n\n").getBytes(StandardCharsets.UTF_8));
        os.flush();
    }

    private static void data(OutputStream os, Object data) throws IOException {
        os.write(("data: " + Json.write(data) + "\n\n").getBytes(StandardCharsets.UTF_8));
        os.flush();
    }
}
