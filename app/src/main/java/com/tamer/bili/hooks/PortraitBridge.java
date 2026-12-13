package com.tamer.bili.hooks;

/**
 * 首页 feed → 顶栏头像「竖屏模式」入口 的一根桥。
 *
 * <p>竖屏播放器（{@code com.bilibili.video.story.StoryVideoActivity}）只认路由
 * {@code bilibili://story/<id>}，而它需要一个起始 id 才起得来——竖屏页自己的流是进页之后
 * 才拉的（{@code StoryVideoFragment#getFeedListData}），进页之前必须给一个种子稿件。
 * 顶栏头像被点的时候手上没有任何 feed 数据，所以由 {@link FeedCleanHooks} 在卡片解析出口
 * 把**这一批第一张卡的原始 story 路由**记在这里，头像点击时取用。
 *
 * <p>为什么不在点击时现去 View 树里捞卡：卡片的点击处理器只认它自己那份数据模型，
 * 从渲染层反推 id 要跨 Compose/View 两套，且拿到的是「屏幕上那一张」而不是「这一批」。
 * 解析出口是唯一同时拥有 id 与时机的地方（PITFALLS #40 的同一条教训：谁拥有数据谁改）。
 *
 * <p>记的是**改写前**的原始 story 路由：{@code feed_no_portrait}（story→video）开着的时候
 * 卡片自己的路由已经被换成横屏了，但用户点顶栏头像要的仍然是竖屏，所以桥必须存原值。
 */
public final class PortraitBridge {

    /** 超过这个时长的种子视为过期：feed 已换过几轮，旧 aid 大概率已不在推荐池里。 */
    private static final long TTL_MS = 10 * 60 * 1000L;

    private static volatile String storyUri;
    private static volatile long stamp;
    private static volatile boolean authoritative;

    private PortraitBridge() {
    }

    /** 记一条种子路由（只认 {@code bilibili://story/} 开头），视为「合成值」。 */
    public static void remember(String uri) {
        remember(uri, false);
    }

    /**
     * 记一条种子路由。
     *
     * <p>只保留**第一次**写入直到过期：一批卡里第一张是用户最可能想看的那张，
     * 而且持续覆盖会让种子跟着滑动随机漂移，点开的内容不可预期。
     *
     * <p>唯一的例外是{@code authoritative=true}：服务端真下发的 story 路由可以顶掉
     * 早前由 video id **合成**出来的那条。否则刷新的第一批若全是 video 卡，合成值会占住
     * 整个 TTL，把后面真值挡在门外——而合成值的 id 段未必是竖屏页认的那个。
     */
    public static void remember(String uri, boolean authoritative) {
        if (uri == null || !uri.startsWith(FeedCleanHooks.STORY_PREFIX)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (storyUri != null && now - stamp < TTL_MS) {
            boolean upgrade = authoritative && !PortraitBridge.authoritative;
            if (!upgrade) {
                return;
            }
        }
        storyUri = uri;
        stamp = now;
        PortraitBridge.authoritative = authoritative;
    }

    /** 取一条可用的种子路由；无可用值时返回 null（调用方退回「我的」兜底）。 */
    public static String storyUri() {
        String uri = storyUri;
        if (uri == null) {
            return null;
        }
        if (System.currentTimeMillis() - stamp > TTL_MS) {
            return null;
        }
        return uri;
    }

    /** 现场诊断用：当前种子与年龄（毫秒）。 */
    public static long ageMs() {
        return storyUri == null ? -1L : System.currentTimeMillis() - stamp;
    }
}
