package icu.tatyrealms.tatykefei.packwisp.update;

import icu.tatyrealms.tatykefei.packwisp.download.Downloader;
import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpResource;
import icu.tatyrealms.tatykefei.packwisp.download.Resource;
import icu.tatyrealms.tatykefei.packwisp.pack.IndexEntry;
import icu.tatyrealms.tatykefei.packwisp.pack.IndexMeta;
import icu.tatyrealms.tatykefei.packwisp.pack.ModMeta;
import icu.tatyrealms.tatykefei.packwisp.pack.PackMeta;
import icu.tatyrealms.tatykefei.packwisp.pack.source.CurseForge;
import icu.tatyrealms.tatykefei.packwisp.pack.source.PackSource;
import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlParseException;
import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlParser;
import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlTable;
import icu.tatyrealms.tatykefei.packwisp.state.InstalledFile;
import icu.tatyrealms.tatykefei.packwisp.state.State;
import icu.tatyrealms.tatykefei.packwisp.state.StateStore;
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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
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
    private final BackupManager backups;
    private final MetadataCache metadataCache;
    private final Path stagingDir;
    private final Cancellation cancellation = new Cancellation() {
        @Override
        public void check() throws CancelledException {
            if (Thread.currentThread().isInterrupted() || ui.isCancelled()) {
                throw new CancelledException();
            }
        }
    };

    public Updater(PackSource packSource, Path gameDir, UpdateConfig config,
                   UserInterface ui, HttpConfig httpConfig) {
        this.packSource = packSource;
        this.gameDir = gameDir.toAbsolutePath().normalize();
        this.config = config;
        this.ui = ui;
        this.httpConfig = httpConfig;
        this.backups = new BackupManager(this.gameDir);
        this.metadataCache = new MetadataCache(this.gameDir, packSource, MAX_TOML_BYTES);
        this.stagingDir = StateStore.stateFile(this.gameDir).resolveSibling("staging");
    }

    public UpdateSummary run() throws PackwispException, CancelledException {
        if (config.dryRun) {
            ui.show();
            UpdateSummary summary = runOnce();
            ui.success(summary);
            return summary;
        }
        try (GameDirectoryLock lock = GameDirectoryLock.acquire(gameDir)) {
            Log.init(gameDir, config.verbose);
            if (backups.hasPendingUpdate()) {
                ui.show();
                ui.phase("正在恢复中断的更新", true);
            }
            backups.recoverPending();
            UpdateSummary summary = runOnce();
            while (summary.hasErrors() && ui.supportsFailureAction()) {
                UserInterface.FailureAction action = ui.onDownloadFailure(summary);
                if (action == UserInterface.FailureAction.RETRY) {
                    ui.log("正在重试...");
                    backups.recoverPending();
                    summary = runOnce();
                } else {
                    if (action == UserInterface.FailureAction.ROLLBACK && summary.rollbackAvailable) {
                        performRollback(summary);
                    }
                    break;
                }
            }
            if (summary.rolledBack) {
                ui.rolledBack(summary);
            } else if (summary.hasErrors()) {
                ui.fail(summary);
            } else {
                ui.success(summary);
            }
            return summary;
        }
    }

    private UpdateSummary runOnce() throws PackwispException, CancelledException {
        long startedAt = System.currentTimeMillis();
        UpdateSummary summary = new UpdateSummary();
        Log.info("开始更新: " + packSource.sourceKey() + " -> " + gameDir);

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
        newState.options.clear();
        newState.options.putAll(selections);

        List<PlannedFile> downloads = new ArrayList<PlannedFile>();
        ui.phase("正在检查本地文件", false);
        int checked = 0;
        for (PlannedFile file : desired.values()) {
            cancellation.check();
            ui.progress(checked, desired.size(), file.name);
            checked++;
            Path destination = PathUtil.resolveGamePath(gameDir, file.dest);
            InstalledFile oldFile = oldState.files.get(file.dest);
            if (file.preserve && Files.exists(destination)) {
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

            if (Files.isRegularFile(destination)) {
                try {
                    BasicFileAttributes attributes = Files.readAttributes(destination, BasicFileAttributes.class);
                    String modified = attributes.lastModifiedTime().toString();
                    boolean matchesState = stateMatches(oldFile, file.hash);
                    if (matchesState && attributes.size() == oldFile.size && modified.equals(oldFile.modifiedTime)) {
                        newState.files.put(file.dest, installedFile(file, oldFile.hash, attributes));
                        summary.unchangedFiles++;
                        continue;
                    }
                    if (!file.hash.isEmpty()) {
                        ui.progress(checked, desired.size(), "校验 " + file.name);
                        String actual = HashUtil.computeFile(destination, file.hash.format(), cancellation);
                        if (file.hash.matches(actual)) {
                            newState.files.put(file.dest, installedFile(file, actual, attributes));
                            summary.unchangedFiles++;
                            continue;
                        }
                    }
                } catch (IOException e) {
                    throw new PackwispException("无法读取本地文件 " + file.dest + ": " + e.getMessage(), e);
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
            return summary;
        }

        if (!downloads.isEmpty() || !toDelete.isEmpty()) {
            ui.show();
        }
        runDownloads(downloads, summary);
        if (!summary.hasErrors()) {
            newState.format = State.FORMAT;
            newState.packSource = packSource.sourceKey();
            newState.packName = summary.packName;
            newState.packTomlHash = packTomlHash;
            newState.indexHash = indexFingerprint;
            newState.complete = true;
            newState.side = config.side;
            applyUpdate(downloads, toDelete, oldState, newState, summary);
        }

        summary.upToDate = summary.plannedDownloads == 0 && summary.plannedDeletes == 0
                && summary.errors.isEmpty();
        summary.durationMillis = System.currentTimeMillis() - startedAt;
        Log.info("更新结束: 下载 " + summary.downloadedFiles + ", 删除 " + summary.deletedFiles
                + ", 未变化 " + summary.unchangedFiles + ", 错误 " + summary.errors.size());
        return summary;
    }

    /**
     * 回滚到更新前的备份, 并记录到 summary
     */
    private void performRollback(UpdateSummary summary) throws CancelledException {
        cancellation.check();
        ui.phase("正在回滚", false);
        try {
            BackupManager.RollbackResult result = backups.rollback();
            if (result == null) {
                Log.warn("没有可回滚的备份");
                ui.log("没有可回滚的备份, 无法还原");
                return;
            }
            summary.rolledBack = true;
            summary.rolledBackFiles = result.restored();
            summary.rolledBackRemoved = result.removed();
            Log.info("已回滚到 " + result.time() + " 的备份, 恢复 " + result.restored()
                    + " 个文件, 清理 " + result.removed() + " 个新增文件");
            ui.log("已回滚到 " + result.time() + " 的备份, 恢复 " + result.restored() + " 个文件"
                    + (result.removed() > 0 ? ", 清理 " + result.removed() + " 个新增文件" : ""));
        } catch (PackwispException e) {
            Log.error("回滚失败", e);
            summary.errors.add("回滚失败: " + e.getMessage());
            ui.log("回滚失败: " + e.getMessage());
        }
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
                byte[] metaBytes;
                try {
                    metaBytes = metadataCache.read(entryPath, new HashSpec(entry.hashFormat, entry.hash),
                            cancellation, config.dryRun);
                } catch (IOException e) {
                    throw new PackwispException("无法读取 " + entryPath + ": " + e.getMessage(), e);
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
                ui.show();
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
        Set<Path> targets = new HashSet<Path>();
        for (PlannedFile file : planned) {
            if (file.wrongSide) {
                continue;
            }
            if (file.optional && !Boolean.TRUE.equals(selections.get(file.metaPath))) {
                continue;
            }
            if (!targets.add(PathUtil.resolveGamePath(gameDir, file.dest))) {
                throw new PackwispException("多个整合包条目写入同一路径: " + file.dest);
            }
            desired.put(file.dest, file);
        }
        for (Path target : targets) {
            for (Path parent = target.getParent(); !parent.equals(gameDir); parent = parent.getParent()) {
                if (targets.contains(parent)) {
                    throw new PackwispException("同一路径不能同时作为文件和目录: " + parent);
                }
            }
        }
        return desired;
    }

    private List<String> planDeletions(State oldState, Map<String, PlannedFile> desired,
                                       State newState, UpdateSummary summary) {
        List<String> toDelete = new ArrayList<String>();
        Set<Path> desiredPaths = new HashSet<Path>();
        for (String path : desired.keySet()) {
            desiredPaths.add(gameDir.resolve(path));
        }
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
            if (desiredPaths.contains(target)) {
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

    private void runDownloads(List<PlannedFile> downloads, UpdateSummary summary)
            throws CancelledException, PackwispException {
        if (downloads.isEmpty()) {
            return;
        }
        int total = downloads.size();
        int threads = Math.max(1, Math.min(config.threads, total));
        ui.phase("正在下载文件", false);
        DownloadProgressTracker tracker = new DownloadProgressTracker(ui, total, threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads, new DownloadThreadFactory("packwisp-dl"));
        CompletionService<DownloadOutcome> finished = new ExecutorCompletionService<DownloadOutcome>(pool);
        try {
            for (int index = 0; index < total; index++) {
                PlannedFile file = downloads.get(index);
                final int fileIndex = index;
                file.stage = stagePath(file);
                finished.submit(() -> downloadOne(file, fileIndex, total, tracker));
            }
            for (int index = 0; index < total; index++) {
                DownloadOutcome outcome;
                try {
                    Future<DownloadOutcome> result = finished.poll(200, TimeUnit.MILLISECONDS);
                    while (result == null) {
                        cancellation.check();
                        result = finished.poll(200, TimeUnit.MILLISECONDS);
                    }
                    outcome = result.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new CancelledException();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof CancelledException) {
                        throw (CancelledException) cause;
                    }
                    if (cause instanceof RuntimeException) {
                        throw (RuntimeException) cause;
                    }
                    throw new PackwispException("下载线程异常: " + cause, cause);
                }
                if (outcome.error != null) {
                    String error = outcome.file.name + ": " + outcome.error;
                    summary.errors.add(error);
                    Log.error("下载失败 " + error, null);
                    ui.log("失败: " + error);
                }
                tracker.incrementCompleted();
            }
        } finally {
            try {
                stopDownloads(pool);
            } finally {
                tracker.stop();
            }
        }
    }

    private static void stopDownloads(ExecutorService pool) {
        pool.shutdownNow();
        boolean interrupted = false;
        try {
            while (!pool.isTerminated()) {
                try {
                    pool.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private Path stagePath(PlannedFile file) {
        String key = packSource.sourceKey() + '\0' + file.dest + '\0' + file.hash;
        return stagingDir.resolve(HashUtil.sha256(key.getBytes(StandardCharsets.UTF_8)));
    }

    private DownloadOutcome downloadOne(PlannedFile file, int index, int total,
                                        DownloadProgressTracker tracker) throws CancelledException {
        cancellation.check();
        String label = "(" + (index + 1) + "/" + total + ") " + file.name;
        try {
            if (!file.hash.isEmpty() && Files.isRegularFile(file.stage)) {
                String actual = HashUtil.computeFile(file.stage, file.hash.format(), cancellation);
                if (file.hash.matches(actual)) {
                    file.stagedHash = actual;
                    tracker.markActive(label + " 已校验");
                    return new DownloadOutcome(file, null);
                }
            }
            if (file.sourceError != null) {
                return new DownloadOutcome(file, file.sourceError);
            }
            Downloader.Listener listener = new Downloader.Listener() {
                @Override
                public void onProgress(long downloaded, long expected) {
                    tracker.update(index, downloaded, expected, label);
                }

                @Override
                public void onLog(String message) {
                    ui.log(message);
                }
            };
            Downloader.Result result = new Downloader(httpConfig, cancellation, listener)
                    .download(file.stage, file.resources, file.hash, file.name);
            file.stagedHash = result.hash();
            Log.info("文件已校验 " + file.dest + " (" + IoUtil.humanBytes(result.bytes()) + ")");
            return new DownloadOutcome(file, null);
        } catch (IOException | PackwispException e) {
            return new DownloadOutcome(file, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static final class DownloadOutcome {
        private final PlannedFile file;
        private final String error;

        private DownloadOutcome(PlannedFile file, String error) {
            this.file = file;
            this.error = error;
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

    private void applyUpdate(List<PlannedFile> downloads, List<String> toDelete, State oldState,
                             State newState, UpdateSummary summary) throws CancelledException {
        cancellation.check();
        if (downloads.isEmpty() && toDelete.isEmpty()) {
            try {
                if (!StateStore.sameContents(oldState, newState)) {
                    newState.updatedAt = System.currentTimeMillis();
                    StateStore.save(gameDir, newState);
                }
                BackupManager.deleteTree(stagingDir);
            } catch (PackwispException e) {
                recordUpdateError(summary, e);
            }
            return;
        }

        try {
            List<String> toModify = new ArrayList<String>();
            for (PlannedFile file : downloads) {
                validateTarget(PathUtil.resolveGamePath(gameDir, file.dest));
                toModify.add(file.dest);
            }
            for (String path : toDelete) {
                validateTarget(PathUtil.resolveGamePath(gameDir, path));
            }
            ui.phase("正在备份旧文件", true);
            backups.begin(toModify, toDelete, summary.packName, !config.noBackup, config.keepBackups);
            cancellation.check();

            // 提交开始后完成整批写入，或用同一份快照恢复。
            ui.phase("正在应用更新", false);
            int total = downloads.size() + toDelete.size();
            int done = 0;
            int deleted = 0;
            long bytes = 0;
            for (PlannedFile file : downloads) {
                ui.progress(done++, total, file.name);
                Path target = PathUtil.resolveGamePath(gameDir, file.dest);
                Files.createDirectories(target.getParent());
                IoUtil.replace(file.stage, target);
                BasicFileAttributes attributes = Files.readAttributes(target, BasicFileAttributes.class);
                newState.files.put(file.dest, installedFile(file, file.stagedHash, attributes));
                bytes += attributes.size();
            }
            for (String path : toDelete) {
                ui.progress(done++, total, path);
                if (Files.deleteIfExists(PathUtil.resolveGamePath(gameDir, path))) {
                    deleted++;
                    Log.info("删除 " + path);
                }
                newState.files.remove(path);
            }
            newState.updatedAt = System.currentTimeMillis();
            StateStore.save(gameDir, newState);
            backups.commit();
            summary.downloadedFiles = downloads.size();
            summary.downloadedBytes = bytes;
            summary.deletedFiles = deleted;
            ui.progress(total, total, "完成");
            BackupManager.deleteTree(stagingDir);
        } catch (IOException | PackwispException e) {
            recordUpdateError(summary, e);
            recoverUpdate(summary);
        } catch (CancelledException | RuntimeException e) {
            recoverUpdate(summary);
            throw e;
        }
    }

    private void validateTarget(Path target) throws IOException {
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(target)) {
            throw new IOException("目标不是普通文件: " + target);
        }
        for (Path parent = target.getParent(); !parent.equals(gameDir); parent = parent.getParent()) {
            if (Files.exists(parent, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(parent)) {
                throw new IOException("目标的父路径不是目录: " + parent);
            }
        }
    }

    private void recoverUpdate(UpdateSummary summary) {
        try {
            backups.recoverPending();
        } catch (PackwispException e) {
            recordUpdateError(summary, e);
            summary.rollbackAvailable = backups.hasPendingUpdate();
        }
    }

    private void recordUpdateError(UpdateSummary summary, Exception error) {
        ui.show();
        summary.errors.add(error.getMessage() == null ? error.toString() : error.getMessage());
        Log.error("应用更新失败", error);
    }

    private static InstalledFile installedFile(PlannedFile file, String hash, BasicFileAttributes attributes) {
        InstalledFile entry = new InstalledFile();
        entry.hashFormat = file.hash.format().id();
        entry.hash = hash;
        entry.metaPath = file.metaPath;
        entry.optional = file.optional;
        entry.preserve = file.preserve;
        entry.size = attributes.size();
        entry.modifiedTime = attributes.lastModifiedTime().toString();
        return entry;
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
        private Path stage;
        private String stagedHash;
    }
}
