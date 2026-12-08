package icu.tatyrealms.tatykefei.packwisp.cli;

import icu.tatyrealms.tatykefei.packwisp.pack.source.PackSource;

import java.nio.file.Path;

/**
 * 解析后的运行环境
 */
public final class RunContext {
    public final PackSource packSource;
    public final Path gameDir;

    public RunContext(PackSource packSource, Path gameDir) {
        this.packSource = packSource;
        this.gameDir = gameDir;
    }
}
