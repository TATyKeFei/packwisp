package icu.tatyrealms.tatykefei.packwisp.update;

import icu.tatyrealms.tatykefei.packwisp.state.StateStore;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * 更新前备份将被覆盖或删除的文件, 支持回滚到最近一次备份
 */
public final class BackupManager {
    private static final String MANIFEST = "manifest.properties";
    private static final String PENDING = ".pending";
    private static final String FILES_DIR = "files";

    private final Path gameDir;
    private final Path backupRoot;

    public BackupManager(Path gameDir) {
        this.gameDir = gameDir.toAbsolutePath().normalize();
        this.backupRoot = this.gameDir.resolve(".packwisp").resolve("backup");
    }

    /**
     * 保存本次更新前的文件和状态。只有写完清单后才能修改游戏文件。
     */
    void begin(List<String> toModify, List<String> toDelete, String packName,
               boolean retain, int keep) throws PackwispException {
        Set<String> touched = new LinkedHashSet<String>(toModify);
        touched.addAll(toDelete);
        List<String> existing = new ArrayList<String>();
        Set<String> newDirectories = new LinkedHashSet<String>();
        Path dir = null;
        try {
            Files.createDirectories(backupRoot);
            dir = Files.createTempDirectory(backupRoot, ".preparing-");
            Path filesDir = dir.resolve(FILES_DIR);
            Files.createDirectories(filesDir);
            for (String relative : touched) {
                Path source = resolve(relative);
                if (Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
                    Path target = filesDir.resolve(relative);
                    Files.createDirectories(target.getParent());
                    copy(source, target);
                    existing.add(relative);
                }
                for (Path parent = source.getParent(); !parent.equals(gameDir)
                        && Files.notExists(parent, LinkOption.NOFOLLOW_LINKS); parent = parent.getParent()) {
                    newDirectories.add(gameDir.relativize(parent).toString());
                }
            }
            Path state = StateStore.stateFile(gameDir);
            boolean hasState = Files.exists(state, LinkOption.NOFOLLOW_LINKS);
            if (hasState) {
                if (!Files.isRegularFile(state)) {
                    throw new IOException("状态路径不是普通文件: " + state);
                }
                Files.copy(state, dir.resolve(StateStore.STATE_FILE), StandardCopyOption.COPY_ATTRIBUTES);
            }
            Properties manifest = new Properties();
            manifest.setProperty("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
            manifest.setProperty("pack", packName == null ? "" : packName);
            manifest.setProperty("state-present", Boolean.toString(hasState));
            manifest.setProperty("retain", Boolean.toString(retain));
            manifest.setProperty("keep", Integer.toString(keep));
            putList(manifest, "count", "file.", existing);
            putList(manifest, "targets", "target.", toModify);
            List<String> directories = new ArrayList<String>(newDirectories);
            Collections.sort(directories, Comparator.comparingInt(String::length).reversed());
            putList(manifest, "directories", "directory.", directories);
            try (OutputStream out = Files.newOutputStream(dir.resolve(MANIFEST))) {
                manifest.store(out, "Packwisp backup");
            }
            IoUtil.replace(dir, backupRoot.resolve(PENDING));
        } catch (IOException e) {
            throw new PackwispException("备份失败: " + e.getMessage(), e);
        } finally {
            if (dir != null) {
                deleteTree(dir);
            }
        }
    }

    void commit() throws PackwispException {
        Path dir = backupRoot.resolve(PENDING);
        Properties manifest = loadManifest(dir);
        boolean retain = Boolean.parseBoolean(manifest.getProperty("retain"));
        int keep = Integer.parseInt(manifest.getProperty("keep"));
        try {
            if (retain) {
                IoUtil.replace(dir, nextBackupDir());
            } else {
                Files.delete(dir.resolve(MANIFEST));
            }
        } catch (IOException e) {
            throw new PackwispException("无法完成更新备份: " + e.getMessage(), e);
        }
        if (retain) {
            prune(keep);
        } else {
            deleteTree(dir);
        }
    }

    boolean hasPendingUpdate() {
        return Files.isRegularFile(backupRoot.resolve(PENDING).resolve(MANIFEST));
    }

    void recoverPending() throws PackwispException {
        if (hasPendingUpdate()) {
            restorePending();
        } else {
            deleteTree(backupRoot.resolve(PENDING));
        }
        if (Files.isDirectory(backupRoot)) {
            try (DirectoryStream<Path> preparing = Files.newDirectoryStream(backupRoot, ".preparing-*")) {
                for (Path directory : preparing) {
                    deleteTree(directory);
                }
            } catch (IOException e) {
                Log.warn("无法清理未完成的备份: " + e.getMessage());
            }
        }
    }

    /**
     * 只保留最近 keep 份备份, keep 小于 1 时按 1 处理
     */
    private void prune(int keep) {
        List<Path> backups = listNewestFirst();
        int limit = Math.max(1, keep);
        for (int i = limit; i < backups.size(); i++) {
            deleteTree(backups.get(i));
        }
    }

    /**
     * 回滚到最近一次备份。没有备份时返回 null。
     */
    public RollbackResult rollback() throws PackwispException {
        if (hasPendingUpdate()) {
            return restorePending();
        }
        List<Path> backups = listNewestFirst();
        if (backups.isEmpty()) {
            return null;
        }
        return restore(backups.get(0));
    }

    private RollbackResult restore(Path backup, Properties manifest) throws IOException, PackwispException {
        List<String> files = readFileList(manifest, "count", "file.");
        List<String> targets = readFileList(manifest, "targets", "target.");
        List<String> directories = readFileList(manifest, "directories", "directory.");
        Set<String> backed = new HashSet<String>(files);
        Path filesDir = backup.resolve(FILES_DIR);
        for (String relative : files) {
            Path source = PathUtil.resolvePackPath(filesDir, relative);
            if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(source)) {
                throw new IOException("备份缺少文件: " + relative);
            }
            resolve(relative);
        }
        Path state = backup.resolve(StateStore.STATE_FILE);
        boolean hasState = Boolean.parseBoolean(manifest.getProperty("state-present",
                Boolean.toString(Files.isRegularFile(state))));
        if (hasState && !Files.isRegularFile(state)) {
            throw new IOException("备份缺少状态文件");
        }
        for (String relative : targets) {
            if (!backed.contains(relative) && Files.isDirectory(resolve(relative), LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("无法移除新增文件，当前路径是目录: " + relative);
            }
        }
        for (String relative : directories) {
            resolve(relative);
        }

        int removed = 0;
        for (String relative : targets) {
            if (!backed.contains(relative) && Files.deleteIfExists(resolve(relative))) {
                removed++;
            }
        }
        for (String relative : files) {
            IoUtil.copyReplacing(PathUtil.resolvePackPath(filesDir, relative), resolve(relative));
        }
        for (String relative : directories) {
            Path directory = resolve(relative);
            if (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.deleteIfExists(directory);
                } catch (DirectoryNotEmptyException ignored) {
                }
            }
        }
        Path stateTarget = StateStore.stateFile(gameDir);
        if (hasState) {
            IoUtil.copyReplacing(state, stateTarget);
        } else {
            Files.deleteIfExists(stateTarget);
        }
        return new RollbackResult(backup, manifest.getProperty("time", ""),
                manifest.getProperty("pack", ""), files, removed);
    }

    private RollbackResult restore(Path backup) throws PackwispException {
        try {
            return restore(backup, loadManifest(backup));
        } catch (IOException e) {
            throw new PackwispException("回滚失败: " + e.getMessage(), e);
        }
    }

    private RollbackResult restorePending() throws PackwispException {
        Path dir = backupRoot.resolve(PENDING);
        RollbackResult result = restore(dir);
        try {
            Files.delete(dir.resolve(MANIFEST));
        } catch (IOException e) {
            throw new PackwispException("无法清理更新快照: " + e.getMessage(), e);
        }
        deleteTree(dir);
        return result;
    }

    private static void putList(Properties manifest, String count, String prefix, List<String> files) {
        manifest.setProperty(count, Integer.toString(files.size()));
        for (int i = 0; i < files.size(); i++) {
            manifest.setProperty(prefix + i, files.get(i));
        }
    }

    private static void copy(Path source, Path target) throws IOException {
        Files.copy(source, target, LinkOption.NOFOLLOW_LINKS,
                StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING);
    }

    private Path nextBackupDir() {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        List<Path> backups = listNewestFirst();
        if (!backups.isEmpty()) {
            String latest = backups.get(0).getFileName().toString();
            if (latest.equals(stamp)) {
                return backupRoot.resolve(stamp + "-1");
            }
            if (latest.startsWith(stamp + "-")) {
                int suffix = Integer.parseInt(latest.substring(stamp.length() + 1));
                return backupRoot.resolve(stamp + "-" + (suffix + 1));
            }
        }
        return backupRoot.resolve(stamp);
    }

    private List<Path> listNewestFirst() {
        List<Path> result = new ArrayList<Path>();
        if (!Files.isDirectory(backupRoot)) {
            return result;
        }
        try {
            DirectoryStream<Path> stream = Files.newDirectoryStream(backupRoot);
            try {
                for (Path entry : stream) {
                    if (entry.getFileName().toString().matches("[0-9]{8}-[0-9]{6}(-[0-9]{1,9})?")
                            && Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)
                            && Files.isRegularFile(entry.resolve(MANIFEST))) {
                        result.add(entry);
                    }
                }
            } finally {
                stream.close();
            }
        } catch (IOException e) {
            return result;
        }
        Collections.sort(result, Comparator.comparing(BackupManager::backupOrder).reversed());
        return result;
    }

    private static String backupOrder(Path path) {
        String name = path.getFileName().toString();
        int timestampLength = 15;
        if (name.length() == timestampLength) {
            return name;
        }
        String suffix = name.substring(timestampLength + 1);
        return name.substring(0, timestampLength) + '-' + ("000000000" + suffix).substring(suffix.length());
    }

    private Properties loadManifest(Path dir) throws PackwispException {
        Properties manifest = new Properties();
        Path file = dir.resolve(MANIFEST);
        try (InputStream input = Files.newInputStream(file)) {
            manifest.load(input);
        } catch (IOException | IllegalArgumentException e) {
            throw new PackwispException("无法读取备份清单 " + file + ": " + e.getMessage(), e);
        }
        return manifest;
    }

    private static List<String> readFileList(Properties manifest, String countKey, String prefix)
            throws PackwispException {
        List<String> files = new ArrayList<String>();
        int count;
        try {
            count = Integer.parseInt(manifest.getProperty(countKey, "count".equals(countKey) ? "" : "0"));
            if (count < 0 || count > manifest.size()) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            throw new PackwispException("备份清单条目数量无效: " + countKey, e);
        }
        for (int i = 0; i < count; i++) {
            String path = manifest.getProperty(prefix + i);
            if (path == null || path.isEmpty()) {
                throw new PackwispException("备份清单缺少条目: " + prefix + i);
            }
            files.add(path);
        }
        return files;
    }

    private Path resolve(String relative) throws PackwispException {
        return PathUtil.resolveGamePath(gameDir, relative);
    }

    static void deleteTree(Path root) {
        try {
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(root);
                return;
            }
            DirectoryStream<Path> stream = Files.newDirectoryStream(root);
            try {
                for (Path child : stream) {
                    deleteTree(child);
                }
            } finally {
                stream.close();
            }
            Files.deleteIfExists(root);
        } catch (IOException ignored) {
            Log.warn("无法清理 " + root + ": " + ignored.getMessage());
        }
    }

    /**
     * 回滚结果
     */
    public static final class RollbackResult {
        private final Path backupDir;
        private final String time;
        private final String packName;
        private final List<String> files;
        private final int removed;

        RollbackResult(Path backupDir, String time, String packName, List<String> files, int removed) {
            this.backupDir = backupDir;
            this.time = time;
            this.packName = packName;
            this.files = Collections.unmodifiableList(files);
            this.removed = removed;
        }

        public Path backupDir() {
            return backupDir;
        }

        public String time() {
            return time;
        }

        public String packName() {
            return packName;
        }

        public List<String> files() {
            return files;
        }

        public int restored() {
            return files.size();
        }

        public int removed() {
            return removed;
        }
    }
}
