package icu.tatyrealms.tatykefei.packwisp.update;

import java.util.ArrayList;
import java.util.List;

public final class UpdateSummary {
    public String packName = "";
    public boolean upToDate;
    public boolean dryRun;
    public int downloadedFiles;
    public int deletedFiles;
    public int unchangedFiles;
    public int preservedFiles;
    public int skippedDeletes;
    public int plannedDownloads;
    public int plannedDeletes;
    public int optionalEnabled;
    public int optionalDisabled;
    public long downloadedBytes;
    public long durationMillis;
    public boolean rollbackAvailable;
    public boolean rolledBack;
    public int rolledBackFiles;
    public int rolledBackRemoved;
    public final List<String> errors = new ArrayList<String>();

    public boolean hasErrors() {
        return !errors.isEmpty();
    }

    public boolean hasChanges() {
        return downloadedFiles > 0 || deletedFiles > 0;
    }
}
