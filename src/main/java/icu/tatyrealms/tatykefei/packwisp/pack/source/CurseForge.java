package icu.tatyrealms.tatykefei.packwisp.pack.source;

import icu.tatyrealms.tatykefei.packwisp.download.HttpUrls;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 根据 CurseForge 文件 ID 推断 ForgeCDN 下载地址
 */
public final class CurseForge {
    private CurseForge() {
    }

    public static List<String> cdnUrls(long fileId, String filename) throws PackwispException {
        String name = PathUtil.fileName(filename);
        if (name.isEmpty()) {
            throw new PackwispException("无法从文件名生成 CurseForge 下载地址: " + filename);
        }
        String first = Long.toString(fileId / 1000L);
        String second = String.format(java.util.Locale.ROOT, "%03d", fileId % 1000L);
        String encoded = HttpUrls.encodeSegment(name);
        String path = first + "/" + second + "/" + encoded;

        Set<String> urls = new LinkedHashSet<String>();
        urls.add("https://mediafilez.forgecdn.net/files/" + path);
        urls.add("https://edge.forgecdn.net/files/" + path);
        urls.add("https://mediafiles.forgecdn.net/files/" + path);
        return new ArrayList<String>(urls);
    }
}
