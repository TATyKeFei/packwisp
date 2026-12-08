package icu.tatyrealms.tatykefei.packwisp.download;

import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LocalResource extends Resource {
    private final Path path;

    public LocalResource(Path path) {
        this.path = path;
    }

    public Path path() {
        return path;
    }

    @Override
    public InputStream open(HttpConfig config, Cancellation cancellation)
            throws IOException, CancelledException {
        if (cancellation != null) {
            cancellation.check();
        }
        return Files.newInputStream(path);
    }

    @Override
    public String describe() {
        return path.toString();
    }

    @Override
    public long length() {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return -1;
        }
    }

    @Override
    public boolean isRemote() {
        return false;
    }

    @Override
    public boolean isLocalFile() {
        return true;
    }
}
