package icu.tatyrealms.tatykefei.packwisp;

import icu.tatyrealms.tatykefei.packwisp.cli.ArgumentParser;
import icu.tatyrealms.tatykefei.packwisp.cli.Options;
import icu.tatyrealms.tatykefei.packwisp.cli.RunContext;
import icu.tatyrealms.tatykefei.packwisp.cli.RunResolver;
import icu.tatyrealms.tatykefei.packwisp.cli.UsageException;
import icu.tatyrealms.tatykefei.packwisp.core.OptionalMod;
import icu.tatyrealms.tatykefei.packwisp.core.UpdateConfig;
import icu.tatyrealms.tatykefei.packwisp.core.UpdateSummary;
import icu.tatyrealms.tatykefei.packwisp.core.Updater;
import icu.tatyrealms.tatykefei.packwisp.net.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.ui.ConsoleUi;
import icu.tatyrealms.tatykefei.packwisp.ui.GuiUi;
import icu.tatyrealms.tatykefei.packwisp.ui.UserInterface;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.Version;

import java.awt.GraphicsEnvironment;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

        try {
            HttpConfig httpConfig = new HttpConfig(options.timeoutSeconds);

            // 仅 GUI 模式做只读预检：无更新时不弹窗，直接返回
            if (!options.noGui && !GraphicsEnvironment.isHeadless() && !options.dryRun) {
                int probe = probeUpdates(options, httpConfig);
                if (probe == PROBE_NO_UPDATE) {
                    return Options.EXIT_OK;
                }
            }

            UserInterface ui = createUi(options);
            boolean started = false;
            try {
                ui.start();
                started = true;
                RunContext context = RunResolver.resolve(options, httpConfig);
                UpdateConfig config = buildConfig(options, false);

                Updater updater = new Updater(context.packSource, context.gameDir,
                        config, ui, httpConfig);
                UpdateSummary summary = updater.run();
                return summary.hasErrors() ? Options.EXIT_ERROR : Options.EXIT_OK;
            } catch (CancelledException e) {
                if (started) {
                    ui.cancelled();
                } else {
                    System.out.println("更新已取消");
                }
                return Options.EXIT_CANCELLED;
            } catch (PackwispException e) {
                Log.error("更新失败", e);
                if (started) {
                    ui.error(e.getMessage(), e);
                } else {
                    System.err.println("错误: " + e.getMessage());
                }
                return Options.EXIT_ERROR;
            } catch (RuntimeException e) {
                Log.error("发生未预期的错误", e);
                if (started) {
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

    private static final int PROBE_NO_UPDATE = 0;
    private static final int PROBE_SHOW_UI = 1;

    /**
     * 只读预检：用静默界面跑一次 dryRun，判断是否有更新/错误需要展示界面。
     * 预检失败时不阻断，回退到正常流程让界面显示错误。
     */
    private static int probeUpdates(Options options, HttpConfig httpConfig) {
        try {
            RunContext context = RunResolver.resolve(options, httpConfig);
            UpdateConfig config = buildConfig(options, true);
            UpdateSummary summary = new Updater(context.packSource, context.gameDir,
                    config, new SilentUi(), httpConfig).run();
            if (summary.hasErrors() || options.configureOptions
                    || summary.plannedDownloads > 0 || summary.plannedDeletes > 0) {
                return PROBE_SHOW_UI;
            }
            Log.info("没有更新, 跳过图形界面");
            return PROBE_NO_UPDATE;
        } catch (CancelledException | PackwispException | RuntimeException e) {
            // 预检异常交由正常流程显示
            return PROBE_SHOW_UI;
        }
    }

    private static UpdateConfig buildConfig(Options options, boolean probe) {
        UpdateConfig config = new UpdateConfig();
        config.side = options.side;
        config.noPrune = options.noPrune;
        config.dryRun = probe || options.dryRun;
        config.configureOptions = options.configureOptions;
        config.assumeYes = options.yes;
        config.verbose = options.verbose;
        config.threads = options.threads;
        return config;
    }

    /**
     * 预检用的空界面：吞掉所有输出，不支持可选模组选择（走默认值）
     */
    private static final class SilentUi implements UserInterface {
        @Override
        public void start() {
        }

        @Override
        public void setPackName(String packName) {
        }

        @Override
        public void phase(String message, boolean indeterminate) {
        }

        @Override
        public void progress(long done, long total, String detail) {
        }

        @Override
        public void stats(String text) {
        }

        @Override
        public void log(String message) {
        }

        @Override
        public boolean supportsOptionalSelection() {
            return false;
        }

        @Override
        public Map<String, Boolean> chooseOptionalMods(List<OptionalMod> mods,
                                                        Map<String, Boolean> previous) {
            return new LinkedHashMap<String, Boolean>();
        }

        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public void success(UpdateSummary summary) {
        }

        @Override
        public void cancelled() {
        }

        @Override
        public void fail(UpdateSummary summary) {
        }

        @Override
        public void error(String message, Throwable error) {
        }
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
