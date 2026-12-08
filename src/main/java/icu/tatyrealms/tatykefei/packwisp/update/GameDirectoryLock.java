package icu.tatyrealms.tatykefei.packwisp.update;

import icu.tatyrealms.tatykefei.packwisp.state.StateStore;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** 防止多个进程同时更新或回滚同一个游戏目录。 */
public final class GameDirectoryLock implements AutoCloseable {
    private final FileChannel channel;

    private GameDirectoryLock(FileChannel channel) {
        this.channel = channel;
    }

    public static GameDirectoryLock acquire(Path gameDir) throws PackwispException {
        Path lock = StateStore.stateFile(gameDir).resolveSibling("update.lock");
        try {
            Files.createDirectories(lock.getParent());
            FileChannel channel = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            boolean acquired = false;
            try {
                acquired = channel.tryLock() != null;
                if (acquired) {
                    return new GameDirectoryLock(channel);
                }
            } finally {
                if (!acquired) {
                    channel.close();
                }
            }
        } catch (OverlappingFileLockException ignored) {
        } catch (IOException e) {
            throw new PackwispException("无法锁定游戏目录 " + gameDir + ": " + e.getMessage(), e);
        }
        throw new PackwispException("游戏目录正在更新或回滚: " + gameDir);
    }

    @Override
    public void close() {
        try {
            channel.close();
        } catch (IOException e) {
            Log.warn("释放更新锁失败: " + e.getMessage());
        }
    }
}
