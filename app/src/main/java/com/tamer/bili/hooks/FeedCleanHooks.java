package com.tamer.bili.hooks;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface;

/**
 * 首页推荐流清洗（v1.8.0）：把老版 play 国际版模块 MBGA（top.trangle.mbga，
 * github.com/cledwynl/mbga）的三项功能搬到 BiliTamer。
 *
 * MBGA 原版三条都挂在 {@code com.bilibili.pegasus.api.BaseTMApiParser} 的
 * {@code (JSONArray)->ArrayList} 解析方法 AFTER 上，操作 {@code modelv2} 卡片模型
 * （{@code BasicIndexItem.cardGoto} / {@code SmallCoverV2Item.rcmdReason…}）。
 * 6.6.0（9130300）dex 实证这套接缝与模型都已换代，故按「语义等价」重新定位：
 *
 *  ① 只展示 UGC（{@code feed_only_ugc}）：与 {@link FeedTagHooks} 同一个协议解析出口
 *     （6.6.0 = {@code com.bilibili.pegasus.request.h.a(okhttp3.E)->GeneralResponse}，
 *     由 {@code PegasusGsonParser.g} 委托；形状定位见 {@link FeedItems}）拿卡片列表，
 *     {@code cardGoto != "av"} 的整卡移除。列表元素两代不同：6.4.0 是
 *     {@code BasicIndexItem} 后代（public 字段 {@code cardGoto}），6.6.0 换成了 holder
 *     类族（{@code LXD0/a;} 等实现 {@code LWD0/a;}，只有 {@code getCardGoto()}，内部字段
 *     单字母）——所以属性读取统一走 {@link FeedItems#readProp}「getter 优先、字段兜底」。
 *  ② 干净的视频卡片（{@code feed_clean_card}）：按协议名清掉卡片角标——
 *     {@code rcmd_reason_style}/{@code left_bottom_rcmd_reason_style}（推荐理由，
 *     如「1万点赞」）与 {@code goto_icon}（类型就叫 {@code StoryCardIcon}，即用户名旁边
 *     的「竖屏」标）。**两类键的清法不一样，这是实机踩出来的**：图标键整对象置 null
 *     （宿主按对象有无决定那个图标 ViewStub 渲不渲染），理由键只能保留对象、清掉里面的
 *     {@code text} 与颜色/图标字段——把它们也整对象置 null 会让宿主连「推荐理由 + UP 名」
 *     那一整行都不渲染，标题下面变成一条空白（{@link #REASON_KEYS} 里记了 A/B 数）。
 *     把这条空白判成「数据层收不掉、得去钩渲染层」是我的计数口径错了：空容器在功能关闭轮更多，
 *     而当时屏幕渲染的是缓存批、日志打的是网络批，两批卡根本不相交（PITFALLS #48）。
 *     MBGA 还有半边「{@code desc_button} 为空时造一个 UP 名按钮」，这里**没有搬**，
 *     因为它在这代宿主是死写：数据类确实带 {@code desc_button} 字段（{@code XD0.u}
 *     的 {@code getDescButton()} 存在，写回也成功、日志一度打 {@code filled=4}），
 *     但 6.6.0 卡片布局里根本没有它的槽位——uiautomator 抓这张卡的底行只有
 *     {@code bottom_layout}/{@code real_desc}/{@code desc_v3}/{@code more}，
 *     一个 desc_button 节点都没有，屏上也确实什么都没多出来；dex 侧
 *     {@code getDescButton} 全仓只有 2 个调用点、都在 {@code onClick} 里，没有任何
 *     bind 路径把它摆上屏。而宿主自己的名字行（{@code desc_v3}）点击本来就进
 *     {@code LocalAuthorSpaceActivity}，UP 入口早已存在，补一个不可见的按钮纯属自欺
 *     （PITFALLS #42）。
 *     载体是 6.6.0 的活卡模型（gson 直解、协议名齐全、字段名被 R8 改成单字母），
 *     所以这一条**只能按 {@code @SerializedName} 定位并写回**
 *     （{@link FeedItems#fieldByJsonName}）。现场探针还定了两件事：不同 {@code card_type}
 *     用的是**不同的数据类**（{@code YD0.c}/{@code XD0.w}/{@code XD0.u}），UP 名/uid 不在
 *     {@code up} 而在 {@code args}（{@code up_name}/{@code up_id}），而 {@code desc}
 *     是名字行不是角标（直播卡 {@code desc} 就是主播名）——所以它不在清理之列。
 *     走过的弯路值得留着：先前只 dexdump 了 holder 类族 {@code LXD0/a;}，它的协议名集合里
 *     确实没有 {@code rcmd_reason}/{@code desc_button}，据此一度判定「这条数据面在新宿主
 *     已不存在、②只能空操作」；是现场 uiautomator 里那两张卡（角标 TextView 的
 *     resource-id 都叫 {@code desc}）把它推翻的——holder 只是渲染层包装，数据在它
 *     下层的活模型上。「类查得到字段」和「数据流经它」都要证，
 *     反过来「某个类没有该字段」也不能推出「数据不存在」（PITFALLS #39）。
 *  ③ 禁止竖屏播放器（{@code feed_no_portrait}）：把 {@code bilibili://story/<id>}
 *     改写成 {@code bilibili://video/<id>}，点竖屏卡即落进传统横屏播放器。只有一条实现：
 *     **数据层**改写卡片自己的 {@code uri} 协议字段（{@link #applyStoryRewrite}，与①②
 *     同一个解析出口，刷新/加载更多/预载提交三条路径一次覆盖）。原先配一条
 *     {@code BasicIndexItem.getUri()} AFTER 老宿主兜底，本轮已整条撤掉，理由写在
 *     {@link #applyStoryRewrite} 末尾。**代价明写**：这一项只在卡片带 {@code uri} 协议字段、
 *     且命中 {@link FeedItems} 那个解析出口的宿主上生效（实测 6.6.0）；老宿主上会静默不生效。
 *     这里的教训比结论值钱：原先只凭 dex 里「{@code CardClickProcessor} 会 new
 *     {@code BasicIndexItem} 并调 {@code getUri}」就认定挂父类一处即可覆盖 6.6.0，
 *     实测装钩后点竖屏卡、存活日志一条未出——那 40 个调用点确实存在，但都不在首页
 *     这条路径上。「谁调用它」是必要条件不是充分条件，要证的是**这条用户路径**会不会
 *     走到它（{@code dexcall callers} 给的是全集，不是这一条链）。
 *     第二课更贵：数据层改写**只换 scheme 前缀、原样保留 query** 时，落点确实换成了
 *     横屏播放页，但播放页在 {@code onCreate} 抛 Dagger 作用域递归把宿主直接崩掉
 *     （两张不同的竖屏卡各复现一次）。分离变量后：同一个 aid 走宿主自己的路由外壳，
 *     无论带不带那条近 4000 字符的预载 query 都正常；只有「卡片点击的上下文 + 带 query」
 *     才崩。所以这里写的是**目标页自己的最小路由**（只留 id，query 整段丢弃，
 *     见 {@link #idSegment}）；具体是哪个 extra 在打架并未反解出来，属于用干预证明的
 *     修法而不是用读代码证明的机制（PITFALLS #40）。
 *     验收口径也因此比①②更严：
 *     落点=横屏播放页 + 进程存活 + 崩溃缓冲 0 条，三条同查。
 *
 *  ④ 关闭大卡片（{@code feed_no_large_card}）：移除占满整屏宽度的卡（轮播 {@code banner_v8}、
 *     单列大封面 {@code large_cover_*}、内联播放 {@code inline_av}/{@code ad_inline_av}）。
 *     判据用 {@code card_type} 而不是①的 {@code card_goto}——现场实测两者重叠
 *     （{@code large_cover_v9} 的 goto 是 {@code inline_av_v2}，①本来就删得掉），这条留着
 *     是为了「只去大卡、别动直播/广告卡」这个①给不了的诉求，也为了两条判据互相备份；
 *     取证与代价见 {@link #applyNoLargeCard}。
 *
 *  ⑤ 强制竖屏播放器（{@code feed_force_portrait}）：③的反向——把卡片的
 *     {@code bilibili://video/<id>} 改写成 {@code bilibili://story/<id>}，点卡即进竖屏
 *     播放器。与③互斥，③优先。**同样只留 id、丢掉整段 query**，理由与③共用一条：
 *     卡片自带的 preload query 是它原本那个播放器的形状，跨播放器搬会让目标页在
 *     {@code onCreate} 炸 Dagger 作用域递归（PITFALLS #40）。代价也照抄：起播不走预载、
 *     多 P 稿件从第一 P 解析。附带可选项 {@code feed_portrait_badge} 把「竖屏」写回
 *     {@code rcmd_reason_style.text}，但**只在卡片本来带这个理由对象时才画得出来**。
 *     国际版是否下发 story 路由是服务端按身份裁的：一张都没有时⑤空转、顶栏头像那个
 *     竖屏入口的种子（{@link PortraitBridge}）也为空，两种情况日志都明写，不做假生效
 *     （{@link #applyForcePortrait}）。
 *
 * 五项都会改变用户能看到/点到什么，出厂默认关。①另有安全阀：一整批都不匹配 UGC
 * 判据时不过滤并告警（宿主改口径时最坏退化成「不生效」，不会首页空白）；
 * 单卡判据读不到按「未知」保留。
 */
public final class FeedCleanHooks {

    /** 竖屏（Story）播放器路由前缀；{@link PortraitBridge} 也按它认种子。 */
    public static final String STORY_PREFIX = "bilibili://story/";
    private static final String VIDEO_PREFIX = "bilibili://video/";
    /** 现场探针一批最多看几张卡（一次性日志的上界）。 */
    private static final int PROBE_CARDS = 8;

    private final HookApi api;
    private final ClassLoader cl;

    /** ①的「整批都不像 UGC」只告警一次，避免每次刷新刷日志。 */
    private final AtomicBoolean ugcEmptyWarned = new AtomicBoolean(false);
    /** 直方图/锚点探针/降级告警/效果日志各只打一次（一次性诊断，非轮询）。 */
    private final AtomicBoolean gotoLogged = new AtomicBoolean(false);
    private final AtomicBoolean anchorProbed = new AtomicBoolean(false);
    private final AtomicBoolean cleanLogged = new AtomicBoolean(false);
    private final AtomicBoolean missWarned = new AtomicBoolean(false);
    private final AtomicBoolean storyLogged = new AtomicBoolean(false);
    /** 每批一条「这批改写了多少条 story 路由」，也只印一次。 */
    private final AtomicBoolean rewriteLogged = new AtomicBoolean(false);
    /** 第一条 story 卡的写回成败（一次性；静默失败和没进来必须能区分）。 */
    private final AtomicBoolean storyDiag = new AtomicBoolean(false);
    /** ⑤ 强制竖屏：第一条卡的原值/写回成败、首条成功、首批计数（各一次性）。 */
    private final AtomicBoolean forceDiag = new AtomicBoolean(false);
    private final AtomicBoolean forceLogged = new AtomicBoolean(false);
    private final AtomicBoolean forceBatchLogged = new AtomicBoolean(false);
    /** ⑤ 一整批一张都没改到时提示一次（静默不生效 ≠ 已生效）。 */
    private final AtomicBoolean forceMissDiag = new AtomicBoolean(false);
    /** ⑤ 竖屏判据探针：前 {@link #PROBE_CARDS} 张卡的判据原料只印一轮。 */
    private final AtomicBoolean probeLogged = new AtomicBoolean(false);
    /** ⑤ 角标：卡上没有可承载文字的理由对象时提示一次（静默跳过 ≠ 生效）。 */
    private final AtomicBoolean badgeDiag = new AtomicBoolean(false);
    /** 竖屏种子来源（服务端下发 vs 合成）：整场会话只印一次。 */
    private final AtomicBoolean seedDiag = new AtomicBoolean(false);
    /** ④「移除后这批还剩哪些 card_type」：最多印 3 批，用来给漏网的跨列卡定名。 */
    private final java.util.concurrent.atomic.AtomicInteger largeHistBudget =
            new java.util.concurrent.atomic.AtomicInteger(3);

    public FeedCleanHooks(HookApi api, ClassLoader cl) {
        this.api = api;
        this.cl = cl;
    }

    public void install() {
        installGroup("feed card filter (ugc only + clean card + story route + force portrait"
                + " + no large card)",
                new ThrowingAction() {
            @Override public void run() throws Throwable {
                installParseFilter();
            }
        });
        api.info("FeedCleanHooks installed");
    }

    private interface ThrowingAction {
        void run() throws Throwable;
    }

    private void installGroup(String name, ThrowingAction a) {
        try {
            a.run();
            api.info("feedclean: hook group ready: " + name);
        } catch (Throwable t) {
            api.error("feedclean: hook group unavailable: " + name, t);
        }
    }

    // ===== ① + ②：解析出口 AFTER 原地改写卡片列表 =====

    private void installParseFilter() throws Throwable {
        FeedItems.ParseEntry entry = FeedItems.findParseEntry(api, cl);
        if (entry == null) {
            api.error("feedclean: parse entry not found, ugc/clean-card disabled", null);
            return;
        }
        api.deoptimize(entry.method);
        api.addHook("feedclean: " + entry.owner.getName() + "." + entry.method.getName(),
                entry.method, new XposedInterface.Hooker() {
                    @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        Object result = chain.proceed();
                        try {
                            boolean ugc = api.isFeedOnlyUgcEnabled();
                            boolean clean = api.isFeedCleanCardEnabled();
                            boolean noPortrait = api.isFeedNoPortraitEnabled();
                            boolean forcePortrait = api.isFeedForcePortraitEnabled();
                            boolean noLarge = api.isFeedNoLargeCardEnabled();
                            // 头像的竖屏入口独立于四个清洗开关：只开它的时候也必须进这块，
                            // 否则种子永远记不上，头像点了只会退「我的」
                            boolean portraitEntry = api.isHomeAvatarPortraitEntry();
                            // 探针与开关无关地跑一次：关闭对照轮同样需要这份现场值域
                            if (ugc || clean || noPortrait || forcePortrait || noLarge
                                    || portraitEntry || !anchorProbed.get()) {
                                List<?> items = FeedItems.findItems(api, result);
                                if (items != null && !items.isEmpty()) {
                                    if (!anchorProbed.get()) {
                                        probeBatch(items);
                                    }
                                    // 顶栏头像的竖屏种子：必须在任何改写之前扫，记的是原值。
                                    // 只在真要用的时候扫：种子唯一的消费点是头像那个入口，开关关着
                                    // 时逐批逐卡读一遍 uri 是白花在推荐流热路径上的。
                                    if (portraitEntry) {
                                        rememberPortraitSeed(items);
                                    }
                                    if (noPortrait) {
                                        // 用户明确要横屏时，story→video 优先于 video→story
                                        applyStoryRewrite(items);
                                    } else if (forcePortrait) {
                                        applyForcePortrait(items, api.isFeedPortraitBadgeEnabled());
                                    }
                                    if (noLarge) {
                                        applyNoLargeCard(items);
                                    }
                                    if (ugc) {
                                        applyOnlyUgc(items);
                                    }
                                    if (clean) {
                                        applyCleanCard(items);
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            api.error("feedclean: card filter failed", t);
                        }
                        return result;
                    }
                });
    }

    /** ①：只留 cardGoto="av" 的卡（读不到判据的卡按未知保留）。 */
    private void applyOnlyUgc(List<?> items) {
        HashMap<String, Integer> hist = new HashMap<String, Integer>();
        int unknown = 0;
        int kept = 0;
        for (int i = 0; i < items.size(); i++) {
            String g = cardGotoOf(items.get(i));
            if (g == null) {
                unknown++;
                kept++; // 未知保留：失败模式退化成「少过滤」，而不是把首页清空
            } else {
                Integer c = hist.get(g);
                hist.put(g, Integer.valueOf(c == null ? 1 : c.intValue() + 1));
                if ("av".equals(g)) {
                    kept++;
                }
            }
        }
        if (gotoLogged.compareAndSet(false, true)) {
            api.info("feedugc: cardGoto histogram " + hist + " unknown=" + unknown);
        }
        if (kept == 0 && !items.isEmpty()) {
            if (ugcEmptyWarned.compareAndSet(false, true)) {
                api.warn("feedugc: no card matched cardGoto=av in a batch of " + items.size()
                        + " (histogram " + hist + ") -> filter skipped; calibrate the UGC goto"
                        + " value from the histogram above");
            }
            return;
        }
        ArrayList<String> removedTypes = new ArrayList<String>();
        int removed = 0;
        for (int i = items.size() - 1; i >= 0; i--) {
            String g = cardGotoOf(items.get(i));
            if (g != null && !"av".equals(g)) {
                items.remove(i);
                removed++;
                if (removedTypes.size() < 6 && !removedTypes.contains(g)) {
                    removedTypes.add(g);
                }
            }
        }
        if (removed > 0) {
            api.info("feedugc: removed " + removed + " non-ugc card(s), goto in " + removedTypes);
        }
    }

    /** cardGoto：先下钻到数据对象，再按 getter→同名字段→协议名三路读（readProp 已含 card_goto）。 */
    private String cardGotoOf(Object item) {
        Object v = FeedItems.readProp(FeedItems.cardOf(item), "cardGoto");
        return v instanceof String ? (String) v : null;
    }

    /**
     * ④：移除占满整屏宽度的卡（轮播大图、单列大封面卡、内联播放卡）。
     *
     * 判据是 {@code card_type} 子串，不是卡片宽度，也不复用①的 {@code card_goto=="av"}——
     * 但**两者现场实测是重叠的**，这一点推翻了我最初的静态推断，值得留字：
     * 我原先按老一代 pegasus 的常识判定「{@code large_cover_v9} 是标准 UGC、
     * {@code card_goto} 就是 {@code av}，所以①挡不住它、必须另开一条判据」；装机后
     * ④的移除日志给出的是 {@code [large_cover_v9/inline_av_v2]}——这代宿主给这种卡打的
     * goto 是 {@code inline_av_v2}，**①本来就把它删了**（①开着连滑 5 屏、约 40 张卡，
     * uiautomator 里全是 521 宽的双列卡，一个跨列卡都没有）。
     *
     * 那这条开关为什么还留：①的口径是「只要 UGC」，会顺手删掉直播卡、广告卡和跨列内容卡，
     * 而「我不想首页有大卡，但直播/广告卡无所谓」是另一个诉求，①给不了；④只删跨列卡，
     * 双列卡一张不动。另外①的判据整个押在 {@code card_goto} 的取值上（服务端换口径就漂），
     * ④押在类型名上，两条互相备份。
     *
     * 三个子串是宿主 dex 里核过的跨列类型名（classes17 的类型常量表 + classes10/11）：
     * {@code banner_v*}（轮播，现场 {@code id/banner} 宽 1054/1080）、
     * {@code large_cover}（{@code large_cover_v7~v9}、{@code large_cover_single_v7~v13}、
     * {@code vertical_large_cover_v7/v9/v11}、{@code channel_detail_large_cover}）、
     * {@code inline_av}（{@code inline_av}、{@code ad_inline_av}）。双列卡类型名
     * {@code small_cover_v2}/{@code small_cover_v9}/{@code cm_v2}/{@code ogv_small_cover}
     * 一个都不含，不会误伤（现场直方图印证：移除后剩 {@code {small_cover_v2=6, cm_v2=1,
     * small_cover_v9=1}}）。
     *
     * **{@code cm_v2}（横幅广告卡）故意不纳入**：它现场也是整屏宽的（实测一张 1054x327，
     * 节点带 {@code disallow_slide}/{@code corner_hint}/{@code tag_img}），但它同时也会
     * 以双列小卡出现，按类型名删就等于替用户决定「广告一律删」——那归①管
     * （{@code cm_v2} 的 goto 是 {@code ad_av}/{@code ad_web_s}，非 av，①开着时实测会删）。
     *
     * 读不到 {@code card_type} 的卡按未知保留（与①同口径：失败模式退化成「少过滤」，
     * 不是把首页清空）。移除日志与「移除后本批还剩哪些类型」的直方图（前 3 批）都打：
     * 只印一次的话，用户往后滚动时「还在生效吗」在日志里就没有答案了，而漏网的跨列卡
     * 也永远定不了名。
     */
    private static final String[] LARGE_CARD_KEYS = {"banner_v", "large_cover", "inline_av"};

    private void applyNoLargeCard(List<?> items) {
        ArrayList<String> removedTypes = new ArrayList<String>();
        int removed = 0;
        for (int i = items.size() - 1; i >= 0; i--) {
            Object item = items.get(i);
            String type = cardTypeOf(FeedItems.cardOf(item));
            if (type == null || !isLargeCardType(type)) {
                continue;
            }
            items.remove(i);
            removed++;
            if (removedTypes.size() < 6 && !removedTypes.contains(type)) {
                removedTypes.add(type + "/" + cardGotoOf(item));
            }
        }
        if (removed > 0) {
            api.info("feedbig: removed " + removed + " large card(s) [" + removedTypes
                    + "] from a batch of " + items.size());
        }
        if (largeHistBudget.getAndDecrement() > 0) {
            // 移除**之后**的直方图：屏幕上量得到的跨列卡（宽度只有现场知道）如果还留在这张
            // 表里，它叫什么类型名就一目了然，判据据此补而不是靠猜。
            HashMap<String, Integer> hist = new HashMap<String, Integer>();
            for (int i = 0; i < items.size(); i++) {
                String t = cardTypeOf(FeedItems.cardOf(items.get(i)));
                String k = t == null ? "?" : t;
                Integer c = hist.get(k);
                hist.put(k, Integer.valueOf(c == null ? 1 : c.intValue() + 1));
            }
            api.info("feedbig: card_type histogram left in this batch " + hist);
        }
    }

    /** card_type 读取（与探针同一路：getter 优先、字段兜底）。 */
    private String cardTypeOf(Object card) {
        Object v = FeedItems.readProp(card, "cardType");
        return v instanceof String ? (String) v : null;
    }

    private static boolean isLargeCardType(String type) {
        for (int i = 0; i < LARGE_CARD_KEYS.length; i++) {
            if (type.contains(LARGE_CARD_KEYS[i])) {
                return true;
            }
        }
        return false;
    }

    /**
     * ②：按**协议名**清掉卡片角标。
     *
     * 键表是现场打出来的（不是静态推的）。探针在 6.6.0 上看到三种卡型用的是**三个不同的
     * 数据类**（{@code YD0.c}=banner_v8、{@code XD0.w}=small_cover_v9/live、
     * {@code XD0.u}=small_cover_v2/av），每个类的 {@code @SerializedName} 集合都不同，
     * 与 MBGA 那代 {@code modelv2} 的对应关系按**类型名**而不是字段名认：
     *  - {@code rcmd_reason_style} / {@code left_bottom_rcmd_reason_style}（类型 {@code j}）
     *    = MBGA 的 {@code rcmdReason}，即「1万点赞」这类推荐理由；
     *  - {@code goto_icon}（类型就叫 {@code StoryCardIcon}）= MBGA 的
     *    {@code storyCardIcon}，即用户名旁边那个「竖屏」标；协议名换了、类型名没换，
     *    所以按 {@code story_card_icon} 这个键名去找是找不到的。
     *
     * **{@code desc} 不在清理之列**，这是现场推翻掉的一个想当然：它的值就是 real_desc 那行
     * 的名字（直播卡 {@code desc="小莫寝不足"} = 主播名），清了是删名字不是删角标。
     */
    /**
     * 图标键：宿主按**对象有无**决定那个「竖屏」图标 ViewStub 渲不渲染
     * （{@code ME0/x#onBind} 与 {@code kE0/e#j} 都是 {@code if (storyCardIcon == null)
     * viewStub.setVisibility(GONE)}），所以整对象置 null 正是想要的。
     */
    private static final String[] BADGE_KEYS = {"goto_icon", "story_card_icon"};

    /**
     * 推荐理由键：**不能整对象置 null**。现场 A/B 实测（同一台设备、同一入口、只翻这个开关）：
     * 四个键全置 null 时 39 张卡里 8 张的 {@code bottom_layout} 子节点数直接变成 0——
     * 也就是「推荐理由 + UP 名」这一整行不渲染了，用户看到的就是标题下面一条空白；
     * 关掉这一条只留图标键时 36 张卡 0 空白。宿主是用这个对象决定那一整行（含 UP 名）
     * 渲不渲染的，所以只能**保留对象、清掉它的内容字段**。
     */
    private static final String[] REASON_KEYS = {
            "rcmd_reason_style", "left_bottom_rcmd_reason_style",
    };

    /**
     * 推荐理由对象里要清的内容字段（{@code bE0.j} 的 {@code @SerializedName}，jadx 直读）。
     * 不含 {@code text_len}/{@code bg_style} 这类 int 字段——反射给 int 写 null 必然失败，
     * 而颜色与图标 URL 清空后它们已经没有可画的东西。
     */
    private static final String[] REASON_CONTENT_KEYS = {
            "icon_url", "icon_night_url", "icon_bg_url",
            "bg_color", "bg_color_night", "border_color", "border_color_night",
    };

    /** 一次性探针要看的键集（图标 + 理由，与清理口径无关）。 */
    private static final String[] PROBE_KEYS = {
            "rcmd_reason_style", "left_bottom_rcmd_reason_style", "goto_icon", "story_card_icon",
    };

    /**
     * 这张卡有没有 UP 名要显示。6.6.0 的名字在 {@code args.up_name}（不在 {@code up} 里，
     * 见 {@link #probeBatch}）。形状读不到时按「有名」处理：宁可留一条清空后的行，
     * 也不要误把有名字的行收掉。
     */
    private boolean hasUpName(Object card) {
        Object args = FeedItems.readJson(card, "args");
        if (args == null) {
            return true;
        }
        Object up = FeedItems.readProp(args, "upName");
        if (up == null) {
            return true;
        }
        return !(up instanceof String) || ((String) up).length() > 0;
    }

    /** {@code args.up_name} 的真值（6.6.0 名字源）；读不到或空串返回 null。 */
    private String upNameOf(Object card) {
        Object args = FeedItems.readJson(card, "args");
        if (args == null) {
            return null;
        }
        Object up = FeedItems.readProp(args, "upName");
        return (up instanceof String && ((String) up).length() > 0) ? (String) up : null;
    }

    private void applyCleanCard(List<?> items) {
        int stripped = 0;
        int rowKept = 0;
        int rowDropped = 0;
        int descFilled = 0;
        for (int i = 0; i < items.size(); i++) {
            Object item = items.get(i);
            if (item == null) {
                continue;
            }
            Object card = FeedItems.cardOf(item);
            boolean touched = false;
            for (String key : BADGE_KEYS) {
                if (FeedItems.readJson(card, key) != null) {
                    touched |= FeedItems.writeJson(card, key, null);
                }
            }
            for (String key : REASON_KEYS) {
                Object tag = FeedItems.readJson(card, key);
                if (tag == null) {
                    continue;
                }
                if (hasUpName(card)) {
                    // 这行有 UP 名要留：保留对象、只清内容，否则宿主整行不渲染（见 #REASON_KEYS）
                    if (FeedItems.writeJson(tag, "text", "")) {
                        for (String paint : REASON_CONTENT_KEYS) {
                            FeedItems.writeJson(tag, paint, null);
                        }
                        // 带角标的这代小卡，底部名字行读的是 {@code desc}（不是 args.up_name）：
                        // 服务端把名字放进 args.up_name、把这一行让给角标时 desc 是空的，只清角标
                        // 文字会让这行既无角标也无名字（实机：card「我想我已慢慢喜欢你」变空白）。
                        // 把 up_name 回填进 desc，名字就落回不带角标的卡本来显示名字用的同一字段、
                        // 同一槽位（对照：desc=heller菌 的卡清完角标后名字照显示）。
                        String up = upNameOf(card);
                        if (up != null) {
                            Object desc = FeedItems.readJson(card, "desc");
                            if (desc == null
                                    || (desc instanceof String && ((String) desc).length() == 0)) {
                                if (FeedItems.writeJson(card, "desc", up)) {
                                    descFilled++;
                                }
                            }
                        }
                        touched = true;
                        rowKept++;
                    }
                } else {
                    // 这行除了标签没别的内容：整对象置 null 让宿主把行收掉，别留一条空白
                    if (FeedItems.writeJson(card, key, null)) {
                        touched = true;
                        rowDropped++;
                    }
                }
            }
            if (touched) {
                stripped++;
            }
        }
        if (stripped == 0) {
            if (missWarned.compareAndSet(false, true)) {
                api.warn("feedclean: clean-card found no badge key on this host build (see the"
                        + " anchor probe line above for the card's actual @SerializedName set)"
                        + " -> reporting a no-op instead of pretending");
            }
            return;
        }
        if (cleanLogged.compareAndSet(false, true)) {
            api.info("feedclean: clean-card applied, badge cleared on " + stripped
                    + " card(s) (batch " + items.size() + "); reason row kept with name=" + rowKept
                    + ", row dropped for no up_name=" + rowDropped
                    + ", desc backfilled from up_name=" + descFilled);
        }
    }

    /**
     * 现场值域探针（整批只跑一次，与开关无关）：打出前 {@link #PROBE_CARDS} 张卡的
     * {@code card_type/card_goto/up有无/desc值/args.tname}，外加第一张卡的完整
     * {@code @SerializedName} 清单。
     *
     * 为什么必须有：①的 UGC 判据（{@code card_goto=="av"}）和②要清哪几个键都是静态
     * 推出来的，真正的值域只有宿主自己知道。没有这几行日志，「屏幕没变」既可能是判据
     * 漂了、也可能是这批卡本来就没角标，两者无法区分；关闭对照轮同样需要这份数据。
     */
    private void probeBatch(List<?> items) {
        if (!anchorProbed.compareAndSet(false, true)) {
            return;
        }
        int n = Math.min(items.size(), PROBE_CARDS);
        String lastCls = null;
        for (int i = 0; i < n; i++) {
            Object item = items.get(i);
            if (item == null) {
                continue;
            }
            Object card = FeedItems.cardOf(item);
            String cls = card.getClass().getName();
            if (!cls.equals(lastCls)) {
                // 每种卡型各打一份键表：现场证明不同 card_type 用的是不同的数据类
                lastCls = cls;
                StringBuilder present = new StringBuilder();
                for (String key : PROBE_KEYS) {
                    if (FeedItems.hasJson(card, key)) {
                        if (present.length() > 0) {
                            present.append('+');
                        }
                        present.append(key);
                    }
                }
                api.info("feedclean: card class " + cls + " badge keys[" + present + "] jsonmap "
                        + FeedItems.jsonFieldMap(card));
            }
            Object args = FeedItems.readJson(card, "args");
            api.info("feedclean: card[" + i + "] cls=" + cls
                    + " type=" + FeedItems.readProp(card, "cardType")
                    + " goto=" + cardGotoOf(item)
                    + " title=" + brief(FeedItems.readProp(card, "title"))
                    + " argsUp=" + FeedItems.readProp(args, "upName")
                    + "/" + FeedItems.readProp(args, "upId")
                    + " name(desc)=" + FeedItems.readJson(card, "desc")
                    + " uri=" + brief(FeedItems.readJson(card, "uri"))
                    + " tname=" + FeedItems.readJson(args, "tname")
                    + " badges" + badgeValues(card));
        }
    }

    /**
     * 探针值截短：卡片 {@code uri} 里带着整条 playurl 预载（实测单值数千字节），日志行有长度
     * 上限，超了就把行尾**截掉**——截掉的正是排在后面的 {@code badges} 段，等于探针白跑一轮。
     * {@code title} 用同一个函数截，因为它要和界面 dump 对得上，全文也没人读。
     */
    private static String brief(Object v) {
        if (v == null) {
            return "null";
        }
        String s = String.valueOf(v);
        return s.length() <= 48 ? s : s.substring(0, 48) + "...(" + s.length() + ")";
    }

    /**
     * 逐个角标键的**现值**（一次性诊断）：字符串直接印，复杂对象只印类名，null 印 {@code -}。
     *
     * 为什么要印值：②要清哪几个键是静态推的，「键存在」不够——{@code desc} 这一代既可能是
     * 「竖屏」文案，也可能是直播卡的主播名（现场实证：{@code goto=live} 的卡
     * {@code desc=奶斯菟-Lop}）。只有把值打出来，才能区分「这个键在这一代就是角标」和
     * 「同名键被别的卡型拿去放别的数据」。
     */
    private String badgeValues(Object card) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < PROBE_KEYS.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            Object v = FeedItems.readJson(card, PROBE_KEYS[i]);
            sb.append(PROBE_KEYS[i]).append('=');
            if (v == null) {
                sb.append('-');
            } else if (v instanceof String) {
                sb.append('"').append(v).append('"');
            } else {
                sb.append("obj(").append(v.getClass().getSimpleName())
                        .append(":text=").append(FeedItems.readJson(v, "text")).append(')');
            }
        }
        return sb.append('}').toString();
    }

    /**
     * ③ 的主实现：在解析出口把卡片自带的 {@code uri} 里的 {@code bilibili://story/<id>}
     * 改写成 {@code bilibili://video/<id>}，点竖屏卡即落进传统横屏播放器。
     *
     * 为什么写在数据层而不是点卡路径上：先前配过一条 {@code BasicIndexItem.getUri()} AFTER
     * 的老宿主兜底，它在 6.6.0 上**运行时实测从未被调用**（一次点卡之后存活日志一条没出，
     * 尽管 dex 里它有 40 个调用点——「有人调」不等于「首页这条路径调」，PITFALLS #40 的第一
     * 课），而老宿主那一代始终**拿不到实机读数**：验它要把用户的宿主降级、清掉他的登录与
     * 本地数据。一个「不可验 + 上一代已证明会把播放页点崩」的改写挂法留在包里，装的就是未知
     * 风险，所以整条撤了。代价明写：③ 只在卡片带 {@code uri} 协议字段、且命中
     * {@link FeedItems} 那个解析出口的宿主上生效（实测 6.6.0）；老宿主上会静默不生效，
     * 由 {@link #installParseFilter} 的「parse entry not found / no badge key」告警暴露。
     * 写在数据层还有额外好处：①②③共用同一个出口，刷新/加载更多/预载提交三条路径一次覆盖；
     * 首页卡已是 {@code XD0.u/YD0.c/XD0.w} 这套数据类，路由本来就从卡片的 {@code uri}
     * 协议字段直接取。
     */
    private void applyStoryRewrite(List<?> items) {
        int rewritten = 0;
        for (int i = 0; i < items.size(); i++) {
            Object card = FeedItems.cardOf(items.get(i));
            Object v = FeedItems.readJson(card, "uri");
            if (!(v instanceof String)) {
                continue;
            }
            String uri = (String) v;
            if (!uri.startsWith(STORY_PREFIX)) {
                continue;
            }
            // 只取 id 段，把 query 整段丢掉：竖屏卡带来的 player_preload/player_height
            // 是 story 播放器那套形状，带着它改写会让横屏播放页
            // （UnitedBizDetailsActivity）在 onCreate 里炸 Dagger 作用域递归、宿主直接闪退；
            // 只留 bilibili://video/<id> 的最小路由实测能干净打开同一个 aid。
            String fixed = VIDEO_PREFIX + idSegment(uri);
            Field f = FeedItems.fieldByJsonName(card, "uri");
            boolean ok = false;
            String why = "field not found";
            if (f != null) {
                try {
                    f.set(card, fixed);
                    ok = true;
                    why = "written";
                } catch (Throwable t) {
                    why = String.valueOf(t);
                }
            }
            // 第一条 story 卡无条件印一次成败：上一轮这条路径既没印成功也没印异常，
            // 「静默失败」和「根本没进来」这两种情况在日志里长得一模一样。
            if (storyDiag.compareAndSet(false, true)) {
                api.info("feedportrait: first story card cls=" + card.getClass().getName()
                        + " write=" + ok + " why=" + why + " final="
                        + java.lang.reflect.Modifier.isFinal(f == null ? 0 : f.getModifiers()));
            }
            if (ok) {
                rewritten++;
                if (storyLogged.compareAndSet(false, true)) {
                    api.info("feedportrait: story uri rewritten on the data layer to the legacy"
                            + " player route, e.g. " + fixed);
                }
            }
        }
        if (rewritten > 0 && rewriteLogged.compareAndSet(false, true)) {
            api.info("feedportrait: " + rewritten + " story route(s) rewritten in this batch ("
                    + items.size() + " cards)");
        }
    }

    /** story uri 的 id 段：{@code bilibili://story/<id>?...} 里只留 {@code <id>}。 */
    private static String idSegment(String uri) {
        return idSegment(uri, STORY_PREFIX);
    }

    /** 通版 id 段：{@code <prefix><id>?...} → {@code <id>}。 */
    private static String idSegment(String uri, String prefix) {
        String rest = uri.startsWith(prefix) ? uri.substring(prefix.length()) : uri;
        int q = rest.indexOf('?');
        return q < 0 ? rest : rest.substring(0, q);
    }

    // ===== ⑤ 首页推荐强制竖屏（feed_force_portrait）=====

    /**
     * ⑤ 的主实现：把**竖屏视频卡**的 {@code bilibili://video/<id>} 改写成
     * {@code bilibili://story/<id>}，点卡即进竖屏播放器。
     *
     * <p>与③是同一处解析出口上的**反向改写**，两条互斥（③优先）。
     *
     * <p>**必须有竖屏判据**（v1.9.12 修正）：第一版是无差别改写，结果横屏视频也被拽进了
     * 竖屏播放器——用户看到的正是「所有卡都变竖屏」，这是错的。竖屏播放器只对本来就竖屏
     * 拍的稿件成立，横屏稿进去要么显示成上下黑边、要么播放器自己转横。所以这里先判
     * {@link #portraitVerdict}，只改判成竖屏的那些；判不出来的一律不动（宁可不变，也不要
     * 把用户的横屏视频点成竖屏）。
     *
     * <p>为什么同样只留 id、丢掉整段 query：③那一轮已经用两次闪退换到过这条结论——
     * 卡片自带的 preload query 是**它原本那个播放器形状**的，跨播放器直接搬会让目标页
     * 在 {@code onCreate} 里炸 Dagger 作用域递归（PITFALLS #40）。所以这里与③对称：
     * 只换 scheme 前缀、只留 id 段，让竖屏页按它自己的最小路由重新解析稿件。
     * 代价一样明写：这条卡起播不走预载，多 P 稿件从第一 P 解析。
     */
    private void applyForcePortrait(List<?> items, boolean badge) {
        int rewritten = 0;
        int scanned = 0;
        int skipped = 0;
        for (int i = 0; i < items.size(); i++) {
            Object card = FeedItems.cardOf(items.get(i));
            Object v = FeedItems.readJson(card, "uri");
            String uri = v instanceof String ? (String) v : null;
            if (!probeLogged.get()) {
                probePortrait(card, uri, scanned);
            }
            scanned++;
            if (uri == null || uri.startsWith(STORY_PREFIX) || !uri.startsWith(VIDEO_PREFIX)) {
                continue; // 已经是竖屏路由，或不是 video 路由（直播/广告/番剧等）
            }
            Verdict verdict = portraitVerdict(card, uri);
            if (!verdict.portrait) {
                skipped++;
                continue;
            }
            String fixed = STORY_PREFIX + idSegment(uri, VIDEO_PREFIX);
            Field f = FeedItems.fieldByJsonName(card, "uri");
            boolean ok = false;
            String why = "field not found";
            if (f != null) {
                try {
                    f.set(card, fixed);
                    ok = true;
                    why = "written";
                } catch (Throwable t) {
                    why = String.valueOf(t);
                }
            }
            if (forceDiag.compareAndSet(false, true)) {
                // from= 必须截断：uri 原串实测 15814~16083 字节（卡片自带的预载 query），而
                // 整行被 logcat 截在 4096 字节，原样打会把 write/why/verdict 整段挤出日志
                // （v1.9.14 首测就吃在这条上，判据结论读不到）。原串长度另给一个数：
                // 「丢掉了多大的预载参数」本身就是要看的读数。
                api.info("feedportrait: force-portrait first card cls=" + card.getClass().getName()
                        + " from=" + shortPrefix(uri) + " [" + (uri == null ? 0 : uri.length())
                        + " bytes, preload query dropped] write=" + ok + " why=" + why
                        + " verdict=" + verdict.why);
            }
            if (ok) {
                rewritten++;
                if (forceLogged.compareAndSet(false, true)) {
                    api.info("feedportrait: video route rewritten to the story player, e.g. "
                            + fixed + " (" + verdict.why + ")");
                }
                if (badge) {
                    applyPortraitBadge(card);
                }
            }
        }
        if (rewritten > 0 && forceBatchLogged.compareAndSet(false, true)) {
            api.info("feedportrait: force-portrait rewrote " + rewritten + " card(s) in this batch ("
                    + items.size() + " cards, " + skipped + " non-portrait skipped)");
        } else if (rewritten == 0 && forceMissDiag.compareAndSet(false, true)) {
            api.info("feedportrait: force-portrait rewrote nothing in a batch of "
                    + items.size() + " card(s): " + skipped + " had a video route but no"
                    + " portrait marker, the rest carry no `uri` field or already point at the"
                    + " story player. See the `probe` lines above for the values each card"
                    + " actually carries");
        }
        // 探针只印第一批：首批样本就够校准判据，之后每批都印只会刷屏。
        // 放在这里而不是「等凑满 PROBE_CARDS 张」——首屏往往不足 8 张，等下去就永远不关。
        if (scanned > 0) {
            probeLogged.set(true);
        }
    }

    /** 竖屏判定的结论 + 依据（依据进日志，用来校准判据）。 */
    private static final class Verdict {
        final boolean portrait;
        final String why;

        Verdict(boolean portrait, String why) {
            this.portrait = portrait;
            this.why = why;
        }
    }

    /**
     * 竖屏判定：四级判据，任一命中即定论，全都不命中按**横屏**处理（不改写）。
     *
     * <p>为什么是这四级、顺序为什么这样排——封面宽高比最可信也最普适：
     *  B 站封面 URL 一律带 {@code @<宽>w_<高>h} 的裁剪段（{@code ...jpg@672w_378h_1c.webp}），
     *  横屏聚合图是宽大于高，竖屏稿件封面的裁剪段反过来。它是**图片服务端的真实像素**，
     *  不依赖任何一层数据模型有没有被 R8 改名。
     *  2、3 级是播放器自己的宽高（{@code player_width/player_height}）：服务端给竖屏卡下发
     *  的预载参数里带它们（PITFALLS #40 记的就是这条 query），uri 和 {@code args} 两处都试。
     *  4 级是语义标记：{@code story_card_icon}（这个字段名本身就是「竖屏卡图标」）和
     *  含 {@code story} 的 {@code card_type}。国际版把竖屏入口裁了，这几个标记很可能
     *  一个都不下发——所以它排最后，只当补充证据，不当唯一依据。
     *
     * <p>判不出来就**不改**：这是本轮最要紧的一条。上一版无差别改写把横屏视频也塞进竖屏
     * 播放器，用户直接看到了后果。宁可这一项在识别不到时不生效，也不能改错。
     */
    private Verdict portraitVerdict(Object card, String uri) {
        // ① 封面裁剪段的宽高比
        String cover = firstNonEmpty(card, "cover");
        int[] wh = coverSize(cover);
        if (wh != null) {
            return new Verdict(wh[1] > wh[0], "cover " + wh[0] + "x" + wh[1]);
        }
        // ② uri 里的播放器宽高（竖屏卡预载参数）
        int[] q = playerSizeFromQuery(uri);
        if (q != null) {
            return new Verdict(q[1] > q[0], "uri player " + q[0] + "x" + q[1]);
        }
        // ③ args 里的播放器宽高
        Object args = FeedItems.readJson(card, "args");
        if (args != null) {
            int aw = asInt(FeedItems.readJson(args, "player_width"));
            int ah = asInt(FeedItems.readJson(args, "player_height"));
            if (aw > 0 && ah > 0) {
                return new Verdict(ah > aw, "args player " + aw + "x" + ah);
            }
        }
        // ④ 语义标记
        if (FeedItems.readJson(card, "story_card_icon") != null) {
            return new Verdict(true, "story_card_icon present");
        }
        String type = asString(FeedItems.readJson(card, "card_type"));
        if (type != null && type.toLowerCase().contains("story")) {
            return new Verdict(true, "card_type=" + type);
        }
        return new Verdict(false, "no portrait marker");
    }

    /** 卡片上第一个非空的封面地址（{@code cover} / {@code args.cover} 两处，宿主各版不同）。 */
    private String firstNonEmpty(Object card, String key) {
        String v = asString(FeedItems.readJson(card, key));
        if (v != null && v.length() > 0) {
            return v;
        }
        Object args = FeedItems.readJson(card, "args");
        if (args != null) {
            v = asString(FeedItems.readJson(args, key));
            if (v != null && v.length() > 0) {
                return v;
            }
        }
        return null;
    }

    /**
     * 从封面 URL 的 {@code @<宽>w_<高>h} 裁剪段取像素尺寸；没有这一段返回 null。
     * 例：{@code https://i0.hdslb.com/bfs/archive/x.jpg@672w_378h_1c.webp} → [672, 378]。
     * 只在 {@code @} 之后取，避免把域名/路径里的数字当尺寸。
     */
    private static int[] coverSize(String url) {
        if (url == null) {
            return null;
        }
        int at = url.lastIndexOf('@');
        if (at < 0) {
            return null;
        }
        String tail = url.substring(at + 1);
        int wEnd = -1;
        int hStart = -1;
        for (int i = 0; i < tail.length(); i++) {
            char c = tail.charAt(i);
            if (c == 'w' && wEnd < 0 && i > 0 && Character.isDigit(tail.charAt(i - 1))) {
                wEnd = i;
            } else if (c == 'h' && wEnd > 0 && i > wEnd + 1 && Character.isDigit(tail.charAt(i - 1))) {
                hStart = i;
                break;
            }
        }
        if (wEnd < 0 || hStart < 0) {
            return null;
        }
        try {
            int w = Integer.parseInt(tail.substring(0, wEnd));
            int h = Integer.parseInt(tail.substring(wEnd + 1, hStart));
            return (w > 0 && h > 0) ? new int[]{w, h} : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** uri query 里的 {@code player_width/player_height}（任一缺失返回 null）。 */
    private static int[] playerSizeFromQuery(String uri) {
        int q = uri.indexOf('?');
        if (q < 0) {
            return null;
        }
        int w = queryInt(uri, q, "player_width");
        int h = queryInt(uri, q, "player_height");
        return (w > 0 && h > 0) ? new int[]{w, h} : null;
    }

    /** 在 query 段里找 {@code key=<数字>}，找不到返回 -1。 */
    private static int queryInt(String uri, int qStart, String key) {
        int i = qStart;
        int n = uri.length();
        while (i < n) {
            int eq = uri.indexOf('=', i);
            if (eq < 0) {
                return -1;
            }
            int amp = uri.indexOf('&', eq);
            int end = amp < 0 ? n : amp;
            int nameStart = uri.lastIndexOf('&', eq);
            nameStart = nameStart < qStart ? qStart + 1 : nameStart + 1;
            if (uri.regionMatches(nameStart, key, 0, key.length())
                    && eq - nameStart == key.length()) {
                try {
                    return Integer.parseInt(uri.substring(eq + 1, end).trim());
                } catch (Throwable t) {
                    return -1;
                }
            }
            if (amp < 0) {
                return -1;
            }
            i = amp + 1;
        }
        return -1;
    }

    private static int asInt(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : -1;
    }

    private static String asString(Object o) {
        return o instanceof String ? (String) o : null;
    }

    /**
     * 一次性现场探针：把前 {@link #PROBE_CARDS} 张卡的判据原料原样打出来。
     *
     * <p>为什么需要：竖屏识别是**从数据形状反推**的，服务端给国际版下发的字段集只有现场
     * 知道。没有这几行，「只改了 3 张」既可能是判据太严，也可能是这批本来就只 3 张竖屏，
     * 用户和日志都分不清——这轮就直接吃过一次亏（上一版没有判据，用户看到的是「全被强制」）。
     */
    private void probePortrait(Object card, String uri, int idx) {
        if (idx >= PROBE_CARDS || probeLogged.get()) {
            return;
        }
        String type = asString(FeedItems.readJson(card, "card_type"));
        String gotoV = asString(FeedItems.readJson(card, "card_goto"));
        String cover = firstNonEmpty(card, "cover");
        int[] cs = coverSize(cover);
        int[] ps = uri == null ? null : playerSizeFromQuery(uri);
        Verdict v = uri == null ? new Verdict(false, "no uri")
                : (uri.startsWith(VIDEO_PREFIX) ? portraitVerdict(card, uri)
                : new Verdict(uri.startsWith(STORY_PREFIX), "already " + shortPrefix(uri)));
        api.info("feedportrait: probe[" + idx + "] type=" + type + " goto=" + gotoV
                + " cls=" + card.getClass().getSimpleName()
                + " cover=" + (cs == null ? "?" : cs[0] + "x" + cs[1])
                + " player=" + (ps == null ? "?" : ps[0] + "x" + ps[1])
                + " storyIcon=" + (FeedItems.readJson(card, "story_card_icon") != null)
                + " uri=" + (uri == null ? "null" : shortPrefix(uri))
                + " => " + (v.portrait ? "PORTRAIT" : "landscape") + " (" + v.why + ")");
    }

    private static String shortPrefix(String uri) {
        int q = uri.indexOf('?');
        String p = q < 0 ? uri : uri.substring(0, q);
        return p.length() > 48 ? p.substring(0, 48) + "…" : p;
    }

    /**
     * ⑤的附加项：给被改写成竖屏的卡补一个「竖屏」角标文字。
     *
     * <p>宿主这一代卡片的角标文字在 {@code rcmd_reason_style.text} / {@code
     * left_bottom_rcmd_reason_style.text}（与②清理时清的是同一个字段），所以写回同一个位置
     * 就是「让这一行显示竖屏」——②能把它清空并让圆角框继续画，⑤就能把它写回去。
     *
     * <p>**只在对象本来就在的时候生效**：对象不存在说明服务端没给这张卡配理由行，
     * 光写 {@code text} 造不出容器（②那一轮的 A/B 已经证明这行整体渲不渲染由对象决定，
     * 见 #REASON_KEYS）。所以这里静默跳过，不假装造得出来。
     */
    private void applyPortraitBadge(Object card) {
        boolean found = false;
        boolean wrote = false;
        for (String key : REASON_KEYS) {
            Object tag = FeedItems.readJson(card, key);
            if (tag == null) {
                continue;
            }
            found = true;
            if (FeedItems.writeJson(tag, "text", "竖屏")) {
                wrote = true;
            }
        }
        if (badgeDiag.compareAndSet(false, true)) {
            api.info("feedportrait: badge found=" + found + " wrote=" + wrote
                    + " (found=false means this card carries no reason object to host the text;"
                    + " found=true but wrote=false means the object has no writable `text`)");
        }
    }

    /**
     * 顶栏头像入口的种子：记下**这一批第一张卡**的竖屏路由。
     *
     * <p>必须在③/⑤改写之前跑：③开着时卡片自己的路由已被换成横屏，但用户点顶栏头像要的
     * 仍是竖屏，所以桥里存的必须是改写前的原值。
     *
     * <p>两级取法，顺序不能反：
     *  1. 先找服务端真下发的 {@code bilibili://story/<id>}——原值最可信，它的 id 段本来
     *     就是竖屏页认的那一个。
     *  2. 一张都没有（国际版很可能全给 {@code bilibili://video/<id>}）时，拿这一批第一张
     *     video 卡的 id 段**合成**一条 story 路由。合成不是猜：③已用同一组 id 段把
     *     story→video 跑通过（同一个 aid 落在横屏页），⑤再用它反向跑，说明这一段的 id
     *     在两种播放器之间是同一个东西（PITFALLS #40 的实测结论）。
     *     若不合成，⑤不开的时候头像入口就永远没有种子——而它恰恰是用户最常开的那个开关。
     */
    private void rememberPortraitSeed(List<?> items) {
        String videoFallback = null;
        for (int i = 0; i < items.size(); i++) {
            Object card = FeedItems.cardOf(items.get(i));
            Object v = FeedItems.readJson(card, "uri");
            if (!(v instanceof String)) {
                continue;
            }
            String uri = (String) v;
            if (uri.startsWith(STORY_PREFIX)) {
                PortraitBridge.remember(uri, true);
                logSeedBranch(uri, "server-delivered (authoritative)");
                return;
            }
            if (videoFallback == null && uri.startsWith(VIDEO_PREFIX)) {
                videoFallback = STORY_PREFIX + idSegment(uri, VIDEO_PREFIX);
            }
        }
        if (videoFallback != null) {
            PortraitBridge.remember(videoFallback);
            logSeedBranch(videoFallback, "synthesised from the first video card's id");
        }
    }

    /**
     * 种子来源必须落日志：「服务端真下发」与「自己合成」故障时处置完全不同（前者是宿主没给
     * 入口，后者是那个 id 可能不被竖屏页认）。判据探针只覆盖前 {@link #PROBE_CARDS} 张卡、
     * 种子扫描却覆盖整批，所以日志里没见过 story 路由 ≠ 这批没有——这条就是把推断换成读数。
     */
    private void logSeedBranch(String uri, String how) {
        if (!seedDiag.compareAndSet(false, true)) {
            return;
        }
        api.info("feedportrait: story seed " + how + " -> " + shortPrefix(uri));
    }
}
