package cn.jollybaby.codexbridgequicktest;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class BridgeClientTest {
    @Test
    public void normalizeBaseUrlAddsSchemeAndRemovesTrailingSlash() {
        assertEquals("http://192.168.1.8:4555", BridgeClient.normalizeBaseUrl(" 192.168.1.8:4555/ "));
    }

    @Test
    public void userAgentIsNonBrowserForLocaltunnel() {
        assertTrue(BridgeClient.USER_AGENT.startsWith("CodexBridge/"));
        assertFalse(BridgeClient.USER_AGENT.contains("Mozilla"));
    }

    @Test
    public void loopbackHostIsRejectedForPhoneConnection() {
        assertTrue(BridgeClient.isLoopbackHost("http://127.0.0.1:4555"));
        assertTrue(BridgeClient.isLoopbackHost("localhost:4555"));
        assertTrue(BridgeClient.isLoopbackHost("http://0.0.0.0:4555"));
        assertFalse(BridgeClient.isLoopbackHost("http://192.168.1.8:4555"));
    }

    @Test
    public void subnetCandidatesSkipCurrentPhoneIp() {
        List<String> candidates = BridgeClient.subnetCandidates("192.168.2.35", 4555);

        assertEquals(253, candidates.size());
        assertTrue(candidates.contains("http://192.168.2.1:4555"));
        assertFalse(candidates.contains("http://192.168.2.35:4555"));
        assertTrue(candidates.contains("http://192.168.2.254:4555"));
    }

    @Test
    public void completedStatusMatchesMobileWebDoneRule() {
        assertTrue(BridgeClient.isCompletedStatus(null));
        assertTrue(BridgeClient.isCompletedStatus(""));
        assertTrue(BridgeClient.isCompletedStatus(" completed "));
        assertFalse(BridgeClient.isCompletedStatus("interrupted"));
        assertFalse(BridgeClient.isCompletedStatus("error"));
        assertFalse(BridgeClient.isCompletedStatus("timeout"));
    }

    @Test
    public void friendlyErrorCollapsesCloudflareTunnelJson() {
        String raw = "{\"title\":\"Error 1033: Cloudflare Tunnel error\",\"status\":530,\"error_code\":\"1033\"}";

        assertEquals("公网通道暂时断开，请稍后重试；我这边会自动重启 Tunnel。", BridgeClient.friendlyErrorMessage(raw, false));
    }

    @Test
    public void friendlyErrorKeepsAccessKeyHintWhenMissingAppId() {
        assertEquals(
            "公网访问需要访问密钥；点“创建访问密钥”或填入已有 appId。",
            BridgeClient.friendlyErrorMessage("Unauthorized: access key required", true));
    }

    @Test
    public void mobileChatBodyMatchesMobileWebContract() throws Exception {
        BridgeClient.Attachment image = new BridgeClient.Attachment("a.png", "image/png", "data:image/png;base64,AAAA");

        JSONObject body = BridgeClient.buildMobileChatBody("", "project-1", "画一张图", "image", java.util.Collections.singletonList(image));

        assertEquals("project-1", body.getString("projectId"));
        assertEquals("画一张图", body.getString("text"));
        assertEquals("image", body.getString("mode"));
        assertEquals(1, body.getJSONArray("attachments").length());
        assertEquals("a.png", body.getJSONArray("attachments").getJSONObject(0).getString("name"));
        assertFalse(body.has("cwd"));
        assertFalse(body.has("sandbox"));
        assertFalse(body.has("approvalPolicy"));
        assertFalse(body.has("effort"));
    }

    @Test
    public void mobileChatBodyRequiresProjectForNewConversation() throws Exception {
        try {
            BridgeClient.buildMobileChatBody("", "", "新对话", "text", java.util.Collections.emptyList());
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("先选择项目"));
            return;
        }
        throw new AssertionError("new mobile conversation without projectId should fail");
    }

    @Test
    public void parseSessionSummariesReadsBridgeListResponse() throws Exception {
        JSONObject json = new JSONObject()
            .put("data", new JSONArray()
                .put(new JSONObject()
                    .put("id", "s1")
                    .put("name", "第一段")
                    .put("status", "ready")
                    .put("messageCount", 3)
                    .put("updatedAt", "2026-06-06T10:00:00Z")
                    .put("lastMessage", new JSONObject().put("text", "最近回复"))));

        List<BridgeClient.SessionSummary> sessions = BridgeClient.parseSessionSummaries(json);

        assertEquals(1, sessions.size());
        assertEquals("s1", sessions.get(0).id);
        assertEquals("第一段", sessions.get(0).name);
        assertEquals("最近回复", sessions.get(0).lastMessageText);
    }

    @Test
    public void parseSessionSummariesReadsMobileProjectSessionResponse() throws Exception {
        JSONObject json = new JSONObject()
            .put("sessions", new JSONArray()
                .put(new JSONObject()
                    .put("id", "thread-1")
                    .put("title", "codex-bridge")
                    .put("preview", "最近一次回复")
                    .put("startedAt", "2026-06-21T12:00:00Z")
                    .put("updatedAt", "2026-06-21T12:30:00Z")));

        List<BridgeClient.SessionSummary> sessions = BridgeClient.parseSessionSummaries(json);

        assertEquals(1, sessions.size());
        assertEquals("thread-1", sessions.get(0).id);
        assertEquals("codex-bridge", sessions.get(0).name);
        assertEquals("最近一次回复", sessions.get(0).lastMessageText);
        assertEquals("2026-06-21T12:00:00Z", sessions.get(0).startedAt);
        assertEquals("2026-06-21T12:30:00Z", sessions.get(0).updatedAt);
    }

    @Test
    public void parseSessionDetailReadsMessages() throws Exception {
        JSONObject json = new JSONObject()
            .put("session", new JSONObject()
                .put("id", "s1")
                .put("title", "图像会话")
                .put("projectId", "p1")
                .put("projectName", "codex-bridge")
                .put("source", "codex-history")
                .put("messages", new JSONArray()
                    .put(new JSONObject().put("role", "user").put("text", "画图"))
                    .put(new JSONObject().put("role", "assistant").put("text", "![图](https://example.com/a.png)"))));

        BridgeClient.SessionDetail detail = BridgeClient.parseSessionDetail(json);

        assertEquals("s1", detail.id);
        assertEquals("图像会话", detail.name);
        assertEquals("p1", detail.projectId);
        assertEquals("codex-bridge", detail.projectName);
        assertEquals(2, detail.messages.size());
        assertEquals("assistant", detail.messages.get(1).role);
        assertEquals("https://example.com/a.png", detail.messages.get(1).imageUrls.get(0));
    }

    @Test
    public void parseMobileBootstrapReadsProjectsPromptsAndDefaultSession() throws Exception {
        JSONObject json = new JSONObject()
            .put("projects", new JSONArray()
                .put(new JSONObject()
                    .put("id", "p1")
                    .put("name", "codex-bridge")
                    .put("path", "D:\\repo\\codex-bridge")
                    .put("conversationCount", 12)
                    .put("lastActivity", "2026-06-21T13:00:00Z")))
            .put("prompts", new JSONArray()
                .put(new JSONObject().put("id", "summary").put("text", "总结项目")))
            .put("defaultSession", new JSONObject()
                .put("id", "s1")
                .put("title", "最近对话")
                .put("messages", new JSONArray()
                    .put(new JSONObject().put("role", "assistant").put("text", "你好"))));

        BridgeClient.MobileBootstrap bootstrap = BridgeClient.parseMobileBootstrap(json);

        assertEquals(1, bootstrap.projects.size());
        assertEquals("codex-bridge", bootstrap.projects.get(0).name);
        assertEquals(1, bootstrap.prompts.size());
        assertEquals("总结项目", bootstrap.prompts.get(0).text);
        assertEquals("最近对话", bootstrap.defaultSession.name);
    }

    @Test
    public void findProjectForSessionFallsBackToBestCwdPrefix() {
        List<BridgeClient.ProjectSummary> projects = java.util.Arrays.asList(
            new BridgeClient.ProjectSummary("root", "github", "D:\\Program Files\\dev-project\\github", 2, "2026-06-20T10:00:00Z"),
            new BridgeClient.ProjectSummary("bridge", "codex-bridge", "D:\\Program Files\\dev-project\\github\\codex-bridge", 9, "2026-06-21T10:00:00Z")
        );

        BridgeClient.ProjectSummary project = BridgeClient.findProjectForSession(
            projects,
            "",
            "D:/Program Files/dev-project/github/codex-bridge/app"
        );

        assertEquals("bridge", project.id);
    }

    @Test
    public void findProjectForSessionPrefersProjectIdWhenPresent() {
        List<BridgeClient.ProjectSummary> projects = java.util.Arrays.asList(
            new BridgeClient.ProjectSummary("a", "A", "D:\\repo\\a", 1, ""),
            new BridgeClient.ProjectSummary("b", "B", "D:\\repo\\b", 1, "")
        );

        BridgeClient.ProjectSummary project = BridgeClient.findProjectForSession(projects, "b", "D:\\repo\\a\\child");

        assertEquals("b", project.id);
    }

    @Test
    public void sortProjectsByActivityMatchesMobileWebOrder() {
        List<BridgeClient.ProjectSummary> projects = new java.util.ArrayList<>(java.util.Arrays.asList(
            new BridgeClient.ProjectSummary("old-hot", "old-hot", "D:\\repo\\old-hot", 99, "2026-06-20T10:00:00Z"),
            new BridgeClient.ProjectSummary("beta", "Beta", "D:\\repo\\beta", 5, "2026-06-21T10:00:00Z"),
            new BridgeClient.ProjectSummary("alpha", "Alpha", "D:\\repo\\alpha", 5, "2026-06-21T10:00:00Z"),
            new BridgeClient.ProjectSummary("hot", "Hot", "D:\\repo\\hot", 12, "2026-06-21T10:00:00Z")
        ));

        BridgeClient.sortProjectsByActivity(projects);

        assertEquals("hot", projects.get(0).id);
        assertEquals("Alpha", projects.get(1).name);
        assertEquals("Beta", projects.get(2).name);
        assertEquals("old-hot", projects.get(3).id);
    }

    @Test
    public void sortSessionsByActivityFallsBackToStartedAtLikeMobileWeb() {
        List<BridgeClient.SessionSummary> sessions = new java.util.ArrayList<>(java.util.Arrays.asList(
            new BridgeClient.SessionSummary("old-updated", "old", "codex-history", 0, "2026-06-20T10:00:00Z", "2026-06-20T10:30:00Z", ""),
            new BridgeClient.SessionSummary("new-started", "new", "codex-history", 0, "2026-06-21T10:00:00Z", "", ""),
            new BridgeClient.SessionSummary("new-updated", "newer", "codex-history", 0, "2026-06-21T09:00:00Z", "2026-06-21T11:00:00Z", "")
        ));

        BridgeClient.sortSessionsByActivity(sessions);

        assertEquals("new-updated", sessions.get(0).id);
        assertEquals("new-started", sessions.get(1).id);
        assertEquals("old-updated", sessions.get(2).id);
        assertEquals("2026-06-21T10:00:00Z", BridgeClient.sessionActivityAt(sessions.get(1)));
    }

    @Test
    public void extractImageUrlsFindsMarkdownAndPlainImageLinks() {
        List<String> urls = BridgeClient.extractImageUrls("![成品](https://example.com/a.png)\n备份 https://cdn.example.com/b.webp");

        assertEquals(2, urls.size());
        assertEquals("https://example.com/a.png", urls.get(0));
        assertEquals("https://cdn.example.com/b.webp", urls.get(1));
    }

    @Test
    public void extractImageUrlsFindsDataImageLinks() {
        List<String> urls = BridgeClient.extractImageUrls("![预览](data:image/png;base64,AAAA)");

        assertEquals(1, urls.size());
        assertEquals("data:image/png;base64,AAAA", urls.get(0));
    }

    @Test
    public void extractLocalImagePathsFindsWindowsGeneratedFiles() {
        List<String> paths = BridgeClient.extractLocalImagePaths("已生成：D:\\Program Files\\dev-project\\demo\\out image.png\n请查看。");

        assertEquals(1, paths.size());
        assertEquals("D:\\Program Files\\dev-project\\demo\\out image.png", paths.get(0));
    }

    @Test
    public void drawerNewLabelsMatchMobileWebCopy() {
        assertEquals("＋ 新会话", UiText.DRAWER_NEW_SESSION);
        assertEquals("＋ 在此项目新建对话", UiText.DRAWER_PROJECT_NEW_SESSION);
        assertEquals("开启通知", UiText.NOTIFY_READY);
        assertEquals("通知已开", UiText.NOTIFY_LISTENING);
        assertEquals(6, UiText.COMPOSER_ELEVATION_DP);
        assertEquals(10, UiText.COMPOSER_ROW_ELEVATION_DP);
        assertEquals(160, UiText.MESSAGE_INPUT_MAX_HEIGHT_DP);
        assertEquals(86, UiText.ATTACHMENT_LIST_MAX_HEIGHT_DP);
        assertEquals(0.58f, UiText.DRAWER_MUTED_PROJECT_ALPHA, 0.001f);
    }
}
