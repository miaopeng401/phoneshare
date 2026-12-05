package com.example.phoneshare;

import android.content.Context;
import android.content.res.AssetManager;

import androidx.documentfile.provider.DocumentFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;
import fi.iki.elonen.NanoHTTPD.Response.Status;

public class WebServer extends NanoHTTPD {
    private final Context context;
    private final PathResolver resolver;
    private final String html;

    public WebServer(Context context, String hostname, int port) {
        super(safeHostname(hostname), port);
        this.context = context.getApplicationContext();
        this.resolver = new PathResolver(this.context);
        this.html = loadHtml(this.context);
    }

    private static String safeHostname(String hostname) {
        return hostname == null || hostname.isEmpty() ? "0.0.0.0" : hostname;
    }

    @Override
    public Response serve(IHTTPSession session) {
        try {
            String uri = session.getUri();
            String method = session.getMethod().name();

            if ("/".equals(uri) || "/index.html".equals(uri)) {
                return newFixedLengthResponse(Status.OK, "text/html; charset=UTF-8", html);
            }
            if ("/api/login".equals(uri) && "POST".equals(method)) {
                return handleLogin(session);
            }

            String token = header(session, "token");
            if (token == null || token.isEmpty()) token = param(session, "token");
            if (!AppState.get().getToken().equals(token)) {
                return error(Status.UNAUTHORIZED, "登录已失效，请重新输入密码");
            }

            if ("/api/info".equals(uri)) return handleInfo();
            if ("/api/list".equals(uri) && "GET".equals(method)) return handleList(session);
            if ("/api/upload".equals(uri) && "POST".equals(method)) return handleUpload(session);
            if ("/api/download".equals(uri) && "GET".equals(method)) return handleDownload(session);
            if ("/api/mkdir".equals(uri) && "POST".equals(method)) return handleMkdir(session);
            if ("/api/rename".equals(uri) && "POST".equals(method)) return handleRename(session);
            if ("/api/delete".equals(uri) && "DELETE".equals(method)) return handleDelete(session);

            return error(Status.NOT_FOUND, "接口不存在");
        } catch (Exception e) {
            return error(Status.INTERNAL_ERROR, String.valueOf(e.getMessage()));
        }
    }

    private Response handleLogin(IHTTPSession session) throws Exception {
        byte[] body = readAll(session, 4096);
        String text = new String(body, StandardCharsets.UTF_8);
        String pin = extractPin(text);
        if (pin == null || !pin.equals(AppState.get().getPin())) {
            return error(Status.UNAUTHORIZED, "密码不正确");
        }
        JSONObject result = new JSONObject();
        result.put("token", AppState.get().getToken());
        return json(result);
    }

    private Response handleInfo() throws Exception {
        JSONArray roots = new JSONArray();
        for (SharedDir d : AppState.get().getDirs()) {
            JSONObject item = new JSONObject();
            item.put("name", d.name);
            item.put("path", d.id);
            item.put("readOnly", d.readOnly);
            roots.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("roots", roots);
        result.put("name", "互传文件");
        return json(result);
    }

    private Response handleList(IHTTPSession session) throws Exception {
        String path = trim(param(session, "path"));
        JSONArray entries = new JSONArray();
        if (path.isEmpty()) {
            for (SharedDir d : AppState.get().getDirs()) {
                JSONObject item = new JSONObject();
                item.put("name", d.name);
                item.put("path", d.id);
                item.put("type", "dir");
                item.put("size", 0);
                item.put("readOnly", d.readOnly);
                entries.put(item);
            }
        } else {
            PathResolver.Result resolved = resolver.resolve(path);
            if (resolved == null) return error(Status.BAD_REQUEST, "目录不存在");
            if (!resolved.file.isDirectory()) return error(Status.BAD_REQUEST, "这不是目录");
            DocumentFile[] children = resolved.file.listFiles();
            for (DocumentFile child : children) {
                JSONObject item = new JSONObject();
                item.put("name", child.getName());
                item.put("path", path + "/" + child.getName());
                item.put("type", child.isDirectory() ? "dir" : "file");
                item.put("size", child.isDirectory() ? 0 : child.length());
                item.put("readOnly", resolved.dir.readOnly);
                entries.put(item);
            }
        }
        JSONObject result = new JSONObject();
        result.put("path", path);
        result.put("entries", entries);
        return json(result);
    }

    private Response handleUpload(IHTTPSession session) throws Exception {
        String path = trim(param(session, "path"));
        if (!ensureParentDirs(path)) return error(Status.BAD_REQUEST, "无法创建上传目录");
        PathResolver.ParentResult parent = resolver.resolveParent(path);
        if (parent == null) return error(Status.BAD_REQUEST, "非法上传路径");
        if (parent.dir.readOnly) return error(Status.FORBIDDEN, "该目录为只读");
        String lengthText = header(session, "content-length");
        if (lengthText == null) return error(Status.BAD_REQUEST, "缺少文件大小");
        long length = Long.parseLong(lengthText);
        if (length < 0 || length > 20L * 1024 * 1024 * 1024) {
            return error(Status.BAD_REQUEST, "文件大小超出限制");
        }

        DocumentFile existing = parent.parent.findFile(parent.name);
        DocumentFile target;
        if (existing != null && existing.isFile()) {
            target = existing;
        } else if (existing != null) {
            return error(Status.BAD_REQUEST, "同名项目已存在且不是文件");
        } else {
            target = parent.parent.createFile("application/octet-stream", parent.name);
        }
        if (target == null) return error(Status.INTERNAL_ERROR, "创建文件失败");

        InputStream in = session.getInputStream();
        OutputStream out = context.getContentResolver().openOutputStream(target.getUri());
        if (out == null) return error(Status.INTERNAL_ERROR, "无法写入文件");
        byte[] buffer = new byte[16384];
        long remaining = length;
        try {
            while (remaining > 0) {
                int want = (int) Math.min(buffer.length, remaining);
                int read = in.read(buffer, 0, want);
                if (read < 0) break;
                out.write(buffer, 0, read);
                remaining -= read;
            }
            out.flush();
        } finally {
            out.close();
        }
        if (remaining != 0) {
            target.delete();
            return error(Status.BAD_REQUEST, "上传中断，文件已回滚");
        }
        AppState.get().addRecord("上传", parent.name + "  " + formatSize(length));
        JSONObject result = new JSONObject();
        result.put("ok", true);
        result.put("size", length);
        return json(result);
    }

    private boolean ensureParentDirs(String path) {
        String[] parts = trim(path).replace('\\', '/').split("/");
        if (parts.length < 2) return false;
        SharedDir root = AppState.get().findDir(parts[0]);
        if (root == null || root.readOnly) return false;
        DocumentFile current = resolver.rootOf(root);
        if (current == null) return false;
        for (int i = 1; i < parts.length - 1; i++) {
            String segment = parts[i];
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) return false;
            DocumentFile next = current.findFile(segment);
            if (next == null) next = current.createDirectory(segment);
            if (next == null || !next.isDirectory()) return false;
            current = next;
        }
        return true;
    }

    private Response handleDownload(IHTTPSession session) throws Exception {
        String path = trim(param(session, "path"));
        PathResolver.Result resolved = resolver.resolve(path);
        if (resolved == null || !resolved.file.isFile()) {
            return error(Status.BAD_REQUEST, "文件不存在");
        }
        DocumentFile file = resolved.file;
        InputStream in = context.getContentResolver().openInputStream(file.getUri());
        if (in == null) return error(Status.INTERNAL_ERROR, "无法读取文件");
        String name = file.getName() == null ? "download" : file.getName();
        String mime = java.net.URLConnection.guessContentTypeFromName(name);
        if (mime == null) mime = "application/octet-stream";
        Response response = newFixedLengthResponse(Status.OK, mime, in, file.length());
        String encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20");
        response.addHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
        AppState.get().addRecord("下载", name + "  " + formatSize(file.length()));
        return response;
    }

    private Response handleMkdir(IHTTPSession session) throws Exception {
        String path = trim(param(session, "path"));
        PathResolver.ParentResult parent = resolver.resolveParent(path);
        if (parent == null) return error(Status.BAD_REQUEST, "非法目录名");
        if (parent.dir.readOnly) return error(Status.FORBIDDEN, "该目录为只读");
        if (parent.parent.findFile(parent.name) != null) {
            return error(Status.BAD_REQUEST, "同名项目已存在");
        }
        DocumentFile created = parent.parent.createDirectory(parent.name);
        if (created == null) return error(Status.INTERNAL_ERROR, "创建目录失败");
        AppState.get().addRecord("新建目录", parent.name);
        return ok();
    }

    private Response handleRename(IHTTPSession session) throws Exception {
        String path = trim(param(session, "path"));
        String name = trim(param(session, "name"));
        PathResolver.Result resolved = resolver.resolve(path);
        if (resolved == null) return error(Status.BAD_REQUEST, "文件不存在");
        if (resolved.dir.readOnly) return error(Status.FORBIDDEN, "该目录为只读");
        if (name.isEmpty() || name.contains("/")) return error(Status.BAD_REQUEST, "非法文件名");
        if (!resolved.file.renameTo(name)) return error(Status.INTERNAL_ERROR, "重命名失败");
        AppState.get().addRecord("重命名", path + " → " + name);
        return ok();
    }

    private Response handleDelete(IHTTPSession session) throws Exception {
        String path = trim(param(session, "path"));
        PathResolver.Result resolved = resolver.resolve(path);
        if (resolved == null) return error(Status.BAD_REQUEST, "文件不存在");
        if (resolved.dir.readOnly) return error(Status.FORBIDDEN, "该目录为只读");
        if (!resolved.file.delete()) return error(Status.INTERNAL_ERROR, "删除失败");
        AppState.get().addRecord("删除", path);
        return ok();
    }

    private Response ok() throws Exception {
        JSONObject result = new JSONObject();
        result.put("ok", true);
        return json(result);
    }

    private Response json(JSONObject object) {
        return newFixedLengthResponse(Status.OK, "application/json; charset=UTF-8", object.toString());
    }

    private Response error(Status status, String message) {
        JSONObject result = new JSONObject();
        try {
            result.put("error", message == null ? "请求失败" : message);
        } catch (Exception ignored) {
        }
        return newFixedLengthResponse(status, "application/json; charset=UTF-8", result.toString());
    }

    private static String header(IHTTPSession session, String name) {
        for (Map.Entry<String, String> entry : session.getHeaders().entrySet()) {
            if (name.equalsIgnoreCase(entry.getKey())) return entry.getValue();
        }
        return null;
    }

    private static String param(IHTTPSession session, String name) {
        String value = session.getParms().get(name);
        return value == null ? "" : value;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String extractPin(String json) {
        int index = json.indexOf("\"pin\"");
        if (index < 0) return null;
        int colon = json.indexOf(':', index);
        int start = json.indexOf('"', colon + 1);
        int end = json.indexOf('"', start + 1);
        if (colon < 0 || start < 0 || end < 0) return null;
        return json.substring(start + 1, end);
    }

    private static byte[] readAll(IHTTPSession session, int limit) throws IOException {
        // 必须按 Content-Length 读取：浏览器用 HTTP/1.1 长连接，读到 EOF 才会结束，
        // 会一直阻塞到 NanoHTTPD 的 5 秒 socket 超时并把 "Read timed out" 返回给页面。
        int length = 0;
        String lengthText = header(session, "content-length");
        if (lengthText != null) {
            try {
                length = Integer.parseInt(lengthText.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        if (length <= 0) return new byte[0];
        if (length > limit) throw new IOException("请求体过大");
        byte[] body = new byte[length];
        InputStream in = session.getInputStream();
        int offset = 0;
        while (offset < length) {
            int read = in.read(body, offset, length - offset);
            if (read < 0) break;
            offset += read;
        }
        return offset == length ? body : java.util.Arrays.copyOf(body, offset);
    }

    private static String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", size / 1024.0);
        if (size < 1024L * 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB", size / (1024.0 * 1024));
        return String.format(java.util.Locale.US, "%.2f GB", size / (1024.0 * 1024 * 1024));
    }

    private static String loadHtml(Context context) {
        try {
            AssetManager assets = context.getAssets();
            InputStream in = assets.open("web/index.html");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) > 0) out.write(chunk, 0, read);
            in.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "<!doctype html><meta charset='utf-8'><title>互传文件</title><p>网页资源加载失败</p>";
        }
    }
}
