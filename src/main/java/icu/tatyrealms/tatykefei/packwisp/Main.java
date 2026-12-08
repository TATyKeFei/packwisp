package icu.tatyrealms.tatykefei.packwisp;

import icu.tatyrealms.tatykefei.packwisp.cli.ArgumentParser;
import icu.tatyrealms.tatykefei.packwisp.cli.Options;
import icu.tatyrealms.tatykefei.packwisp.cli.RunContext;
import icu.tatyrealms.tatykefei.packwisp.cli.RunResolver;
import icu.tatyrealms.tatykefei.packwisp.cli.UsageException;
import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.ui.ConsoleUi;
import icu.tatyrealms.tatykefei.packwisp.ui.GuiUi;
import icu.tatyrealms.tatykefei.packwisp.ui.UserInterface;
import icu.tatyrealms.tatykefei.packwisp.update.BackupManager;
import icu.tatyrealms.tatykefei.packwisp.update.GameDirectoryLock;
import icu.tatyrealms.tatykefei.packwisp.update.UpdateConfig;
import icu.tatyrealms.tatykefei.packwisp.update.UpdateSummary;
import icu.tatyrealms.tatykefei.packwisp.update.Updater;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Version;

import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Packwisp 入口
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    public static int run(String[] args) {
        Options options;
        try {
            options = ArgumentParser.parse(args);
        } catch (UsageException e) {
            System.err.println("参数错误: " + e.getMessage());
            System.err.println();
            System.err.println(ArgumentParser.usage());
            return Options.EXIT_USAGE;
        }

        if (options.help) {
            System.out.println(ArgumentParser.usage());
            return Options.EXIT_OK;
        }
        if (options.version) {
            System.out.println("Packwisp " + Version.VERSION);
            return Options.EXIT_OK;
        }
        if (options.rollback) {
            return rollback(options);
        }

        try {
            HttpConfig httpConfig = new HttpConfig(options.timeoutSeconds);

            UserInterface ui = createUi(options);
            boolean started = false;
            try {
                if (!(ui instanceof GuiUi)) {
                    ui.start();
                }
                started = true;
                RunContext context = RunResolver.resolve(options, httpConfig);
                UpdateConfig config = buildConfig(options);

                Updater updater = new Updater(context.packSource, context.gameDir,
                        config, ui, httpConfig);
                UpdateSummary summary = updater.run();
                return summary.hasErrors() ? Options.EXIT_ERROR : Options.EXIT_OK;
            } catch (CancelledException e) {
                if (started) {
                    ui.show();
                    ui.cancelled();
                } else {
                    System.out.println("更新已取消");
                }
                return Options.EXIT_CANCELLED;
            } catch (PackwispException e) {
                Log.error("更新失败", e);
                if (started) {
                    ui.show();
                    ui.error(e.getMessage(), e);
                } else {
                    System.err.println("错误: " + e.getMessage());
                }
                return Options.EXIT_ERROR;
            } catch (RuntimeException e) {
                Log.error("发生未预期的错误", e);
                if (started) {
                    ui.show();
                    ui.error("发生未预期的错误: " + e.getMessage(), e);
                } else {
                    System.err.println("发生未预期的错误: " + e.getMessage());
                    e.printStackTrace(System.err);
                }
                return Options.EXIT_ERROR;
            }
        } finally {
            Log.close();
        }
    }

    /**
     * 回滚到最近一次更新前的备份
     */
    private static int rollback(Options options) {
        Path gameDir = rollbackGameDir(options);
        try (GameDirectoryLock lock = GameDirectoryLock.acquire(gameDir)) {
            Log.init(gameDir, options.verbose);
            BackupManager.RollbackResult result = new BackupManager(gameDir).rollback();
            if (result == null) {
                System.out.println("没有可回滚的备份: " + gameDir.resolve(".packwisp").resolve("backup"));
                return Options.EXIT_ERROR;
            }
            System.out.println("已回滚到备份: " + result.time()
                    + (result.packName().isEmpty() ? "" : " (" + result.packName() + ")"));
            System.out.println("备份目录: " + result.backupDir());
            System.out.println("已恢复 " + result.restored() + " 个文件, 清理 " + result.removed() + " 个新增文件");
            if (options.verbose) {
                for (String file : result.files()) {
                    System.out.println("  " + file);
                }
            }
            return Options.EXIT_OK;
        } catch (PackwispException e) {
            System.err.println("回滚失败: " + e.getMessage());
            return Options.EXIT_ERROR;
        } finally {
            Log.close();
        }
    }

    private static Path rollbackGameDir(Options options) {
        if (options.gameDir != null) {
            return options.gameDir.toAbsolutePath().normalize();
        }
        if (options.positional != null) {
            String value = ArgumentParser.expandUser(options.positional.trim());
            String lower = value.toLowerCase();
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                try {
                    Path path = Paths.get(value).toAbsolutePath().normalize();
                    if (Files.isDirectory(path)) {
                        return path;
                    }
                } catch (RuntimeException ignored) {
                    // 非法路径按当前目录处理
                }
            }
        }
        return PathUtil.currentDirectory();
    }

    private static UpdateConfig buildConfig(Options options) {
        UpdateConfig config = new UpdateConfig();
        config.side = options.side;
        config.noPrune = options.noPrune;
        config.dryRun = options.dryRun;
        config.configureOptions = options.configureOptions;
        config.assumeYes = options.yes;
        config.verbose = options.verbose;
        config.threads = options.threads;
        config.noBackup = options.noBackup;
        config.keepBackups = options.keepBackups;
        return config;
    }

    private static UserInterface createUi(Options options) {
        if (!options.noGui && !GraphicsEnvironment.isHeadless()) {
            try {
                return new GuiUi();
            } catch (Throwable ignored) {
                // 图形界面不可用时回退到命令行
            }
        }
        boolean interactive = !options.yes;
        return new ConsoleUi(interactive, options.verbose);
    }
}
