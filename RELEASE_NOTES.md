# BiliTamer Release notes

## v1.9.18

* **头像 →「我的」在 6.10.0 回到 MainActivityV2 分页内 / The avatar now opens Mine inside the MainActivityV2 pager on 6.10.0**: 隐藏「我的」后点头像原先只能落到 `GeneralActivity` 独立壳（下半页入口点不动）；根因是 6.10.0 上四级派发候选全漂。本版重锚宿主的「按路由切底栏页」动作：`qmv0(String,int,LinkedHashMap,boolean,int)`（`PageRouterAction`）经 `HomeFrameViewModel.A0(y47)` 投递，与宿主自己的头像点击逐位一致，切的是 `a350.a` 底栏选中态，底栏画不画「我的」都照切；同时撤回误判的 `cbi1` 候选（实机派发不动页，它只置顶栏 `isClicked`）。这样「我的」页在宿主 pager 里打开，下半区按钮恢复可用。
  / Tapping the avatar after the Mine-tab hide used to land in the standalone `GeneralActivity` shell whose lower-half entries did not respond, because all four dispatch candidates had drifted on 6.10.0. This release re-anchors the host's own "switch bottom-tab page by route" action: `qmv0(String,int,LinkedHashMap,boolean,int)` (`PageRouterAction`) dispatched through `HomeFrameViewModel.A0(y47)`, matching the host's own avatar click exactly — it flips the `a350.a` bottom-tab selection whether or not the bar draws Mine. The mistaken `cbi1` candidate (it only sets the top-tab `isClicked` flag and never switched pages on device) is removed. Mine now opens inside the host pager and its lower-half entries work again.
* **验证状态 / Verified status**: 荣耀 LDY-AN00 / 宿主 6.10.0 真机（rmMine=true + rmMsg=true）：点顶栏头像 → 日志 `homeux: avatar -> host route action HomeFrameViewModel.A0(qmv0 "bilibili://user_center/mine?bottom_tab_id=我的Bottom")`，仍停在 `MainActivityV2` 并显示「我的」页（底栏 首页/关注 两格）；点下半区「历史记录」进入 `UserPortraitVertexActivity`，可点。
  / On the Honor at host 6.10.0 (rmMine=true, rmMsg=true): tapping the avatar logs `homeux: avatar -> host route action HomeFrameViewModel.A0(qmv0 "bilibili://user_center/mine?bottom_tab_id=我的Bottom")`, stays in `MainActivityV2` showing the Mine page (bar has 首页/关注), and tapping 历史记录 in the lower half opens `UserPortraitVertexActivity`.

## v1.9.16

* **底栏隐藏「我的」在 6.10.0 复活 / The Mine-tab hide works again on 6.10.0**: 根因是 R8 把底栏容器 Compose 函数从 `bottomtab` 包挪成了顶层扁平名 `yy40`（签名形状没变），旧代码按类名候选 + 写死「11 参 / List 在 arg1」去认，认不到就整条渲染级隐藏静默不装。现改为按形状匹配（有 List 参 + Composer 参即挂）、钩子内按发现阶段锁定的元素类认列表，并加一次性诊断：挂上但认不出列表时会把参数实类打出来，漂移不再静默。数据层仍保留「我的」pager 页。
  / Root cause: R8 moved the bottom-tab container composable out of the `bottomtab` package to the flat top-level name `yy40` (same signature shape), and the old code matched it by class-name candidates plus a hardcoded "11 args / List at arg1", so when the name missed the whole render-level leg silently failed to install. It now matches by shape (any method carrying a List param and a Composer param), identifies the list inside the hook by the element class locked during discovery, and logs a one-shot diagnostic with the real argument classes if it ever installs but recognizes nothing — drift is no longer silent. The data layer still keeps the Mine pager page.
* **头像入口维持深链 / The avatar entry stays on the deep link**: 隐藏后点头像走 `bilibili://user_center/mine`，由 exported、真名的 `IntentHandlerActivity` 接住落到 `GeneralActivity`，页面内容完整（等级/大会员/硬币/动态关注粉丝/会员中心/离线缓存/历史/收藏/创作中心/发布/稿件管理/钱包/设置都在），只没有底栏；这与隐藏前一致，不是本版回归。6.10.0 上原生派发四级全灭，重新锚定混淆类不划算，按用户决定维持深链。
  / After the hide, tapping the avatar goes through `bilibili://user_center/mine`, caught by the exported, real-named `IntentHandlerActivity` and landed in `GeneralActivity`: content complete (level, premium, coins, dynamics/follows/fans, membership centre, offline cache, history, favourites, creation centre, upload, draft management, wallet, settings) with no bottom bar — the same as before the hide, not a regression of this release. All four native dispatch levels are dead on 6.10.0 and re-anchoring obfuscated classes is not worth it; per the user's decision the deep link stays.
* **验证状态 / Verified status**: 荣耀 LDY-AN00 / 宿主 6.10.0 真机：日志 `render filter hook ok -> yy40.a(...)` 与 `render hides mine tab (bar 3->2, data keeps 2)`；截图底栏只剩 首页/关注（消息、我的均不可见），首页高亮与 feed 正常，返回干净，无 FATAL/ANR。
  / On the Honor at host 6.10.0: the log shows `render filter hook ok -> yy40.a(...)` and `render hides mine tab (bar 3->2, data keeps 2)`; the screenshot shows the bar reduced to 首页/关注 (消息 and 我的 both invisible), home highlight and feed normal, clean back navigation, no FATAL/ANR.

## v1.9.15

* **两个竖屏开关在界面上互斥置灰 / The two portrait switches are now mutually exclusive in the UI**: 「禁止竖屏播放器」开着时，「首页竖屏视频强制竖屏播放」与「竖屏」角标两项置灰不可点（标题变浅灰、开关变灰），关掉前者即恢复。运行时本来就是它让位，界面现在把这件事说出来。
  / With 「No portrait player」 on, the force-portrait and portrait-badge switches grey out and become unclickable; turning it off restores them. The runtime already let those two lose — the UI now says so.
* **禁竖屏在 6.10.0 上为何像没生效 / Why 「No portrait player」 looks inert on 6.10.0**: 它没坏——代码自 v1.9.13 未动、分发上它优先于强制竖屏；是这台宿主的服务端一条 `bilibili://story/` 路由都没下发（全量采集日志 0 次改写、39 条探针 0 条 story），首页 6 张卡点进去 6/6 都落横屏详情页、0 次进竖屏播放器。无东西可改，空转无害。
  / Not broken — unchanged since v1.9.13 and preferred by the dispatch; this host's server simply delivers no `bilibili://story/` routes (zero rewrites in the whole captured log, zero story routes in 39 probes), and all six tapped feed cards landed in the landscape detail page. It has nothing to rewrite, so idling is harmless.
* **验证状态 / Verified status**: 荣耀 LDY-AN00 / 宿主 6.10.0 真机 A/B：「禁止竖屏播放器」开着时两项 `enabled=false`（截图确认标题浅灰、开关灰），关掉后两项 `enabled=true`；「头像进竖屏模式」按设计独立、未跟着置灰。
  / Device A/B on the Honor at host 6.10.0: with 「No portrait player」 on both read `enabled=false` (screenshot confirms the greyed title and switch), with it off both read `enabled=true`. 「Avatar opens portrait mode」 stays independent by design.

## v1.9.14

* **竖屏播放（三项，默认全关）/ Portrait playback (three switches, all off)**: 顶栏头像可改为进宿主的竖屏播放器（而不是「我的」）；首页竖屏稿件可强制走竖屏播放器、横屏稿件一律不动；被改写的卡可补回「竖屏」角标。竖屏判据取封面裁剪段真实宽高，其次播放器宽高，再次 story 标记，判不出来就不改写。
  / The avatar can open the host's story player instead of Mine; portrait feed cards can be forced into it while landscape cards are left alone; rewritten cards can get the "portrait" label back. Portrait is decided from the cover's real crop size, then the player dimensions, then story markers — no verdict means no rewrite.
* **验证状态 / Verified status**: 6.10.0 上 5 次冷启动实测：判据真正生效的是第 2 级播放器宽高——一批 11 张卡里改写 0~3 张竖屏稿、横屏一律不动；第 1 级封面裁剪段在 39 条探针行上**全部**读不到值，第 4 级 story 标记因宿主把那个图标放在 `goto_icon` 而非 `story_card_icon` 而**结构性打不响**；角标本宿主 `found=false`，如实空转；头像种子实测为「拿第一张 video 卡的 id 合成」那一级。**仍未验**：点头像是否真进竖屏页、能否上下滑，以及合成 id 是否被竖屏页接受。
  / Five cold starts on 6.10.0 measured the verdict levels: **level 2, the player dimensions, is what actually operates** — of the 11 cards in a batch, 0-3 portrait ones are rewritten while every landscape card is left alone. Level 1 (cover crop) reads nothing on all 39 probe lines, and level 4 (story markers) **cannot fire by construction** because this host carries that icon under `goto_icon` rather than `story_card_icon`. The badge reports `found=false` here and honestly no-ops, and the avatar seed is now measured rather than inferred to come from synthesising the first video card's id. **Still unverified**: whether tapping the avatar really opens the story player and swipes, i.e. whether that synthesised id is accepted.
* **致谢 / Credit**: 感谢 @1812z 提出 [PR #17](https://github.com/mengwuzhuanshou/BiliTamer/pull/17)，竖屏播放器投递、四级判据与种子桥的思路全部采纳；其「manifest 里没有 exported 通用中转」一条在 6.10.0 上被 `cmd package query-activities` 测伪，投递改为以路由解析为主路、显式组件名为兜底，细节见 PITFALLS #61。
  / Thanks to @1812z for [PR #17](https://github.com/mengwuzhuanshou/BiliTamer/pull/17); its story-player delivery, four-level verdict and seed bridge are all kept. Its claim that no exported `bilibili://` relay exists was disproved on 6.10.0 by `cmd package query-activities`, so delivery now leads with the route resolver and falls back to the explicit component — see PITFALLS #61.

## v1.9.13

* **进主页底栏不再干等两三秒 / Bottom bar settles with the first screen instead of 2-3 s in**: 底栏删 tab 与 khome 模型发现原先各排一个盲等的一次性定时器（3000ms / 首探 2500ms）——钩子本身在 `onPackageReady` 就装好了，晚的是我们自己排的表；现改为事件驱动，VM 构造返回即同步探一次，未就绪才按 500ms×60 补试。荣耀 6.10.0 实测（基线 1.9.12 八次冷启动 vs 修后 1.9.14 五次）：`filter armed` 由 +2513~2538ms 降至 **+510~517ms**，底栏真正变化由 +3092~7974ms 降至 **+540~581ms**。
  / The tab-removal and khome legs used to sit on blind one-shot timers (3000 ms / first probe at 2500 ms) although the hooks are installed in `onPackageReady`; both are now event-driven — probe synchronously when the view model constructor returns, retrying every 500 ms up to 30 s only if the list is genuinely unpublished. Measured on the Honor device at host 6.10.0 (eight baseline cold starts on 1.9.12 against five on 1.9.14): arming drops from +2513~2538 ms to **+510~517 ms**, and the bar actually changes from +3092~7974 ms to **+540~581 ms**.
* **致谢 / Credit**: 感谢 @tale12 提出 [PR #16](https://github.com/mengwuzhuanshou/BiliTamer/pull/16)，指出「晚的不是钩子，是我们自己排的定时器」，其事件化首探、fragment 就绪门、模型字段「不存在 vs 还没填」三处改动全部采纳。因 PR 基线是 v1.9.10 而 `HomeUxHooks` 已在 v1.9.11/12 为 6.9.0 重锚，未合 patch，改按本仓既有写法（`api.postDelayed` + 计数封顶 + 放弃即告警，与 ip/home/dm 三族同一把尺）重新实现。
  / Thanks to @tale12 for [PR #16](https://github.com/mengwuzhuanshou/BiliTamer/pull/16), which identified that the delay came from our own timers rather than from late hooks; its synchronous first probe, fragment-readiness gate and "field absent vs not yet filled" distinction are all kept. The patch was not merged (its base is v1.9.10 while `HomeUxHooks` was re-anchored for 6.9.0 in v1.9.11/12); it was reimplemented in this repo's existing idiom.

## v1.9.12

* **视频内弹幕误伤修复 / In-video danmaku no longer trimmed**: 6.9.0 写点的服务族自判只过了「家族」这道门，没走拦截器入口的同一把尺 `isArmedCall`——viewunite 族的 `ViewProgress`/`AIRelateAsync` 因此绕过「仅 View 武装」的方法门被改写身份，服务端按国内端把弹幕池裁空。现在写点自判与入口判定共用 `isArmedCall`；真机 A/B：旧包评论视频弹幕全灭，本版恢复，原有净化开关不回退。
  / The write-point self-scope now uses the same `isArmedCall` gate as the interceptor entry; `ViewProgress`/`AIRelateAsync` of the viewunite family are no longer identity-rewritten, so the server stops trimming the danmaku pool. Device A/B: danmaku gone with the old build, back with this one.
* **评论区 IP 属地全场景复测 / Comment IP location re-verified end-to-end**: 热门/按时间/翻页、楼中楼、动态详情、空间页、冷启动首条视频首屏评论逐项真机复测，IP 属地均正常显示，日志「scoped rewrite armed」与「grpc bin header rewritten」同毫秒配对；REST 读评论列表在 6.9.0 已不存在（列表全走 gRPC），写类接口不在定域改写范围。本环境未复现「偶尔不显示」，残余概率按 README 既有口径归服务端策略。
  / Verified on device across hot/time sort, pagination, reply threads, dynamic detail, space page and cold-start first comment; arming and rewriting pair in the same millisecond. Comment list reads are gRPC-only on 6.9.0. The reported intermittent absence was not reproducible in this environment; per README it remains a server-policy matter.
* **首页不自动刷新对齐国内版双层实现 / No auto-refresh now mirrors the domestic two-layer design**: 第一层挂宿主原生 `PegasusAutoRefreshMode`——getter 恒返回 `MODE_USER_CLOSE`、吞掉配置回写（国内 9.22.0 同一机制，国际版 6.9.0 同架构 `ma61`/`ka61`）；第二层保留 `PegasusViewModel` 桥拦截 `FLUSH_ON_BACK_PRESS`/`AUTO_BACK_*`（仅已有内容时，空状态放行以免回收后首屏空白）。真机验收：首页按返回不刷新，下拉/切 tab 照常刷新；本账号服务端未下发自动刷新阈值时第一层处于休眠，实际生效为第二层。
  / Layer 1 hooks the native mode service to `MODE_USER_CLOSE`; layer 2 keeps the view-model bridge veto for back-press/auto-back flushes with an empty-state guard. Back press no longer reloads the feed; pull-down and tab switches still refresh. When the server sends no auto-refresh thresholds the first layer stays dormant and the veto layer does the work.

## v1.9.11

* **6.9.0 全量重挂锚 / Re-anchored across 6.9.0**: feed 解析三件套、首页布局与不自动刷新、听完守卫、直播后台门、解码与 fnval 锚点全部按角色/形状重新定位（6.9.0 混淆名整体扁平化，不再认类名），真机验收 feed 刷新/加载更多批批 firing、各改写腿 ok 行齐备。
* **评论/空间页 IP 属地限定改写在 6.9.0 复活 / Scoped IP rewrite works on 6.9.0 again**: moss 二进制头提供者改成了 suspend 协程，写点落在一元 RPC 同步窗 resume 之后且跨线程，旧 ThreadLocal scope 标记过不去⇒armed 却恒不 rewritten；现在写点拿自持描述符自解析服务族自判，评论 reply v1/v2 与 View/Player 的 fired 与 rewritten 同毫秒配对验收（330→331 / 302→303 字节）。
* **REST 参数腿兜底挂基类 / REST params leg falls back to the base class**: okretro 参数基类在 6.9.0 改名且 intercept 移进基类，原子类独查找法静默空转；参数改写兜底挂基类 addCommonParam(Map)，定域改认拦截器腿记下的 URL ThreadLocal，空间页/评论 REST 的 map 改写不再悬空。

## v1.9.10

* **6.8.0 全量重挂锚 / Re-anchored across 6.8.0**: 宿主 6.8.0 上五处漂移锚点重新定位——头像进「我的」的路由/选中动作（`KK1.g`/`KK1.c`）、fnval 位（`JQ1.a`）、默认音轨构建（`MediaResource.G(int,int)`，杜比/无损字段改按类型声明序认）、听完守卫（`UQ1.m`）、直播后台播放门（`XX.e$b/$c.o1`）。
* **头像入口与历史记录修复 / Avatar entry & history fixed**: 隐藏「我的」后点头像不再落深链独立壳（壳内路由未激活导致按钮全失效、历史页空白原地跳转），改走真实 tab 选中总线，真机验证我的页按钮与历史条目起播均正常。
* **同时包含未单独发布的 v1.9.9 / Also covers the unreleased v1.9.9**: 视频内弹幕恢复——详情页 viewunite 族只武装 `View` 一个方法，取流族照常全武装，锁区视频能开能播且弹幕不被服务端裁掉。

## v1.9.9

* **视频弹幕回来了 / In-video danmaku is back**: 详情页那一族只武装 `View` 一个方法（`AIRelateAsync`
  与 `ViewProgress` 里有一个会按国内端把弹幕池裁掉），取流族照常全武装，IP 属地与锁区解锁两件事都不掉。

## v1.9.8

* **这一页同时覆盖 1.9.4–1.9.7 / This page also covers 1.9.4–1.9.7**: 那四版只在测试机上滚过、没有单独发布，
  内容一并随本版出：国际版 6.7.1 全量重挂锚、历史记录服务进身份改写名单、详情页广告族新增一个开关，
  外加两处工程收尾（删掉已漂移的直播门控探针；构建入口先清空 class 输出目录，被删掉的匿名内部类不再进包）。
* **6.7.1 全量重新挂锚 / Re-anchored across 6.7.1**: 离线缓存的取流地址跟着换到下载器实现类的两个 enqueue
  首参（原先挂的 `onStartCommand` 与 spec 构造器在 6.7.1 上一次都不再走），直播后台播放门、首页推荐卡族与
  不自动刷新入口、fnval 位、听完守卫改按角色验收，各功能开关的开／关两腿（含总闸基线）真机各跑一遍；
  底栏隐藏「我的」在 6.7.1 的渲染层锚点也修了漂移。
* **历史记录不再整条标「稿件失效」/ The history service joined the rewrite scope**: `svc=History` 之前没进
  定域改写名单，真机开／关两腿各跑一遍，关掉后失效标记立刻回来。
* **详情页广告族归到一个开关 / The detail-page ad family is now one switch**: 播放器下方商品卡改挂在
  `CM.hasCmUnderPlayer()` 的返回值上（原先挂的两处回包回调在 6.7.1 上根本收不到稿件详情），同一条开关
  也管简介区楼层广告与「视频提及」里的游戏推广卡（只摘 `MENTION_TYPE_GAME`，UP 自己的课程／充电链接不动）。
* **配置投递修三处 / Three config-delivery fixes**: 宿主回前台就重读文件通道（不必再等冷启动）、应用成功后
  回一条投递回执让界面把「已保存」和「宿主真的用上了」分开说、conf 路径改按当前用户区与宿主包名拼——
  应用分身／安全文件夹／工作资料里「改了不生效、给了 root 也没用」正是这第三处造成的。
* **root/shell 兜底换了落点并加了两道锁 / The root/shell fallback moved and got two locks**: KSU 域在宿主
  files 能删不能建，原来那份兜底等于没有，现在先落 `/data/local/tmp`（写完切回前台即生效，非 root 也能
  `adb push`）；正因为那里世界可写，读侧要求 `conf_key` 防伪键、且只在没有可信副本压得住它时才采纳，
  兜底成败也一并挂进设置页状态行并写 logcat。

## v1.9.3

* **官方下发的地址不再被扔掉 / The URLs Bilibili handed out are no longer discarded**: 国内档原先按
  「国内节点表」筛选 playurl 下发的地址，真机一次播放下发的 cosov（41 条流）与 akamai（12 条流）
  两条全被丢弃，候选于是 100% 变成「拿海外签名问大陆节点」，其中三个大陆镜像在本机连 DNS 记录都没有；
  现在任何模式都保留下发原址，并让它们排在换节点派生的地址之前。/ Mainland mode no longer drops the
  delivered URLs; they stay at the head of every candidate list.
* **本机连不上的节点跨进程记账，只降级不删候选 / Nodes this machine cannot reach are remembered — demoted, never deleted**:
  基线里 19 条 `out=0 disk=0 net=0` 全来自「DNS 查不到名字 / 连接被拒」这类链路侧失败，旧写法只在进程内退避，
  每次起播重新撞一遍同样的死节点（首字节 max 2962 ms）；现在同一网络里攒够两次就把它挪到队尾，账本落在宿主
  files 目录、以本机网络身份为键（被动读一次网卡，不监听、不轮询），十分钟 TTL 自愈，
  节点交付过字节立刻销账；播放器中途挂断的那几次连不上也照样记账，不再白撞。/ Two link-side failures move a
  node to the tail, keyed by the machine's own network identity so a network change invalidates the ledger on its
  own; candidates are only re-ordered, never removed.
* **两个进程记的账现在真的会相加 / The two processes now add up to the same count**: 落盘前那趟读盘合并按「谁的
  时刻新听谁的整笔」覆盖，另一个进程较小的计数会把刚写下的降级进度顶回去，两次失败因此永远凑不齐门槛；现在
  「叫不应」和「空转」各按自己最新的一笔合并。/ Each counter merges by its own timestamp, so a later process
  continues the other's count instead of overwriting it.
* **拨通了不吭声也算节点的问题 / A node that takes the call but never answers is charged too**: 首字节超时原先
  只在进程内退避，每次起播照样重新撞一遍那个不吭声的地址；现在同一网络里三次这样的空转同样把它挪到队尾。
  4xx 与 416 不进这本账——缺一个文件不该让整台机器在所有视频里被降级。/ Three zero-byte idle tries demote a node
  as well, while HTTP errors stay out of the ledger.
* **重连不再把退避记忆清零 / A reconnect no longer wipes the backoff memory**: 解析器原先按「路径＋签名」缓存，
  而播放器每重连一次就把整套 query 重签，于是几乎每次重连都新建一个解析器，刚学到的退避与封禁跟着旧的一起被
  淘汰；现在按文件路径复用同一个解析器，只把拨号用的签名换成刚下发的。/ Resolvers are cached by file path now,
  so backoff survives reconnects while the signature used for dialling is refreshed.
* **412/429 之后三十秒内每条流只走一条连接 / A 412 or 429 drops every stream to one connection for 30 s**:
  限速信号说的是这台机器的总请求速率，不是某条地址的错，按节点退避只换掉被拒的那一条、其余七路照样撞，
  一次被拒容易放大成整批重连（界面上的 0 KB）；现在降速窗内窗口收成一块、探路与对冲都暂停，只降并发、不关加速。
  / The limit is charged globally for 30 s: the window collapses to one piece and probing/hedging pause, while
  acceleration itself stays on.
* **一批稿件在国际版又能看了 / A batch of videos is watchable again**: 「视频不见了哦」不是 IP 区域封锁
  （同一手机同一网络的其它客户端能播、PC 网页也能看），而是服务端按 `mobi_app` 裁剪这批稿件的下发；现在取稿件
  与取播放信息这两处（`bilibili.app.viewunite.v1` / `bilibili.app.playerunite.v1`）沿用 IP 属地那一份身份声明，
  定域到这两个服务，不开全局档。/ The detail and play-info RPCs now carry the same domestic identity the
  IP-label feature already uses, scoped to those two services rather than switching on global mode.

## v1.9.2

* **起播卡 0 KB/s 的两条根因都收掉了 / Both causes of the 0 KB/s startup stall are fixed**: 一是代理
  同时在流的上限只有 12，而真机播放器的并行 range 连接会冲到 13，一被打满就 503 拒客，播放器并不
  优雅回落而是整批拆连重连、重连又叠在没排干的旧连接上再次越过上限，形成「0 KB、偶尔跳 2 KB、隔几秒
  才自愈」的正反馈——上限提到 64，真正的上游并发本就由下载器的并发闸把关，这里只兜底防泄漏；二是节点
  空响应的封禁在进程内永不过期，宿主主进程连跑两天会把可用节点越缩越少直到代理被饿死（只有强停重启才
  恢复），现在给每次 strike 记时间戳、按 120 秒时效惰性淘汰，长命进程能自愈。/ The stream cap of 12
  tripped the player's own reconnect loop (raised to 64), and empty-reply node bans never expired
  in-process (now a 120 s strike TTL).
* **干净卡片偶尔仍吃掉上传者名字 / Clean cards no longer drop the uploader name**: 带角标那代小卡的
  底部名字行读的是 `desc` 而不是 `args.up_name`，服务端把名字放进 up_name、把这一行让给角标时 desc
  是空的，只清角标文字会让这行既无角标也无名字；现在清完角标把 up_name 回填进 desc，名字落回它本来
  的槽位。/ The badged card's name row reads `desc`, not `args.up_name`; after clearing the badge we
  now backfill `desc` from `up_name` so the name returns.

## v1.9.1

* **干净卡片不再把上传者名字一起清掉 / Clean cards keep the uploader name**: 「推荐理由」那族数据原先
  整对象置 null，而宿主把这个对象同时当作「名字行要不要渲染」的信号，于是标签和名字一起消失；现在
  保留对象、只清里面的文字与配色，实机开启轮 6/6 张卡名字都在、屏上「××万点赞」这类标签一条不剩。
  / The reason-tag object doubled as the host's signal to draw the name row, so nulling it removed the
  name too; now only its text and colors are cleared.
* **投递失败看得见 / A failed config delivery is now visible**: 设置页原先在拉起宿主**之前**就显示
  「已保存，正在拉起」，拉起被 ROM 拦下时用户读到的是「开关不生效」；现在这一步的失败原因直接印在
  状态行和 Toast 上，并给出一条不依赖模块拉起的手动重挂路径（彻底退出 B 站再打开一次）。同一轮
  顺手删掉了首页那组早已用完的反编译探针，它每次启动打几十行、恰好把那行供人自查的 `confSrc=`
  冲出日志。/ Save no longer claims a delivery it did not complete; the reason and a manual fallback
  are shown, and the spent home-screen RE probe that drowned the self-check line is gone.
* **配置代次单调化 / Config generation is now monotonic**: 保存代次从「取当前时刻」改为
  「取当前时刻与已有最大代次 + 1 的较大者」，系统时钟回拨（换机、恢复备份、手动改时间）不会再让此后
  每一次保存都被宿主判成陈旧配置而永久丢弃。/ Generation is `max(now, last+1)`, so a clock set
  backwards can no longer make every later save look stale to the host.

## v1.9.0

* **起播不再先跑一趟探路 / Startup no longer waits for a probe round trip**: v1.8.0 把「问 1 个字节」的探路
  串在起播请求之前，首字节成了两段往返相加，候选全黑时还要把探路预算等满；现在第一条候选立刻开流、
  探路只在旁边问「还有谁活着、文件多大」（桌面回归 631→306 ms、929→5 ms）。剩下的快慢就看节点给字节有多快。
  / The first candidate now streams immediately while probing runs alongside it, so startup pays one
  round trip instead of two.
* **新增两个开关 / Two new switches**: 「关闭大卡片」（`feed_no_large_card`，按卡片类型名移除
  占满整屏宽度的轮播卡/大封面卡/内联播放卡，双列小卡一张不动；实测它与「只展示 UGC」重叠，
  但那条会连直播卡和广告卡一起删，这条只管大卡）与「干掉云视听小电视」
  （`player_no_activity_meta`，清空弹幕回包里的 `activity_meta` 活动浮层素材，移植自 MBGA）；
  均出厂默认关。/ A big-card remover keyed on card type, and a switch clearing the dm reply's
  `activity_meta` activity-overlay payload; both off by default.
* **「干掉云视听小电视」只证到清空、未证到界面消失 / clearing proven, disappearance not**:
  挂点、命中、清空三步有实机日志，而浮层从屏上消失要在活动期拿同一稿件肉眼 A/B，本版不声称已证。
  / The hook fires and clears a real payload; the visual removal still needs an on-device A/B.

## v1.8.0

* **首页推荐流清洗三项（移植自 MBGA）/ Three feed-cleanup switches ported from MBGA**:
  只展示 UGC（`cardGoto≠av` 的官方合集/活动/直播整卡移除）、干净的视频卡片（去推荐理由
  与竖屏角标，UP 入口沿用宿主自己的名字行）、禁止竖屏播放器（卡片路由 `bilibili://story/<id>`
  改写为横屏播放页自己的最小路由 `bilibili://video/<id>`）；三项都会改变首页内容，出厂默认关。
  / UGC-only feed, clean video cards and no-portrait-player switches, all off by default.
* **6.6.0 的卡片载体已实机取证 / The 6.6.0 card carrier is now proven on device**:
  推荐流列表元素是 gson 直解、协议名齐全的混淆类（每种 `card_type` 一个类），旧版
  `BasicIndexItem`/`SmallCoverV2Item` 那套读写与点击链路口径都已失效；三项因此统一挂在
  同一个协议解析出口、按 `@SerializedName` 定位与写回，实机 A/B 三项各自读数通过。
  / Feed items are gson-built obfuscated classes, one per card type; all three switches act at
  one parse exit via protocol names, verified with on-device A/B runs.
* **两处失败模式做进了实现 / Two failure modes are designed in**: 只展示 UGC 带 fail-open
  （整批都不匹配判据时不过滤并告警一次，附 cardGoto 直方图）；禁止竖屏播放器只保留 id、
  丢掉卡片自带的预载参数段——带着它会让横屏播放页在启动时崩掉宿主（PITFALLS #40），
  因此这一项只保留实测生效的数据层一路，6.4.0/6.5.0 那条 `BasicIndexItem.getUri` 兜底已撤
  （拿不到实机读数、同形改写又会崩，等于把未知风险留在包里），老宿主上它会静默不生效。
  / The UGC filter fails open with a one-shot histogram, and the player rewrite keeps only the
  id because the card's own preload query crashes the landscape player (PITFALLS #40).
* **多线程加速的两处实机问题 / Two on-device accel fixes**: 起播不再卡在 0 KB——首字节不再等
  「一整块 256 KiB 先下完」，改成先用 1 个字节问出活着的节点、再在一条连接上边收边吐（每口
  ≤64 KiB），并发 6–8 条播放流也不再互相抢光并发许可；拖回看过的区间不再重新加载——块清单
  原先只在连接关闭时落盘，播放中途进程被杀就没有清单可读，现在每 8 MiB 落一次，实机重开同一条
  视频的读数是 `disk=1207864 net=0`。 / The first byte no longer waits for a whole 256 KiB piece,
  and the block index is flushed every 8 MiB instead of only when a connection closes.
* **签名密钥已更换，需要卸载重装 / New signing key, uninstall first**: 本版用新密钥签名，与
  1.7.x 及更早版本不同源，原地升级会被系统拒绝（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），
  请先卸载旧版再装本版；卸载会清掉模块自己保存的开关设置，装好后重新勾一遍即可。
  / This build is signed with a new key, so updating in place is rejected — uninstall the old
  version first, then install; module settings are cleared by the uninstall.

## v1.7.14

* **首页直播板块解锁 / Home live channel unlocked**: 国际版服务端按身份把顶栏「直播」那一格裁掉了，
  模块在「标题」与「页面」共用的那个收口处把它补回去，追加在末尾所以既有页的下标一个都不动，
  点「直播」进的就是直播流 / The server drops the live tab from the home top bar for the intl
  identity; the module re-adds it at the single funnel that feeds both the titles and the pager
  pages, appended last so existing page indices stay untouched.
* **点头像进「我的」修好 / Avatar now opens the Mine page**: 6.6.0 起底栏点击不走旧动作总线，
  模块改为直接投宿主自己那发「按深链切底栏页」的动作（匹配键从宿主下发的那格数据里现读，
  6.3.0–6.6.0 四版候选都在 apk 里逐个对读过），此前头像点开落到「动态」的那次几何错位一并修掉 /
  On 6.6.0 the bottom-bar click no longer goes through the old action bus, so the module now
  dispatches the host's own route-to-tab action; the earlier mis-tap that landed on the dynamic
  feed is fixed too.
* **评论区/主页 IP 属地 6.6.0 复核 + 自检日志改用真键名 / IP location re-verified on 6.6.0**:
  功能开/关各跑一轮实机对照（关闭时两个不同视频的属地标签都消失，开启时评论区与空间页正常显示属地），
  启动自检行现在打印 conf 的真实键名（`ip_location_enabled=` 而不是 `ip=`）/ On-device A/B on 6.6.0
  confirms the rewrite chain still delivers `location`, and the startup self-check line now prints
  the real conf key names so the log can't be copied into a conf file as a wrong key.

## v1.7.13

> 本版含未单独发布的 v1.7.12；1.7.11 及以下直接覆盖安装。
> Supersedes the never-published v1.7.12 — install directly over 1.7.11 or below.

* **适配国际版 6.6.0（9130300）/ Adapted to host 6.6.0**: 混淆锚点整族换名，每个落点都按「形状+角色」
  在 dex 里重定位、装机一行日志验收：fnval `kJ1.a`→`aK1.a`、听模式完成监听 `CE1.f`→`lK1.j`、
  feed 解析入口 `request.g`→`request.h`、直播后台门 `HX.c$b.q1()`→`JX.b$b.m1()`、
  gRPC 身份描述符族 `kr1.*`→`xr1.*`。旧名多数已被 R8 复用成无关类，故候选一律过形状校验；
  同时删掉 6.5.0 起就已断死的三条身份兜底链（`ip1.h` 标记、`mq0.a/oq0.a`、`kr1.a/up1.a`）。
  / Anchors renamed as a whole family on 6.6.0; each re-located by shape+role and confirmed on
  device, dead legacy fallbacks removed.
* **多 CDN 加速的两处修复 / Accelerator: hole-in-stream and frozen-picture fixes**: 节点把**中段**
  子块截短时，旧代码仍跳到「计划」的下一个起点，响应体留下空洞（真机：播到中段花屏，拖一下进度条才好）；
  起播后某子块彻底失败时直接向上抛异常，而代理开口后抛异常等于把流砍尾（画面定格、进度条照走）。
  两处现在都「交付到事实边界，再从断点单连接续传到末尾」；候选全被退避挡光时兜底通道退回地址全集。
  桌面回归先复现两处错再修好，967 项断言全过。
  / A truncated middle piece used to leave a gap (mid-video artifacts) and a failed piece cut the
  stream off; both now resume from the real boundary on one connection.
* **首页不自动刷新拦对类型 / Home no-auto-refresh now vetoes the right flush**: 6.6.0 真正会发的自动
  刷新是 `FLUSH_ON_BACK_PRESS`（停在首页 tab 按返回键 → 整屏换推荐流），旧名单只拦 `AUTO_BACK_*`
  等于没拦。真机同一动作两侧各跑一次：关 → 首页 5 条标题全换（0 重合）；开 → `auto refresh blocked`
  且 5/5 与基线一致；手动下拉不受影响。名单维持显式四条（宿主的 `isUserRequest()` 会把双击 tab、
  底部刷新按钮误判成非用户请求）。机制与取证订正见 PITFALLS #35。
  / On 6.6.0 the flush that actually fires is `FLUSH_ON_BACK_PRESS`; verified on device by an A/B
  on the same gesture (off: feed fully replaced — on: blocked, titles identical).

## v1.7.11

> 本版包含未单独发布的 v1.7.10 全部变更；1.7.9 及以下用户直接安装本版。
> This release supersedes the never-published v1.7.10 — install directly over 1.7.9 or below.

* **修复：听完自动暂停在 6.5.0 听视频上不生效 / Fixed: pause-after-listen now works on
  6.5.0 listen mode**: 旧实现挂在播放器的完成回调上吞事件——6.5.0 的听视频框架**根本不用
  这个回调决定切集**（真机取证：完成事件后 138ms 框架独立发起下一集加载，循环/顺序模式
  路径相同）。本版改为两层：完成事件到达时把播放器停在片尾前 0.8s 并暂停（用户可见的
  「听完暂停」），随后 6 秒守卫窗内拦截播放器实例上的一切加载/起播调用。真机验证：完成后
  138ms 框架试图起播下一集，被守卫精确拦下——**下一集不会自动播放**；注：框架自己的列表
  指针仍会前进（UI 显示切到下一集），守卫拦的是播放而非列表状态，这是当前语义。普通视频
  行为不受影响（播完原生即暂停）。零监听、零轮询。
  / The old hook swallowed the player's completion callback — but 6.5.0's listen mode
  decides episode switching independently (device evidence: the framework fired the
  next-episode load 138 ms after the completion event). Now: on completion the player is
  parked 0.8 s before the end and paused, and a 6-second guard window blocks every
  load/start call on the player instance, so the next episode never auto-plays. Note: the
  framework's own playlist pointer still advances (the UI jumps to the next episode) — the
  guard blocks playback, not the list state. Verified on device; normal (non-listen)
  playback is untouched. No listeners, no polling.
* **修复：首页「不自动刷新」在 6.5.0 失效 / Fixed: no-home-auto-refresh ineffective on 6.5.0**:
  6.5.0 把 feed 状态对象改成了嵌套结构（列表在 state.a.a 两层深），「已有内容」判定只扫
  直接字段，永远判成空状态 → 每次自动刷新都被放行。现改为深度受限的递归搜索，并加探针
  （fired / allowed-empty / blocked 三态首触日志）。真机验证：切后台返回时
  `auto refresh blocked, type=AUTO_BACK_FROM_OTHER_PAGE`。/ 6.5.0 nested the feed state
  object, so the has-content guard always saw "empty" and let every auto-refresh through.
  The guard now searches nested fields, with first-fire probes for tri-state diagnosis;
  verified on device (background-return refreshes are blocked).
* **新增：直播后台播放入口（6.5.0）/ New: live background-play entry on 6.5.0**:
  国际版 6.5.0 直播间的播放器设置面板里，「后台播放」（应用退至后台，可继续播放）一项被
  房间 specialType 判定跳过而不创建。本版把该判定强制放行——设置面板恢复显示「后台播放」
  开关，打开后退出到后台直播声音继续。真机验证：开关出现、后台播放正常（MediaSession
  PLAYING 持续）。注意这与「仅播声音」（观看中切纯音频）是两个特性，后者仍受限于播放器
  元数据检查，未在本版处理。/ On 6.5.0 the live-room settings panel skipped creating the
  "Background play" entry behind a room specialType check. The check is now forced open —
  the entry is back, and toggling it keeps live audio playing after leaving the app.
  Verified on device (MediaSession stays PLAYING in background). Note this is distinct
  from audio-only switching while watching, which remains gated and is not addressed here.
* **修复：头像 →「我的」打开完整页面（6.5.0）/ Fixed: avatar → full Mine page on 6.5.0**:
  6.5.0 上底栏 tab 选中动作类从 `FC1.c` 漂移为 `jD1.b/jD1.c`（`HomeFrameViewModel.w0` 参数
  接口同组换名，方法名未漂移）、`tab_host` 资源 id 从 0x7f0938b4 漂到 0x7f0938d3——真实
  派发、合成点击、tab 服务三级入口全部失守，头像降级为深链，打开的「我的」页面不完整。
  现在动作类按候选列表（jD1.c/FC1.c）+ 形状校验解析，全失败时把 `w0` 参数接口名打进日志
  （下次漂移一行日志定位）；合成点击的 `tab_host` 查找失败时按资源名运行时解析兜底。
  实机验证：头像点击走真实派发，页面含离线缓存/历史/收藏/创作中心等完整功能区。
  / On 6.5.0 the bottom-bar tab-select action class drifted (FC1.c → jD1.c) and the
  tab_host resource id moved, so all three entry paths failed and the avatar fell back to
  the incomplete deep-link shell. The action class is now resolved from a candidate list
  with shape validation (falling back to logging the dispatch interface for the next
  drift), and the tab-host lookup falls back to resolving by resource name.
* **移除：分享面板「分享到 QQ」/ Removed: Share-to-QQ entry**: QQ 侧对重签名包的
  「非官方应用 25201」校验已覆盖全部宿主版本（6.3.0 也失效），该 hook 无存在意义，连同
  设置项一并删除。/ QQ now rejects repackaged builds on every supported host version, so
  the injection hook and its settings entry are removed.
* **IP 属地改写点加活体计数 / Liveness counters on the identity-rewrite point**: 排查
  「评论区属地失效」时发现 once-per-process 探针会掩盖长会话中的钩子失效。改写点现在带
  滚动计数（每 200 次写打一条 alive，每 200 次实际改打一条心跳），与 moss RPC 计数对照
  即可分层定位：钩子死 / 服务端行为变 / 传输路径变。/ The rewrite hook now logs rolling
  counters so a mid-session hook death is distinguishable from a server-side change —
  the previous once-per-process probe could mask exactly that.
* 构建 / Build: versionCode 23。

## v1.7.9

* **播放器挂断不再被记到 CDN 节点账上 / Player hang-ups are no longer charged to CDN nodes**:
  播放器在饿缓冲时会从同一起点并发开多条连接、每条只取一块就断开（对代理的写由此以
  Broken pipe 结束）。代理原先把这种「已交付若干字节后写失败」当成节点的部分失败记账，
  而封禁表把部分失败按 0 字节空响应统计——两次就把自己正在用的镜像封掉；节点被封、
  其余节点退避、取数更慢、播放器更饿、并发更多：限流风暴是自己造的。现在对 sink 的写
  失败被单独识别：立即取消在飞子块、完全不记节点账；真正的 CDN 中途掉线仍照常退避，
  且按封禁表契约带上真实字节数（拿到过字节的失败只退避、不封禁——该契约此前被调用方
  丢字节数架空了）。/ The player opens parallel connections from the same offset when
  starved and closes each after one chunk, surfacing as Broken pipe on our writes. Those
  hang-ups were booked as partial node failures and — via a lost byte-count — counted as
  empty responses, so two of them banned a mirror we were actively using: bans starved the
  remaining nodes, which slowed fetches, which starved the player further. Sink-write
  failures are now recognized as client-side disconnects (cancel in-flight work, zero
  accounting), while genuine mid-stream CDN deaths keep their backoff and honor the
  ban-list contract (bytes-received failures back off but never ban).
* **真机量化（冷缓存 + 中段续播）/ Measured on device (cold cache + mid-file resume)**:
  修复前一次首播走网 36.7 MB，其中仅 18.7 MB 是独一份内容——49% 流量浪费在重复下载与
  作废的在飞子块上，伴随镜像被封、6 次无可用节点、可感知的起播卡顿。修复后同一场景：
  4 条连接、0 封禁、0 卡缓冲，走网字节与落盘缓存逐字节相等（浪费 ≈ 0），采样 wlan 消耗
  从 ~34 MB 降到 16.4 MB。/ Before the fix one cold session spent 36.7 MB on the wire for
  18.7 MB of unique content (49% waste) with mirror bans and visible start-up stalls; after
  it, the same scenario connects 4 times, bans nothing, never stalls, and every wire byte
  lands in the shared cache (waste ≈ 0).
* 构建 / Build: versionCode 21。

## v1.7.8

* **播放侧读放大清零 + 账面诚实 / Read amplification gone, ledger made honest**:
  v1.7.4–v1.7.8 这一串都在修同一件事——前台播放被代理接管后，「一条连接只吃几十秒的料，
  我们却替它垫付整窗流量」。最终形态是**按需扩窗**：首窗只投 2 块（`FIRST_WINDOW=2`，
  512 KiB 刚好喂满播放器一次取数），消费过半才翻倍、上限 `min(pieces, windowBytes/chunk,
  2×windowSlots)`；对端挂断时**只留已经下完的子块，绝不等在飞的**（v1.7.5 那版等 4 秒的写法
  跑在 `token.cancel` 之前，死连接占满 8 个并发许可与 12 个流位，冷播 37/47 卡在缓冲，已回退）。
  真机（intl 6.5.0，清空缓存后同一入口首播）：0 次 BUFFERING、37 次 PLAYING、
  `stream failed` 0、`banned` 0，两条被播的流账面 `out == net` ⇒ v1.7.4 的 **8× 放大**（交付 7 MB /
  走网 60 MB）压平。/ The prefetch window now grows on demand instead of by byte budget, and an
  abandoned stream keeps only the pieces that already finished. On device, cold playback shows
  zero buffering stalls and `out == net`, versus the 8× traffic amplification measured in v1.7.4.
* **`disk=0` 是账面假象，不是缓存失效 / `disk=0` was a reporting artifact**:
  `AccelProxy` 的 `disk` 原先取 `serveCached` 的返回值，而播放器挂断会让它抛 IOException，
  那次赋值被整个跳过 ⇒ 所有「从盘上给、对端中途走人」的流一律记成 `disk=0 net=全部`。
  现在逐块累计、按 `min(disk, out)` 截断。真机重放同一条视频（重装模块、新进程）：
  `req=0--1 out=2752512 disk=2752512 net=0`，半命中
  `req=14297108--1 out=7913244 disk=4741080 net=3172164`，切换点正好落在清单覆盖末尾
  ⇒ **跨会话块缓存命中成立**。桌面自测 `testDisconnectDuringCacheServe` 钉住这条：
  旧代码复现出与真机逐字同形的 `out=524288 disk=0 net=524288`。/ `disk` is now accumulated as
  bytes leave the cache, so an aborted stream still reports its hit; the replay proves
  cross-session reuse works (the switch to network lands exactly at the indexed coverage edge).
* **并发流共享缓存句柄 / Shared cache handles**: `BlockCache.acquire` 按数据文件身份在进程内
  共享实例并引用计数（v1.7.6）。覆盖清单原先只在连接关闭时刷盘，一次播放并发的多条流互相
  看不见对方已落到数据文件里的字节，同一段被反复重下。/ Concurrent streams now share one
  refcounted handle per file identity, so bytes a sibling already landed on disk are visible
  immediately instead of only after that connection closes.

## v1.7.3

* **适配 6.5.0：评论区/主页 IP 属地修复 / 6.5.0 support: comment & profile IP location
  fixed**: 宿主 App 自动升级 6.5.0 后身份链混淆锚点整组漂移，评论区 IP 属地失效
  （6.3.0 的 `up1.a` 在 6.5.0 已被无关类占用，旧 hook 挂在不相关类上静默失效）。
  本版把身份改写主路径上移到真名类 `kntr.base.moss.ignet.impl.grpc.c.f`（二进制身份头
  写入存储的唯一入口，6.3.0–6.5.0 均未漂移），对 `x-bili-metadata-bin` /
  `x-bili-device-bin` 做参数替换改写；6.3.0/6.4.0 的提供者层 hook 保留为兜底并新增
  严格形状校验（无参非抽象方法 + (String, byte[]) 构造器返回形状），杜绝撞名挂错。
  实机 6.5.0 验证：评论区属地（省份标签）恢复显示，非评论请求零改写。/ After the host
  app auto-updated to 6.5.0, the obfuscated identity-chain anchors drifted again (the
  6.3.0 `up1.a` name is now held by an unrelated class, so the old hook attached to the
  wrong class and silently died). The main rewrite path now hooks the stable,
  real-named `kntr.base.moss.ignet.impl.grpc.c.f` — the single entry through which
  binary identity headers enter the request context — and swaps the
  `x-bili-metadata-bin` / `x-bili-device-bin` bytes via argument replacement. The
  6.3.0/6.4.0 provider-level hooks remain as fallbacks, now with strict shape
  validation (non-abstract no-arg method + (String, byte[]) constructor on the return
  type) so name collisions can never attach a dead hook. Verified on a 6.5.0 device:
  province tags are back in the comment section; non-comment requests stay untouched.
* **说明 / Note**: 6.5.0 评论区主服务已迁移至 `bilibili.main.community.reply.v2`，
  服务名前缀判定天然覆盖。/ The 6.5.0 comment section mainly calls
  `bilibili.main.community.reply.v2`; the service-name prefix check covers it.
* **6.5.0 全功能盘点与适配 / 6.5.0 full audit & adaptation**: 解码/音质/HDR 的 fnval
  计算类漂移（`FG1.b`→`GI1.e`→`kJ1.a`，三类同构），新候选加入后 int/long 双钩实测触发；
  听视频播完暂停的完成监听器（`RI1.l`→`CE1.f`，R8 横向合并成 (Object,int) 合成类但签名
  未变）加入候选；底栏渲染隐藏「我的」为 6.3.0/6.4.0 专属：6.5.0 容器已 lambda 化且
  存在不可靠的首帧竞态，新版上不安装该 hook（「我的」tab 保持 App 默认显示，开关其余
  行为不受影响）。6.3.0/6.4.0 的全部旧锚点保留为候选，单 APK 继续跨三版本。
  / The fnval calculator drifted (`FG1.b`→`GI1.e`→`kJ1.a`, structurally identical);
  the new candidate hooks int/long variants, verified firing on device. The
  listen-mode completion listener gained `CE1.f` as 6.5.0 candidate (R8 horizontally
  merged the old listeners into an (Object,int) synthetic class, signatures
  unchanged). The experimental bottom-bar "hide Mine" stays 6.3.0/6.4.0-only: on
  6.5.0 the container is a compose lambda with an unreliable first-frame race, so the
  hook is deliberately not installed there (the Mine tab simply stays visible as in
  the stock app). All 6.3.0/6.4.0 anchors remain in the candidate lists — one APK
  across three versions.
* 构建 / Build: versionCode 15。

## v1.7.2

* **修复：顶栏入口随服务器新增分区栏错位 / Fixed: top-bar entries misaligning after
  the server added a section bar**: 6.4.0 顶栏由服务器下发了新的分区栏（如「推荐/动画」
  一行，App 版本未更新即生效）。v1.7.0 的「我的」入口与消息图标是用「追加到容器末尾 +
  负 topMargin」叠进顶栏的，该写法假定顶栏容器下只有单一内容行；服务器插入分区栏后
  入口被挤到分区栏一行，与顶栏头像脱节。本版改为「内容行用 FrameLayout 包裹、入口与
  内容行同层叠放」：入口恒与内容行对齐，服务器再往下插行也不影响。实机验证：入口回到
  顶栏行，消息图标点开消息页、头像点开完整「我的」页均正常。/ The 6.4.0 top bar received
  a server-delivered section bar (e.g. a Recommended/Anime row) without an app update.
  The v1.7.0 "Mine" entry and message icon were overlaid via "append to container end +
  negative top margin", which assumed the top bar held a single content row; the
  server-inserted section bar pushed the entries into the wrong row. Entries are now
  anchored inside a FrameLayout wrapper around the content row, so they stay aligned
  with it no matter what rows the server adds below. Verified on device: entries back on
  the top bar row; the message icon opens the IM page and the avatar opens the full Mine
  page.
* **包含 v1.7.1 全部变更 / Supersedes v1.7.1**: v1.7.1 未单独发布，本版包含其全部变更
  （黑屏过滤真正生效、锁定 H264、解码/音质/HDR 关闭档）。1.7.0 及以下用户直接安装本版。
  / v1.7.1 was not published separately; this release contains all of its changes
  (effective black-screen filter, lock H.264, off/untouched modes). Install directly if
  you are on 1.7.0 or earlier.
* 构建 / Build: versionCode 14。

## v1.7.1

* **修复：黑屏（有声无画面）过滤真正生效 / Fixed: HW-decode filter now actually takes
  effect**: v1.6.1 引入的「按硬解能力过滤」此前只在服务端请求位上 OR 加位、从不清位，
  而宿主 App 自身会按自家（乐观的）能力检测预先置好 AV1/HEVC 请求位——模块的过滤
  对宿主已置的位形同虚设，设备硬解运行时失败的流照样下发，黑屏依旧。本版起 fnval 位
  改写改为「先清后设」：自动顺位下设备没有硬解的编码位会被从请求中移除，服务端不再
  下发对应流。这是黑屏反馈的核心修复。/ The hardware-decode filter added in v1.6.1
  previously only OR-ed format bits into the request without ever clearing the bits the
  host app had already set from its own (optimistic) capability detection, so streams
  the device fails to hardware-decode at runtime were still delivered and black screens
  persisted. fnval bit handling now explicitly clears and re-sets bits: in auto mode,
  codecs the device cannot hardware-decode are removed from the request so the server
  stops delivering them. This is the core black-screen fix.
* **新增：锁定 H264 / New: lock to H.264**: 视频解码新增「锁定 H264」档位——只请求
  H.264，清掉 AV1/HEVC/H266 请求位。兼容性最好的兜底档：解码异常、黑屏、卡顿的设备
  可显式切到此档。/ New "Lock H.264" codec mode — requests H.264 only (AV1/HEVC/H266
  bits cleared). Most-compatible fallback for devices that glitch on modern codecs.
* **新增：解码/音质/HDR 均可完全关闭 / New: decode, audio and HDR can each be fully
  off**: 三组新增「关闭（不干预）」档——模块完全不触碰对应的请求位与选择逻辑，纯
  App 原行为，便于逐项排查是模块哪一路改动引发的问题。/ New "Off (no intervention)"
  option for each of codec, audio quality and HDR: the module leaves the corresponding
  request bits and selection logic completely untouched (pure app behaviour), useful
  for isolating which module change causes an issue.
* **音质/HDR 布局归位 / Audio & HDR moved under Player section**（设置页原误置于首页
  布局段）。
* 构建 / Build: versionCode 13。

## v1.7.0

* **首页布局对齐国内版 / CN-style home layout (6.4.0)**:
  - 顶栏搜索栏右侧加消息入口（代码自绘信封图标，不依赖目标资源），未读时显示红点+数字
    角标（与消息页角标同源，99+ 封顶）/ A message entry on the top bar (self-drawn icon,
    no target resources); red-dot numeric badge fed by the same source as the in-app IM
    badge (cap 99+).
  - 顶栏左侧头像变为「我的」入口：经真实 tab 派发打开完整「我的」页（不再是深链的
    不完整壳页面）/ Tapping the top-left avatar now opens the full "Mine" tab page via the
    app's own tab-select action (not the incomplete deep-link shell).
  - 底栏移除「消息」tab（数据级，页面一并收敛）；「我的」tab 默认隐藏（渲染级：数据保留，
    顶栏头像入口仍可打开完整页）/ Bottom bar: the Message tab is removed at data level;
    the Mine tab is hidden at render level by default (data kept so the avatar entry keeps
    opening the full page).
* **首页推荐分区屏蔽 / Feed partition (tag) blocker**: 按推荐卡的分区标签（tname）整卡屏蔽，
  词表管理支持批量输入（中英文逗号/分号/顿号/换行均可）、搜索定位、逐词移除，**无词数上限**。
  匹配为包含关系（加「游戏」会连带「主机游戏」）。/ Block feed cards whose partition tag
  (tname) contains any blocked word. Word list editor: bulk input (commas/semicolons/
  newlines), search-locate, per-word removal, no word-count limit. Matching is substring.
* **配置通道最小权限化 / Minimal-permission config channel**: 设置保存不再依赖 root——保存时
  携带配置+代次拉起目标应用，模块在宿主进程截获并写入宿主自有副本（host-conf），重启后按
  conf_gen 代次协议选用最新配置（陈旧副本永不反盖）。root 仅作开发兜底；LSPosed 2.2.0
  已弃用的 XSharedPreferences 通道不再使用。/ Saving settings no longer needs root:
  the app delivers the config (with a generation stamp) by launching the target, the module
  intercepts it in-process and persists to the host's own copy; on every start the newest
  generation wins. Root stays a dev-only fallback; the deprecated XSharedPreferences
  channel is not used.
* **分享到 QQ（6.4.0 门控）/ Share-to-QQ gating (6.4.0)**: 6.4.0 上 QQ 客户端校验调用方签名
  （错误码 25201），重签名包无法原生卡片分享——分享面板不再注入 QQ 渠道以免误触报错；
  6.3.0 保持原生注入。/ On 6.4.0 QQ verifies the caller signature (error 25201), so native
  card share is impossible for a repackaged build — the QQ entry is not injected into the
  share panel; 6.3.0 keeps the native entry.
* 构建 / Build: versionCode 12。

## v1.6.1

* **修复 / Fixed**: 分发用户反馈的「播放随机黑屏、只有声音」：模块此前在解码**自动顺位**下
  无条件向服务端请求 AV1/HEVC 流（fnval 位强制 OR），不校验设备自身的硬解能力——没有
  HEVC/AV1 硬解的设备上播放器只能软解或解码失败，音频轨正常播放而画面黑。「随机」是因为
  不同视频服务端下发的编码不同。现自动顺位按 `MediaCodecList` 硬解能力过滤**请求位**：
  设备没有硬件解码器的编码不再写入 fnval，服务端即不下发对应流；**只过滤请求、不替换
  解码**——自动顺位的选择仍完全交给原逻辑，由其在服务端实际下发的流集合上自行回退
  （AVC 恒在），锁定 HEVC/AV1 行为不变。探测异常时按支持处理（fail-open，保持旧行为），
  结果进程内缓存。
  / Fixed the reported random black-screen-with-audio playback: in auto mode the module
  unconditionally requested AV1/HEVC streams via fnval without checking the device's own
  hardware decode capability, so devices without an HEVC/AV1 hardware decoder software-
  decode (or fail) while audio keeps playing. Auto mode now filters the requested format
  bits by MediaCodecList hardware-decoder availability: codecs the device cannot
  hardware-decode are never requested, so the server stops delivering them. Filter only,
  no substitution — the app's own preference logic still chooses freely among the
  delivered streams (AVC is always the baseline); locked modes are untouched. Probing
  failures fail open; results are cached per process.
* **新开关 / New**: 设置页「按硬解能力自动过滤 HEVC/AV1」（出厂默认开）。锁定 HEVC/AV1
  是用户显式选择，不被过滤，仅在设备无对应硬解时打一条警告日志 / New default-on switch
  "HW-decode auto filter" in settings. Locked HEVC/AV1 remain explicit user overrides
  (never filtered); a warning is logged once when the locked codec has no hw decoder.
* 构建 / Build: versionCode 11。

## v1.6.0

* **适配 / Adaptation**: 适配哔哩哔哩国际版 **6.4.0**（versionCode 不变，仍为 10）。6.4.0
  大规模混淆漂移（moss 身份链、播放器核心、okretro 参数点全部换名），全部旧锚点保留为
  6.3.0 候选，新锚点以候选列表形式并存 / Adapted to Bilibili international **6.4.0**. A
  large-scale obfuscation drift (moss identity chain, player core, okretro param injection)
  was remapped; every 6.3.0 anchor is kept as a candidate and the new anchors coexist in the
  same candidate lists.
* **修复 / Fixed**: 听视频「播完暂停」在 6.4.0 的全屏音频播放器上重新生效：6.4.0 听模式
  完成事件已不在 mini-player biz 层（旧钩子保留但触发不了），改挂播放器核心完成回调——
  播完后回退 0.8 秒并暂停、吞掉自动连播转发（completed 状态下直接 pause 是无操作，
  必须先 seek）/ Pause-after-video works again on 6.4.0's fullscreen audio player: the
  completion event left the mini-player biz layer, so the player-core completion callback is
  hooked instead — seek back 0.8 s, pause, and swallow the auto-next forwarding (pause()
  alone is a no-op in the completed state).
* **修复 / Fixed**: 空间页 IP 属地在 6.4.0 重新生效：6.4.0 空间请求的身份在 REST URL 参数
  （mobi_app=android_i）里而非 moss/proto 头，hook 空间页专属拦截器的 addCommonParam 改写
  之——天然按页面定域 / Profile-page IP location works again on 6.4.0: the space request
  identity now travels as a REST URL parameter (mobi_app=android_i) instead of a moss proto
  header; the space-specific interceptor's addCommonParam rewrites it, which is scoped to the
  space page by construction.
* **杂项 / Misc**: 解码/音质/HDR 顺位、首页不自动刷新、隐藏互动提示、分享到 QQ 均在 6.4.0
  复测通过 / codec/audio/HDR preference, no-home-auto-refresh, interaction-hint hiding and
  Share-to-QQ re-verified on 6.4.0.
* 构建 / Build: versionCode 10。

## v1.5.0

* **撤回 / Withdrawn**: 倍速解锁功能应要求撤回，不随本版本发布。该功能已完成开发与
  实机验证（菜单注入 + 内核放行 + 时钟探针），技术结论存档于 PITFALLS #15：**native
  层存在 3.0x 硬钳制**（`ffp_set_playback_rate` 从内部配置系统读上限覆盖请求值，
  `FFP_PROP_FLOAT_MAX_SPEED` 为只读遥测），>3 档位为观感 placebo，突破需 Zygisk
  原生 hook。下次若重启该功能，按 PITFALLS #14/#15 与 git 历史直接重建，无需重新逆向。
  / The speed-unlock feature is withdrawn before release at the user's request. It was
  fully developed and device-verified; findings are archived in PITFALLS #15: the native
  layer clamps playback rate at 3.0x regardless of the requested value, entries above 3x
  are placebo, and breaking it would require a Zygisk native hook.
* **移除 / Removed**: AI 字幕源功能（含其绑定的 dm.v1 评论区限定分支）——实验性价值
  有限且与 IP 属地共享的身份链路已由 scoped 模式覆盖 / The AI-subtitle feature is
  removed (including its dm.v1 scoped-identity branch).
* 构建 / Build: versionCode 9。

## v1.4.0

* **新功能 / New**: 分享面板补回「分享到 QQ」入口（默认开）：向服务端下发的渠道列表注入
  share_channel="QQ" 条目（与微信同排），点击复用 B 站自带 QQ 互联链路
  （tauth + share_config.json 的 qq.appId），弹出 QQ 分享面板选好友/群——国内版同款效果。
  实机验证：QQ 项与微信同行显示，点击拉起 com.tencent.mobileqq 的
  QPublicTransFragmentActivity（QQ 分享确认页）。未安装 QQ 时面板自动隐藏该渠道。
  / New Share-to-QQ entry in the share panel (on by default): a share_channel="QQ" item is
  injected into the server-driven channel list (same row as WeChat), and tapping it reuses
  the app's native QQ OpenSDK flow — verified on device (QQ's share confirmation page opens).
  The entry hides automatically when QQ is not installed.

## v1.3.2

* **新功能 / New**: IP 属地「评论区限定」模式（默认）：仅评论与 AI 字幕 gRPC 请求声明国内版身份，
  心跳/播放/首页等其它请求保持国际版身份 / Scoped IP-location mode (now default): only comment
  & AI-subtitle gRPC requests declare the domestic identity; heartbeats, playback and all other
  services keep the international identity.
* **修复 / Fixed**: 评论区 IP 属地在「全局」模式下也曾不显示——改写时机必须落在
  moss-common-headers 拦截器 proceed 之前 / Comment-area IP location now actually displayed:
  the rewrite must happen before the moss-common-headers interceptor proceeds.
* **修复 / Fixed**: 听视频「播完暂停」锚点改为签名匹配，功能正式生效 / Listen-pause anchor
  switched to signature matching; the feature now works.
* **杂项 / Misc**: 详细日志关闭时保留每类改写的首条探针日志 / first-probe logging keeps
  diagnostics visible when verbose logging is off.
* 评论区限定模式（默认）下评论区无广告副作用；横幅等广告仅出现在全局声明（v1.2 旧行为）下
  / the scoped mode (default) introduces no ads into the comment area; banner ads only appear
  under the legacy global declaration.

## v1.3.1 / v1.3.0

* IP 属地架构改造与作用域模式实验（详见 PITFALLS.md #6/#7）/ IP-location rework and scoped-mode
  experiments (see PITFALLS.md).

## v1.2.0

* 探针日志模式；听视频/隐藏互动提示/首页不自动刷新等功能落地 / probe logging; listen-pause,
  interaction-hint hiding and no-home-auto-refresh features.