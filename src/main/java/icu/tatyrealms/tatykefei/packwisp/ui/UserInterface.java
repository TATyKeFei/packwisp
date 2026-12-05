package icu.tatyrealms.tatykefei.packwisp.ui;

import icu.tatyrealms.tatykefei.packwisp.core.OptionalMod;
import icu.tatyrealms.tatykefei.packwisp.core.UpdateSummary;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;

import java.util.List;
import java.util.Map;

/**
 * 图形界面与命令行界面的共同接口
 */
public interface UserInterface {
    void start();

    void setPackName(String packName);

    void phase(String message, boolean indeterminate);

    void progress(long done, long total, String detail);

    void log(String message);

    boolean supportsOptionalSelection();

    Map<String, Boolean> chooseOptionalMods(List<OptionalMod> mods, Map<String, Boolean> previous)
            throws CancelledException;

    boolean isCancelled();

    void success(UpdateSummary summary);

    void cancelled();

    void fail(UpdateSummary summary);

    void error(String message, Throwable error);
}
