package com.vaultdupe.core.model;

import java.util.Locale;
import java.util.Set;

public enum FileCategory {
    IMAGE, VIDEO, DOCUMENT, ARCHIVE, AUDIO, OTHER;

    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg", "gif", "bmp", "tif", "tiff", "webp");
    private static final Set<String> VIDEOS = Set.of("mp4", "m4v", "mov", "avi", "mkv", "webm", "wmv", "mpeg", "mpg");
    private static final Set<String> DOCUMENTS = Set.of("pdf", "doc", "docx", "odt", "rtf", "txt", "md", "ppt", "pptx", "xls", "xlsx", "csv");
    private static final Set<String> ARCHIVES = Set.of("zip", "7z", "rar", "tar", "gz", "bz2", "xz");
    private static final Set<String> AUDIO_EXTENSIONS = Set.of("mp3", "wav", "flac", "aac", "ogg", "m4a", "wma");

    public static FileCategory fromPath(java.nio.file.Path path) {
        java.nio.file.Path name = path.getFileName();
        if (name == null) return OTHER;
        String file = name.toString().toLowerCase(Locale.ROOT);
        int dot = file.lastIndexOf('.');
        String extension = dot < 0 ? "" : file.substring(dot + 1);
        if (IMAGES.contains(extension)) return IMAGE;
        if (VIDEOS.contains(extension)) return VIDEO;
        if (DOCUMENTS.contains(extension)) return DOCUMENT;
        if (ARCHIVES.contains(extension)) return ARCHIVE;
        if (AUDIO_EXTENSIONS.contains(extension)) return AUDIO;
        return OTHER;
    }
}
