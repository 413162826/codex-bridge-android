package cn.jollybaby.codexbridgequicktest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BridgeClient {
    static final String USER_AGENT = "CodexBridge/0.4.76 AndroidHttp";
    private static final Pattern MARKDOWN_IMAGE_PATTERN = Pattern.compile("!\\[[^\\]]*]\\(((?:https?://|data:image/)[^)\\s]+)\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAIN_IMAGE_URL_PATTERN = Pattern.compile("https?://[^\\s)]+\\.(?:png|jpe?g|webp|gif)(?:\\?[^\\s)]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATA_IMAGE_URL_PATTERN = Pattern.compile("data:image/[^\\s)]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern WINDOWS_IMAGE_PATH_PATTERN = Pattern.compile("([A-Z]:\\\\[^\\r\\n<>\"|?*]+?\\.(?:png|jpe?g|webp|gif))", Pattern.CASE_INSENSITIVE);

    private final String baseUrl;
    private final String accessKey;

    BridgeClient(String baseUrl) {
        this(baseUrl, "");
    }

    BridgeClient(String baseUrl, String accessKey) {
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.accessKey = accessKey == null ? "" : accessKey.trim();
    }

    static String normalizeBaseUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "http://" + value;
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    static boolean isLoopbackHost(String raw) {
        String value = normalizeBaseUrl(raw).toLowerCase(Locale.ROOT);
        return value.contains("://127.") || value.contains("://localhost") || value.contains("://0.0.0.0");
    }

    static List<String> subnetCandidates(String ipv4, int port) {
        List<String> candidates = new ArrayList<>();
        if (ipv4 == null || ipv4.trim().isEmpty()) {
            return candidates;
        }
        String[] parts = ipv4.trim().split("\\.");
        if (parts.length != 4) {
            return candidates;
        }
        String prefix = parts[0] + "." + parts[1] + "." + parts[2] + ".";
        for (int i = 1; i <= 254; i++) {
            String candidateIp = prefix + i;
            if (!candidateIp.equals(ipv4)) {
                candidates.add("http://" + candidateIp + ":" + port);
            }
        }
        return candidates;
    }

    static boolean isCompletedStatus(String status) {
        String value = status == null ? "" : status.trim();
        return value.isEmpty() || "completed".equals(value);
    }

    static String friendlyErrorMessage(String rawMessage, boolean missingAppId) {
        String message = rawMessage == null || rawMessage.trim().isEmpty() ? "Bridge 调用失败" : rawMessage.trim();
        String lower = message.toLowerCase(Locale.ROOT);
        if (missingAppId
            && (lower.contains("access key") || lower.contains("unauthorized") || lower.contains("401"))) {
            return "公网访问需要访问密钥；点“创建访问密钥”或填入已有 appId。";
        }
        if (lower.contains("cloudflare tunnel error")
            || (lower.contains("error_code") && lower.contains("1033"))
            || (lower.contains("error code") && lower.contains("1033"))
            || (lower.contains("status") && lower.contains("530") && lower.contains("cloudflare"))) {
            return "公网通道暂时断开，请稍后重试；我这边会自动重启 Tunnel。";
        }
        if (message.length() > 180) {
            return message.substring(0, 180) + "...";
        }
        return message;
    }

    static JSONObject buildMobileChatBody(String sessionId, String projectId, String text, String mode, List<Attachment> attachments) throws Exception {
        String cleanSessionId = sessionId == null ? "" : sessionId.trim();
        String cleanProjectId = projectId == null ? "" : projectId.trim();
        if (cleanSessionId.isEmpty() && cleanProjectId.isEmpty()) {
            throw new IOException("新对话需要先选择项目");
        }
        JSONObject body = new JSONObject()
            .put("text", text == null ? "" : text)
            .put("mode", mode == null || mode.trim().isEmpty() ? "text" : mode.trim());
        if (!cleanSessionId.isEmpty()) {
            body.put("sessionId", cleanSessionId);
        }
        if (!cleanProjectId.isEmpty()) {
            body.put("projectId", cleanProjectId);
        }
        JSONArray files = new JSONArray();
        for (Attachment attachment : attachments == null ? Collections.<Attachment>emptyList() : attachments) {
            files.put(attachment.toJson());
        }
        body.put("attachments", files);
        return body;
    }

    static MobileBootstrap parseMobileBootstrap(JSONObject json) {
        List<ProjectSummary> projects = new ArrayList<>();
        JSONArray rawProjects = json == null ? null : json.optJSONArray("projects");
        if (rawProjects != null) {
            for (int i = 0; i < rawProjects.length(); i++) {
                JSONObject item = rawProjects.optJSONObject(i);
                if (item != null) {
                    projects.add(ProjectSummary.fromJson(item));
                }
            }
        }

        List<Prompt> prompts = new ArrayList<>();
        JSONArray rawPrompts = json == null ? null : json.optJSONArray("prompts");
        if (rawPrompts != null) {
            for (int i = 0; i < rawPrompts.length(); i++) {
                JSONObject item = rawPrompts.optJSONObject(i);
                if (item != null) {
                    prompts.add(Prompt.fromJson(item));
                }
            }
        }

        JSONObject rawSession = json == null ? null : json.optJSONObject("defaultSession");
        SessionDetail defaultSession = rawSession == null ? null : SessionDetail.fromJson(rawSession);
        return new MobileBootstrap(projects, prompts, defaultSession);
    }

    static List<SessionSummary> parseSessionSummaries(JSONObject json) {
        JSONArray data = json == null ? null : json.optJSONArray("data");
        if (data == null && json != null) {
            data = json.optJSONArray("sessions");
        }
        List<SessionSummary> sessions = new ArrayList<>();
        if (data == null) {
            return sessions;
        }
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item != null) {
                sessions.add(SessionSummary.fromJson(item));
            }
        }
        return sessions;
    }

    static SessionDetail parseSessionDetail(JSONObject json) {
        JSONObject session = json == null ? null : json.optJSONObject("session");
        if (session == null) {
            return new SessionDetail("", "", "", Collections.emptyList());
        }
        return SessionDetail.fromJson(session);
    }

    static List<String> extractImageUrls(String text) {
        Set<String> urls = new LinkedHashSet<>();
        String value = text == null ? "" : text;
        Matcher markdown = MARKDOWN_IMAGE_PATTERN.matcher(value);
        while (markdown.find()) {
            urls.add(trimTrailingPunctuation(markdown.group(1)));
        }
        Matcher plain = PLAIN_IMAGE_URL_PATTERN.matcher(value);
        while (plain.find()) {
            urls.add(trimTrailingPunctuation(plain.group()));
        }
        Matcher dataImage = DATA_IMAGE_URL_PATTERN.matcher(value);
        while (dataImage.find()) {
            urls.add(trimTrailingPunctuation(dataImage.group()));
        }
        return new ArrayList<>(urls);
    }

    static List<String> extractLocalImagePaths(String text) {
        Set<String> paths = new LinkedHashSet<>();
        String value = text == null ? "" : text;
        Matcher windowsPath = WINDOWS_IMAGE_PATH_PATTERN.matcher(value);
        while (windowsPath.find()) {
            paths.add(trimTrailingPunctuation(windowsPath.group(1)));
        }
        return new ArrayList<>(paths);
    }

    static String sessionFileUrl(String baseUrl, String sessionId, String localPath) {
        String encodedSession = urlEncode(sessionId == null ? "" : sessionId);
        String encodedPath = urlEncode(localPath == null ? "" : localPath);
        return normalizeBaseUrl(baseUrl) + "/api/sessions/" + encodedSession + "/files?path=" + encodedPath;
    }

    static ProjectSummary findProjectForSession(List<ProjectSummary> projects, String projectId, String cwd) {
        List<ProjectSummary> source = projects == null ? Collections.emptyList() : projects;
        String targetId = projectId == null ? "" : projectId.trim();
        if (!targetId.isEmpty()) {
            for (ProjectSummary project : source) {
                if (targetId.equals(project.id)) {
                    return project;
                }
            }
        }

        String sessionPath = normalizePathForMatch(cwd);
        if (sessionPath.isEmpty()) {
            return null;
        }
        ProjectSummary best = null;
        int bestLength = -1;
        for (ProjectSummary project : source) {
            String projectPath = normalizePathForMatch(project.path);
            if (projectPath.isEmpty()) {
                continue;
            }
            if (sessionPath.equals(projectPath) || sessionPath.startsWith(projectPath + "\\")) {
                if (projectPath.length() > bestLength) {
                    best = project;
                    bestLength = projectPath.length();
                }
            }
        }
        return best;
    }

    static void sortProjectsByActivity(List<ProjectSummary> projects) {
        if (projects == null) {
            return;
        }
        projects.sort((a, b) -> {
            int byTime = Long.compare(parseIsoMillis(b.lastActivity), parseIsoMillis(a.lastActivity));
            if (byTime != 0) {
                return byTime;
            }
            int byCount = Integer.compare(b.conversationCount, a.conversationCount);
            if (byCount != 0) {
                return byCount;
            }
            return projectSortName(a).compareTo(projectSortName(b));
        });
    }

    private static String projectSortName(ProjectSummary project) {
        if (project == null) {
            return "";
        }
        if (project.name != null && !project.name.trim().isEmpty()) {
            return project.name.trim();
        }
        if (project.path != null && !project.path.trim().isEmpty()) {
            return project.path.trim();
        }
        return project.id == null ? "" : project.id.trim();
    }

    private static long parseIsoMillis(String value) {
        if (value == null || value.trim().isEmpty()) {
            return 0;
        }
        String clean = value.trim().replaceFirst("\\.\\d{1,9}Z$", "Z");
        try {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date parsed = iso.parse(clean);
            return parsed == null ? 0 : parsed.getTime();
        } catch (Exception ignored) {
            return 0;
        }
    }

    static void sortSessionsByActivity(List<SessionSummary> sessions) {
        if (sessions == null) {
            return;
        }
        sessions.sort((a, b) -> Long.compare(
            parseIsoMillis(sessionActivityAt(b)),
            parseIsoMillis(sessionActivityAt(a))
        ));
    }

    static String sessionActivityAt(SessionSummary session) {
        if (session == null) {
            return "";
        }
        if (session.updatedAt != null && !session.updatedAt.trim().isEmpty()) {
            return session.updatedAt;
        }
        return session.startedAt == null ? "" : session.startedAt;
    }

    private static String normalizePathForMatch(String value) {
        return (value == null ? "" : value.trim())
            .replace('/', '\\')
            .replaceAll("\\\\+$", "")
            .toLowerCase(Locale.ROOT);
    }

    HealthResult health() throws Exception {
        return health(20000);
    }

    HealthResult health(int timeoutMs) throws Exception {
        JSONObject json = request("GET", "/api/health", null, timeoutMs);
        JSONObject bridge = json.optJSONObject("bridge");
        JSONObject server = bridge == null ? null : bridge.optJSONObject("server");
        JSONObject codex = json.optJSONObject("codex");
        return new HealthResult(
            json.optBoolean("ok"),
            server == null ? "" : server.optString("host"),
            server == null ? 0 : server.optInt("port"),
            codex != null && codex.optBoolean("started"),
            codex == null ? 0 : codex.optInt("pid")
        );
    }

    String createAppId() throws Exception {
        JSONObject body = new JSONObject();
        body.put("name", "android-quick-test");
        JSONObject json = request("POST", "/api/apps", body, 10000);
        JSONObject app = json.optJSONObject("app");
        if (app == null || app.optString("appId").isEmpty()) {
            throw new IOException("Bridge 没有返回 appId");
        }
        return app.optString("appId");
    }

    MobileBootstrap mobileBootstrap() throws Exception {
        return parseMobileBootstrap(request("GET", "/api/mobile/bootstrap", null, 30000));
    }

    List<SessionSummary> listMobileProjectSessions(String projectId) throws Exception {
        return parseSessionSummaries(request("GET", "/api/mobile/projects/" + urlEncode(projectId) + "/sessions", null, 30000));
    }

    SessionDetail getMobileSession(String sessionId) throws Exception {
        return getMobileSession(sessionId, "");
    }

    SessionDetail getMobileSession(String sessionId, String source) throws Exception {
        String path = "/api/mobile/sessions/" + urlEncode(sessionId);
        String normalizedSource = source == null ? "" : source.trim();
        if ("bridge".equals(normalizedSource) || "codex-history".equals(normalizedSource)) {
            path += "?source=" + urlEncode(normalizedSource);
        }
        return parseSessionDetail(request("GET", path, null, 30000));
    }

    HttpURLConnection openEventStream() throws Exception {
        URL url = new URL(baseUrl + "/api/mobile/events");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(0);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "text/event-stream");
        connection.setRequestProperty("Cache-Control", "no-store");
        connection.setRequestProperty("User-Agent", USER_AGENT);
        if (!accessKey.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + accessKey);
            connection.setRequestProperty("X-Codex-App-Id", accessKey);
        }
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            String text = readAll(connection.getErrorStream());
            connection.disconnect();
            throw new IOException(text == null || text.isEmpty() ? "HTTP " + code : text);
        }
        return connection;
    }

    void streamMobileChat(String sessionId, String projectId, String text, String mode, List<Attachment> attachments, StreamHandler handler) throws Exception {
        JSONObject body = buildMobileChatBody(sessionId, projectId, text, mode, attachments);
        HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl + "/api/mobile/chat").openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(0);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Accept", "text/event-stream");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("User-Agent", USER_AGENT);
        if (!accessKey.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + accessKey);
            connection.setRequestProperty("X-Codex-App-Id", accessKey);
        }
        connection.setDoOutput(true);
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(connection.getOutputStream(), StandardCharsets.UTF_8))) {
            writer.write(body.toString());
        }

        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            String message = readAll(connection.getErrorStream());
            connection.disconnect();
            throw new IOException(message == null || message.isEmpty() ? "HTTP " + code : message);
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            String event = "message";
            StringBuilder data = new StringBuilder();
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    if (data.length() > 0 && handler != null) {
                        JSONObject payload = new JSONObject(data.toString());
                        handler.onEvent(event, payload);
                    }
                    event = "message";
                    data.setLength(0);
                } else if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    if (data.length() > 0) {
                        data.append('\n');
                    }
                    data.append(line.substring(5).trim());
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private JSONObject request(String method, String path, JSONObject body, int timeoutMs) throws Exception {
        URL url = new URL(baseUrl + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(timeoutMs);
        connection.setReadTimeout(timeoutMs);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", USER_AGENT);
        if (!accessKey.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + accessKey);
            connection.setRequestProperty("X-Codex-App-Id", accessKey);
        }
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(connection.getOutputStream(), StandardCharsets.UTF_8))) {
                writer.write(body.toString());
            }
        }

        int code = connection.getResponseCode();
        String text = readAll(code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream());
        if (code < 200 || code >= 300) {
            String message = text;
            try {
                JSONObject errorJson = new JSONObject(text).optJSONObject("error");
                if (errorJson != null) {
                    message = errorJson.optString("message", message);
                }
            } catch (Exception ignored) {
                // 保留原始响应文本。
            }
            throw new IOException(message == null || message.isEmpty() ? "HTTP " + code : message);
        }
        return new JSONObject(text);
    }

    private static String readAll(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String trimTrailingPunctuation(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith(".") || result.endsWith(",") || result.endsWith(";") || result.endsWith(":")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    static final class Attachment {
        final String name;
        final String mimeType;
        final String data;

        Attachment(String name, String mimeType, String data) {
            this.name = name == null || name.trim().isEmpty() ? "attachment" : name.trim();
            this.mimeType = mimeType == null || mimeType.trim().isEmpty() ? "application/octet-stream" : mimeType.trim();
            this.data = data == null ? "" : data;
        }

        JSONObject toJson() throws Exception {
            return new JSONObject()
                .put("name", name)
                .put("mimeType", mimeType)
                .put("data", data);
        }
    }

    interface StreamHandler {
        void onEvent(String event, JSONObject payload) throws Exception;
    }

    static final class MobileBootstrap {
        final List<ProjectSummary> projects;
        final List<Prompt> prompts;
        final SessionDetail defaultSession;

        MobileBootstrap(List<ProjectSummary> projects, List<Prompt> prompts, SessionDetail defaultSession) {
            this.projects = projects == null ? Collections.emptyList() : projects;
            this.prompts = prompts == null ? Collections.emptyList() : prompts;
            this.defaultSession = defaultSession;
        }
    }

    static final class ProjectSummary {
        final String id;
        final String name;
        final String path;
        final int conversationCount;
        final String lastActivity;

        ProjectSummary(String id, String name, String path, int conversationCount, String lastActivity) {
            this.id = id;
            this.name = name;
            this.path = path;
            this.conversationCount = conversationCount;
            this.lastActivity = lastActivity;
        }

        static ProjectSummary fromJson(JSONObject item) {
            return new ProjectSummary(
                item.optString("id"),
                item.optString("name", item.optString("id")),
                item.optString("path"),
                item.optInt("conversationCount"),
                item.optString("lastActivity")
            );
        }
    }

    static final class Prompt {
        final String id;
        final String text;
        final String mode;

        Prompt(String id, String text, String mode) {
            this.id = id;
            this.text = text;
            this.mode = mode == null || mode.trim().isEmpty() ? "text" : mode;
        }

        static Prompt fromJson(JSONObject item) {
            return new Prompt(item.optString("id"), item.optString("text"), item.optString("mode", "text"));
        }
    }

    static final class SessionSummary {
        final String id;
        final String name;
        final String status;
        final String source;
        final int messageCount;
        final String startedAt;
        final String updatedAt;
        final String lastMessageText;

        SessionSummary(String id, String name, String status, int messageCount, String updatedAt, String lastMessageText) {
            this(id, name, status, status, messageCount, "", updatedAt, lastMessageText);
        }

        SessionSummary(String id, String name, String status, int messageCount, String startedAt, String updatedAt, String lastMessageText) {
            this(id, name, status, status, messageCount, startedAt, updatedAt, lastMessageText);
        }

        SessionSummary(String id, String name, String status, String source, int messageCount, String startedAt, String updatedAt, String lastMessageText) {
            this.id = id;
            this.name = name;
            this.status = status;
            this.source = source == null ? "" : source;
            this.messageCount = messageCount;
            this.startedAt = startedAt;
            this.updatedAt = updatedAt;
            this.lastMessageText = lastMessageText;
        }

        static SessionSummary fromJson(JSONObject item) {
            JSONObject lastMessage = item.optJSONObject("lastMessage");
            String source = item.optString("source");
            String status = item.optString("status", source);
            return new SessionSummary(
                item.optString("id"),
                item.optString("name", item.optString("title", item.optString("id"))),
                status,
                source,
                item.optInt("messageCount"),
                item.optString("startedAt"),
                item.optString("updatedAt"),
                lastMessage == null ? item.optString("preview") : lastMessage.optString("text")
            );
        }
    }

    static final class SessionDetail {
        final String id;
        final String name;
        final String status;
        final String projectId;
        final String projectName;
        final String cwd;
        final List<ChatMessage> messages;

        SessionDetail(String id, String name, String status, List<ChatMessage> messages) {
            this(id, name, status, "", "", "", messages);
        }

        SessionDetail(String id, String name, String status, String projectId, String projectName, String cwd, List<ChatMessage> messages) {
            this.id = id;
            this.name = name;
            this.status = status;
            this.projectId = projectId;
            this.projectName = projectName;
            this.cwd = cwd;
            this.messages = messages;
        }

        static SessionDetail fromJson(JSONObject session) {
            List<ChatMessage> messages = new ArrayList<>();
            JSONArray rawMessages = session.optJSONArray("messages");
            if (rawMessages != null) {
                for (int i = 0; i < rawMessages.length(); i++) {
                    JSONObject item = rawMessages.optJSONObject(i);
                    if (item != null) {
                        messages.add(ChatMessage.fromJson(item));
                    }
                }
            }
            return new SessionDetail(
                session.optString("id"),
                session.optString("name", session.optString("title", session.optString("projectName", session.optString("id")))),
                session.optString("status", session.optString("source")),
                session.optString("projectId"),
                session.optString("projectName"),
                session.optString("cwd"),
                messages
            );
        }
    }

    static final class ChatMessage {
        final String role;
        final String text;
        final List<String> imageUrls;
        final List<String> localImagePaths;

        ChatMessage(String role, String text, List<String> imageUrls, List<String> localImagePaths) {
            this.role = role;
            this.text = text;
            this.imageUrls = imageUrls;
            this.localImagePaths = localImagePaths;
        }

        static ChatMessage fromJson(JSONObject item) {
            String text = item.optString("text");
            return new ChatMessage(
                item.optString("role"),
                text,
                extractImageUrls(text),
                extractLocalImagePaths(text)
            );
        }
    }

    static final class HealthResult {
        final boolean ok;
        final String host;
        final int port;
        final boolean codexStarted;
        final int pid;

        HealthResult(boolean ok, String host, int port, boolean codexStarted, int pid) {
            this.ok = ok;
            this.host = host;
            this.port = port;
            this.codexStarted = codexStarted;
            this.pid = pid;
        }
    }
}
