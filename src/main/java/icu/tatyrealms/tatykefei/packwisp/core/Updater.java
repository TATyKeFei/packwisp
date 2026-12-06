package icu.tatyrealms.tatykefei.packwisp.core;

import icu.tatyrealms.tatykefei.packwisp.net.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.net.HttpResource;
import icu.tatyrealms.tatykefei.packwisp.net.Resource;
import icu.tatyrealms.tatykefei.packwisp.toml.TomlParseException;
import icu.tatyrealms.tatykefei.packwisp.toml.TomlParser;
import icu.tatyrealms.tatykefei.packwisp.toml.TomlTable;
import icu.tatyrealms.tatykefei.packwisp.ui.UserInterface;
import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.HashFormat;
import icu.tatyrealms.tatykefei.packwisp.util.HashSpec;
import icu.tatyrealms.tatykefei.packwisp.util.HashUtil;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 更新主流程
 */
public final class Updater {
    private static final int MAX_TOML_BYTES = 16 * 1024 * 1024;

    private final PackSource packSource;
    private final Path gameDir;
    private final UpdateConfig config;
    private final UserInterface ui;
    private final HttpConfig httpConfig;
    private final Cancellation cancellation = new Cancellation() {
        @Override
        public void check() throws CancelledException {
            if (ui.isCancelled()) {
                throw new CancelledException();
            }
        }
    };

    public Updater(PackSource packSource, Path gameDir, UpdateConfig config,
                   UserInterface ui, HttpConfig httpConfig) {
        this.packSource = packSource;
        this.gameDir = gameDir;
        this.config = config;
        this.ui = ui;
        this.httpConfig = httpConfig;
    }

    public UpdateSummary run() throws PackwispException, CancelledException {
        long startedAt = System.currentTimeMillis();
        UpdateSummary summary = new UpdateSummary();
        Log.init(gameDir, config.verbose);
        Log.info("开始更新: " + packSource.sourceKey() + " -> " + gameDir);

        try {
            Files.createDirectories(gameDir);
        } catch (IOException e) {
            throw new PackwispException("无法创建游戏目录 " + gameDir + ": " + e.getMessage(), e);
        }

        State oldState = StateStore.load(gameDir);
        cancellation.check();

        ui.phase("正在读取 pack.toml", true);
        byte[] packBytes = readPackToml();
        String packTomlHash = HashUtil.computeBytes(packBytes, HashFormat.SHA256);
        PackMeta pack = PackMeta.parse(parseToml(packBytes, "pack.toml"));
        summary.packName = pack.name;
        if (!pack.version.isEmpty()) {
            summary.packName = summary.packName + " " + pack.version;
        }
        ui.setPackName(summary.packName);
        Log.info("整合包: " + summary.packName + " (" + pack.packFormat + ")");

        cancellation.check();
        ui.phase("正在读取 " + pack.indexFile, true);
        byte[] indexBytes = readPackFile(pack.indexFile, pack.indexFile);
        verifyIndexHash(pack, indexBytes);
        String indexFingerprint = HashUtil.computeBytes(indexBytes, HashFormat.SHA256);
        IndexMeta index = IndexMeta.parse(parseToml(indexBytes, pack.indexFile));

        cancellation.check();
        ui.phase("正在解析模组元数据", false);
        List<PlannedFile> planned = buildPlan(index, pack.indexFile);
        Log.info("index 中有 " + planned.size() + " 个条目");

        Map<String, Boolean> selections = chooseOptions(planned, oldState, summary);
        Map<String, PlannedFile> desired = buildDesired(planned, selections);

        State newState = oldState.copy();
        newState.side = config.side;
        newState.options.clear();
        Set<String> allOptional = new HashSet<String>();
        for (PlannedFile file : planned) {
            if (file.optional) {
                allOptional.add(file.metaPath);
            }
        }
        for (String metaPath : allOptional) {
            Boolean value = selections.get(metaPath);
            if (value == null) {
                value = oldState.options.get(metaPath);
            }
            if (value != null) {
                newState.options.put(metaPath, value);
            }
        }

        List<PlannedFile> downloads = new ArrayList<PlannedFile>();
        ui.phase("正在检查本地文件", false);
        int checked = 0;
        for (PlannedFile file : desired.values()) {
            cancellation.check();
            ui.progress(checked, desired.size(), file.name);
            checked++;
            Path destination = PathUtil.resolveGamePath(gameDir, file.dest);
            InstalledFile oldFile = oldState.files.get(file.dest);
            boolean exists = Files.exists(destination);

            if (file.preserve && exists) {
                if (oldFile != null) {
                    InstalledFile entry = oldFile.copy();
                    entry.metaPath = file.metaPath;
                    entry.optional = file.optional;
                    entry.enabled = true;
                    entry.preserve = true;
                    newState.files.put(file.dest, entry);
                }
                summary.preservedFiles++;
                Log.info("保留已有文件 " + file.dest);
                continue;
            }

            if (!exists && oldFile != null && stateMatches(oldFile, file.hash)) {
                downloads.add(file);
                continue;
            }

            if (oldFile != null && stateMatches(oldFile, file.hash) && Files.isRegularFile(destination)) {
                InstalledFile entry = oldFile.copy();
                entry.metaPath = file.metaPath;
                entry.optional = file.optional;
                entry.enabled = true;
                entry.preserve = file.preserve;
                entry.size = sizeQuietly(destination);
                if (entry.hash.isEmpty()) {
                    entry.hash = file.hash.value();
                }
                entry.hashFormat = file.hash.format().id();
                newState.files.put(file.dest, entry);
                summary.unchangedFiles++;
                continue;
            }

            if (oldFile == null && Files.isRegularFile(destination) && !file.hash.isEmpty()) {
                ui.progress(checked, desired.size(), "校验 " + file.name);
                String actual;
                try {
                    actual = HashUtil.computeFile(destination, file.hash.format(), cancellation);
                } catch (IOException e) {
                    throw new PackwispException("无法读取本地文件 " + file.dest + ": " + e.getMessage(), e);
                }
                if (file.hash.matches(actual)) {
                    InstalledFile entry = new InstalledFile();
                    entry.hashFormat = file.hash.format().id();
                    entry.hash = actual;
                    entry.metaPath = file.metaPath;
                    entry.optional = file.optional;
                    entry.enabled = true;
                    entry.preserve = file.preserve;
                    entry.size = sizeQuietly(destination);
                    newState.files.put(file.dest, entry);
                    summary.unchangedFiles++;
                    Log.info("采用已存在的文件 " + file.dest);
                    continue;
                }
            }

            downloads.add(file);
        }

        List<String> toDelete = planDeletions(oldState, desired, newState, summary);
        summary.plannedDownloads = downloads.size();
        summary.plannedDeletes = toDelete.size();

        if (config.dryRun) {
            summary.dryRun = true;
            summary.upToDate = downloads.isEmpty() && toDelete.isEmpty();
            summary.durationMillis = System.currentTimeMillis() - startedAt;
            Log.info("试运行: 计划下载 " + summary.plannedDownloads
                    + " 个文件, 计划删除 " + summary.plannedDeletes + " 个文件");
            ui.success(summary);
            return summary;
        }

        runDownloads(downloads, newState, summary);
        runDeletions(toDelete, newState, summary);

        newState.format = State.FORMAT;
        newState.updatedAt = System.currentTimeMillis();
        newState.packSource = packSource.sourceKey();
        newState.packName = summary.packName;
        newState.packTomlHash = packTomlHash;
        newState.indexHash = indexFingerprint;
        newState.complete = summary.errors.isEmpty();
        newState.side = config.side;

        try {
            StateStore.save(gameDir, newState);
        } catch (PackwispException e) {
            summary.errors.add(e.getMessage());
            Log.error("保存状态失败", e);
        }

        summary.upToDate = summary.plannedDownloads == 0 && summary.plannedDeletes == 0
                && summary.errors.isEmpty();
        summary.durationMillis = System.currentTimeMillis() - startedAt;
        Log.info("更新结束: 下载 " + summary.downloadedFiles + ", 删除 " + summary.deletedFiles
                + ", 未变化 " + summary.unchangedFiles + ", 错误 " + summary.errors.size());

        if (summary.hasErrors()) {
            ui.fail(summary);
        } else {
            ui.success(summary);
        }
        return summary;
    }

    private void verifyIndexHash(PackMeta pack, byte[] indexBytes) throws PackwispException {
        if (pack.indexHash.isEmpty()) {
            return;
        }
        HashSpec expected = new HashSpec(pack.indexHashFormat, pack.indexHash);
        String actual = HashUtil.computeBytes(indexBytes, pack.indexHashFormat);
        if (!expected.matches(actual)) {
            throw new PackwispException("index 文件哈希校验失败, 请让整合包作者重新执行 packwiz refresh"
                    + " (期望 " + expected.value() + ", 实际 " + actual + ")");
        }
    }

    private List<PlannedFile> buildPlan(IndexMeta index, String indexFile)
            throws PackwispException, CancelledException {
        List<PlannedFile> result = new ArrayList<PlannedFile>();
        String indexDir = PathUtil.parent(indexFile);
        int total = index.files.size();
        int current = 0;
        for (IndexEntry entry : index.files) {
            cancellation.check();
            PlannedFile file = new PlannedFile();
            String entryPath = PathUtil.join(indexDir, entry.file, "index 条目路径");
            String aliasPath = entry.alias == null ? null
                    : PathUtil.join(indexDir, entry.alias, "index alias 路径");
            file.metaPath = entryPath;
            file.preserve = entry.preserve;
            ui.progress(current, total, entry.file);
            current++;

            if (entry.metafile) {
                byte[] metaBytes = readPackFile(entryPath, entryPath);
                if (!entry.hash.isEmpty()) {
                    HashSpec metaHash = new HashSpec(entry.hashFormat, entry.hash);
                    String actual = HashUtil.computeBytes(metaBytes, entry.hashFormat);
                    if (!metaHash.matches(actual)) {
                        throw new PackwispException("模组元数据哈希校验失败: " + entryPath);
                    }
                }
                ModMeta mod = ModMeta.parse(parseToml(metaBytes, entryPath), entryPath);
                file.name = mod.name;
                file.dest = aliasPath != null ? aliasPath
                        : PathUtil.join(PathUtil.parent(entryPath), mod.filename, "模组文件路径");
                file.hash = new HashSpec(mod.hashFormat, mod.hash);
                file.optional = mod.optional;
                file.defaultEnabled = mod.defaultEnabled;
                file.optionDescription = mod.optionDescription;
                file.side = mod.side;
                file.wrongSide = !mod.matchesSide(config.side);
                try {
                    file.resources = buildModSources(mod, entryPath);
                } catch (PackwispException e) {
                    file.sourceError = e.getMessage();
                }
            } else {
                file.name = PathUtil.fileName(entry.file);
                file.dest = aliasPath != null ? aliasPath : entryPath;
                file.hash = new HashSpec(entry.hashFormat, entry.hash);
                file.side = "both";
                file.wrongSide = false;
                try {
                    file.resources = Collections.<Resource>singletonList(packSource.openPackFile(entryPath));
                } catch (PackwispException e) {
                    file.sourceError = e.getMessage();
                }
            }

            PathUtil.validateDestination(file.dest);
            PathUtil.normalize(file.dest, "目标文件路径");
            result.add(file);
        }
        return result;
    }

    private List<Resource> buildModSources(ModMeta mod, String metaPath) throws PackwispException {
        List<Resource> sources = new ArrayList<Resource>();
        if ("metadata:curseforge".equals(mod.downloadMode)) {
            if (!mod.downloadUrl.isEmpty()) {
                try {
                    sources.add(packSource.resolveDownload(mod.downloadUrl, metaPath));
                } catch (PackwispException e) {
                    if (mod.curseForgeFileId == null) {
                        throw e;
                    }
                    Log.warn("CurseForge 下载地址不可用, 改用 CDN: " + e.getMessage());
                }
            }
            if (mod.curseForgeFileId != null) {
                for (String url : CurseForge.cdnUrls(mod.curseForgeFileId.longValue(), mod.filename)) {
                    sources.add(new HttpResource(url));
                }
            }
            if (sources.isEmpty()) {
                throw new PackwispException(metaPath + " 缺少可用的 CurseForge 下载信息");
            }
            return sources;
        }
        sources.add(packSource.resolveDownload(mod.downloadUrl, metaPath));
        return sources;
    }

    private Map<String, Boolean> chooseOptions(List<PlannedFile> planned, State oldState, UpdateSummary summary)
            throws CancelledException, PackwispException {
        Map<String, Boolean> selections = new LinkedHashMap<String, Boolean>();
        List<OptionalMod> optionMods = new ArrayList<OptionalMod>();
        Map<String, Boolean> previous = new LinkedHashMap<String, Boolean>();
        boolean hasNewOptional = false;

        for (PlannedFile file : planned) {
            if (!file.optional) {
                continue;
            }
            Boolean oldValue = oldState.options.get(file.metaPath);
            boolean value = oldValue == null ? file.defaultEnabled : oldValue.booleanValue();
            selections.put(file.metaPath, Boolean.valueOf(value));
            if (!file.wrongSide) {
                optionMods.add(new OptionalMod(file.metaPath, file.name,
                        file.optionDescription, file.defaultEnabled));
                previous.put(file.metaPath, Boolean.valueOf(value));
                if (oldValue == null) {
                    hasNewOptional = true;
                }
            }
        }

        boolean prompt = !optionMods.isEmpty() && !config.assumeYes
                && (config.configureOptions || hasNewOptional);
        if (prompt) {
            if (!ui.supportsOptionalSelection()) {
                Log.warn("当前界面不支持选择可选模组, 使用默认选择");
            } else {
                ui.phase("请选择可选模组", true);
                ui.log("这次更新有可选模组需要选择");
                Map<String, Boolean> chosen = ui.chooseOptionalMods(optionMods, previous);
                if (chosen != null) {
                    for (Map.Entry<String, Boolean> entry : chosen.entrySet()) {
                        if (selections.containsKey(entry.getKey())) {
                            selections.put(entry.getKey(), entry.getValue());
                        }
                    }
                }
            }
        } else if (config.configureOptions && config.assumeYes) {
            Log.warn("已指定 --yes, 忽略 --configure-options");
        }

        for (PlannedFile file : planned) {
            if (!file.optional || file.wrongSide) {
                continue;
            }
            Boolean oldValue = oldState.options.get(file.metaPath);
            boolean value = Boolean.TRUE.equals(selections.get(file.metaPath));
            if (value && oldValue != null && !oldValue.booleanValue()) {
                summary.optionalEnabled++;
            } else if (!value && oldValue != null && oldValue.booleanValue()) {
                summary.optionalDisabled++;
            }
        }
        return selections;
    }

    private Map<String, PlannedFile> buildDesired(List<PlannedFile> planned, Map<String, Boolean> selections)
            throws PackwispException {
        Map<String, PlannedFile> desired = new LinkedHashMap<String, PlannedFile>();
        for (PlannedFile file : planned) {
            if (file.wrongSide) {
                continue;
            }
            if (file.optional && !Boolean.TRUE.equals(selections.get(file.metaPath))) {
                continue;
            }
            PlannedFile existing = desired.get(file.dest);
            if (existing != null) {
                throw new PackwispException("多个整合包条目写入同一路径: " + file.dest);
            }
            desired.put(file.dest, file);
        }
        return desired;
    }

    private List<String> planDeletions(State oldState, Map<String, PlannedFile> desired,
                                       State newState, UpdateSummary summary) {
        List<String> toDelete = new ArrayList<String>();
        for (String path : oldState.files.keySet()) {
            if (desired.containsKey(path)) {
                continue;
            }
            Path target;
            try {
                target = PathUtil.resolveGamePath(gameDir, path);
            } catch (PackwispException e) {
                Log.warn("状态文件中的路径无效, 已忽略: " + path);
                newState.files.remove(path);
                continue;
            }
            if (!Files.exists(target)) {
                newState.files.remove(path);
                continue;
            }
            if (!Files.isRegularFile(target)) {
                Log.warn("目标不是普通文件, 不删除: " + path);
                newState.files.remove(path);
                continue;
            }
            if (config.noPrune) {
                summary.skippedDeletes++;
                Log.info("按 --no-prune 保留 " + path);
                continue;
            }
            toDelete.add(path);
        }
        return toDelete;
    }

    private void runDownloads(List<PlannedFile> downloads, State newState, UpdateSummary summary)
            throws CancelledException, PackwispException {
        if (downloads.isEmpty()) {
            return;
        }
        ui.phase("正在下载文件", false);
        int total = downloads.size();
        int threads = Math.max(1, Math.min(config.threads, total));
        if (threads > 1) {
            Log.info("并行下载: " + threads + " 个线程, 共 " + total + " 个文件");
        }
        AtomicInteger completed = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads,
                new DownloadThreadFactory("packwisp-dl"));
        try {
            List<Future<DownloadOutcome>> futures = new ArrayList<Future<DownloadOutcome>>();
            for (int index = 0; index < downloads.size(); index++) {
                final PlannedFile file = downloads.get(index);
                final int fileNumber = index + 1;
                futures.add(pool.submit(new Callable<DownloadOutcome>() {
                    @Override
                    public DownloadOutcome call() throws Exception {
                        return downloadOne(file, fileNumber, total, completed);
                    }
                }));
            }
            for (int index = 0; index < futures.size(); index++) {
                DownloadOutcome outcome;
                try {
                    outcome = futures.get(index).get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new CancelledException();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    if (cause instanceof CancelledException) {
                        throw (CancelledException) cause;
                    }
                    if (cause instanceof RuntimeException) {
                        throw (RuntimeException) cause;
                    }
                    throw new PackwispException("下载线程异常: " + cause, cause);
                }
                PlannedFile file = downloads.get(index);
                if (outcome.error != null) {
                    summary.errors.add(file.name + ": " + outcome.error);
                    Log.error("下载失败 " + file.name, null);
                    ui.log("失败: " + file.name + " - " + outcome.error);
                } else {
                    newState.files.put(file.dest, outcome.file);
                    summary.downloadedFiles++;
                    summary.downloadedBytes += outcome.bytes;
                    Log.info("下载完成 " + file.dest + " (" + IoUtil.humanBytes(outcome.bytes) + ")");
                }
                int done = completed.incrementAndGet();
                ui.progress(done, total, "(" + done + "/" + total + ") 完成");
            }
        } finally {
            // 中断在途任务并回收线程, 保证取消或异常退出时 JVM 能正常结束
            pool.shutdownNow();
        }
    }

    /**
     * 在下载线程中执行单个文件, 返回成功结果或错误信息
     */
    private DownloadOutcome downloadOne(PlannedFile file, int fileNumber, int total,
                                        AtomicInteger completed) throws CancelledException {
        if (file.sourceError != null) {
            ui.progress(completed.get(), total, file.name + " 失败");
            return DownloadOutcome.failure(file.name + ": " + file.sourceError);
        }
        Path destination;
        try {
            destination = PathUtil.resolveGamePath(gameDir, file.dest);
        } catch (PackwispException e) {
            return DownloadOutcome.failure(e.getMessage());
        }
        Downloader.Listener listener = new Downloader.Listener() {
            @Override
            public void onProgress(long downloaded, long expected) {
                String percent;
                if (expected > 0) {
                    long value = Math.min(100L, downloaded * 100L / expected);
                    percent = " " + value + "%";
                } else {
                    percent = " " + IoUtil.humanBytes(downloaded);
                }
                ui.progress(completed.get(), total,
                        "(" + fileNumber + "/" + total + ") " + file.name + percent);
            }

            @Override
            public void onLog(String message) {
                ui.log(message);
            }
        };
        Downloader downloader = new Downloader(httpConfig, cancellation, listener);
        try {
            Downloader.Result result = downloader.download(destination, file.resources,
                    file.hash, file.name);
            InstalledFile entry = new InstalledFile();
            entry.hashFormat = file.hash.format().id();
            entry.hash = result.hash();
            entry.metaPath = file.metaPath;
            entry.optional = file.optional;
            entry.enabled = true;
            entry.preserve = file.preserve;
            entry.size = result.bytes();
            return DownloadOutcome.success(entry, result.bytes());
        } catch (PackwispException e) {
            return DownloadOutcome.failure(e.getMessage());
        }
    }

    /**
     * 单个文件的下载结果, 由下载线程产生, 在主线程回收
     */
    private static final class DownloadOutcome {
        private final InstalledFile file;
        private final long bytes;
        private final String error;

        private DownloadOutcome(InstalledFile file, long bytes, String error) {
            this.file = file;
            this.bytes = bytes;
            this.error = error;
        }

        private static DownloadOutcome success(InstalledFile file, long bytes) {
            return new DownloadOutcome(file, bytes, null);
        }

        private static DownloadOutcome failure(String error) {
            return new DownloadOutcome(null, 0L, error);
        }
    }

    /**
     * daemon 命名的下载线程工厂
     */
    private static final class DownloadThreadFactory implements ThreadFactory {
        private final String prefix;
        private final AtomicInteger counter = new AtomicInteger();

        private DownloadThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, prefix + "-" + counter.incrementAndGet());
            // daemon 线程保证异常或取消退出时 JVM 能正常结束
            thread.setDaemon(true);
            return thread;
        }
    }

    private void runDeletions(List<String> toDelete, State newState, UpdateSummary summary)
            throws CancelledException {
        if (toDelete.isEmpty()) {
            return;
        }
        ui.phase("正在删除旧文件", false);
        int total = toDelete.size();
        int current = 0;
        for (String path : toDelete) {
            cancellation.check();
            ui.progress(current, total, path);
            current++;
            try {
                Path target = PathUtil.resolveGamePath(gameDir, path);
                if (Files.deleteIfExists(target)) {
                    summary.deletedFiles++;
                    Log.info("删除 " + path);
                }
                newState.files.remove(path);
            } catch (IOException | PackwispException e) {
                summary.errors.add("删除失败 " + path + ": " + e.getMessage());
                Log.error("删除失败 " + path, e);
            }
        }
        ui.progress(total, total, "完成");
    }

    private static boolean stateMatches(InstalledFile file, HashSpec expected) {
        if (file == null || !file.enabled) {
            return false;
        }
        if (expected.isEmpty()) {
            return file.hash.isEmpty();
        }
        if (file.hash == null || file.hash.isEmpty()) {
            return false;
        }
        if (file.hashFormat != null && !file.hashFormat.isEmpty()
                && !file.hashFormat.equalsIgnoreCase(expected.format().id())) {
            return false;
        }
        return expected.matches(file.hash);
    }

    private static long sizeQuietly(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return -1;
        }
    }

    private static TomlTable parseToml(byte[] bytes, String name) throws PackwispException {
        String text = new String(bytes, StandardCharsets.UTF_8);
        try {
            return TomlParser.parse(text);
        } catch (TomlParseException e) {
            throw new PackwispException(name + " 解析失败: " + e.getMessage(), e);
        }
    }

    private byte[] readPackToml() throws PackwispException, CancelledException {
        try {
            return packSource.readPackToml(MAX_TOML_BYTES, cancellation);
        } catch (IOException e) {
            throw new PackwispException("无法读取 pack.toml: " + e.getMessage(), e);
        }
    }

    private byte[] readPackFile(String path, String displayName) throws PackwispException, CancelledException {
        try {
            return packSource.readPackFile(path, MAX_TOML_BYTES, cancellation);
        } catch (IOException e) {
            throw new PackwispException("无法读取 " + displayName + ": " + e.getMessage(), e);
        }
    }

    private static final class PlannedFile {
        private String metaPath = "";
        private String name = "";
        private String dest = "";
        private HashSpec hash = new HashSpec(HashFormat.SHA256, "");
        private boolean optional;
        private boolean defaultEnabled;
        private String optionDescription = "";
        private boolean preserve;
        private String side = "both";
        private boolean wrongSide;
        private List<Resource> resources = Collections.emptyList();
        private String sourceError;
    }
}
