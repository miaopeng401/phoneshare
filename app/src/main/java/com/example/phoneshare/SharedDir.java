package com.example.phoneshare;

public class SharedDir {
    public final String id;
    public final String name;
    public final String treeUri;
    public final boolean readOnly;

    public SharedDir(String id, String name, String treeUri, boolean readOnly) {
        this.id = id;
        this.name = name;
        this.treeUri = treeUri;
        this.readOnly = readOnly;
    }
}
