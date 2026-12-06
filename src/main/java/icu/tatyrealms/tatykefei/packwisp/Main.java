package icu.tatyrealms.tatykefei.packwisp;

import icu.tatyrealms.tatykefei.packwisp.cli.ArgumentParser;
import icu.tatyrealms.tatykefei.packwisp.cli.Options;
import icu.tatyrealms.tatykefei.packwisp.cli.RunContext;
import icu.tatyrealms.tatykefei.packwisp.cli.RunResolver;
import icu.tatyrealms.tatykefei.packwisp.cli.UsageException;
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

        UserInterface ui = createUi(options);
        boolean started = false;
        try {
            ui.start();
            started = true;
            HttpConfig httpConfig = new HttpConfig(options.timeoutSeconds);
            RunContext context = RunResolver.resolve(options, httpConfig);

            UpdateConfig config = new UpdateConfig();
            config.side = options.side;
            config.noPrune = options.noPrune;
            config.dryRun = options.dryRun;
            config.configureOptions = options.configureOptions;
            config.assumeYes = options.yes;
            config.verbose = options.verbose;
            config.threads = options.threads;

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
        } finally {
            Log.close();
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
