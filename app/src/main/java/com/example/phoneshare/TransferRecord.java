package com.example.phoneshare;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class TransferRecord {
    public final String time;
    public final String action;
    public final String detail;

    public TransferRecord(String action, String detail) {
        this.time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        this.action = action;
        this.detail = detail;
    }

    public String format() {
        return time + "  " + action + "  " + detail;
    }
}
