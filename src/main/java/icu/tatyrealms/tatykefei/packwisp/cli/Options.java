package icu.tatyrealms.tatykefei.packwisp.cli;

import icu.tatyrealms.tatykefei.packwisp.update.UpdateConfig;

import java.nio.file.Path;

/**
 * 命令行选项
 */
public final class Options {
    public static final int EXIT_OK = 0;
    public static final int EXIT_ERROR = 1;
    public static final int EXIT_USAGE = 2;
    public static final int EXIT_CANCELLED = 130;

    public String positional;
    public String packArgument;
    public Path gameDir;
    String configLocation;
    String configuredPack;
    Path configuredGameDir;
    public boolean configGenerated;
    public String side = "client";
    public boolean noGui;
    public boolean yes;
    public boolean configureOptions;
    public boolean noPrune;
    public boolean dryRun;
    public boolean verbose;
    public boolean help;
    public boolean version;
    public int timeoutSeconds = 30;
    public int threads = UpdateConfig.DEFAULT_THREADS;
    public boolean noBackup;
    public int keepBackups = 2;
    public boolean rollback;
}
