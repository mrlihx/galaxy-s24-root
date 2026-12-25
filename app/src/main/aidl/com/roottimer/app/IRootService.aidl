package com.roottimer.app;

import com.roottimer.app.IRootCallback;
import com.roottimer.app.ISoftRebootCallback;

interface IRootService {
    void setMode(boolean lspd);
    void setKsuVersion(String version);
    void softRebootNow(String driver, ISoftRebootCallback callback);
    void fixKernelFeatures(IRootCallback callback);
    void runExploit(IRootCallback callback);
    boolean isReady();
    boolean isRooted();
    void destroy();
}
