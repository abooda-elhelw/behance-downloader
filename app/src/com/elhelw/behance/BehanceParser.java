package com.elhelw.behance;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pulls a project's image ids out of a Behance page and rebuilds the best-quality links. */
public final class BehanceParser {

    private static final Pattern MODULE_IMAGE = Pattern.compile(
            "(?:mir-s3-cdn-cf\\.)?behance\\.net/project_modules/[a-z0-9_]+/"
                    + "([0-9a-f]{6,}\\d{6,}\\.[0-9a-f]{4,}\\.(?:jpe?g|png|gif|webp))",
            Pattern.CASE_INSENSITIVE);

    private static final String CDN = "https://mir-s3-cdn-cf.behance.net/project_modules/";
    private static final String[] VARIANTS = {"source", "fs", "1400", "disp"};

    private BehanceParser() {
    }

    /** Unique image ids, in the order they appear on the page. */
    public static List<String> imageIds(String page) {
        LinkedHashSet<String> ids = new LinkedHashSet<String>();
        if (page == null) {
            return new ArrayList<String>(ids);
        }
        Matcher matcher = MODULE_IMAGE.matcher(page);
        while (matcher.find()) {
            ids.add(matcher.group(1).toLowerCase());
        }
        return new ArrayList<String>(ids);
    }

    /** Folder name for a project, taken from the link's slug. */
    public static String folderName(String url) {
        String text = url == null ? "" : url;
        int query = text.indexOf('?');
        if (query >= 0) {
            text = text.substring(0, query);
        }
        text = text.replaceAll("/+$", "");
        int slash = text.lastIndexOf('/');
        String last = slash >= 0 ? text.substring(slash + 1) : text;
        last = last.replaceAll("[^A-Za-z0-9._-]", "-");
        if (last.length() == 0 || last.matches("[0-9]+")) {
            last = "project";
        }
        if (last.length() > 60) {
            last = last.substring(0, 60);
        }
        return last;
    }

    /** True when the link points at a Behance project. */
    public static boolean isProjectUrl(String url) {
        return url != null && url.contains("behance.net/") && url.contains("/gallery/");
    }

    /** Candidate CDN links for one image id, best quality first. */
    public static List<String> candidates(String id) {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < VARIANTS.length; i++) {
            out.add(CDN + VARIANTS[i] + "/" + id);
        }
        if (!id.endsWith(".jpg")) {
            String asJpg = id.replaceAll("\\.[a-z]+$", ".jpg");
            for (int i = 0; i < VARIANTS.length; i++) {
                out.add(CDN + VARIANTS[i] + "/" + asJpg);
            }
        }
        return out;
    }
}
