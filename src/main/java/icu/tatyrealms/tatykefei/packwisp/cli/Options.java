package icu.tatyrealms.tatykefei.packwisp.cli;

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
    public int threads = icu.tatyrealms.tatykefei.packwisp.core.UpdateConfig.DEFAULT_THREADS;
}
