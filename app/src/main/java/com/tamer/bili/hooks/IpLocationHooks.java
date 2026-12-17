package com.tamer.bili.hooks;

import com.tamer.bili.BiliConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.libxposed.api.XposedInterface;

/**
 * 评论区与用户主页 IP 属地显示。
 *
 * 手法：B 站服务端按请求身份(mobi_app/build/channel/appId)决定是否返回 IP 属地字段。
 * 国际版客户端默认以 android_i 身份请求，服务端不返回 location；本模块把请求身份
 * 改写成国内版——moss 二进制头 mobiApp=android_hd，REST 公共参数
 * mobi_app=android/2001100/master(appId=5, version=2.0.1)——服务端即返回 location
 * 字段，而国际版 UI 已内置 IP 属地渲染。两个取值不等价：普通 android 档会让服务端
 * 顺带排下国内详情页广告位，hd 档不会（PITFALLS §55 三格对照）。
 *
 * 6.3.0 落点（真实类名，jadx deobfuscation 会显示为 p488mq0.a / p061ip1.h）：
 *  - KMP moss gRPC（评论 Reply/ DmView 等走 KMossServiceImp -> ip1.h.a）：身份头
 *    x-bili-metadata-bin / x-bili-device-bin 由 up1.a.a()（KMetadata/KDevice 提供者）
 *    生成。hook up1.a.a() 在返回的 jp1.c(key, byte[]) 上直接改写 protobuf 字节中的
 *    mobiApp（android_i -> android_hd，含长度前缀重建）。
 *  - 旧 moss / REST 路径：mq0.a.e()(Metadata) / d()(Device) 生成身份头，经 okhttp
 *    Aq0.a 注入；同步改写。
 * 6.4.0 / 6.5.0 漂移（见 installCommonHeadersScope / computeWantedService 候选表）：
 *  提供者基类 up1.a -> kr1.a -> kr1.d；包装 jp1.c -> Zq1.c -> kr1.c；方法描述符
 *  jp1.g -> Zq1.g -> kr1.g（字段语义 a=包名/b=服务名/c=方法名不变）。拦截器
 *  kntr.base.moss.ignet.impl.header.b 与 MossInterceptor$e/grpc.c 为真名，6.3.0-6.8.0 稳定；
 *  6.9.0 扁平混淆把两者改名 header.a / mob0（见 COMMON_HEADERS_CANDIDATES 注释）。
 *
 * 6.6.0（9130300，dex 实证）：
 *  - 描述符族整族换包：kr1.a..n -> xr1.a..n（classes25.dex，14 个类一一对应，
 *    字段/类型/顺序完全同形，grpc.c 构造器参数从 (kr1.k,kr1.g,[B) 变 (xr1.k,xr1.g,[B)）。
 *    computeWantedService 靠类名提示定位描述符，故必须把 xr1.* 加进候选表——
 *    漏加的后果是 sCommonScope 永不武装、grpc.c.f 改写数恒为 0（6.6.0 实测
 *    「grpc write seen=201 rewritten=0」就是这个）。
 *  - 描述符定位改为「名字提示 + 形状兜底」双路：形状兜底只认「有 a/b/c 三个
 *    String 字段」的对象，R8 复用单字母名不会再骗过它（PITFALLS #16）。
 *  - 已删除的历史兜底链（ip1.h / mq0.a-oq0.a 身份提供者 / kr1.a-up1.a 头提供者）：
 *    dex 扫描实证这三条在 6.5.0 就已经断了——ip1.h 类不存在（ip1 包只剩 a 及内部类）、
 *    oq0.a 被 R8 复用成 ConcurrentHashMap 持有者（无 e()/d()）、kr1.a 是 (String,String)
 *    数据类（无 a()）。它们共用 sScope 线程标记，标记源头 ip1.h 没了之后即使挂上
 *    也永不触发，只留下 3 组 30 次重试和误导性 ERROR 日志，故整簇移除。
 *    现行有效路径只有两条：moss 二进制头 grpc.c.f（主）与 REST addCommonParam（空间页）。
 */
public final class IpLocationHooks {
    // 国内版普通端公共参数（mobi_app 的取值见 rewriteMobiAppBytes / installRestParams）
    private static final int BUILD = 2001100;
    private static final String CHANNEL = "master";
    private static final int APP_ID = 5;
    private static final String VERSION_NAME = "2.0.1";

    // 评论 RPC 服务与方法
    private static final String REPLY_SERVICE = "bilibili.main.community.reply.v1";
    private static final String[] REPLY_METHODS = {
        "MainList", "DetailList", "DialogList", "PreviewList", "ReplyInfo",
        "SearchItem", "SearchItemPreHook", "ShareRepliesInfo", "FoldList", "HotspotPage"
    };

    // MossCommonHeadersProvider（kntr.base.moss.ignet.impl.header.j）
    // 6.9.0 混淆改扁平名：拦截器外层 header.b→header.a（协程内类
    // MossCommonHeadersProvider$getHeaders$1 的 this$0 类型坐实），suspend 入口
    // 从 b(2 参) 变 a(u2l0,s1l0,ContinuationImpl)；二进制头存储写入点
    // grpc.c→mob0（f(String,byte[]) 同名同形，体 = g:y9z0.b.put）。
    private static final String[] COMMON_HEADERS_CANDIDATES = {
            "kntr.base.moss.ignet.impl.header.a",
            "kntr.base.moss.ignet.impl.header.b"};

    // 探针：j.a 观察到的服务名（每服务名只记一次，上限防刷屏）
    private final java.util.Set<String> seenServices =
            java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<String>());

    private static final long RETRY_DELAY_MS = 500L;
    private static final int MAX_RETRY = 30;

    private final HookApi api;
    private final ClassLoader cl;

    private final AtomicInteger restParamsAttempts = new AtomicInteger(0);

    private final java.util.Set<String> urlProbeSeen =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private final java.util.concurrent.atomic.AtomicLong mossRpcCount =
            new java.util.concurrent.atomic.AtomicLong(0);

    private final java.util.concurrent.atomic.AtomicLong grpcEngineRpcCount =
            new java.util.concurrent.atomic.AtomicLong(0);

    // 改写点活体计数：once-probe 每进程只打一条，长生命周期进程里钩子「后来死了」
    // 完全不可见（2026-09-25 评论区属地失效排查的观测缺口）。与 mossRpcCount 同频对照：
    // moss count 前进、write count 停滞 = 改写点脱钩；两者都前进 = 钩子活着，
    // 问题在别处（服务端行为/传输变化）。
    private final java.util.concurrent.atomic.AtomicLong grpcWriteSeen =
            new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong grpcRewriteDone =
            new java.util.concurrent.atomic.AtomicLong(0);

    private final java.util.Set<String> seenActivities =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private final java.util.concurrent.atomic.AtomicBoolean spaceParamFired =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    // 运行时探针：verbose 关闭时，rest 每次进程第一条必打一行（无 logcat 也能确认活体）；
    // moss 那两条（armed / write fired）已改成每 scope 各一条，见 logRewriteOnce 调用点。
    private final AtomicBoolean probeRest = new AtomicBoolean(false);

    private final AtomicBoolean grpcWriteReady = new AtomicBoolean(false);
    private final AtomicInteger grpcWriteAttempts = new AtomicInteger(0);

    private static final ThreadLocal<String> sScope = new ThreadLocal<String>();
    /** 评论区限定模式：moss-common-headers 拦截器在 proceed 前设置的本次 RPC 服务名。
     *  up1.a.a() 在该拦截器内部被同步调用（同线程），凭此标记精确改写。 */
    private static final ThreadLocal<String> sCommonScope = new ThreadLocal<String>();
    /** 参数注入时刻的本请求 URL。基类 addCommonParamToUrl/…ToBodyResult 同步调用
     *  addCommonParam(Map)，同线程，故子类的改写钩子读得到。 */
    private static final ThreadLocal<String> sRestUrl = new ThreadLocal<String>();

    /** 空间页 UI 定域：页面打开后的时间窗（毫秒时间戳），窗口内 kr1.a.a 全部改写。
     *  6.4.0 空间 REST 走 kntr 直连 provider，不经过 header.b，svc 无法定位，只能按 UI 定位。 */
    private static volatile long sUiSpaceUntil = 0L;

    public IpLocationHooks(HookApi api, ClassLoader cl) {
        this.api = api;
        this.cl = cl;
    }

    public void install() {
        installGroup("rest identity", new ThrowingAction() {
            @Override public void run() throws Throwable {
                installRest();
            }
        });
        // moss 部分：立即尝试，失败则延迟重试
        installCommonHeadersScope();
        installGrpcEngineScope();
        installGrpcBinHeaderWrite();
        installRestParams();
        api.info("IpLocationHooks installed");
    }

    private void installGroup(String name, ThrowingAction a) {
        try {
            a.run();
            api.info("ip: hook group ready: " + name);
        } catch (Throwable t) {
            api.error("ip: hook group unavailable: " + name, t);
        }
    }

    private interface ThrowingAction {
        void run() throws Throwable;
    }

    /** 评论区限定身份改写（v1.3，方向2 的正解）。
     *
     *  挂点：MossCommonHeadersProvider 拦截器（6.8.0 及以前 = kntr.base.moss.ignet.impl.header.b，
     *  6.9.0 = header.a，name=
     *  "moss-common-headers"，priority 0）。它是 GrpcEngine 拦截器链的一员，b(chain, cont)
     *  内部同步遍历 jp1.b/jp1.d 头提供者（含 up1.a -> x-bili-metadata-bin / x-bili-device-bin）
     *  把头写进本次调用上下文 grpc.c 的头存储（grpc.d.a=String 头 / d.b=byte[] 头），
     *  然后 chain.proceed() 交给后续拦截器。因此：
     *   - proceed 返回后头存储里必有本次请求的最终身份头（可改）；
     *   - chain.a() 即 grpc.c（继承 MossInterceptor.e，字段 b=jp1.g method 描述符），
     *     service/method 判定与改写同线程同帧，无跨线程问题；
     *   - 一元 RPC 走这里；stream tunnel 走 header.j（不受影响）。
     *  6.9.0：入口改 a(request, descriptor, cont)，ctx(mob0) 在体内才构造，hook 期
     *  描述符直接取第二参（s1l0）；头存储换 y9z0（a/b 两个 LinkedHashMap）。
     *  verbose 复采再证：6.9.0 这个入口只被 getCreateTunnelHeaders 调（tunnel 旁路，
     *  运行时从不执行），一元 RPC 走 GrpcEngine.a（见 installGrpcEngineScope）；
     *  本腿保留作旧代宿主与 tunnel 的兜底。
     *
     *  方法为 suspend，可能在后续拦截器处挂起返回 COROUTINE_SUSPENDED——但头在本拦截器
     *  proceed 之前已入存储，两种返回形态下改写同样有效（重复进入幂等）。
     */
    private void installCommonHeadersScope() {
        try {
            Class<?> cls = null;
            Method m = null;
            for (String cn : COMMON_HEADERS_CANDIDATES) {
                Class<?> c;
                try {
                    c = api.load(cl, cn);
                } catch (Throwable t) {
                    continue;
                }
                for (Method mm : c.getDeclaredMethods()) {
                    if (mm.isSynthetic()) continue;
                    Class<?>[] ps = mm.getParameterTypes();
                    boolean oldShape = mm.getName().equals("b") && ps.length == 2;
                    boolean suspendShape = ps.length >= 2
                            && ps[ps.length - 1].getName().contains("Continuation");
                    if (oldShape || suspendShape) {
                        cls = c;
                        m = mm;
                        break;
                    }
                }
                if (m != null) break;
            }
            if (m == null) {
                throw new ClassNotFoundException("common headers interceptor not loadable");
            }
            api.deoptimize(m);
            api.addHook("ip: common headers scope", m, new XposedInterface.Hooker() {
                @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                    // up1/kr1 提供者在原始 b() 体内被同步调用：proceed 前设 ThreadLocal 标记，
                    // 供 grpc.c.f 改写点与 6.3.0/6.4.0 提供者兜底 hook 使用。
                    // 注意：本 hook 的 pre-proceed 阶段跑在原始方法体（提供者写头）之前，
                    // 此时上下文头存储还是空的——改写不能落在这里。
                    long n = mossRpcCount.incrementAndGet();
                    if (n % 200 == 1) {
                        api.info("ip: moss rpc count=" + n);
                    }
                    String want = computeWantedService(chain.getArg(0), chain.getArg(1));
                    String old = sCommonScope.get();
                    if (want != null) sCommonScope.set(want);
                    try {
                        return chain.proceed();
                    } finally {
                        if (want != null) {
                            if (old == null) sCommonScope.remove(); else sCommonScope.set(old);
                        }
                    }
                }
            });
            api.info("ip: common headers scope hook ok -> " + cls.getName() + "." + m.getName());
        } catch (ClassNotFoundException e) {
            api.debug("ip: common headers interceptor not loaded yet, retry in " + RETRY_DELAY_MS + "ms");
            retry(new Runnable() {
                @Override public void run() {
                    installCommonHeadersScope();
                }
            });
        } catch (Throwable t) {
            api.error("ip: common headers scope hook failed", t);
        }
    }

    /** 6.9.0 一元 RPC 的真 scope 接缝：GrpcEngine.a(request, descriptor, byte[], c9g0, j2l0)。
     *  dex 实证：GrpcEngine$asyncUnaryCall$1.invokeSuspend 唯一调用它；体内 002f
     *  new mob0(u2l0, s1l0, [B) 后同步遍历头提供者写 ctx.f ⇒ 改写窗口就在本方法内，
     *  描述符直接是第二参。6.9.0 的 header.a 已退化成 tunnel 旁路
     *  （getCreateTunnelHeaders 才调它，运行时从不执行）——只挂 header 会让
     *  moss rpc 计数恒 0、限定档改写全静默（verbose 复采坐实）。
     *  与 header 腿共存：sCommonScope 嵌套 save/restore 本就支持双层窗口。 */
    private void installGrpcEngineScope() {
        try {
            Class<?> cls = api.load(cl, "kntr.base.moss.ignet.impl.grpc.GrpcEngine");
            Method m = null;
            for (Method mm : cls.getDeclaredMethods()) {
                Class<?>[] ps = mm.getParameterTypes();
                if (mm.getName().equals("a") && ps.length == 5 && ps[2] == byte[].class
                        && mm.getReturnType() == void.class && !mm.isSynthetic()) {
                    m = mm;
                    break;
                }
            }
            if (m == null) {
                api.debug("ip: grpc engine scope shape not found on GrpcEngine");
                return;
            }
            api.deoptimize(m);
            api.addHook("ip: grpc engine scope", m, new XposedInterface.Hooker() {
                @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                    long n = grpcEngineRpcCount.incrementAndGet();
                    if (n % 200 == 1) {
                        api.info("ip: grpc engine rpc count=" + n);
                    }
                    String want = computeWantedService(chain.getArg(0), chain.getArg(1));
                    String old = sCommonScope.get();
                    if (want != null) sCommonScope.set(want);
                    try {
                        return chain.proceed();
                    } finally {
                        if (want != null) {
                            if (old == null) sCommonScope.remove(); else sCommonScope.set(old);
                        }
                    }
                }
            });
            api.info("ip: grpc engine scope hook ok -> " + cls.getName() + "." + m.getName());
        } catch (Throwable t) {
            api.debug("ip: grpc engine scope unavailable: " + t);
        }
    }

    /** 6.5.0 主改写路径：hook kntr.base.moss.ignet.impl.grpc.c.f(String, byte[])
     *  （6.9.0 = mob0.f，同名同形，体 = 头存储 y9z0.b.put，dex 实证）。
     *  header.b.b() 原始方法体内，每个二进制提供者产出头包装后经 ctx.f(key, bytes)
     *  写入存储（grpc.d），然后才 proceed 发请求——f 是二进制头入存储的唯一入口，
     *  参数替换即等于改写请求头，时序必然赶得上。类为真名，6.3.0-6.5.0 未漂移。
     *  （6.5.0 起提供者层变为接口 kr1.d + 5 个具体类，无单点可 hook，此层是正解。） */
    private void installGrpcBinHeaderWrite() {
        if (grpcWriteReady.get()) return;
        if (grpcWriteAttempts.incrementAndGet() > MAX_RETRY) {
            api.warn("ip: grpc bin header write give up after " + MAX_RETRY + " attempts");
            return;
        }
        final Class<?> grpcC;
        final Method f;
        try {
            Method found = resolveGrpcBinWriterMethod();
            grpcC = found.getDeclaringClass();
            f = found;
        } catch (ClassNotFoundException e) {
            api.debug("ip: grpc.c not loaded yet, retry in " + RETRY_DELAY_MS + "ms");
            retry(new Runnable() {
                @Override public void run() {
                    installGrpcBinHeaderWrite();
                }
            });
            return;
        } catch (Throwable t) {
            api.error("ip: grpc bin header write resolve failed", t);
            return;
        }
        try {
            api.deoptimize(f);
            api.addHook("ip: grpc bin header write", f, new XposedInterface.Hooker() {
                @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                    // 活体计数：挂最顶上、key 过滤之前——「钩子本身还被不被调到」是
                    // 分层排查的第一刀。零轮询：只在宿主自己发 moss 请求时才执行。
                    long seen = grpcWriteSeen.incrementAndGet();
                    if (seen % 200L == 1L) {
                        api.info("ip: grpc write seen=" + seen + " (alive, rewritten="
                                + grpcRewriteDone.get() + ")");
                    }
                    Object k = chain.getArg(0);
                    if (!(k instanceof String)) return chain.proceed();
                    String key = (String) k;
                    if (!"x-bili-metadata-bin".equals(key)
                            && !"x-bili-device-bin".equals(key)) return chain.proceed();
                    if (!api.isIpLocationEnabled()) return chain.proceed();
                    Object v = chain.getArg(1);
                    if (!(v instanceof byte[])) return chain.proceed();
                    String selfScope = null;
                    if (api.getIpScopeMode() == BiliConfig.IP_SCOPE_COMMENT) {
                        // 评论区限定：仅头 scope 标记在身的请求；空间页 moss 通道走 UI 时间窗
                        if (sCommonScope.get() == null && System.currentTimeMillis() >= sUiSpaceUntil) {
                            // 6.9.0：头提供者是 suspend 协程，写点落在 GrpcEngine.a 同步窗
                            // resume 之后（跨线程），ThreadLocal 标记得不到 ⇒ 写点拿 ctx
                            // 自持描述符自判（MossInterceptor$e.b=s1l0，dex 实证）。
                            // 自判必须与 computeWantedService 用同一把尺：v1.9.11 这里
                            // 只判了家族，viewunite 的 ViewProgress/AIRelateAsync 绕过
                            // 「只武装 View」的方法门，弹幕池又被服务端裁空（§59）。
                            String[] sp = resolveServiceAndPkg(chain.getThisObject());
                            if (sp == null || !isArmedCall(sp[0], sp[1], sp[2])) {
                                return chain.proceed();
                            }
                            selfScope = sp[0];
                        }
                    }
                    // 每个 scope 各留一条：原先 once-per-process，View 先打过之后
                    // 评论/历史/空间全被吞，排查「评论区没被改写」时日志读不出真相。
                    String probeScope = sCommonScope.get() != null
                            ? String.valueOf(sCommonScope.get()) : String.valueOf(selfScope);
                    logRewriteOnce("fired:" + probeScope,
                            "ip: grpc write fired key=" + key + " bytes=" + ((byte[]) v).length
                                    + " scope=" + probeScope);
                    byte[] out = rewriteMobiAppBytes((byte[]) v);
                    if (out == null) return chain.proceed();
                    long done = grpcRewriteDone.incrementAndGet();
                    if (api.isVerboseLoggingEnabled()) {
                        api.info("ip: grpc bin header rewritten: " + key
                                + " (" + ((byte[]) v).length + " -> " + out.length + " bytes, n=" + done + ")");
                    } else if (done <= 3L || done % 200L == 0L) {
                        // once-probe 之外再留低频心跳：长会话里改写是否还在发生，看这两行就够
                        api.info("ip[probe]: grpc 改写生效 x" + done + " " + key);
                    }
                    return chain.proceed(new Object[]{key, out});
                }
            });
            grpcWriteReady.set(true);
            api.info("ip: grpc bin header write hook ok -> " + grpcC.getName() + ".f");
        } catch (Throwable t) {
            api.error("ip: grpc bin header write hook failed", t);
        }
    }

    /** 定位 moss 二进制头写入方法 f(String, byte[])：
     *  优先通过未混淆基类 MossInterceptor$e.a() 的返回类型直取实现类（免疫 R8 改名与复用），
     *  再走候选名列表并校验确实声明了 f(String, byte[])，避免被 R8 复用空壳类骗过。 */
    private Method resolveGrpcBinWriterMethod() throws ClassNotFoundException, NoSuchMethodException {
        Class<?> baseCtx = null;
        try {
            baseCtx = api.load(cl, "kntr.base.moss.MossInterceptor$e");
        } catch (Throwable ignored) {
        }
        if (baseCtx != null) {
            for (Method mm : baseCtx.getDeclaredMethods()) {
                if (mm.getParameterTypes().length != 0) continue;
                Class<?> ret = mm.getReturnType();
                if (ret == null || ret == void.class || ret == Object.class || ret == baseCtx) continue;
                if (!baseCtx.isAssignableFrom(ret)) continue;
                Method found = findBinWriteMethod(ret);
                if (found != null) return found;
            }
        }
        boolean anyLoaded = (baseCtx != null);
        for (String cn : new String[]{"ou30", "mob0", "kntr.base.moss.ignet.impl.grpc.c"}) {
            try {
                Class<?> c = api.load(cl, cn);
                anyLoaded = true;
                if (baseCtx != null && !baseCtx.isAssignableFrom(c)) continue;
                Method found = findBinWriteMethod(c);
                if (found != null) return found;
            } catch (Throwable ignored) {
            }
        }
        if (!anyLoaded) {
            throw new ClassNotFoundException("grpc ctx impl not loadable");
        }
        throw new NoSuchMethodException("grpc.c.f(String,byte[]) not found");
    }

    private static Method findBinWriteMethod(Class<?> cls) {
        if (cls == null) return null;
        for (Method mm : cls.getDeclaredMethods()) {
            if (!mm.getName().equals("f")) continue;
            Class<?>[] ps = mm.getParameterTypes();
            if (ps.length == 2 && ps[0] == String.class && ps[1] == byte[].class) {
                return mm;
            }
        }
        return null;
    }

    /** 解析 chain（MossInterceptor$b）上的 grpc 上下文：a() 返回 MossInterceptor$e，
     *  其实现（grpc.c）即持有描述符与头存储的同一实例。 */
    private static Object resolveCtx(Object chainObj) {
        if (chainObj == null) return null;
        Object ctx = callNoArg(chainObj, "a", "MossInterceptor$e");
        if (ctx == null) ctx = callNoArg(chainObj, "a", "ignet.impl.grpc.c");
        if (ctx == null) ctx = fieldInHierarchy(chainObj, "a");
        return ctx;
    }

    /** 判定本次 RPC 是否需要改写身份：需要则返回服务名（作 ThreadLocal 标记），否则 null。
     *  在 chain.proceed() 之前调用；改写本身由 up1.a.a() hook 完成。
     *  6.9.0 拦截器入口改收 (request, descriptor, cont)：ctx 在方法体内才构造，
     *  hook 期拿不到 chain，描述符直接是第二参（s1l0，a/b/c 三 String 同形）。 */
    private String computeWantedService(Object chainObj, Object descArg) {
        try {
            if (chainObj == null) return null;
            if (api.getIpScopeMode() != BiliConfig.IP_SCOPE_COMMENT) return null;
            boolean ip = api.isIpLocationEnabled();
            if (!ip) return null;
            // chain -> grpc.c 上下文（MossInterceptor$b.a()）
            Object ctx = resolveCtx(chainObj);
            String[] sp = ctx == null ? null : resolveServiceAndPkg(ctx);
            if (sp == null) {
                Object g = methodDescriptorByShape(descArg);
                if (g != null) sp = serviceFromDescriptor(g, null);
            }
            if (sp == null) {
                logRewriteOnce("ctx", "ip: common headers ctx not found (chain=" + chainObj.getClass().getName() + ")");
                return null;
            }
            String svc = sp[0];
            String pkg = sp[1];
            String method = sp[2];
            if (svc == null) {
                logRewriteOnce("svc", "ip: method descriptor resolved but no service string (cls="
                        + (ctx != null ? ctx.getClass().getName() : String.valueOf(descArg)) + ")");
            }
            rememberService(svc, pkg);
            if (!isArmedCall(svc, pkg, method)) return null;
            if (api.isVerboseLoggingEnabled()) {
                api.info("ip: scoped rewrite armed svc=" + svc + " method=" + method);
            } else {
                // 每个 scope 各一条（原先整进程只一条，View 先打过就把评论那条吞掉了）。
                logRewriteOnce("armed:" + svc,
                        "[探针] ip: 限定改写待生效: " + svc + " pkg=" + pkg);
            }
            return svc;
        } catch (Throwable t) {
            api.warn("ip: computeWantedService failed: " + t);
            return null;
        }
    }

    /** 限定档覆盖面：评论区 + 空间页 + 主页 + 稿件详情/取流 + 历史记录
     *  （各按服务名或包名识别，不做全局声明）。 */
    private boolean isArmedFamily(String svc, String pkg) {
        return isReplyService(svc) || isSpaceService(svc, pkg)
                || isHomeService(svc, pkg) || isViewService(svc, pkg)
                || isHistoryService(svc);
    }

    /** 单次调用是否该改写——computeWantedService（拦截器入口）与 grpc 写点自判
     *  必须共用这一把尺，两处判据一旦分叉就会出现「入口挡住了、写点又放行」。
     *  viewunite 只武装 View 一个方法：AIRelateAsync / ViewProgress 按国内端改会让
     *  服务端裁掉弹幕池（PITFALLS §59），只放 View 弹幕就回来，详情页解锁不受影响。
     *  取流族（playerunite/playurl）不受方法门限制：漏掉 Player 时锁区稿件
     *  详情页能开、播放器却「加载失败」。 */
    private boolean isArmedCall(String svc, String pkg, String method) {
        if (!isArmedFamily(svc, pkg)) return false;
        if (isViewService(svc, pkg) && !isPlayerService(svc, pkg) && !"View".equals(method)) return false;
        return true;
    }

    /** 从 grpc.c 上下文里解析「这一次调用自己的」服务名/包名/方法名，返回 {svc, pkg, method}；
     *  描述符认不出来返回 null。 */
    private String[] resolveServiceAndPkg(Object ctx) {
        // 方法描述符随构建整族换包：6.3.0=jp1.g / 6.4.0=Zq1.g / 6.5.0=kr1.g
        // / 6.6.0=xr1.g（dex 实证：kr1.a..n 与 xr1.a..n 一一对应、字段同形，
        // grpc.c 构造器参数同步从 kr1.* 变 xr1.*）。字段语义不变
        // （a=packageName, b=serviceName, c=methodName，kr1.g 经 KMethodDescriptor
        // toString 实证）。名字提示之外再加「形状兜底」：字段 b 上只要是个声明了
        // a/b/c 三个 String 字段的对象就当描述符用——下次换包不用再改代码。
        Object g = fieldTypedAnyHint(ctx, "b",
                new String[]{"xr1.g", "kr1.g", "Zq1.g", "jp1.g"});
        if (g == null) {
            g = methodDescriptorByShape(fieldInHierarchy(ctx, "b"));
        }
        if (g == null) return null;
        return serviceFromDescriptor(g, ctx);
    }

    /** 描述符对象（a/b/c 三 String）→ {service, package, method}；语义移位过，两个都试。
     *  ctx 非 null 时多一条 k 对象兜底（6.9.0 直取描述符的路径没有 ctx，传 null）。 */
    private String[] serviceFromDescriptor(Object g, Object ctx) {
        // 6.3.0 jp1.g：service 在字段 a；6.4.0/6.5.0：a=packageName, b=serviceName，
        // c=methodName —— 语义移位过，两个都试，取像服务名的那个
        String svc = strField(g, "b");
        String method = strField(g, "c");
        if (!isReplyService(svc)) {
            String alt = strField(g, "a");
            if (isReplyService(alt)) svc = alt;
        }
        String pkg = strField(g, "a");
        if (svc == null) {
            // 兜底：k 也有服务名字段（6.3.0=jp1.k / 6.4.0=Zq1.k / 6.5.0=kr1.k
            // / 6.6.0=xr1.k）
            Object k = fieldTypedAnyHint(ctx, "a",
                    new String[]{"xr1.k", "kr1.k", "Zq1.k", "jp1.k"});
            svc = k == null ? null : strField(k, "a");
        }
        if (svc == null) {
            // 末路兜底：描述符对象里任何 String 字段像服务名就算它
            // （服务名恒为 "bilibili.xxx.vN" 形态，方法名/URL 路径不会误命中）
            svc = serviceLikeString(g);
        }
        return new String[]{svc, pkg, method};
    }

    /** 形状兜底：认出「KMP 方法描述符」对象——自带 a/b/c 三个 String 字段
     *  （包名/服务名/方法名）。只用于名字提示全部落空时；R8 复用单字母类名不影响它，
     *  因为判定的是字段而不是类名。返回 null 表示形状不符（宁可漏不误挂）。 */
    private static Object methodDescriptorByShape(Object cand) {
        if (cand == null) return null;
        try {
            Field a = cand.getClass().getDeclaredField("a");
            Field b = cand.getClass().getDeclaredField("b");
            Field c = cand.getClass().getDeclaredField("c");
            if (a.getType() != String.class || b.getType() != String.class
                    || c.getType() != String.class) {
                return null;
            }
            return cand;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 描述符里任一 String 字段像服务名就取它（"bilibili.xxx.vN" 形态）。
     *  仅在按位置的 a/b/c 都没认出服务名时走这条路。 */
    private String serviceLikeString(Object g) {
        if (g == null) return null;
        try {
            for (Field f : g.getClass().getDeclaredFields()) {
                if (f.getType() != String.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                f.setAccessible(true);
                Object v = f.get(g);
                if (!(v instanceof String)) continue;
                String s = (String) v;
                if (isReplyService(s) || isSpaceService(s, null) || isHomeService(s, null)) {
                    return s;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 调无参方法，按返回类型名过滤歧义重载。 */
    private static Object callNoArg(Object obj, String name, String retHint) {
        if (obj == null) return null;
        try {
            for (Method mm : obj.getClass().getMethods()) {
                if (!mm.getName().equals(name)) continue;
                if (mm.getParameterTypes().length != 0) continue;
                String rt = mm.getReturnType().getName();
                if (retHint != null && !rt.contains(retHint) && !rt.replace("$", "$").contains(retHint)) continue;
                mm.setAccessible(true);
                return mm.invoke(obj);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 在类层级里按字段名+类型名找字段值。 */
    private static Object fieldTypedInHierarchy(Object obj, String name, String typeHint) {
        if (obj == null) return null;
        Class<?> c = obj.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                if (typeHint == null || f.getType().getName().contains(typeHint)) {
                    return f.get(obj);
                }
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored2) {
            }
            c = c.getSuperclass();
        }
        return null;
    }

    private static Object fieldInHierarchy(Object obj, String name) {
        return fieldTypedInHierarchy(obj, name, null);
    }

    /** 按字段名 + 多个类型名提示（跨版本候选）依次查找字段值。 */
    private static Object fieldTypedAnyHint(Object obj, String name, String[] typeHints) {
        for (String hint : typeHints) {
            Object v = fieldTypedInHierarchy(obj, name, hint);
            if (v != null) return v;
        }
        return null;
    }

    /** 单个二进制身份头的改写（android_i -> android_hd，长度前缀重建）。返回是否改写。 */
    private boolean rewriteHeaderEntry(java.util.Map map, String key) {
        try {
            Object v = map.get(key);
            if (!(v instanceof byte[])) {
                if (v != null) {
                    logRewriteOnce("hdrtype-" + key,
                            "ip: unexpected header value type for " + key + ": "
                                    + v.getClass().getName());
                }
                return false;
            }
            byte[] out = rewriteMobiAppBytes((byte[]) v);
            if (out != null) {
                map.put(key, out);
                return true;
            }
            return false;
        } catch (Throwable t) {
            api.warn("ip: rewriteHeaderEntry " + key + " failed: " + t);
            return false;
        }
    }

    private final java.util.Set<String> loggedHdrTypes =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** 同一问题每次进程只报一次，避免刷屏。 */
    private void logRewriteOnce(String key, String msg) {
        if (!loggedHdrTypes.add(key)) return;
        api.info(msg);
    }

    private void rememberService(String svc, String pkg) {
        if (svc == null || svc.length() == 0) return;
        String key = svc + "|" + (pkg == null ? "" : pkg);
        if (seenServices.size() >= 80) return;
        if (seenServices.add(key)) {
            api.debug("ip: moss svc=" + svc + " pkg=" + pkg);
            // probe_enabled 时升到 info：排查「服务端灰度换了评论区 RPC」这类失效时，
            // 这份清单是 ground truth（scope 不命中 = 清单里没有 reply 系服务）。
            if (api.isProbeEnabled()) {
                api.info("ip[probe]: moss svc=" + svc + " pkg=" + pkg);
            }
        }
    }

    /** 评论区服务判定（按服务名，覆盖该服务全部方法）。 */
    private static boolean isReplyService(String svc) {
        if (svc == null) return false;
        return svc.equals(REPLY_SERVICE) || svc.startsWith("bilibili.main.community.reply");
    }

    /** 空间页服务判定（个人主页 IP 属地；REST 之外 6.4.0 可能走 moss）。 */
    private static boolean isSpaceService(String svc, String pkg) {
        String s = svc == null ? null : svc.toLowerCase();
        String p = pkg == null ? null : pkg.toLowerCase();
        if (s != null && (s.startsWith("bilibili.app.space") || s.contains(".space."))) return true;
        return p != null && (p.startsWith("bilibili.app.space") || p.contains(".space."));
    }

    /** 主页推荐服务判定（6.4.0 国际版首页 feed；限定武装，不做全局声明）。 */
    private static boolean isHomeService(String svc, String pkg) {
        String s = svc == null ? null : svc.toLowerCase();
        String p = pkg == null ? null : pkg.toLowerCase();
        if (s != null && (s.startsWith("bilibili.app.interfaces") || s.contains("pegasus"))) return true;
        return p != null && (p.contains("bilibili.app.interfaces") || p.contains("pegasus"));
    }

    /** 稿件详情 + 取流服务判定（6.6.0 设备实证：打开详情页发 svc=View pkg=bilibili.app.viewunite.v1，
     *  取播放信息发 svc=Player pkg=bilibili.app.playerunite.v1）。
     *  这两族的描述符字段填法与评论区相反——短名在 b、全名在 a（评论区是全名在 b），所以判定必须
     *  同时认 pkg，只比 svc 会恒不命中。app.view.v1 / app.playurl.v1 是非 unite 的老形态，一并认。
     *  为什么要武装它（6.7.1 复测订正）：不武装这类稿件在国际版根本取不到（限定档详情页
     *  「视频不见了哦」、历史条目直接标「稿件失效」）。但别把它读成「全局档就能播」——同一 BV
     *  在两档下都拿到完整国内 DASH 档位，也都只给境外镜像，播放侧 0KB/s 表现一模一样：
     *  改写决定的是稿件在不在，流能不能跑通是另一件事：两档下都只给境外镜像，0KB/s 与改写无关，
     *  换境内镜像在本模块做不到（取流地址在 native 侧选，Java 层没有可改的接缝）。 */
    private static boolean isViewService(String svc, String pkg) {
        String p = pkg == null ? null : pkg.toLowerCase();
        if (p != null && (p.startsWith("bilibili.app.view") || p.startsWith("bilibili.app.playurl")
                || p.startsWith("bilibili.app.playerunite"))) {
            return true;
        }
        String s = svc == null ? null : svc.toLowerCase();
        return s != null && (s.startsWith("bilibili.app.view") || s.startsWith("bilibili.app.playurl")
                || s.startsWith("bilibili.app.playerunite"));
    }

    /** 取流那族（不含 viewunite）：锁区稿件的播放器只认这个方法，见 isViewService 的注释。 */
    private static boolean isPlayerService(String svc, String pkg) {
        String p = pkg == null ? null : pkg.toLowerCase();
        if (p != null && (p.startsWith("bilibili.app.playurl") || p.startsWith("bilibili.app.playerunite"))) {
            return true;
        }
        String s = svc == null ? null : svc.toLowerCase();
        return s != null && (s.startsWith("bilibili.app.playurl") || s.startsWith("bilibili.app.playerunite"));
    }

    /** 历史记录服务判定（6.7.1 实机：历史页发 svc=History pkg=bilibili.app.interface.v1，
     *  改写没武装它 → 服务端按 android_i 裁剪 → 条目直接标「稿件失效」）。
     *  **只按服务名认，不认包名**：那个包是界面聚合包，同族还挂着 Teenagers 等服务，
     *  按包整族武装会把不该改写的调用一起改了。 */
    private static boolean isHistoryService(String svc) {
        String s = svc == null ? null : svc.toLowerCase();
        return s != null && (s.equals("history") || s.endsWith(".history"));
    }

    private void retry(Runnable r) {
        try {
            api.postDelayed(r, RETRY_DELAY_MS);
        } catch (Throwable t) {
            api.warn("ip: retry scheduling failed: " + t);
        }
    }

    /** 改写成功日志：verbose 常开；否则每类只打首条（进程生命周期内）。 */
    private void logRewrite(AtomicBoolean once, String msg) {
        if (!api.isVerboseLoggingEnabled() && !once.compareAndSet(false, true)) return;
        api.info("[探针] ip: " + msg);
    }

    /** 空间页 REST 参数改写：空间身份走 URL 参数（mobi_app=android_i），不走 moss/proto 头。
     *  6.7.1 实机 dex：@RequestInterceptor 是逐方法注解，BiliSpaceApiService 与
     *  pegasus.channelv2.api.ChannelV2ApiService 共用同一个 f，所以「认类名」必然越界——
     *  首页/详情页请求一起被改成 android，弹幕接口跟着被服务端裁空。改按 URL 定域。 */
    private void installSpaceRestParams() {
        // 优先从 BiliSpaceApiService 方法上的 @RequestInterceptor 注解动态定位（6.9.0=l8n0,
        // 6.10.0=pie0），再回退到跨版本候选名并按方法形状校验（跳过 R8 复用的同名无关类）。
        java.util.List<Class<?>> targets = collectSpaceRestInterceptors();
        for (final Class<?> c : targets) {
            try {
                Method m = findDeclaredAddCommonParam(c);
                if (m == null) {
                    api.debug("ip: space rest params " + c.getName() + ".addCommonParam not found");
                    continue;
                }
                installRestUrlScope(c);
                api.deoptimize(m);
                api.addHook("ip: space rest params", m, new XposedInterface.Hooker() {
                    @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        Object result = chain.proceed();
                        if (!api.isIpLocationEnabled()) return result;
                        if (classifyRest(sRestUrl.get()) == null) return result;
                        try {
                            Object mapObj = chain.getArg(0);
                            if (mapObj instanceof java.util.Map) {
                                java.util.Map<?, ?> map = (java.util.Map<?, ?>) mapObj;
                                Object cur = map.get("mobi_app");
                                if (cur != null && String.valueOf(cur).contains("android_i")) {
                                    @SuppressWarnings("unchecked")
                                    java.util.Map<Object, Object> raw = (java.util.Map<Object, Object>) mapObj;
                                    raw.put("mobi_app", "android");
                                    if (spaceParamFired.compareAndSet(false, true)) {
                                        api.info("ip: space rest params rewritten mobi_app " + cur + " -> android");
                                    }
                                }
                            }
                        } catch (Throwable t0) {
                            api.debug("ip: space rest params rewrite failed: " + t0);
                        }
                        return result;
                    }
                });
                api.info("ip: space rest params hook ok -> " + c.getName() + ".addCommonParam");
            } catch (Throwable t) {
                api.debug("ip: space rest params " + c.getName() + " unavailable: " + t);
            }
        }
    }

    private java.util.List<Class<?>> collectSpaceRestInterceptors() {
        java.util.List<Class<?>> out = new java.util.ArrayList<Class<?>>();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        try {
            Class<?> svc = api.load(cl, "com.bilibili.app.authorspace.api.BiliSpaceApiService");
            @SuppressWarnings("unchecked")
            Class<? extends java.lang.annotation.Annotation> annoCls =
                    (Class<? extends java.lang.annotation.Annotation>)
                            api.load(cl, "com.bilibili.okretro.anno.RequestInterceptor");
            Method valMethod = annoCls.getMethod("value");
            for (Method mm : svc.getDeclaredMethods()) {
                java.lang.annotation.Annotation anno = mm.getAnnotation(annoCls);
                if (anno == null) continue;
                Object val = valMethod.invoke(anno);
                if (val instanceof Class<?>) {
                    Class<?> ic = (Class<?>) val;
                    if (findDeclaredAddCommonParam(ic) != null && hasOkretroUrlScope(ic)
                            && seen.add(ic.getName())) {
                        out.add(ic);
                    }
                }
            }
        } catch (Throwable t) {
            api.debug("ip: BiliSpaceApiService @RequestInterceptor scan unavailable: " + t);
        }
        for (String cn : new String[]{
                "pie0", "l8n0",
                "com.bilibili.app.comm.list.common.api.f",
                "com.bilibili.app.comm.list.common.api.e"}) {
            if (seen.contains(cn)) continue;
            try {
                Class<?> c = api.load(cl, cn);
                if (findDeclaredAddCommonParam(c) != null && hasOkretroUrlScope(c)
                        && seen.add(c.getName())) {
                    out.add(c);
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static Method findDeclaredAddCommonParam(Class<?> cls) {
        if (cls == null) return null;
        try {
            for (Method mm : cls.getDeclaredMethods()) {
                if (!mm.getName().equals("addCommonParam")) continue;
                Class<?>[] ps = mm.getParameterTypes();
                if (ps.length == 1 && java.util.Map.class.isAssignableFrom(ps[0])) {
                    return mm;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean hasOkretroUrlScope(Class<?> sub) {
        for (Class<?> k = sub; k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                for (Method mm : k.getDeclaredMethods()) {
                    String n = mm.getName();
                    if (!n.equals("addCommonParamToUrl") && !n.equals("addCommonParamToBodyResult")) continue;
                    Class<?>[] ps = mm.getParameterTypes();
                    if (ps.length > 0 && ps[0].getName().startsWith("okhttp3")) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** URL 定域源头：在参数注入器基类的两个入口记下本请求 URL。
     *  6.7.1 dex（aC0.a）里 addCommonParam(Map) 只被 addCommonParamToUrl 与
     *  addCommonParamToBodyResult 同步调用，且 signQuery 排在 addCommonParam 之后——
     *  所以改写只能留在这条腿上（签名前），URL 也只能从这两个入口取。 */
    private void installRestUrlScope(Class<?> sub) {
        for (Class<?> k = sub; k != null && k != Object.class; k = k.getSuperclass()) {
            Method[] ms;
            try {
                ms = k.getDeclaredMethods();
            } catch (Throwable t) {
                continue;
            }
            for (Method mm : ms) {
                String n = mm.getName();
                if (!n.equals("addCommonParamToUrl") && !n.equals("addCommonParamToBodyResult")) continue;
                Class<?>[] ps = mm.getParameterTypes();
                if (ps.length == 0 || !ps[0].getName().startsWith("okhttp3")) continue;
                api.deoptimize(mm);
                api.addHook("ip: param url scope", mm, new XposedInterface.Hooker() {
                    @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (!api.isIpLocationEnabled()) return chain.proceed();
                        String url = null;
                        try {
                            Object u = chain.getArg(0);
                            url = u == null ? null : u.toString();
                        } catch (Throwable ignore) { }
                        String old = sRestUrl.get();
                        sRestUrl.set(url);
                        try {
                            return chain.proceed();
                        } finally {
                            if (old == null) sRestUrl.remove(); else sRestUrl.set(old);
                        }
                    }
                });
                api.info("ip: rest url scope hook ok -> " + k.getName() + "." + n);
            }
        }
    }

    /** 全量 Activity 探针：记录去重类名，定位用户真实打开的页面（cap 40）。 */
    private void installActivityProbe() {
        try {
            final Class<?> act = api.load(cl, "android.app.Activity");
            Method up = act.getDeclaredMethod("onResume");
            api.deoptimize(up);
            api.addHook("ip: activity probe", up, new XposedInterface.Hooker() {
                @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                    try {
                        Object thiz = chain.getThisObject();
                        if (thiz != null) {
                            String n = thiz.getClass().getName();
                            if (seenActivities.size() < 40 && seenActivities.add(n)) {
                                api.info("ip: activity: " + n);
                            }
                        }
                    } catch (Throwable ignore0) { }
                    return chain.proceed();
                }
            });
            api.info("ip: activity probe ok");
        } catch (Throwable t) {
            api.debug("ip: activity probe unavailable: " + t);
        }
    }

    /** 6.4.0 空间页 UI 定域：AuthorSpaceActivity 打开期间放行 kr1.a.a 改写（窗口制）。
     *  6.4.0 空间 REST 由 kntr 直连 provider，svc 无法定位，只能按页面定位。 */
    private void installSpaceUiScope() {
        // 6.4.0 实测用户打开的空间页 = LocalAuthorSpaceActivity；AuthorSpaceActivity 为 6.3.0/遗留候选
        String[] acts = {"com.bilibili.app.authorspace.local.LocalAuthorSpaceActivity",
                "com.bilibili.app.authorspace.ui.AuthorSpaceActivity"};
        for (final String actName : acts) {
            try {
                final Class<?> act = api.load(cl, actName);
                Method up = null, down = null;
                try { up = act.getDeclaredMethod("onResume"); } catch (Throwable ig1) { }
                try { down = act.getDeclaredMethod("onPause"); } catch (Throwable ig2) { }
                hookSpaceActivity(actName, act, up, down);
            } catch (Throwable t) {
                api.debug("ip: space ui scope " + actName + " unavailable: " + t);
            }
        }
    }

    private void hookSpaceActivity(final String actName, Class<?> act, Method up, Method down) {
        try {
            if (up != null) {
                api.deoptimize(up);
                api.addHook("ip: space page open", up, new XposedInterface.Hooker() {
                    @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (sUiSpaceUntil == 0L) {
                            api.info("ip: space page open -> identity armed (15s window)");
                        }
                        sUiSpaceUntil = System.currentTimeMillis() + 15000L;
                        return chain.proceed();
                    }
                });
                api.info("ip: space ui scope hook ok -> " + actName + ".onResume");
            }
            if (down != null) {
                api.deoptimize(down);
                api.addHook("ip: space page close", down, new XposedInterface.Hooker() {
                    @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (sUiSpaceUntil != 0L) {
                            api.info("ip: space page close -> identity disarmed");
                        }
                        sUiSpaceUntil = 0L;
                        return chain.proceed();
                    }
                });
            }
        } catch (Throwable t) {
            api.debug("ip: space ui scope " + actName + " hook failed: " + t);
        }
    }

    /** 空间页传输通道探测：全局 OkHttpClient.newCall 抓 space 相关 URL（一次性/URL）。 */
    private void installNewCallProbe() {
        try {
            final Class<?> client = api.load(cl, "okhttp3.OkHttpClient");
            Method nc = null;
            for (Method mm : client.getDeclaredMethods()) {
                if (!mm.getName().equals("newCall")) continue;
                Class<?>[] ps = mm.getParameterTypes();
                if (ps.length == 1 && ps[0].getName().equals("okhttp3.Request")) { nc = mm; break; }
            }
            if (nc == null) {
                api.debug("ip: OkHttpClient.newCall not found");
                return;
            }
            final Method reqUrl = urlMethodOf(client);
            api.deoptimize(nc);
            api.addHook("ip: newcall probe", nc, new XposedInterface.Hooker() {
                @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                    try {
                        Object req = chain.getArg(0);
                        if (req != null && reqUrl != null) {
                            Object u = reqUrl.invoke(req);
                            String us = u == null ? null : String.valueOf(u);
                            if (us != null) {
                                String low = us.toLowerCase();
                                if (low.contains("space") && urlProbeSeen.add(low.substring(0, Math.min(120, low.length())))) {
                                    api.info("ip: newcall url probe: " + us.substring(0, Math.min(160, us.length())));
                                }
                            }
                        }
                    } catch (Throwable ignore0) { }
                    return chain.proceed();
                }
            });
            api.info("ip: newcall probe ok");
        } catch (Throwable t) {
            api.debug("ip: newcall probe unavailable: " + t);
        }
    }

    private Method urlMethodOf(Class<?> client) {
        try {
            Class<?> req = client.getClassLoader().loadClass("okhttp3.Request");
            Class<?> hu = client.getClassLoader().loadClass("okhttp3.HttpUrl");
            for (Method mm : req.getMethods()) {
                if (mm.getParameterTypes().length == 0 && mm.getReturnType() == hu
                        && (mm.getName().equals("Url") || mm.getName().equals("url"))) {
                    mm.setAccessible(true);
                    return mm;
                }
            }
        } catch (Throwable ignore) { }
        return null;
    }

    /** REST 评论/主页：按 URL 判定并改写 okhttp 请求参数。
     *  6.3.0: Aq0.a.intercept；6.4.0: Aq0.a.intercept 消失，okhttp 拦截器迁到 Cq0.a；
     *  6.9.0: 空间页拦截器 = l8n0（七 @RequestInterceptor 注解坐实），但 intercept
     *  声明在基类 f1y（dex 实证 l8n0 只声明 addCommonParam）——必须沿父类链找，
     *  只查 declared 会静默 skip 整条腿。挂到基类即覆盖全部子类拦截器，
     *  scope 仍由 classifyRest(url) 门控，语义不变。 */
    private void installRest() throws Throwable {
        installNewCallProbe();
        installSpaceUiScope();
        installActivityProbe();
        installSpaceRestParams();
        Method m = null;
        String restClsUsed = null;
        java.util.List<Class<?>> restCands = collectSpaceRestInterceptors();
        for (String cn : new String[]{"Aq0.a", "Cq0.a"}) {
            try {
                restCands.add(api.load(cl, cn));
            } catch (Throwable ignored) {
            }
        }
        for (Class<?> c : restCands) {
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                for (Method mm : k.getDeclaredMethods()) {
                    if (mm.getName().equals("intercept") && mm.getParameterTypes().length == 1) {
                        m = mm;
                        restClsUsed = k.getName();
                        break;
                    }
                }
                if (m != null) break;
            }
            if (m != null) break;
        }
        if (m == null) {
            api.warn("ip: rest interceptor (space/Aq0.a/Cq0.a) not present; skip");
            return;
        }
        final String restCls = restClsUsed;
        api.deoptimize(m);
        final Class<?> chainCls = m.getParameterTypes()[0];
        final Method reqMethod = reqMethod(chainCls);
        final Method urlMethod = urlMethod(reqMethod);
        api.addHook("ip: rest scope", m, new XposedInterface.Hooker() {
            @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                if (!api.isIpLocationEnabled()) return chain.proceed();
                Object chainObj = chain.getArg(0);
                Object req = reqMethod != null ? api.invoke(reqMethod, chainObj) : null;
                String url = urlString(urlMethod, req);
                if (url != null) {
                    String low = url.toLowerCase();
                    if ((low.contains("space") || low.contains("feed") || low.contains("region"))
                            && urlProbeSeen.add(low.substring(0, Math.min(120, low.length())))) {
                        api.info("ip: rest url probe: " + url.substring(0, Math.min(160, url.length())));
                    }
                }
                if (api.isVerboseLoggingEnabled()) {
                    api.info("ip: rest intercept url=" + url);
                }
                String kind = classifyRest(url);
                if (kind == null) return chain.proceed();
                String old = sScope.get();
                if (old == null) {
                    sScope.set(kind);
                    try {
                        return chain.proceed();
                    } finally {
                        sScope.remove();
                    }
                } else {
                    try {
                        return chain.proceed();
                    } finally {
                        sScope.set(old);
                    }
                }
            }
        });
        api.info("ip: rest interceptor hook ok -> " + restCls + ".intercept");
    }

    /** REST 公共参数注入点：XA0.a 是 okretro 所有参数拦截器的基类。
     *  addCommonParamToUrl(t, z.a) 接收 URL 并在内部调用 addCommonParam(Map)（同线程）。
     *  hook addCommonParamToUrl 记录 URL（ThreadLocal），
     *  hook addCommonParam 按 URL 判定主页/评论并改写 map。
     *  主页与评论都 -> android（国内版普通）。 */
    private void installRestParams() {
        if (restParamsAttempts.incrementAndGet() > MAX_RETRY) {
            // 6.4.0 okretro 参数基类移除；6.9.0 基类改名 f1y（dex 实证：l8n0 只声明
            // addCommonParam 覆写，intercept/ToUrl/ToBodyResult 全在 f1y）。XA0.a 路死
            // ⇒ 兜底挂基类 addCommonParam(Map)，否则评论/主页 REST 的 map 改写悬空
            // （l8n0 覆写只覆盖空间页；服务端当下自发属地行会掩盖这个缺口）。
            installRestParamsOnBase();
            return;
        }
        try {
            final Class<?> xa0 = api.load(cl, "XA0.a");
            // addCommonParamToUrl(t, z.a)：记录 URL
            Method toUrl = null;
            for (Method mm : xa0.getDeclaredMethods()) {
                if (mm.getName().equals("addCommonParamToUrl") && mm.getParameterTypes().length == 2) {
                    toUrl = mm;
                    break;
                }
            }
            if (toUrl != null) {
                api.deoptimize(toUrl);
                api.addHook("ip: rest url scope", toUrl, new XposedInterface.Hooker() {
                    @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (!api.isIpLocationEnabled()) return chain.proceed();
                        Object tVar = chain.getArg(0);
                        String url = tVar == null ? null : tVar.toString();
                        String kind = classifyRest(url);
                        if (kind == null) return chain.proceed();
                        String old = sScope.get();
                        if (old == null) {
                            sScope.set(kind);
                            try {
                                return chain.proceed();
                            } finally {
                                sScope.remove();
                            }
                        } else {
                            try {
                                return chain.proceed();
                            } finally {
                                sScope.set(old);
                            }
                        }
                    }
                });
                api.info("ip: rest url scope hook ok");
            }
            // addCommonParam(Map)：改写 mobi_app/build/channel
            Method acp = null;
            for (Method mm : xa0.getDeclaredMethods()) {
                if (mm.getName().equals("addCommonParam") && mm.getParameterTypes().length == 1
                        && mm.getParameterTypes()[0] == java.util.Map.class) {
                    acp = mm;
                    break;
                }
            }
            if (acp != null) {
                api.deoptimize(acp);
                api.addHook("ip: rest params", acp, restParamsHooker());
                api.info("ip: rest params hook ok -> XA0.a.addCommonParam");
            }
        } catch (ClassNotFoundException e) {
            if (installRestParamsOnBase(false)) {
                return;
            }
            api.debug("ip: XA0.a not loaded yet, retry");
            retry(new Runnable() {
                @Override public void run() {
                    installRestParams();
                }
            });
        } catch (Throwable t) {
            api.error("ip: rest params hook failed", t);
        }
    }

    private void installRestParamsOnBase() {
        installRestParamsOnBase(true);
    }

    /** 6.9.0+ 兜底：okretro 基类（6.9.0=f1y, 6.10.0=i4s）的 addCommonParam(Map)。
     *  从已定位的空间拦截器沿父类链上溯，再回退候选名并校验方法形状。 */
    private boolean installRestParamsOnBase(boolean warnIfMissing) {
        Class<?> base = null;
        Method acp = null;
        for (Class<?> sub : collectSpaceRestInterceptors()) {
            for (Class<?> k = sub.getSuperclass(); k != null && k != Object.class; k = k.getSuperclass()) {
                Method cand = findDeclaredAddCommonParam(k);
                if (cand != null && hasOkretroUrlScope(k)) {
                    base = k;
                    acp = cand;
                    break;
                }
            }
            if (acp != null) break;
        }
        if (acp == null) {
            for (String cn : new String[]{"i4s", "f1y"}) {
                try {
                    Class<?> k = api.load(cl, cn);
                    Method cand = findDeclaredAddCommonParam(k);
                    if (cand != null && hasOkretroUrlScope(k)) {
                        base = k;
                        acp = cand;
                        break;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (acp == null || base == null) {
            if (warnIfMissing) {
                api.warn("ip: rest params base (i4s/f1y) not present; give up");
            }
            return false;
        }
        try {
            api.deoptimize(acp);
            api.addHook("ip: rest params", acp, restParamsHooker());
            api.info("ip: rest params hook ok -> " + base.getName() + ".addCommonParam");
            return true;
        } catch (Throwable t) {
            api.warn("ip: rest params base (" + base.getName() + ") hook failed: " + t);
            return false;
        }
    }

    /** addCommonParam(Map) 的 map 改写 hooker（XA0.a 与 f1y 两代基类共用）。
     *  定域源认 sRestUrl（okretro 参数注入路径的 URL ThreadLocal，与 l8n0 腿同判据）：
     *  sScope 只由 okhttp intercept / 旧 XA0.a toUrl 腿设置，okretro 建参时它还是 null，
     *  6.9.0 实测只认 sScope 会让整条腿静默空转。 */
    private XposedInterface.Hooker restParamsHooker() {
        return new XposedInterface.Hooker() {
            @Override public Object intercept(XposedInterface.Chain chain) throws Throwable {
                Object result = chain.proceed();
                if (!api.isIpLocationEnabled()) return result;
                String scope = classifyRest(sRestUrl.get());
                if (scope == null) scope = sScope.get();
                if (scope == null) return result;
                Object arg = chain.getArg(0);
                if (arg instanceof java.util.Map) {
                    java.util.Map map = (java.util.Map) arg;
                    if (scope.startsWith("profile")) {
                        map.put("mobi_app", "android");
                        map.put("build", String.valueOf(2001100));
                        map.put("channel", "master");
                        if (api.isVerboseLoggingEnabled()) {
                            api.info("ip: rest params rewritten: profile -> mobi_app=android");
                        } else {
                            logRewrite(probeRest, "rest/profile 改写生效");
                        }
                    } else if (scope.startsWith("comment")) {
                        map.put("mobi_app", "android");
                        map.put("build", String.valueOf(BUILD));
                        map.put("channel", CHANNEL);
                        if (api.isVerboseLoggingEnabled()) {
                            api.info("ip: rest params rewritten: comment -> mobi_app=android");
                        } else {
                            logRewrite(probeRest, "rest/comment 改写生效");
                        }
                    }
                }
                return result;
            }
        };
    }

    /** 字节流内查找子串，返回下标（无则 -1）。 */
    private static int indexOfBytes(byte[] hay, String needle) {
        byte[] n = needle.getBytes();
        outer: for (int i = 0; i <= hay.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) {
                if (hay[i + j] != n[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    /** 在 protobuf 字节流中把 android_i 替换为 android_hd。
     *  protobuf string 字段格式：tag(1) + length(varint) + bytes。
     *  android_i(9字节) -> android_hd(10字节)，需重建数组并更新 length 前缀。
     *  返回新数组（未改写则返回 null）。 */
    private static byte[] rewriteMobiAppBytes(byte[] src) {
        if (src == null) return null;
        byte[] oldStr = "android_i".getBytes();
        // HD 端身份：与 android 档同为国内版（IP 属地、锁区稿件解锁两项实测等价），
        // 但服务端不再按普通手机端排国内广告位（详情页「视频提及」游戏卡 8/8 屏归零）。
        byte[] newStr = "android_hd".getBytes();
        int foundIdx = -1;
        for (int i = 0; i <= src.length - oldStr.length; i++) {
            boolean match = true;
            for (int j = 0; j < oldStr.length; j++) {
                if (src[i + j] != oldStr[j]) { match = false; break; }
            }
            if (match) { foundIdx = i; break; }
        }
        if (foundIdx < 0) return null;
        int lenPos = foundIdx - 1;
        if (lenPos < 0) return null;
        int oldLen = src[lenPos] & 0xFF;
        if (oldLen != oldStr.length) {
            return null;
        }
        int newLen = newStr.length;
        byte[] out = new byte[src.length + (newLen - oldLen)];
        System.arraycopy(src, 0, out, 0, lenPos);
        out[lenPos] = (byte) newLen;
        System.arraycopy(src, lenPos + 1, out, lenPos + 1, foundIdx - (lenPos + 1));
        System.arraycopy(newStr, 0, out, foundIdx, newLen);
        System.arraycopy(src, foundIdx + oldLen, out, foundIdx + newLen, src.length - (foundIdx + oldLen));
        return out;
    }

    private static String classifyRest(String url) {
        if (url == null) return null;
        try {
            String lower = url.toLowerCase();
            if (lower.contains("/x/v2/space")) return "profile-rest";
            for (String p : new String[]{
                    "/x/v2/reply", "/x/v2/reply/main", "/x/v2/reply/reply",
                    "/x/v2/reply/reply/cursor", "/x/v2/reply/folded",
                    "/x/v2/reply/reply/folded", "/x/v2/reply/msg_feed_list"}) {
                if (lower.contains(p)) return "comment-rest";
            }
        } catch (Throwable t) { /* ignore */ }
        return null;
    }

    // ---- 反射辅助 ----

    private Class<?> loadQuiet(String name) {
        try {
            return api.load(cl, name);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String strField(Object obj, String name) {
        try {
            Object v = getField(obj, name);
            return v == null ? null : String.valueOf(v);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object getField(Object obj, String name) {
        try {
            Field f = obj.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(obj);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isReplyMethod(String method) {
        if (method == null) return false;
        for (String s : REPLY_METHODS) {
            if (s.equals(method)) return true;
        }
        return false;
    }

    private static Object invokeStatic(Class<?> cls, String name, Class<?>[] sig, Object... args) {
        try {
            Method m = cls.getMethod(name, sig);
            m.setAccessible(true);
            return m.invoke(null, args);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object call(Object obj, String name, Object... args) {
        if (obj == null) return null;
        try {
            Method m = null;
            for (Method mm : obj.getClass().getMethods()) {
                if (mm.getName().equals(name) && mm.getParameterTypes().length == args.length) {
                    m = mm;
                    break;
                }
            }
            if (m == null) return null;
            m.setAccessible(true);
            return m.invoke(obj, args);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method reqMethod(Class<?> chainCls) {
        try {
            for (Method m : chainCls.getMethods()) {
                if (m.getName().equals("request") && m.getParameterTypes().length == 0) {
                    return m;
                }
            }
        } catch (Throwable t) { /* ignore */ }
        return null;
    }

    private static Method urlMethod(Method reqMethod) {
        if (reqMethod == null) return null;
        try {
            Class<?> reqCls = reqMethod.getReturnType();
            for (Method m : reqCls.getMethods()) {
                if (m.getName().equals("l") && m.getParameterTypes().length == 0) {
                    return m; // okhttp3 Request.l() -> HttpUrl
                }
            }
            for (Method m : reqCls.getMethods()) {
                if (m.getName().equals("url") && m.getParameterTypes().length == 0) {
                    return m;
                }
            }
        } catch (Throwable t) { /* ignore */ }
        return null;
    }

    private static String urlString(Method urlMethod, Object req) {
        if (urlMethod == null || req == null) return null;
        try {
            Object u = urlMethod.invoke(req);
            if (u == null) return null;
            return u.toString();
        } catch (Throwable t) {
            return null;
        }
    }
}