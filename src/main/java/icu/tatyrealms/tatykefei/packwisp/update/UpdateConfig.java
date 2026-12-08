package icu.tatyrealms.tatykefei.packwisp.update;

/**
 * 更新流程配置
 */
public final class UpdateConfig {
    public static final int DEFAULT_THREADS = 16;
    public static final int MAX_THREADS = 32;

    public String side = "client";
    public boolean noPrune;
    public boolean dryRun;
    public boolean configureOptions;
    public boolean assumeYes;
    public boolean verbose;
    public int threads = DEFAULT_THREADS;
    public boolean noBackup;
    public int keepBackups = 2;
}
