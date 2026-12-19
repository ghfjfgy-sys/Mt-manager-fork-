package com.example;

interface IShizukuShellService {
    void destroy() = 16777114;

    int getUid() = 1;

    String exec(String command) = 2;

    String listDir(String path, boolean showHidden) = 3;

    long getFileSize(String path) = 4;

    byte[] readFileChunk(String path, long offset, int length) = 5;

    String writeFileChunk(String path, in byte[] data, boolean append) = 6;

    String chmodPath(String path, String octalMode, boolean recursive) = 7;

    String deletePath(String path) = 8;

    String copyPath(String src, String dst) = 9;

    String movePath(String src, String dst) = 10;

    String mkdirPath(String path) = 11;

    String touchPath(String path) = 12;

    boolean exists(String path) = 13;

    boolean isDirectory(String path) = 14;
}
