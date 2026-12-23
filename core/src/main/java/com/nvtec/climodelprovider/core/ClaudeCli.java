package com.nvtec.climodelprovider.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs the Claude Code command line ({@code claude -p}): one process per request,
 * prompt on standard input, JSON result on standard output, no built-in tools, nothing saved. The person's
 * Claude subscription login (or a long-lived token from {@code claude setup-token}) pays for it.
 */
public final class ClaudeCli {

    /** How to run the command line. */
    public record Settings(String executable, String defaultModel, int timeoutSeconds, String oauthToken,
                           String effort, String profileDir, int maxConcurrent, String gate) {
        public Settings {
            if (defaultModel == null || defaultModel.isBlank()) {
                defaultModel = "sonnet";
            }
            if (timeoutSeconds <= 0) {
                timeoutSeconds = 300;
            }
            if (maxConcurrent <= 0) {
                maxConcurrent = DEFAULT_MAX_CONCURRENT;
            }
            if (gate == null || gate.isBlank()) {
                gate = "default";
            }
        }

        public Settings(String executable, String defaultModel, int timeoutSeconds, String oauthToken, String effort,
                        String profileDir) {
            this(executable, defaultModel, timeoutSeconds, oauthToken, effort, profileDir, 0, null);
        }

        public Settings(String executable, String defaultModel, int timeoutSeconds, String oauthToken, String effort) {
            this(executable, defaultModel, timeoutSeconds, oauthToken, effort, null);
        }

        public static Settings defaults() {
            return new Settings(null, "sonnet", 300, null, null, null);
        }
    }

    /** How many claude processes may run at once per provider unless configured: each one is a full program. */
    public static final int DEFAULT_MAX_CONCURRENT = 3;
    /** Most output read from one run; anything beyond is dropped so a runaway answer can't exhaust memory. */
    static final int MAX_OUTPUT_BYTES = 16 * 1024 * 1024;

    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.Semaphore> GATES =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger RUNNING = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger PEAK = new java.util.concurrent.atomic.AtomicInteger();

    /** Claude processes running right now in this program, and the most seen at once. */
    public static int running() {
        return RUNNING.get();
    }

    public static int peakRunning() {
        return PEAK.get();
    }

    /** A model name is only ever letters, digits and . _ - [ ] (e.g. sonnet, claude-sonnet-5-5[1m]). */
    private static final java.util.regex.Pattern SAFE_MODEL =
            java.util.regex.Pattern.compile("[A-Za-z0-9][A-Za-z0-9._\\[\\]-]{0,79}");
    private static final java.util.Set<String> EFFORTS = java.util.Set.of("low", "medium", "high", "xhigh", "max");

    /** Refuses a model name that isn't a plain name, so nothing from a request can become an option or command. */
    public static String checkModel(String model) throws CliException {
        if (model == null || !SAFE_MODEL.matcher(model).matches()) {
            throw new CliException("Refused model name '" + printable(model)
                    + "': only letters, digits and . _ - [ ] are allowed", CliException.Kind.REJECTED, null, null);
        }
        return model;
    }

    private static String printable(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("[^\\x20-\\x7E]", "?");
        return t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }

    /** The command line failed, timed out or Claude answered with an error. */
    public static final class CliException extends Exception {
        /** What kind of failure, so callers can tell a used-up subscription from a missing program. */
        public enum Kind { LIMIT, AUTH, TIMEOUT, NOT_FOUND, ERROR, REJECTED, BUSY }

        private final Kind kind;
        private final transient Limits.Reset reset;

        public CliException(String message) {
            this(message, Kind.ERROR, null, null);
        }

        public CliException(String message, Throwable cause) {
            this(message, Kind.ERROR, null, cause);
        }

        public CliException(String message, Kind kind, Limits.Reset reset, Throwable cause) {
            super(message, cause);
            this.kind = kind == null ? Kind.ERROR : kind;
            this.reset = reset;
        }

        public Kind kind() {
            return kind;
        }

        /** When the subscription's limit resets, if Claude Code said (only for {@link Kind#LIMIT}). */
        public Limits.Reset reset() {
            return reset;
        }
    }

    /** What {@code claude auth status} says. */
    public record AuthStatus(boolean found, boolean loggedIn, String method, String subscription, String expires,
                             String version, String executable, String problem) {
    }

    private final Settings settings;

    public ClaudeCli(Settings settings) {
        this.settings = settings == null ? Settings.defaults() : settings;
    }

    public Settings settings() {
        return settings;
    }

    // ---------------------------------------------------------------- finding the program

    /** The configured program, or where Claude Code is normally installed, or "claude" on the PATH. */
    public String executable() {
        String configured = settings.executable();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        return locate();
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static boolean mac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    /** A program file this account may start (on Windows, just that it exists). */
    private static boolean runnable(File program) {
        return program.isFile() && (windows() || program.canExecute());
    }

    public static String locate() {
        boolean windows = windows();
        List<String> candidates = new ArrayList<>();
        String home = System.getProperty("user.home");
        if (windows) {
            candidates.add(home + "\\.local\\bin\\claude.exe");
            String appData = System.getenv("APPDATA");
            if (appData != null) {
                candidates.add(appData + "\\npm\\claude.cmd");
            }
        } else {
            candidates.add(home + "/.local/bin/claude");
            candidates.add(home + "/.claude/local/claude");
            candidates.add("/usr/local/bin/claude");
            candidates.add("/usr/bin/claude");
            candidates.add("/opt/homebrew/bin/claude");
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                if (windows) {
                    candidates.add(dir + "\\claude.exe");
                    candidates.add(dir + "\\claude.cmd");
                } else {
                    candidates.add(dir + "/claude");
                }
            }
        }
        for (String c : candidates) {
            if (c != null && runnable(new File(c))) {
                return c;
            }
        }
        // Running as a service (Ignition's gateway runs as the system account): look in people's profiles,
        // preferring the one that is signed in to Claude Code and used most recently.
        for (Path profile : signedInProfiles()) {
            Path exe = windows ? profile.resolve(".local\\bin\\claude.exe") : profile.resolve(".local/bin/claude");
            if (runnable(exe.toFile())) {
                return exe.toString();
            }
            Path npm = profile.resolve("AppData\\Roaming\\npm\\claude.cmd");
            if (windows && Files.isRegularFile(npm)) {
                return npm.toString();
            }
        }
        for (Path profile : allProfiles()) {
            Path exe = windows ? profile.resolve(".local\\bin\\claude.exe") : profile.resolve(".local/bin/claude");
            if (runnable(exe.toFile())) {
                return exe.toString();
            }
        }
        return windows ? "claude.exe" : "claude";
    }

    // ---------------------------------------------------------------- whose sign-in

    private static Path credentials(Path profile) {
        return profile.resolve(".claude").resolve(".credentials.json");
    }

    /**
     * True when the profile has a Claude Code sign-in this account can use. On Linux and macOS the file is readable
     * only by its owner, so another person's sign-in can exist and still be useless here.
     */
    private static boolean signedIn(Path profile) {
        Path file = credentials(profile);
        return Files.isRegularFile(file) && (windows() || Files.isReadable(file));
    }

    /** True when this program's own account has a Claude Code sign-in. */
    public static boolean ownAccountSignedIn() {
        return signedIn(Path.of(System.getProperty("user.home")));
    }

    /** The setup-token to use: the configured one, else CLAUDE_CODE_OAUTH_TOKEN from the environment, else null. */
    private String token() {
        String t = settings.oauthToken();
        if (t == null || t.isBlank()) {
            t = System.getenv("CLAUDE_CODE_OAUTH_TOKEN");
        }
        return t == null || t.isBlank() ? null : t.trim();
    }

    /** The folder that holds every person's profile (C:\Users, /home or /Users). */
    private static Path profilesRoot() {
        if (windows()) {
            String pub = System.getenv("PUBLIC");
            if (pub != null && Path.of(pub).getParent() != null) {
                return Path.of(pub).getParent();
            }
            String drive = System.getenv("SystemDrive");
            return Path.of((drive == null ? "C:" : drive) + "\\Users");
        }
        return Path.of(mac() ? "/Users" : "/home");
    }

    private static List<Path> allProfiles() {
        List<Path> out = new ArrayList<>();
        try (var s = Files.list(profilesRoot())) {
            s.filter(Files::isDirectory).forEach(out::add);
        } catch (IOException | RuntimeException ignored) {
            // no access: nothing to offer
        }
        return out;
    }

    /** Profiles with a Claude Code sign-in, most recently used first. */
    static List<Path> signedInProfiles() {
        List<Path> out = new ArrayList<>(allProfiles().stream().filter(ClaudeCli::signedIn).toList());
        out.sort((a, b) -> {
            try {
                return Files.getLastModifiedTime(credentials(b)).compareTo(Files.getLastModifiedTime(credentials(a)));
            } catch (IOException e) {
                return 0;
            }
        });
        return out;
    }

    /**
     * The profile whose Claude Code sign-in the command line should use, or null to use this account's own.
     * Chosen when this program runs under an account that never signed in (like the gateway service) and no
     * setup-token was given: the configured folder, else the profile the claude program lives in, else the
     * most recently signed-in profile on this computer.
     */
    public Path borrowedProfile() {
        if (settings.profileDir() != null && !settings.profileDir().isBlank()) {
            return Path.of(settings.profileDir().trim());
        }
        if (token() != null) {
            return null;
        }
        if (ownAccountSignedIn()) {
            return null;
        }
        Path exe = Path.of(executable());
        Path p = exe.getParent();
        if (p != null && p.getFileName() != null && p.getFileName().toString().equalsIgnoreCase("bin")
                && p.getParent() != null && p.getParent().getFileName() != null
                && p.getParent().getFileName().toString().equalsIgnoreCase(".local")) {
            Path profile = p.getParent().getParent();
            if (profile != null && signedIn(profile)) {
                return profile;
            }
        }
        List<Path> signed = signedInProfiles();
        return signed.isEmpty() ? null : signed.get(0);
    }

    /** One line for logs: which program and whose sign-in. */
    public String describe() {
        String who;
        if (settings.oauthToken() != null && !settings.oauthToken().isBlank()) {
            who = "a setup-token";
        } else if (token() != null) {
            who = "the setup-token in CLAUDE_CODE_OAUTH_TOKEN";
        } else {
            Path b = borrowedProfile();
            who = b != null ? "the Claude Code sign-in in " + b
                    : ownAccountSignedIn() ? "this account's own sign-in"
                    : mac() ? "no sign-in file found (on a Mac it is usually in this account's Keychain; if requests fail, run claude auth login with this account)"
                    : "no sign-in found (run claude auth login with the account that runs the gateway)";
        }
        return executable() + " with " + who;
    }

    // ---------------------------------------------------------------- status

    public AuthStatus status() {
        String exe = executable();
        try {
            Run v = exec(List.of(exe, "--version"), null, 30);
            String version = v.stdout.trim();
            Run s = exec(List.of(exe, "auth", "status"), null, 30);
            Map<String, Object> m = Json.findObject(s.stdout);
            if (m == null) {
                return new AuthStatus(true, false, null, null, null, version, exe,
                        "Couldn't read the sign-in status: " + firstLine(s.stderr + s.stdout));
            }
            boolean logged = Boolean.TRUE.equals(m.get("loggedIn"));
            String method = Json.str(m.get("authMethod"));
            if (token() != null) {
                method = "token from claude setup-token";
            }
            return new AuthStatus(true, logged, method, Json.str(m.get("subscriptionType")),
                    Json.str(m.get("loginExpiresAt")), version, exe,
                    logged ? null : "Not signed in: run `claude auth login`.");
        } catch (IOException e) {
            return new AuthStatus(false, false, null, null, null, null, exe,
                    "Claude Code isn't installed here (" + e.getMessage() + ")");
        } catch (CliException e) {
            return new AuthStatus(true, false, null, null, null, null, exe, e.getMessage());
        }
    }

    // ---------------------------------------------------------------- asking

    /** Sends the conversation to Claude and returns its reply (text or tool calls). */
    public Conversation.Reply ask(Conversation conv) throws CliException {
        PromptBuilder.Prompt prompt = PromptBuilder.build(conv);
        String model = checkModel(conv.model == null || conv.model.isBlank() ? settings.defaultModel()
                : Models.toCli(conv.model));
        Path sys = null;
        long start = System.currentTimeMillis();
        java.util.concurrent.Semaphore gate = GATES.computeIfAbsent(settings.gate() + "#" + settings.maxConcurrent(),
                k -> new java.util.concurrent.Semaphore(settings.maxConcurrent(), true));
        boolean acquired = false;
        try {
            // Only a few claude processes at once: the rest wait their turn (each run is a whole program).
            try {
                acquired = gate.tryAcquire(settings.timeoutSeconds(), TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CliException("Interrupted while waiting for a free Claude slot", CliException.Kind.BUSY, null, e);
            }
            if (!acquired) {
                throw new CliException("Busy: " + settings.maxConcurrent() + " Claude requests were already running and "
                        + "none finished within " + settings.timeoutSeconds() + " s", CliException.Kind.BUSY, null, null);
            }
            Path work = workDir();
            sys = privateTempFile(work);
            Files.writeString(sys, prompt.system(), StandardCharsets.UTF_8);
            // The program is started directly, never through a shell; the prompt goes on standard input and the
            // system prompt in a private file, so request text never becomes part of the command line.
            boolean pictures = !prompt.images().isEmpty();
            if (pictures) {
                Images.check(prompt.images());
            }
            List<String> cmd = new ArrayList<>(List.of(executable(), "-p"));
            if (pictures) {
                // Pictures go the way Claude Code's own SDK sends them: one structured user message on standard
                // input (text and image blocks), with the result read from the last line of the output.
                cmd.addAll(List.of("--input-format", "stream-json", "--output-format", "stream-json", "--verbose"));
            } else {
                cmd.addAll(List.of("--output-format", "json"));
            }
            cmd.addAll(List.of(
                    "--model", model,
                    "--system-prompt-file", sys.toString(),
                    "--no-session-persistence",
                    "--strict-mcp-config",
                    "--disable-slash-commands",
                    "--permission-prompts", "none",
                    "--tools=",
                    // No command, code or web tools; user/project settings files and hooks are ignored.
                    "--restricted",
                    "--safe-mode"));
            String stdin = pictures ? streamJsonMessage(prompt) : prompt.user();
            String effort = settings.effort() == null ? "" : settings.effort().trim().toLowerCase(java.util.Locale.ROOT);
            if (!effort.isEmpty()) {
                if (!EFFORTS.contains(effort)) {
                    throw new CliException("Refused effort '" + printable(effort) + "': use low, medium, high, xhigh or max",
                            CliException.Kind.REJECTED, null, null);
                }
                cmd.add("--effort");
                cmd.add(effort);
            }
            checkBatchArguments(cmd);
            Run run;
            try {
                RUNNING.incrementAndGet();
                PEAK.accumulateAndGet(RUNNING.get(), Math::max);
                run = exec(cmd, stdin, settings.timeoutSeconds());
            } catch (IOException e) {
                throw new CliException("Couldn't start Claude Code (" + executable() + "): " + e.getMessage()
                        + ". " + (windows()
                        ? "Set 'Claude program' to the full path of claude.exe, e.g. C:\\Users\\<you>\\.local\\bin\\claude.exe"
                        : "Install claude where the gateway's account can run it, e.g. /usr/local/bin/claude, or set "
                                + "'Claude program' to its full path"),
                        CliException.Kind.NOT_FOUND, null, e);
            } finally {
                RUNNING.decrementAndGet();
            }
            Map<String, Object> out = lastJsonLine(run.stdout);
            if (out == null) {
                String why = firstLine(run.stderr.isBlank() ? run.stdout : run.stderr);
                throw Limits.classify("Claude Code didn't answer (exit " + run.exit + "): " + why, null,
                        run.stdout + "\n" + run.stderr);
            }
            String result = Json.str(out.get("result"));
            if (Boolean.TRUE.equals(out.get("is_error"))) {
                Object status = out.get("api_error_status");
                throw Limits.classify(result == null ? "Claude Code reported an error" : result,
                        status instanceof Number n ? n.intValue() : null, result);
            }
            Map<String, Object> usage = Json.map(out.get("usage"));
            long in = 0;
            long outTok = 0;
            if (usage != null) {
                in = Json.num(usage.get("input_tokens"), 0) + Json.num(usage.get("cache_read_input_tokens"), 0)
                        + Json.num(usage.get("cache_creation_input_tokens"), 0);
                outTok = Json.num(usage.get("output_tokens"), 0);
            }
            String used = model;
            Map<String, Object> mu = Json.map(out.get("modelUsage"));
            if (mu != null && !mu.isEmpty()) {
                used = mu.keySet().iterator().next();
            }
            Conversation.Reply parsed = PromptBuilder.parse(conv, result == null ? "" : result);
            return new Conversation.Reply(parsed.text(), parsed.toolCalls(), in, outTok, used,
                    System.currentTimeMillis() - start);
        } catch (IOException e) {
            throw new CliException("Couldn't prepare the request: " + e.getMessage(), e);
        } finally {
            if (acquired) {
                gate.release();
            }
            if (sys != null) {
                try {
                    Files.deleteIfExists(sys);
                } catch (IOException ignored) {
                    // temp file; the OS cleans it later
                }
            }
        }
    }

    /** One stream-json user message: the conversation text, then each picture labelled "Picture n:". */
    static String streamJsonMessage(PromptBuilder.Prompt prompt) {
        List<Object> content = new ArrayList<>();
        content.add(Json.obj("type", "text", "text", prompt.user()));
        int n = 0;
        for (Conversation.Image img : prompt.images()) {
            n++;
            content.add(Json.obj("type", "text", "text", "Picture " + n + ":"));
            content.add(Json.obj("type", "image", "source",
                    Json.obj("type", "base64", "media_type", img.mediaType(), "data", img.base64())));
        }
        return Json.write(Json.obj("type", "user", "message", Json.obj("role", "user", "content", content))) + "\n";
    }

    /**
     * When the program is a .cmd/.bat (an npm install), Windows runs it through cmd.exe, which reads characters like
     * & | &lt; &gt; ^ % as commands: refuse any argument holding them instead of trusting quoting.
     */
    static void checkBatchArguments(List<String> cmd) throws CliException {
        String exe = cmd.get(0).toLowerCase(java.util.Locale.ROOT);
        if (!(exe.endsWith(".cmd") || exe.endsWith(".bat"))) {
            return;
        }
        for (String a : cmd.subList(1, cmd.size())) {
            if (a.matches(".*[&|<>^%!\"()\\r\\n].*")) {
                throw new CliException("Refused to pass '" + printable(a) + "' to a batch file (" + cmd.get(0)
                        + "): it holds characters cmd.exe would treat as commands. Point 'Claude program' at claude.exe.",
                        CliException.Kind.REJECTED, null, null);
            }
        }
    }

    /** A temp file only this account can read (the system prompt may hold plant data). */
    static Path privateTempFile(Path dir) throws IOException {
        Path f = Files.createTempFile(dir, "system-", ".txt");
        try {
            var acl = Files.getFileAttributeView(f, java.nio.file.attribute.AclFileAttributeView.class);
            if (acl != null) {
                var owner = acl.getOwner();
                var entry = java.nio.file.attribute.AclEntry.newBuilder()
                        .setType(java.nio.file.attribute.AclEntryType.ALLOW)
                        .setPrincipal(owner)
                        .setPermissions(java.util.EnumSet.allOf(java.nio.file.attribute.AclEntryPermission.class))
                        .build();
                acl.setAcl(List.of(entry));
            } else {
                Files.setPosixFilePermissions(f, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            }
        } catch (IOException | UnsupportedOperationException e) {
            // best effort: the file is deleted right after the run either way
        }
        return f;
    }

    private static Path privateWorkDir;

    /** A private, empty folder for the command line to run in, so it never sees anyone's project files. */
    public static synchronized Path workDir() throws IOException {
        if (!windows()) {
            // /tmp is shared by every account on Linux: a fixed name made by one account locks out the others, so each
            // run of this program makes its own (readable only by this account), again if a cleaner removed it.
            if (privateWorkDir == null || !Files.isDirectory(privateWorkDir)) {
                privateWorkDir = Files.createTempDirectory("cli-model-provider-work-");
                privateWorkDir.toFile().deleteOnExit();
            }
            return privateWorkDir;
        }
        Path p = Path.of(System.getProperty("java.io.tmpdir"), "cli-model-provider-work");
        Files.createDirectories(p);
        return p;
    }

    // ---------------------------------------------------------------- process plumbing

    private record Run(int exit, String stdout, String stderr) {
    }

    private Run exec(List<String> cmd, String stdin, int timeoutSeconds) throws IOException, CliException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(workDir().toFile());
        Map<String, String> env = pb.environment();
        // Never let an API key take over: the subscription login (or its token) pays.
        env.remove("ANTHROPIC_API_KEY");
        env.remove("ANTHROPIC_AUTH_TOKEN");
        String token = token();
        if (token != null) {
            env.put("CLAUDE_CODE_OAUTH_TOKEN", token);
        } else {
            Path profile = borrowedProfile();
            if (profile != null) {
                // Run as if from that person's profile so the command line finds their sign-in and settings.
                String home = profile.toString();
                env.put("USERPROFILE", home);
                env.put("HOME", home);
                if (home.length() > 2 && home.charAt(1) == ':') {
                    env.put("HOMEDRIVE", home.substring(0, 2));
                    env.put("HOMEPATH", home.substring(2));
                }
                env.put("APPDATA", profile.resolve("AppData").resolve("Roaming").toString());
                env.put("LOCALAPPDATA", profile.resolve("AppData").resolve("Local").toString());
            }
        }
        env.put("CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC", "1");
        Process p = pb.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread to = pump(p.getInputStream(), out);
        Thread te = pump(p.getErrorStream(), err);
        try (OutputStream os = p.getOutputStream()) {
            if (stdin != null) {
                os.write(stdin.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
            // the process may have ended already; its output says why
        }
        try {
            if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                throw new CliException("Claude Code took longer than " + timeoutSeconds + " seconds",
                        CliException.Kind.TIMEOUT, null, null);
            }
            to.join(5000);
            te.join(5000);
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new CliException("Interrupted");
        }
        return new Run(p.exitValue(), out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static Thread pump(InputStream in, ByteArrayOutputStream sink) {
        Thread t = new Thread(() -> {
            try (in) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    if (sink.size() + n <= MAX_OUTPUT_BYTES) {
                        sink.write(buf, 0, n);
                    } // else keep draining so the process never blocks, but drop the excess
                }
            } catch (IOException ignored) {
                // stream closed
            }
        }, "claude-cli-pipe");
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static Map<String, Object> lastJsonLine(String text) {
        String[] lines = text.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            String l = lines[i].trim();
            if (l.startsWith("{") && l.endsWith("}")) {
                try {
                    return Json.parseObject(l);
                } catch (RuntimeException ignored) {
                    // keep looking
                }
            }
        }
        return Json.findObject(text);
    }

    static String firstLine(String s) {
        if (s == null) {
            return "";
        }
        for (String l : s.split("\\R")) {
            if (!l.isBlank() && !l.startsWith("[mcp-sdk]")) {
                return l.trim();
            }
        }
        return s.trim();
    }
}
