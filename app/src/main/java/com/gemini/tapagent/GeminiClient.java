package com.gemini.tapagent;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class GeminiClient {
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/";
    private final String key;
    private volatile HttpURLConnection active;
    private volatile boolean cancelled;

    GeminiClient(String key) { this.key = key.trim(); }

    void cancel() {
        cancelled = true;
        HttpURLConnection c = active;
        if (c != null) new Thread(c::disconnect).start();
    }

    private JSONObject call(String path, JSONObject body) throws Exception {
        for (int retry = 0; ; retry++) {
            if (cancelled) throw new InterruptedException();
            HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
            active = c;
            try {
                c.setConnectTimeout(20000);
                c.setReadTimeout(120000);
                c.setRequestProperty("x-goog-api-key", key);
                if (body != null) {
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    try (OutputStream o = c.getOutputStream()) {
                        o.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                int code = c.getResponseCode();
                if ((code == 429 || code == 500 || code == 503) && retry < 3) {
                    Thread.sleep(2000L << retry);
                    continue;
                }
                String text = read(code < 400 ? c.getInputStream() : c.getErrorStream());
                if (code >= 400) throw new IOException("HTTP " + code + ": " + text.substring(0, Math.min(300, text.length())));
                return new JSONObject(text);
            } finally {
                c.disconnect();
            }
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream s = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            for (int n; (n = s.read(buf)) != -1; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    List<String> listModels() throws Exception {
        List<String> names = new ArrayList<>();
        String token = "";
        do {
            String q = token.isEmpty() ? "" : "&pageToken=" + URLEncoder.encode(token, "UTF-8");
            JSONObject r = call("models?pageSize=1000" + q, null);
            JSONArray models = r.optJSONArray("models");
            for (int i = 0; models != null && i < models.length(); i++) {
                JSONObject m = models.getJSONObject(i);
                if (String.valueOf(m.optJSONArray("supportedGenerationMethods")).contains("\"generateContent\""))
                    names.add(m.getString("name").replaceFirst("^models/", ""));
            }
            token = r.optString("nextPageToken");
        } while (!token.isEmpty());
        return names;
    }

    String generate(String model, String system, String prompt, String jpeg) throws Exception {
        JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
        if (jpeg != null) parts.put(new JSONObject().put("inline_data",
                new JSONObject().put("mime_type", "image/jpeg").put("data", jpeg)));
        JSONObject body = new JSONObject()
                .put("system_instruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", system))))
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", new JSONObject().put("response_mime_type", "application/json"));
        JSONObject r = call("models/" + model.trim().replaceFirst("^models/", "") + ":generateContent", body);
        JSONArray out = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < out.length(); i++) {
            JSONObject p = out.getJSONObject(i);
            if (!p.optBoolean("thought")) text.append(p.optString("text"));
        }
        return text.toString();
    }
}
