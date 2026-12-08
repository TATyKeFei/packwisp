package icu.tatyrealms.tatykefei.packwisp.cli;

import icu.tatyrealms.tatykefei.packwisp.update.UpdateConfig;
import icu.tatyrealms.tatykefei.packwisp.util.Version;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * 命令行参数解析
 */
public final class ArgumentParser {
    private ArgumentParser() {
    }

    public static Options parse(String[] args) throws UsageException {
        return parse(args, new Options());
    }

    static Options parse(String[] args, Options options) throws UsageException {
        boolean endOfOptions = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg == null || arg.isEmpty()) {
                continue;
            }
            if (endOfOptions) {
                setPositional(options, arg);
                continue;
            }
            if ("--".equals(arg)) {
                endOfOptions = true;
                continue;
            }
            if (!arg.startsWith("-") || "-".equals(arg)) {
                setPositional(options, arg);
                continue;
            }

            String name = arg;
            String inlineValue = null;
            int equals = arg.indexOf('=');
            if (equals > 0) {
                name = arg.substring(0, equals);
                inlineValue = arg.substring(equals + 1);
            }

            if ("--help".equals(name) || "-h".equals(name)) {
                options.help = true;
            } else if ("--version".equals(name) || "-V".equals(name)) {
                options.version = true;
            } else if ("--no-gui".equals(name)) {
                options.noGui = flagValue(name, inlineValue);
            } else if ("--yes".equals(name) || "-y".equals(name)) {
                options.yes = flagValue(name, inlineValue);
            } else if ("--configure-options".equals(name)) {
                rejectInlineValue(name, inlineValue);
                options.configureOptions = true;
            } else if ("--no-prune".equals(name)) {
                options.noPrune = flagValue(name, inlineValue);
            } else if ("--dry-run".equals(name)) {
                rejectInlineValue(name, inlineValue);
                options.dryRun = true;
            } else if ("--verbose".equals(name) || "-v".equals(name)) {
                options.verbose = flagValue(name, inlineValue);
            } else if ("--config".equals(name)) {
                if (options.configLocation != null) {
                    throw new UsageException("不能多次指定 --config");
                }
                options.configLocation = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
            } else if ("--pack".equals(name) || "-p".equals(name)) {
                if (options.packArgument != null) {
                    throw new UsageException("不能多次指定 --pack");
                }
                options.packArgument = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
            } else if ("--game-dir".equals(name) || "-g".equals(name)) {
                if (options.gameDir != null) {
                    throw new UsageException("不能多次指定 --game-dir");
                }
                String value = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
                options.gameDir = toPath(value);
            } else if ("--side".equals(name) || "-s".equals(name)) {
                String value = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
                options.side = side(value);
            } else if ("--timeout".equals(name)) {
                String value = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
                options.timeoutSeconds = boundedInteger("timeout", value, 3600);
            } else if ("--threads".equals(name) || "-j".equals(name)) {
                String value = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
                options.threads = boundedInteger("threads", value, UpdateConfig.MAX_THREADS);
            } else if ("--no-backup".equals(name)) {
                options.noBackup = flagValue(name, inlineValue);
            } else if ("--rollback".equals(name)) {
                rejectInlineValue(name, inlineValue);
                options.rollback = true;
            } else if ("--keep-backups".equals(name)) {
                String value = value(name, inlineValue, args, ++i);
                if (inlineValue != null) {
                    i--;
                }
                options.keepBackups = boundedInteger("keep-backups", value, 50);
            } else {
                throw new UsageException("未知选项: " + arg);
            }
        }
        if (options.dryRun && options.rollback) {
            throw new UsageException("--dry-run 不能与 --rollback 同时使用");
        }
        return options;
    }

    private static void setPositional(Options options, String arg) throws UsageException {
        if (options.positional != null) {
            throw new UsageException("只能指定一个路径参数: " + options.positional + " 和 " + arg);
        }
        options.positional = arg;
    }

    private static String value(String option, String inlineValue, String[] args, int index)
            throws UsageException {
        if (inlineValue != null) {
            if (inlineValue.isEmpty()) {
                throw new UsageException(option + " 缺少参数");
            }
            return inlineValue;
        }
        if (index >= args.length) {
            throw new UsageException(option + " 缺少参数");
        }
        return args[index];
    }

    private static void rejectInlineValue(String option, String inlineValue) throws UsageException {
        if (inlineValue != null) {
            throw new UsageException(option + " 不接受参数");
        }
    }

    private static boolean flagValue(String option, String inlineValue) throws UsageException {
        if (inlineValue == null || "true".equals(inlineValue)) {
            return true;
        }
        if ("false".equals(inlineValue)) {
            return false;
        }
        throw new UsageException(option + " 只能使用 true 或 false");
    }

    static String side(String value) throws UsageException {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!"client".equals(normalized) && !"server".equals(normalized) && !"both".equals(normalized)) {
            throw new UsageException("side 只能是 client, server 或 both: " + value);
        }
        return normalized;
    }

    static int boundedInteger(String key, String value, int max) throws UsageException {
        long number;
        try {
            number = Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new UsageException(key + " 需要整数: " + value);
        }
        if (number < 1 || number > max) {
            throw new UsageException(key + " 必须在 1 到 " + max + " 之间");
        }
        return (int) number;
    }

    private static Path toPath(String value) throws UsageException {
        String expanded = expandUser(value.trim());
        if (expanded.isEmpty()) {
            throw new UsageException("路径不能为空");
        }
        try {
            return Paths.get(expanded);
        } catch (IllegalArgumentException e) {
            throw new UsageException("路径格式不正确: " + value);
        }
    }

    public static String expandUser(String value) {
        if (value == null) {
            return "";
        }
        if (value.equals("~")) {
            return System.getProperty("user.home", value);
        }
        if (value.startsWith("~/") || value.startsWith("~\\")) {
            return System.getProperty("user.home", "~") + value.substring(1);
        }
        return value;
    }

    public static String usage() {
        return "Packwisp " + Version.VERSION + " - packwiz 整合包自动更新器\n"
                + "\n"
                + "用法:\n"
                + "  java -jar packwisp.jar [--config <路径或 URL>] [选项]\n"
                + "  java -jar packwisp.jar <整合包地址或游戏目录> [选项]\n"
                + "  java -jar packwisp.jar --pack <整合包地址> --game-dir <游戏目录> [选项]\n"
                + "\n"
                + "参数:\n"
                + "  <路径>                  pack.toml 地址, 整合包目录, 或游戏目录\n"
                + "\n"
                + "选项:\n"
                + "      --config <路径或 URL>  读取本地或 HTTP/HTTPS 配置, 默认当前目录的 packwisp.toml\n"
                + "  -p, --pack <地址>       明确指定整合包来源, 支持 HTTP/HTTPS 地址和本地路径\n"
                + "  -g, --game-dir <目录>   游戏目录, 默认为当前目录\n"
                + "  -s, --side <端>         安装端: client, server 或 both (默认 client)\n"
                + "      --no-gui            不显示图形界面\n"
                + "  -y, --yes               自动使用默认的可选模组, 不进行交互\n"
                + "      --configure-options 强制重新选择可选模组\n"
                + "      --no-prune          不删除整合包中已移除的旧模组\n"
                + "      --dry-run           只显示计划, 不实际修改文件\n"
                + "      --timeout <秒>      网络超时时间, 默认 30\n"
                + "  -j, --threads <数量>  并行下载线程数, 默认 "
                + UpdateConfig.DEFAULT_THREADS + "\n"
                + "      --no-backup         更新成功后不保留本次备份\n"
                + "      --keep-backups <n>  保留最近 n 份备份, 默认 2\n"
                + "      --rollback          回滚到最近一次更新前的备份\n"
                + "  -v, --verbose           输出详细日志\n"
                + "  -h, --help              显示帮助\n"
                + "  -V, --version           显示版本\n"
                + "\n"
                + "显式参数覆盖配置。可配置的布尔开关支持 =true 或 =false。\n"
                + "\n"
                + "示例:\n"
                + "  java -jar packwisp.jar --config https://example.com/packwisp.toml\n"
                + "  java -jar packwisp.jar https://example.com/pack/pack.toml -g ~/.minecraft\n"
                + "  java -jar packwisp.jar ~/Documents/my-pack -g ~/.minecraft\n"
                + "  java -jar packwisp.jar ~/.minecraft\n";
    }
}
