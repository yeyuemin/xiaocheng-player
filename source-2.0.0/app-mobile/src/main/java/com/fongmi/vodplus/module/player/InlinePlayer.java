package com.fongmi.vodplus.module.player;

import java.util.function.Consumer;

/**
 * 页内播放契约：模块详情页在当前页内嵌宿主播放器起播，不跳播放器页。
 *
 * <p>宿主实现为
 * {@code com.github.tvbox.osc.mobile.plugins.vpm.VpmInlinePlayerView}（一个 View），
 * 模块以类名反射实例化一次后强转本接口调用。接口与实现同属宿主共享类加载
 * 范围（com.fongmi.vodplus.module.* 与 ...mobile.plugins.vpm.* 均由
 * ModuleClassLoader 走父加载器），模块包内自带的同名接口副本不会被加载，
 * 保证类型身份一致。
 *
 * <p>方法签名与已发布模块（如演员库 1.1.7）编译期链接的描述符逐一对齐，
 * 不可改名或改参数；新增能力只能加新方法并给默认实现。
 */
public interface InlinePlayer {

    /**
     * 设置线路并从指定线路起播。
     *
     * @param linesJson JSON 数组字符串，每条为
     *                  {@code {"label":"来源名","url":"播放地址","headers":{"Referer":"…","User-Agent":"…"}}}
     * @param index     起播线路下标（越界时宿主钳制到有效范围）
     * @param title     作品标题（播放器元数据/全屏标题用，可为空）
     */
    void setLines(String linesJson, int index, String title);

    /** 切到指定线路播放（手动换线）。 */
    void playLine(int index);

    /** 播放/暂停切换。 */
    void togglePlay();

    /** 停播（保留线路，可再起播）。 */
    void stopPlayback();

    /** 释放播放器资源（页面销毁时调用，之后实例不再复用）。 */
    void releasePlayer();

    /** 当前是否全屏。 */
    boolean isFullscreen();

    /**
     * 若处于全屏则退出全屏。
     *
     * @return true 表示已处理（调用方不要再执行返回）；false 表示未全屏
     */
    boolean exitFullscreenIfNeeded();

    /**
     * 事件回调，参数为 JSON 字符串：
     * <ul>
     *   <li>换线（含失败自动换线）：{@code {"type":"line","index":N}}</li>
     *   <li>全部线路失败：{@code {"type":"error","index":N,"message":"中文说明"}}</li>
     * </ul>
     * 回调在主线程派发。
     */
    void setEventListener(Consumer<String> listener);
}
