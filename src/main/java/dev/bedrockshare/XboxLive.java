package dev.bedrockshare;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Minimal Xbox Live client: device-code sign-in, friends list management and game invites.
 *
 * <p>Runs entirely off the game thread (callers wrap it in a background thread) and stores only
 * a refresh token, in bedrockshare/xbox.json.</p>
 */
public final class XboxLive {
    /**
     * Minecraft Android MSA app id, as used by other third-party Bedrock tooling. It only works
     * against the legacy login.live.com endpoints (the Entra /consumers endpoint rejects it with
     * AADSTS700016). Override with bedrockshare/xbox/config.json: {"client_id": "..."}.
     */
    private static final String DEFAULT_CLIENT_ID = "0000000048183522";
    /**
     * Legacy Xbox LIVE scope for title client ids, as used by MinecraftAuth's Bedrock flow.
     * The modern "XboxLive.signin offline_access" pair is rejected for these ids with
     * invalid_grant ("one or more scopes requested are unauthorized or expired").
     */
    private static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    /** Minecraft Bedrock release title id. */
    public static final String TITLE_ID = "1739947436";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    /** Reads client_id from bedrockshare/xbox/config.json when present. */
    private static String clientId() {
        Path p = Tools.dir("xbox").resolve("config.json");
        try {
            if (Files.isRegularFile(p)) {
                JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (o.has("client_id")) {
                    return o.get("client_id").getAsString();
                }
            }
        } catch (Exception ignored) {
            // fall back to the default
        }
        return DEFAULT_CLIENT_ID;
    }

    private static final Object LOCK = new Object();
    private static String refreshToken;
    private static String xstsToken;
    /** Token minted for the multiplayer relying party; carries the claims MPA wants. */
    private static String xstsMpToken;
    private static String userHash;
    private static String gamertag;
    private static String xuid;

    private XboxLive() {
    }

    public record Friend(String xuid, String gamertag) {
    }

    // ---------------------------------------------------------------- auth

    /** Kicks off the device-code flow; the code is handed to {@code onCode} for the user. */
    public static void beginLogin(Consumer<String> onCode) {
        Thread t = new Thread(() -> {
            try {
                // Legacy MSA endpoint. The Minecraft identity (0000000048183522) is an MSA app:
                // Microsoft's Entra /consumers device-code endpoint rejects it with AADSTS700016.
                JsonObject dc = postForm("https://login.live.com/oauth20_connect.srf",
                        "client_id=" + enc(clientId()) + "&scope=" + enc(SCOPE) + "&response_type=device_code");
                if (dc.has("error")) {
                    Tools.chat("sign-in unavailable: " + dc.get("error_description").getAsString()
                            + " - set a working OAuth client_id in bedrockshare/xbox/config.json");
                    return;
                }
                String deviceCode = dc.get("device_code").getAsString();
                String userCode = dc.get("user_code").getAsString();
                long interval = asLong(dc, "interval", 5L);
                onCode.accept(userCode + "  (" + dc.get("verification_uri").getAsString() + ")");

                long deadline = System.currentTimeMillis() + asLong(dc, "expires_in", 900L) * 1000L;
                while (System.currentTimeMillis() < deadline) {
                    Thread.sleep(interval * 1000L);
                    JsonObject tok = postForm("https://login.live.com/oauth20_token.srf",
                            "grant_type=urn:ietf:params:oauth:grant-type:device_code"
                                    + "&client_id=" + enc(clientId())
                                    + "&device_code=" + enc(deviceCode));
                    if (tok.has("refresh_token")) {
                        synchronized (LOCK) {
                            refreshToken = tok.get("refresh_token").getAsString();
                        }
                        saveCache();
                        authenticate();
                        Tools.chat("signed in as " + gamertag);
                        return;
                    }
                    String error = tok.has("error") ? tok.get("error").getAsString() : "";
                    if (!error.equals("authorization_pending") && !error.equals("slow_down")) {
                        Tools.chat("sign-in failed: " + tok);
                        return;
                    }
                }
                Tools.chat("sign-in code expired - run /bedrockshare login again");
            } catch (Exception e) {
                Tools.chat("sign-in error: " + e.getMessage());
            }
        }, "bedrockshare-msa-login");
        t.setDaemon(true);
        t.start();
    }

    /** Ensures we have XSTS credentials, using the cached refresh token when possible. */
    public static boolean ensureSignedIn() {
        synchronized (LOCK) {
            if (xstsToken != null) {
                return true;
            }
        }
        loadCache();
        synchronized (LOCK) {
            if (refreshToken == null) {
                return false;
            }
        }
        try {
            authenticate();
        } catch (Exception e) {
            BedrockShareClient.LOGGER.warn("xbox sign-in failed: {}", e.toString());
            return false;
        }
        synchronized (LOCK) {
            return xstsToken != null;
        }
    }

    private static void authenticate() throws Exception {
        String refresh;
        synchronized (LOCK) {
            refresh = refreshToken;
        }
        if (refresh == null) {
            throw new IllegalStateException("not signed in - run /bedrockshare login");
        }
        JsonObject tok = postForm("https://login.live.com/oauth20_token.srf",
                "grant_type=refresh_token&client_id=" + enc(clientId())
                        + "&refresh_token=" + enc(refresh) + "&scope=" + enc(SCOPE));
        if (tok.has("refresh_token")) {
            synchronized (LOCK) {
                refreshToken = tok.get("refresh_token").getAsString();
            }
            saveCache();
        }
        String msa = tok.get("access_token").getAsString();

        JsonObject user = postJson("https://user.auth.xboxlive.com/user/authenticate",
                "{\"Properties\":{\"AuthMethod\":\"RPS\",\"SiteName\":\"user.auth.xboxlive.com\","
                        + "\"RpsTicket\":\"t=" + msa + "\"},\"RelyingParty\":\"http://auth.xboxlive.com\","
                        + "\"TokenType\":\"JWT\"}", null);
        // Both user.auth and XSTS return "Token" as a plain string, not a nested object.
        String userToken = user.get("Token").getAsString();

        JsonObject xsts = xsts(userToken, "http://xboxlive.com");
        JsonObject displayClaims = xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject();
        synchronized (LOCK) {
            xstsToken = xsts.get("Token").getAsString();
            userHash = displayClaims.get("uhs").getAsString();
            xuid = displayClaims.has("xid") ? displayClaims.get("xid").getAsString() : xuid;
        }

        // Multiplayer services (invites) reject the generic token with "Missing title Id claim",
        // so ask for the multiplayer relying party as well. A failure here is not fatal: the
        // social token above is what the friends list uses.
        try {
            JsonObject mp = xsts(userToken, "http://mp.xboxlive.com");
            synchronized (LOCK) {
                xstsMpToken = mp.get("Token").getAsString();
            }
        } catch (Exception e) {
            BedrockShareClient.LOGGER.warn("multiplayer xsts failed: {}", e.toString());
        }

        // Profile gives us the gamertag (and XUID when the claim was absent).
        JsonObject profile = get("https://profile.xboxlive.com/users/me/profile/settings?settings=Gamertag,XboxOneRep",
                "3");
        // profileUsers is an array: {"profileUsers":[{"id":"...","settings":[...]}]}
        JsonObject user0 = profile.getAsJsonArray("profileUsers").get(0).getAsJsonObject();
        synchronized (LOCK) {
            gamertag = settingValue(user0, "Gamertag");
            if (xuid == null) {
                xuid = user0.get("id").getAsString();
            }
        }
    }

    public static String self() {
        synchronized (LOCK) {
            return gamertag == null ? "not signed in" : gamertag + " (" + xuid + ")";
        }
    }

    // ------------------------------------------------------------- friends

    public static List<Friend> friends() throws Exception {
        ensureSignedInOrThrow();
        // The bare /people path 404s; /people/friends is the list endpoint and needs contract 7.
        JsonObject people = get("https://peoplehub.xboxlive.com/users/me/people/friends", "7");
        List<Friend> out = new ArrayList<>();
        JsonArray arr = people.getAsJsonArray("people");
        if (arr != null) {
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                out.add(new Friend(o.get("xuid").getAsString(), o.get("gamertag").getAsString()));
            }
        }
        return out;
    }

    /** Resolves a gamertag to a XUID so it can be invited or removed. */
    public static String resolve(String gamertag) throws Exception {
        ensureSignedInOrThrow();
        JsonObject profile = get("https://profile.xboxlive.com/users/gt(" + enc(gamertag)
                + ")/profile/settings?settings=Gamertag", "3");
        // profileUsers is an array: {"profileUsers":[{"id":"...","settings":[...]}]}
        JsonObject user0 = profile.getAsJsonArray("profileUsers").get(0).getAsJsonObject();
        return user0.get("id").getAsString();
    }

    public static void addFriend(String targetXuid) throws Exception {
        ensureSignedInOrThrow();
        request("PUT", "https://social.xboxlive.com/users/me/people/xuid(" + targetXuid + ")", "", "3");
    }

    public static void removeFriend(String targetXuid) throws Exception {
        ensureSignedInOrThrow();
        request("DELETE", "https://social.xboxlive.com/users/me/people/xuid(" + targetXuid + ")", "", "3");
    }

    // ------------------------------------------------------------- invites

    /**
     * Sends a game invite. The connection string is what the console receives, so it carries the
     * address it should connect to.
     */
    public static void invite(String targetXuid, String connectionString) throws Exception {
        ensureSignedInOrThrow();
        // The documented body is only invitedUsers + connectionString. Sending a "platform"
        // field restricts the invite to one platform, so it is deliberately omitted: without it
        // the invite is cross-platform and a console can act on it.
        String conn = connectionString == null ? ShareSession.advertisedAddress() : connectionString;
        String body = "{\"invitedUsers\":[\"" + targetXuid + "\"],\"connectionString\":\""
                + conn.replace("\"", "") + "\"}";
        String token;
        String hash;
        synchronized (LOCK) {
            token = xstsMpToken != null ? xstsMpToken : xstsToken;
            hash = userHash;
        }
        HttpRequest req = HttpRequest.newBuilder(
                        URI.create("https://multiplayeractivity.xboxlive.com/titles/" + TITLE_ID + "/invites"))
                .timeout(Duration.ofSeconds(25))
                .header("Authorization", "XBL3.0 x=" + hash + ";" + token)
                .header("Accept", "application/json")
                .header("Accept-Language", "en-GB")
                .header("Content-Type", "application/json")
                .header("x-xbl-contract-version", "3")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) {
            throw new IllegalStateException("MPA invite -> HTTP " + r.statusCode() + " " + r.body());
        }
        BedrockShareClient.LOGGER.info("invite to {} accepted: HTTP {} {}", targetXuid, r.statusCode(), r.body());
    }

    // -------------------------------------------------------------- plumbing

    private static void ensureSignedInOrThrow() {
        if (!ensureSignedIn()) {
            throw new IllegalStateException("not signed in - run /bedrockshare login");
        }
    }

    private static String settingValue(JsonObject user, String setting) {
        JsonArray settings = user.getAsJsonArray("settings");
        if (settings != null) {
            for (JsonElement e : settings) {
                JsonObject s = e.getAsJsonObject();
                if (setting.equalsIgnoreCase(s.get("id").getAsString())) {
                    return s.get("value").getAsString();
                }
            }
        }
        return null;
    }

    private static JsonObject get(String url, String contract) throws Exception {
        String body = request("GET", url, "", contract);
        return JsonParser.parseString(body).getAsJsonObject();
    }

    private static String request(String method, String url, String body, String contract) throws Exception {
        String token;
        String hash;
        synchronized (LOCK) {
            token = xstsToken;
            hash = userHash;
        }
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .header("Authorization", "XBL3.0 x=" + hash + ";" + token)
                .header("Accept", "application/json")
                .header("Accept-Language", "en-GB")
                .header("x-xbl-contract-version", contract == null || contract.isBlank() ? "3" : contract)
                .header("Content-Type", "application/json");
        b.method(method, body.isEmpty()
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) {
            throw new IllegalStateException(method + " " + url + " -> HTTP " + r.statusCode()
                    + " " + r.body().substring(0, Math.min(200, r.body().length())));
        }
        return r.body();
    }

    private static JsonObject xsts(String userToken, String relyingParty) throws Exception {
        return postJson("https://xsts.auth.xboxlive.com/xsts/authorize",
                "{\"Properties\":{\"SandboxId\":\"RETAIL\",\"UserTokens\":[\"" + userToken + "\"]},"
                        + "\"RelyingParty\":\"" + relyingParty + "\",\"TokenType\":\"JWT\"}", null);
    }

    private static JsonObject postJson(String url, String body, String contract) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) {
            throw new IllegalStateException(url + " -> HTTP " + r.statusCode() + " " + r.body());
        }
        return JsonParser.parseString(r.body()).getAsJsonObject();
    }

    private static JsonObject postForm(String url, String form) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        return JsonParser.parseString(r.body()).getAsJsonObject();
    }

    private static long asLong(JsonObject o, String key, long fallback) {
        try {
            return o.has(key) ? o.get(key).getAsLong() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static Path cachePath() {
        return Tools.dir("xbox").resolve("token.json");
    }

    private static void saveCache() {
        try {
            synchronized (LOCK) {
                JsonObject o = new JsonObject();
                o.addProperty("refresh_token", refreshToken);
                Files.writeString(cachePath(), o.toString(), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
            // a lost token only means signing in again
        }
    }

    private static void loadCache() {
        Path p = cachePath();
        try {
            if (Files.isRegularFile(p)) {
                JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (o.has("refresh_token")) {
                    synchronized (LOCK) {
                        refreshToken = o.get("refresh_token").getAsString();
                    }
                }
            }
        } catch (Exception ignored) {
            // treat as not signed in
        }
    }
}
