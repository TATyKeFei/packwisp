package icu.tatyrealms.tatykefei.packwisp.ui;

import icu.tatyrealms.tatykefei.packwisp.core.OptionalMod;
import icu.tatyrealms.tatykefei.packwisp.core.UpdateSummary;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Version;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 命令行界面
 */
public final class ConsoleUi implements UserInterface {
    private final boolean interactive;
    private final boolean verbose;
    private volatile boolean cancelled;
    private String lastProgress = "";
    private volatile String lastStats = "";

    public ConsoleUi(boolean interactive, boolean verbose) {
        this.interactive = interactive;
        this.verbose = verbose;
    }

    @Override
    public void start() {
        System.out.println("Packwisp " + Version.VERSION + " - packwiz 整合包自动更新器");
    }

    @Override
    public void setPackName(String packName) {
        if (packName != null && !packName.trim().isEmpty()) {
            System.out.println("整合包: " + packName);
        }
    }

    @Override
    public void phase(String message, boolean indeterminate) {
        lastProgress = "";
        lastStats = "";
        System.out.println();
        System.out.println("== " + message + " ==");
    }

    @Override
    public void progress(long done, long total, String detail) {
        if (isCancelled()) {
            return;
        }
        String text;
        if (total > 0) {
            int percent = (int) Math.min(100L, Math.max(0L, done * 100L / total));
            text = percent + "% (" + done + "/" + total + ")";
        } else {
            text = done + " 字节";
        }
        if (!lastStats.isEmpty()) {
            text = text + " " + lastStats;
        }
        if (detail != null && !detail.isEmpty()) {
            text = text + " | " + detail;
        }
        // 按完整文本去重: 下载期间文件数不变但速度会变, 不能只按百分比去重
        if (text.equals(lastProgress)) {
            return;
        }
        lastProgress = text;
        System.out.println(text);
    }

    @Override
    public void stats(String text) {
        // 命令行没有独立状态栏, 缓存后在 progress 时并入进度行
        lastStats = text == null ? "" : text;
    }

    @Override
    public void log(String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        if (verbose) {
            System.out.println(message);
        }
    }

    @Override
    public boolean supportsOptionalSelection() {
        return interactive;
    }

    @Override
    public Map<String, Boolean> chooseOptionalMods(List<OptionalMod> mods, Map<String, Boolean> previous)
            throws CancelledException {
        Map<String, Boolean> result = new LinkedHashMap<String, Boolean>();
        if (mods == null || mods.isEmpty()) {
            return result;
        }

        System.out.println();
        System.out.println("可选模组:");
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (OptionalMod mod : mods) {
            boolean fallback = previous != null && previous.containsKey(mod.metaPath)
                    ? Boolean.TRUE.equals(previous.get(mod.metaPath))
                    : mod.defaultEnabled;
            boolean enabled = ask(reader, mod, fallback);
            result.put(mod.metaPath, Boolean.valueOf(enabled));
        }
        return result;
    }

    private boolean ask(BufferedReader reader, OptionalMod mod, boolean fallback) throws CancelledException {
        StringBuilder prompt = new StringBuilder();
        prompt.append("  ").append(mod.name);
        if (!mod.description.isEmpty()) {
            prompt.append(" - ").append(mod.description);
        }
        prompt.append(" [").append(fallback ? "Y/n" : "y/N").append("]: ");
        System.out.print(prompt.toString());
        System.out.flush();
        try {
            String line = reader.readLine();
            if (line == null) {
                System.out.println();
                return fallback;
            }
            String value = line.trim().toLowerCase();
            if (value.isEmpty()) {
                return fallback;
            }
            if (value.equals("y") || value.equals("yes") || value.equals("是")) {
                return true;
            }
            if (value.equals("n") || value.equals("no") || value.equals("否")) {
                return false;
            }
            System.out.println("  输入无法识别, 使用默认选择");
            return fallback;
        } catch (IOException e) {
            throw new CancelledException();
        }
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        cancelled = true;
    }

    @Override
    public void success(UpdateSummary summary) {
        System.out.println();
        printSummary(summary);
        if (summary.dryRun) {
            System.out.println("试运行完成, 没有修改任何文件");
        } else if (summary.hasChanges()) {
            System.out.println("更新完成, 共下载 " + summary.downloadedFiles + " 个文件, 删除 "
                    + summary.deletedFiles + " 个文件");
        } else {
            System.out.println("已是最新");
        }
    }

    @Override
    public void cancelled() {
        System.out.println();
        System.out.println("更新已取消");
    }

    @Override
    public void fail(UpdateSummary summary) {
        System.out.println();
        printSummary(summary);
        System.out.println("更新完成, 但有 " + summary.errors.size() + " 个错误");
        for (String error : summary.errors) {
            System.out.println("  - " + error);
        }
    }

    @Override
    public void error(String message, Throwable error) {
        System.out.println();
        System.out.println("错误: " + message);
        if (error != null && verbose) {
            error.printStackTrace(System.out);
        }
    }

    private void printSummary(UpdateSummary summary) {
        if (summary == null) {
            return;
        }
        if (summary.packName != null && !summary.packName.isEmpty()) {
            System.out.println("整合包: " + summary.packName);
        }
        System.out.println("下载 " + summary.downloadedFiles
                + " 个文件 (" + IoUtil.humanBytes(summary.downloadedBytes) + "), 删除 "
                + summary.deletedFiles + " 个文件, 未变化 " + summary.unchangedFiles
                + " 个文件, 保留 " + summary.preservedFiles + " 个文件");
        if (summary.dryRun) {
            System.out.println("计划下载 " + summary.plannedDownloads
                    + " 个文件, 计划删除 " + summary.plannedDeletes + " 个文件");
        }
        long seconds = summary.durationMillis / 1000L;
        System.out.println("耗时 " + seconds + " 秒");
    }
}
