package icu.tatyrealms.tatykefei.packwisp.update;

import icu.tatyrealms.tatykefei.packwisp.ui.UserInterface;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 并行下载进度汇总器。
 * 各下载任务只更新自己的字节数，由单个后台线程定时计算总速度并刷新 UI，
 * 避免多线程并发调用 ui.progress 导致显示相互覆盖。
 */
final class DownloadProgressTracker {
    private static final long REFRESH_INTERVAL_MS = 200L;
    private static final int SPEED_WINDOW = 5;

    private final AtomicLongArray downloaded;
    private final AtomicInteger completed;
    private final AtomicReference<String> activeFile = new AtomicReference<String>("");
    private final UserInterface ui;
    private final int total;
    private final int threads;
    private final long startedAt;

    private volatile boolean running = true;
    private final Thread refresher;

    DownloadProgressTracker(UserInterface ui, int total, int threads) {
        this.ui = ui;
        this.total = total;
        this.threads = threads;
        this.downloaded = new AtomicLongArray(total);
        this.completed = new AtomicInteger();
        this.startedAt = System.currentTimeMillis();
        this.refresher = new Thread(new Runnable() {
            @Override
            public void run() {
                refreshLoop();
            }
        }, "packwisp-progress");
        this.refresher.setDaemon(true);
        this.refresher.start();
    }

    /** 更新指定索引文件的实时下载字节 */
    void update(int index, long bytes, long expected, String name) {
        downloaded.set(index, bytes);
        String state;
        if (expected > 0) {
            state = Math.min(100L, bytes * 100L / expected) + "%";
        } else {
            state = IoUtil.humanBytes(bytes);
        }
        activeFile.set(name + " " + state);
    }

    /** 标记某个文件开始处理（尚无字节数据） */
    void markActive(String name) {
        activeFile.set(name);
    }

    /** 标记一个文件完成 */
    void incrementCompleted() {
        completed.incrementAndGet();
    }

    /** 停止汇总线程并输出最终平均速度 */
    void stop() {
        running = false;
        refresher.interrupt();
        long elapsed = Math.max(1L, System.currentTimeMillis() - startedAt);
        long average = totalBytes() * 1000L / elapsed;
        ui.stats(threads + " 线程 | 平均 " + IoUtil.humanBytes(average) + "/s | 完成");
        ui.progress(completed.get(), total, "完成");
    }

    private void refreshLoop() {
        long prevBytes = 0L;
        long prevTime = System.currentTimeMillis();
        long[] window = new long[SPEED_WINDOW];
        int windowIndex = 0;
        int windowCount = 0;
        while (running) {
            try {
                Thread.sleep(REFRESH_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            long now = System.currentTimeMillis();
            long current = totalBytes();
            long elapsed = Math.max(1L, now - prevTime);
            long instant = (current - prevBytes) * 1000L / elapsed;
            window[windowIndex] = instant;
            windowIndex = (windowIndex + 1) % SPEED_WINDOW;
            if (windowCount < SPEED_WINDOW) {
                windowCount++;
            }
            long sum = 0L;
            for (int i = 0; i < windowCount; i++) {
                sum += window[i];
            }
            prevBytes = current;
            prevTime = now;
            long speed = sum / windowCount;
            ui.stats(threads + " 线程 | " + (speed > 0 ? IoUtil.humanBytes(speed) + "/s" : "测速中"));
            String file = activeFile.get();
            ui.progress(completed.get(), total, file == null ? "" : file);
        }
    }

    private long totalBytes() {
        long sum = 0L;
        for (int i = 0; i < downloaded.length(); i++) {
            sum += downloaded.get(i);
        }
        return sum;
    }
}
