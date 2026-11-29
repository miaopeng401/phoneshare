package com.example.phoneshare;

import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

public final class PathResolver {
    private final Context context;

    public static class Result {
        public final DocumentFile file;
        public final SharedDir dir;
        public final String displayPath;

        Result(DocumentFile file, SharedDir dir, String displayPath) {
            this.file = file;
            this.dir = dir;
            this.displayPath = displayPath;
        }
    }

    public static class ParentResult {
        public final DocumentFile parent;
        public final SharedDir dir;
        public final String name;

        ParentResult(DocumentFile parent, SharedDir dir, String name) {
            this.parent = parent;
            this.dir = dir;
            this.name = name;
        }
    }

    public PathResolver(Context context) {
        this.context = context;
    }

    public Result resolve(String virtualPath) {
        String cleaned = clean(virtualPath);
        if (cleaned == null || cleaned.isEmpty()) return null;
        String[] parts = cleaned.split("/");
        SharedDir dir = AppState.get().findDir(parts[0]);
        if (dir == null) return null;
        DocumentFile current = DocumentFile.fromTreeUri(context, Uri.parse(dir.treeUri));
        if (current == null) return null;
        StringBuilder display = new StringBuilder(dir.name);
        for (int i = 1; i < parts.length; i++) {
            String seg = parts[i];
            if (!valid(seg)) return null;
            DocumentFile next = current.findFile(seg);
            if (next == null) return null;
            current = next;
            display.append('/').append(seg);
        }
        return new Result(current, dir, display.toString());
    }

    public ParentResult resolveParent(String virtualPath) {
        String cleaned = clean(virtualPath);
        if (cleaned == null || cleaned.isEmpty()) return null;
        String[] parts = cleaned.split("/");
        if (parts.length < 2) return null;
        String name = parts[parts.length - 1];
        if (!valid(name)) return null;
        String[] parentParts = new String[parts.length - 1];
        System.arraycopy(parts, 0, parentParts, 0, parentParts.length);
        Result parent = resolve(String.join("/", parentParts));
        if (parent == null || !parent.file.isDirectory()) return null;
        return new ParentResult(parent.file, parent.dir, name);
    }

    public DocumentFile rootOf(SharedDir dir) {
        return DocumentFile.fromTreeUri(context, Uri.parse(dir.treeUri));
    }

    private static String clean(String path) {
        if (path == null) return "";
        String value = path.replace('\\', '/');
        while (value.startsWith("/")) value = value.substring(1);
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return value;
    }

    private static boolean valid(String segment) {
        return segment != null && !segment.isEmpty() && !".".equals(segment) && !"..".equals(segment);
    }
}
