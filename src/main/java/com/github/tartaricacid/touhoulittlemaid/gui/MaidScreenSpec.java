package com.github.tartaricacid.touhoulittlemaid.gui;

import java.util.List;

/**
 * <b>一屏女仆 GUI 的渲染规格（零 MC 依赖）</b> —— 状态层与渲染后端之间的契约 DTO。
 *
 * <p>{@link MaidGuiSession#spec()} 只产出「这一屏该显示什么」，不碰任何
 * {@code net.minecraft} 类；任何后端（{@link MaidUiBackend#VANILLA_SCREEN} /
 * {@link MaidUiBackend#MODULAR_UI} / {@link MaidUiBackend#MCEF}）都消费同一份
 * spec 来绘制。这就是「写 UI 不用 openGui」之后仍能自由换渲染技术的关键：
 * 换肤页、下载页的布局语义与具体控件实现被彻底分开。
 *
 * <p>字段语义对齐 26.1 源码：
 * <ul>
 *   <li>{@code entries}：下载页对应 {@code ModelDownloadGui.showInfos}（每页 4 条），
 *       换肤页对应 {@code AbstractModelGui} 的 11 列 × 5 行模型网格</li>
 *   <li>{@code page/maxPage}：下载页 {@code currentPage}、换肤页 {@code getPageIndex}</li>
 *   <li>{@code buttons}：主 GUI 的「换肤 / 下载」按钮
 *       ({@code AbstractMaidContainerGui.addStateButton / addDownloadButton})</li>
 *   <li>{@code statusLine}：{@code InfoGetManager} 下载状态汇总</li>
 * </ul>
 */
public record MaidScreenSpec(
        int tab,
        String title,
        List<String> entries,
        int selectedIndex,
        int page,
        int maxPage,
        List<String> buttons,
        String statusLine,
        int maidId,
        String selectedModelId) {

    public MaidScreenSpec {
        entries = entries == null ? List.of() : List.copyOf(entries);
        buttons = buttons == null ? List.of() : List.copyOf(buttons);
        title = title == null ? "" : title;
        statusLine = statusLine == null ? "" : statusLine;
        selectedModelId = selectedModelId == null ? "" : selectedModelId;
        selectedIndex = Math.max(-1, selectedIndex);
        page = Math.max(0, page);
        maxPage = Math.max(0, maxPage);
    }

    public boolean isEmpty() { return entries.isEmpty(); }

    public int entryCount() { return entries.size(); }

    public String entryAt(int index) {
        return index >= 0 && index < entries.size() ? entries.get(index) : "";
    }

    public boolean hasPrevPage() { return page > 0; }

    public boolean hasNextPage() { return page < maxPage; }

    public String oneLine() {
        return MaidGuiTab.name(tab) + " | " + title + " | 条目=" + entryCount()
                + " | 页=" + page + "/" + maxPage + " | 选中=" + selectedIndex;
    }
}
