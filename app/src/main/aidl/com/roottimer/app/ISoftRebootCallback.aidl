package com.roottimer.app;

interface ISoftRebootCallback {
    void onLog(String line);
    void onComplete(int exitCode, boolean restarted);
}
