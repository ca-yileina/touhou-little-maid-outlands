package com.github.tartaricacid.touhoulittlemaid.skin;

/**
 * <b>下载状态机</b> —— 逐字对齐 26.1
 * {@code client/download/pojo/DownloadStatus}（4 态 + {@code canDownload}）。
 *
 * <p>状态判定在 {@link SkinPackCatalog} 里按本地 ZIP 的 CRC32 完成，
 * 对应上游 {@code ModelDownloadGui.checkDownloadInfo()}：
 * CRC32 命中 {@code checksum} → DOWNLOADED，命中 {@code oldVersion} → NEED_UPDATE。
 */
public enum SkinPackStatus {
    /** 未下载。 */
    NOT_DOWNLOAD,
    /** 已下载且校验通过。 */
    DOWNLOADED,
    /** 下载中。 */
    DOWNLOADING,
    /** 有旧版本，需要更新。 */
    NEED_UPDATE;

    /** 对齐上游 {@code DownloadStatus.canDownload}。 */
    public static boolean canDownload(SkinPackStatus status) {
        return status == NOT_DOWNLOAD || status == NEED_UPDATE;
    }
}
