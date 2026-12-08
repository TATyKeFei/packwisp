package icu.tatyrealms.tatykefei.packwisp.ui;

import icu.tatyrealms.tatykefei.packwisp.update.OptionalMod;
import icu.tatyrealms.tatykefei.packwisp.update.UpdateSummary;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;

import java.util.List;
import java.util.Map;

/**
 * 图形界面与命令行界面的共同接口
 */
public interface UserInterface {
    void start();

    /** 在有任务需要显示时打开图形界面。 */
    default void show() {
    }

    void setPackName(String packName);

    void phase(String message, boolean indeterminate);

    void progress(long done, long total, String detail);

    /** 显示下载速度与线程数（独立区域，GUI 放在底部，命令行并入进度行） */
    void stats(String text);

    void log(String message);

    boolean supportsOptionalSelection();

    Map<String, Boolean> chooseOptionalMods(List<OptionalMod> mods, Map<String, Boolean> previous)
            throws CancelledException;

    boolean isCancelled();

    void success(UpdateSummary summary);

    void cancelled();

    void fail(UpdateSummary summary);

    void error(String message, Throwable error);

    /** 更新失败后用户可选的下一步动作 */
    enum FailureAction {
        RETRY,
        ROLLBACK,
        ABORT
    }

    /** 当前界面是否支持失败后询问重试/回滚 */
    boolean supportsFailureAction();

    /**
     * 更新失败时询问用户下一步, 返回选择结果
     */
    FailureAction onDownloadFailure(UpdateSummary summary) throws CancelledException;

    /** 已回滚到更新前的状态 */
    void rolledBack(UpdateSummary summary);
}
