package com.mtv.browser

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var rootLayout: FrameLayout
    private lateinit var customViewContainer: FrameLayout
    private lateinit var topBarFullscreenBtn: Button

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isTvMode = false
    private var isImmersionMode = false
    private var pageGeneration = 0L
    private var documentStartSupported = false
    private var messageListenerSupported = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val targetUrl = "https://meetgo20.top/"

    private val adKeywords = listOf(
        "doubleclick", "googlesyndication", "adservice", "adnxs",
        "popads", "popcash", "exoclick", "bet", "casino",
        "t.me/dodotv_url", "t.me/akak988", "smartnote.blog/pp3"
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        isTvMode = uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            if (isTvMode) {
                isFocusable = true
                isFocusableInTouchMode = true
            }
        }

        customViewContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }

        val density = resources.displayMetrics.density

        val fsBgNormal = GradientDrawable().apply {
            setColor(Color.parseColor("#E6111827"))
            cornerRadius = 10f
            setStroke(2, Color.parseColor("#FACC15"))
        }
        val fsBgFocused = GradientDrawable().apply {
            setColor(Color.parseColor("#FFFACC15"))
            cornerRadius = 10f
            setStroke(3, Color.WHITE)
        }

        // TV 리모컨용 기존 네이티브 버튼. 휴대폰에는 추가하지 않습니다.
        topBarFullscreenBtn = Button(this).apply {
            text = "전체화면"
            textSize = if (isTvMode) 14f else 12f
            setTextColor(Color.WHITE)
            background = fsBgNormal
            setPadding((14 * density).toInt(), (4 * density).toInt(), (14 * density).toInt(), (4 * density).toInt())
            isFocusable = true
            isFocusableInTouchMode = false
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, (54 * density).toInt(), (10 * density).toInt(), 0)
            }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    background = fsBgFocused
                    setTextColor(Color.BLACK)
                } else {
                    background = fsBgNormal
                    setTextColor(Color.WHITE)
                }
            }
            setOnClickListener {
                triggerFullscreenFromButton()
            }
        }

        rootLayout.addView(webView)
        rootLayout.addView(customViewContainer)
        if (isTvMode) rootLayout.addView(topBarFullscreenBtn)

        setContentView(rootLayout)

        setupWebView()
        setupBackNavigation()
        webView.loadUrl(targetUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = false
        }

        if (!isTvMode) setupPhonePlayback()

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString()?.lowercase() ?: return null
                if (adKeywords.any { url.contains(it) }) {
                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                pageGeneration++
                mainHandler.removeCallbacksAndMessages(null)
                if (isImmersionMode && !isTvMode) {
                    showSystemBars()
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                isImmersionMode = false
                // 새 문서가 표시되기 전에 이전 문서에 UI를 삽입하지 않습니다.
                updatePlayButtonsVisibility(url)
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                injectCleanupCssAndDom()
                if (!isTvMode && isVodPlayUrl(url)) ensurePhoneAutoplayPermission()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view?.url != url) return
                injectCleanupCssAndDom()
                updatePlayButtonsVisibility(url)
                if (isTvMode) {
                    enableIframeAutoplayPermission()
                } else if (isVodPlayUrl(url)) {
                    ensurePhoneAutoplayPermission()
                }

                // 회차 이동 후 이전 페이지 작업이 새 페이지에 적용되지 않도록 보호합니다.
                val generation = pageGeneration
                // TV와 재생 페이지의 autoplay 재시도 일정은 그대로 유지합니다.
                // 휴대폰 일반 목록은 800ms의 가벼운 메뉴 재확인만 실행합니다.
                val delays = if (isTvMode || isVodPlayUrl(url)) {
                    listOf(800L, 1800L, 3200L)
                } else {
                    listOf(800L)
                }
                for (delay in delays) {
                    mainHandler.postDelayed({
                        if (generation == pageGeneration && webView.url == url) {
                            if (isTvMode) {
                                injectCleanupCssAndDom()
                                enableIframeAutoplayPermission()
                                tryBestEffortAutoPlay()
                            } else {
                                // 전체 CSS/DOM 스크립트를 다시 전달하지 않습니다.
                                if (delay == 800L) {
                                    webView.evaluateJavascript(
                                        "if (typeof window.__mtvRefreshPhoneMenu === 'function') window.__mtvRefreshPhoneMenu();",
                                        null
                                    )
                                }
                                if (isVodPlayUrl(url)) ensurePhoneAutoplayPermission()
                            }
                            updatePlayButtonsVisibility(webView.url)
                        }
                    }, delay)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null || view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                customViewContainer.addView(view)
                customViewContainer.visibility = View.VISIBLE
                webView.visibility = View.GONE
                topBarFullscreenBtn.visibility = View.GONE
                hideSystemBars()
                if (!isTvMode) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }

            override fun onHideCustomView() {
                if (customView == null) return
                customViewContainer.removeView(customView)
                customViewContainer.visibility = View.GONE
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                webView.visibility = View.VISIBLE
                showSystemBars()
                updatePlayButtonsVisibility(webView.url)
                if (!isTvMode) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    }

    private fun isVodPlayUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = Uri.parse(url)
        val path = uri.path.orEmpty()
        return uri.scheme == "https" && uri.host == "meetgo20.top" &&
            path.contains("/vod/play/")
    }

    private fun updatePlayButtonsVisibility(url: String?) {
        val isPlay = isVodPlayUrl(url)
        val inCustomView = customView != null
        topBarFullscreenBtn.visibility = if (isTvMode && isPlay && !inCustomView && !isImmersionMode) View.VISIBLE else View.GONE
    }

    private fun triggerFullscreenFromButton() {
        if (customView != null) {
            webView.webChromeClient?.onHideCustomView()
            return
        }

        val js = """
            (function() {
                var targetIframe = null;
                document.querySelectorAll('iframe').forEach(function(f) {
                    var src = f.src || '';
                    var r = f.getBoundingClientRect();
                    if (src.indexOf('xiaoca.top') !== -1 || (r.width > 200 && r.height > 120)) {
                        targetIframe = f;
                    }
                });
                if (targetIframe) {
                    try {
                        if (targetIframe.requestFullscreen) { targetIframe.requestFullscreen(); return 'iframe_fs'; }
                        if (targetIframe.webkitRequestFullscreen) { targetIframe.webkitRequestFullscreen(); return 'iframe_fs'; }
                    } catch (e) {}
                }
                var v = document.querySelector('video');
                if (v) {
                    try {
                        if (v.requestFullscreen) { v.requestFullscreen(); return 'video_fs'; }
                        if (v.webkitRequestFullscreen) { v.webkitRequestFullscreen(); return 'video_fs'; }
                    } catch (e) {}
                }
                return 'fallback';
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { res ->
            if (res == "\"fallback\"") {
                toggleImmersionMode()
            }
        }
    }

    private fun toggleImmersionMode() {
        if (!isTvMode) {
            togglePhoneImmersionMode()
            return
        }
        isImmersionMode = !isImmersionMode
        if (isImmersionMode) {
            topBarFullscreenBtn.visibility = View.GONE
            hideSystemBars()
            if (!isTvMode) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            val js = """
                (function() {
                    var header = document.querySelector('header, .ewave-header, [class*="header"]');
                    if (header) header.style.setProperty('display', 'none', 'important');
                    var pos = document.querySelector('.player-position');
                    if (pos) pos.style.setProperty('display', 'none', 'important');
                    var detail = document.querySelector('.ewave-player__detail');
                    if (detail) detail.style.setProperty('display', 'none', 'important');
                    var box = document.querySelector('.ewave-player__video');
                    if (box) box.scrollIntoView({ behavior: 'instant', block: 'center' });
                })();
            """.trimIndent()
            webView.evaluateJavascript(js, null)
        } else {
            showSystemBars()
            if (!isTvMode) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val js = """
                (function() {
                    var header = document.querySelector('header, .ewave-header, [class*="header"]');
                    if (header) header.style.removeProperty('display');
                    var pos = document.querySelector('.player-position');
                    if (pos) pos.style.removeProperty('display');
                    var detail = document.querySelector('.ewave-player__detail');
                    if (detail) detail.style.removeProperty('display');
                })();
            """.trimIndent()
            webView.evaluateJavascript(js, null)
            updatePlayButtonsVisibility(webView.url)
        }
    }

    // AndroidX WebKit의 출처 제한 기능으로 실제 플레이어 프레임에서만 실행합니다.
    // 일반 evaluateJavascript는 최상위 문서에만 실행되므로 외부 플레이어에는 닿지 않습니다.
    private fun setupPhonePlayback() {
        documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        messageListenerSupported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

        if (messageListenerSupported) {
            WebViewCompat.addWebMessageListener(
                webView, "MtvMenu", setOf("https://meetgo20.top")
            ) { _, message, sourceOrigin, isMainFrame, _ ->
                if (isMainFrame && sourceOrigin.scheme == "https" &&
                    sourceOrigin.host == "meetgo20.top" && message.data == "fullscreen-fallback" &&
                    isVodPlayUrl(webView.url) && customView == null && !isImmersionMode) {
                    togglePhoneImmersionMode()
                }
            }
        }

        if (documentStartSupported) {
            // 반드시 최초 loadUrl() 전에 등록합니다.
            WebViewCompat.addDocumentStartJavaScript(
                webView, phonePermissionScript(), setOf("https://meetgo20.top")
            )
            WebViewCompat.addDocumentStartJavaScript(
                webView, phonePlayerScript(), setOf("https://xiaoca.top")
            )
        }
    }

    private fun ensurePhoneAutoplayPermission() {
        // document-start 미지원 기기 및 늦게 생성된 iframe에 대한 보조 처리입니다.
        // 외부 플레이어 자체의 스크립트 실행은 미지원 기기에서 보장할 수 없습니다.
        webView.evaluateJavascript(phonePermissionScript(), null)
    }

    private fun phonePermissionScript(): String = """
        (function() {
            if (window !== window.top || location.origin !== 'https://meetgo20.top') return;
            function isPlayPage() { return location.pathname.indexOf('/vod/play/') !== -1; }
            function grant(frame) {
                if (!isPlayPage() || !frame || frame.tagName !== 'IFRAME' ||
                    frame.id === 'buffer' || frame.id === 'install') return;
                try {
                    var url = new URL(frame.getAttribute('src') || '', location.href);
                    if (url.origin !== 'https://xiaoca.top' || url.pathname !== '/one/onet.php') return;
                } catch (e) { return; }
                var current = frame.getAttribute('allow') || '';
                // 사이트의 기존 제한 및 다른 권한을 보존합니다. iframe을 재로딩하지 않습니다.
                if (!/(^|;)\s*autoplay(?:\s|;|$)/i.test(current)) {
                    frame.setAttribute('allow', current.trim().replace(/;\s*$/, '') +
                        (current.trim() ? '; ' : '') + 'autoplay');
                }
            }
            function scan() { document.querySelectorAll('iframe').forEach(grant); }
            scan();
            if (window.__mtvPhonePermissionObserver) return;
            var observer = new MutationObserver(function(records) {
                records.forEach(function(record) {
                    if (record.type === 'attributes') { grant(record.target); return; }
                    record.addedNodes.forEach(function(node) {
                        if (node.nodeType !== 1) return;
                        grant(node);
                        if (node.querySelectorAll) node.querySelectorAll('iframe').forEach(grant);
                    });
                });
            });
            observer.observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ['src'] });
            window.__mtvPhonePermissionObserver = observer;
        })();
    """.trimIndent()

    private fun phonePlayerScript(): String = """
        (function() {
            if (window === window.top || location.origin !== 'https://xiaoca.top' ||
                location.pathname !== '/one/onet.php' || window.__mtvPhonePlayer) return;
            // 허용된 부모 사이트의 임베드에서만 자동 재생합니다.
            var permittedParent = false;
            try {
                permittedParent = (location.ancestorOrigins &&
                    Array.from(location.ancestorOrigins).indexOf('https://meetgo20.top') !== -1) ||
                    (document.referrer && new URL(document.referrer).origin === 'https://meetgo20.top');
            } catch (e) {}
            if (!permittedParent) return;
            window.__mtvPhonePlayer = true;
            var started = Date.now(), attempts = 0, pending = false, done = false;
            var lastAttempt = 0, currentVideo = null, timer = null;
            function hasSource(v) {
                return !!(v && (v.currentSrc || v.getAttribute('src') || v.srcObject ||
                    v.querySelector('source[src]')));
            }
            function report(event, v, detail) {
                try {
                    var payload = { event: event, elapsedMs: Date.now() - started,
                        attempts: attempts, detail: String(detail || '').slice(0, 500),
                        videoCount: document.querySelectorAll('video').length,
                        hasSource: hasSource(v), readyState: v ? v.readyState : null,
                        networkState: v ? v.networkState : null,
                        paused: v ? v.paused : null, muted: v ? v.muted : null,
                        mediaError: v && v.error ? v.error.code : null };
                    if (window.MtvPlayerEvents) window.MtvPlayerEvents.postMessage(JSON.stringify(payload));
                } catch (e) {}
            }
            function stop() {
                done = true;
                if (timer !== null) { clearInterval(timer); timer = null; }
            }
            function selectVideo() {
                var all = Array.from(document.querySelectorAll('video'));
                if (!all.length) return null;
                // 큰 실제 재생 영역을 우선하되, 아직 레이아웃이 없는 단일 video도 인식합니다.
                all.sort(function(a, b) {
                    var ra = a.getBoundingClientRect(), rb = b.getBoundingClientRect();
                    return rb.width * rb.height - ra.width * ra.height;
                });
                return all[0];
            }
            function check() {
                if (done || pending || document.hidden) return;
                var v = selectVideo();
                if (v && v !== currentVideo) {
                    currentVideo = v;
                    report('video-found', v);
                }
                if (Date.now() - started >= 25000) {
                    report('timeout', v, !v ? 'no-video' : !hasSource(v) ? 'no-source' : 'not-playing');
                    stop(); return;
                }
                if (!v || !hasSource(v)) return;
                if (!v.paused && !v.ended) { report('already-playing', v); stop(); return; }
                if (v.ended || attempts >= 3) { stop(); return; }
                if (Date.now() - lastAttempt < 1200) return;
                // 소스가 지정된 뒤 요청합니다. preload=none인 플레이어의 경우 play()가 로딩을 시작합니다.
                if (v.readyState === 0 && Date.now() - started < 1000) return;
                lastAttempt = Date.now(); attempts++; pending = true;
                report('play-request', v);
                function rejected(error) {
                    pending = false;
                    var name = error && error.name || 'Error';
                    report('play-rejected', v, name + ': ' + (error && error.message || ''));
                    // 정책 거부 시 사용자 클릭을 흉내 내거나 음소거를 강요하지 않습니다.
                    if (name === 'NotAllowedError' || name === 'NotSupportedError' || attempts >= 3) stop();
                }
                try {
                    var promise = v.play();
                    if (promise && typeof promise.then === 'function') {
                        promise.then(function() {
                            pending = false;
                            report('play-resolved', v);
                            stop();
                        }).catch(rejected);
                    } else { pending = false; }
                } catch (error) { rejected(error); }
            }
            document.addEventListener('playing', function(e) {
                if (e.target && e.target.tagName === 'VIDEO') {
                    report('playing', e.target); stop();
                }
            }, true);
            document.addEventListener('pause', function(e) {
                if (e.target && e.target.tagName === 'VIDEO') report('pause', e.target);
            }, true);
            document.addEventListener('error', function(e) {
                if (e.target && e.target.tagName === 'VIDEO') report('media-error', e.target);
            }, true);
            ['pointerdown', 'keydown'].forEach(function(name) {
                document.addEventListener(name, function(e) {
                    if (e.isTrusted && !done) { report('manual-interaction', currentVideo); stop(); }
                }, true);
            });
            ['loadedmetadata', 'canplay'].forEach(function(name) {
                document.addEventListener(name, check, true);
            });
            window.addEventListener('pagehide', stop, {once:true});
            report('script-installed', null);
            timer = setInterval(function() {
                // play() Promise가 오래 pending이어도 관찰 종료 시간을 넘기지 않습니다.
                if (!done && Date.now() - started >= 25000) {
                    report('timeout', currentVideo, pending ? 'play-pending' :
                        !currentVideo ? 'no-video' : !hasSource(currentVideo) ? 'no-source' : 'not-playing'); stop();
                } else { check(); }
            }, 350);
            check();
        })();
    """.trimIndent()

    private fun togglePhoneImmersionMode() {
        if (isImmersionMode) {
            isImmersionMode = false
            webView.evaluateJavascript("""
                (function() {
                    document.documentElement.classList.remove('mtv-phone-immersive');
                    document.querySelectorAll('.mtv-immersive-player').forEach(function(el) {
                        el.classList.remove('mtv-immersive-player');
                    });
                })();
            """.trimIndent(), null)
            showSystemBars()
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            updatePlayButtonsVisibility(webView.url)
            return
        }
        if (!isVodPlayUrl(webView.url) || customView != null) return
        val generation = pageGeneration
        webView.evaluateJavascript("""
            (function() {
                var target = window.__mtvFindPhonePlayer && window.__mtvFindPhonePlayer();
                if (!target) return false;
                var box = target.closest('.ewave-player__video') || target;
                box.classList.add('mtv-immersive-player');
                document.documentElement.classList.add('mtv-phone-immersive');
                return true;
            })();
        """.trimIndent()) { result ->
            if (result == "true" && generation == pageGeneration && customView == null && !isImmersionMode) {
                isImmersionMode = true
                hideSystemBars()
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    // TV의 기존 처리 (휴대폰에서는 호출하지 않습니다).
    // 외부 영상 iframe에 autoplay 권한을 위임합니다.
    // 기존 iframe은 권한 속성을 적용한 뒤 한 번만 다시 로드하고,
    // 이후 동적으로 추가되는 iframe도 MutationObserver로 감시합니다.
    private fun enableIframeAutoplayPermission() {
        val js = """
            (function() {
                function grantAutoplay(frame) {
                    if (!frame || frame.tagName !== 'IFRAME') return;
                    var src = frame.getAttribute('src') || '';
                    var rect = frame.getBoundingClientRect();
                    var isPlayer = src.indexOf('xiaoca.top') !== -1 ||
                                   (rect.width > 200 && rect.height > 120);
                    if (!isPlayer) return;

                    var currentAllow = frame.getAttribute('allow') || '';
                    var hasAutoplay = /(^|[;\s])autoplay([;\s]|$)/i.test(currentAllow);
                    if (!hasAutoplay) {
                        frame.setAttribute('allow', 'autoplay; fullscreen; picture-in-picture');
                        frame.setAttribute('allowfullscreen', 'allowfullscreen');
                        if (src && frame.getAttribute('data-mtv-autoplay-reloaded') !== '1') {
                            frame.setAttribute('data-mtv-autoplay-reloaded', '1');
                            frame.src = src;
                        }
                    }
                }

                document.querySelectorAll('iframe').forEach(grantAutoplay);

                if (!window.__mtvAutoplayObserverInstalled) {
                    window.__mtvAutoplayObserverInstalled = true;
                    var observer = new MutationObserver(function(records) {
                        records.forEach(function(record) {
                            record.addedNodes.forEach(function(node) {
                                if (node.nodeType !== 1) return;
                                if (node.tagName === 'IFRAME') grantAutoplay(node);
                                if (node.querySelectorAll) {
                                    node.querySelectorAll('iframe').forEach(grantAutoplay);
                                }
                            });
                        });
                    });
                    observer.observe(document.documentElement, { childList: true, subtree: true });
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    // 부모 페이지의 video만 직접 제어할 수 있습니다. xiaoca.top 내부 video는
    // cross-origin이므로 직접 접근하지 않고 iframe 권한 위임과 focus만 시도합니다.
    private fun tryBestEffortAutoPlay() {
        val js = """
            (function() {
                document.querySelectorAll('iframe').forEach(function(f) {
                    var src = f.src || '';
                    var r = f.getBoundingClientRect();
                    if (src.indexOf('xiaoca.top') !== -1 || (r.width > 200 && r.height > 120)) {
                        try { f.focus(); } catch (e) {}
                    }
                });
                document.querySelectorAll('video').forEach(function(v) {
                    v.setAttribute('autoplay', 'true');
                    if (v.paused) {
                        var p = v.play();
                        if (p && p.catch) {
                            p.catch(function() {
                                v.muted = true;
                                v.play().catch(function(){});
                            });
                        }
                    }
                });
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun injectCleanupCssAndDom() {
        val phoneMenuEnabled = !isTvMode
        val js = """
            (function() {
                if (!document.getElementById('mtv-clean-style')) {
                    var style = document.createElement('style');
                    style.id = 'mtv-clean-style';
                    style.innerHTML = `
                        .ewave-header__logo { display: none !important; }
                        .yk-pannela, .left_ban { display: none !important; }
                        a[href*="banner2"], a[href*="type/999"] { display: none !important; }
                        .more-btn { display: none !important; }
                        iframe[src*="ad"], [class*="banner"], [id*="banner"],
                        [class*="ranking"], [id*="ranking"], .rank-box, .notice-bar,
                        [class*="popup"], [id*="popup"] {
                            display: none !important;
                        }
                        .ewave-header__menu.nav-slide .swiper-wrapper {
                            display: flex !important;
                            align-items: center !important;
                            flex-wrap: nowrap !important;
                            gap: 4px !important;
                        }
                        .ewave-header__menu.nav-slide .swiper-slide {
                            width: auto !important;
                            flex: 0 0 auto !important;
                        }
                        #mtv-search-toggle-btn {
                            background: transparent;
                            border: none;
                            color: #ffffff;
                            font-size: 16px;
                            padding: 4px 8px;
                            cursor: pointer;
                            flex: 0 0 auto;
                        }
                        #mtv-fullscreen-menu-btn {
                            background: transparent;
                            border: none;
                            color: #facc15;
                            font-size: 18px;
                            font-weight: 600;
                            white-space: nowrap;
                            padding: 4px 6px;
                            cursor: pointer;
                            flex: 0 0 auto;
                        }
                        #mtv-fullscreen-menu-btn:focus-visible {
                            outline: 1px solid #facc15;
                        }
                        .mtv-phone-menu-shell {
                            display: grid !important;
                            --mtv-side-width: clamp(38px, 10vw, 44px);
                            grid-template-columns: var(--mtv-side-width) minmax(0, 1fr) var(--mtv-side-width) !important;
                            align-items: center !important;
                            width: 100% !important;
                            max-width: 100% !important;
                            min-width: 0 !important;
                            box-sizing: border-box !important;
                            margin: 0 !important;
                            padding: 0 !important;
                            gap: 0 !important;
                        }
                        .mtv-phone-menu-shell > .ewave-header__menu {
                            grid-column: 2 !important;
                            grid-row: 1 !important;
                            float: none !important;
                            position: relative !important;
                            inset: auto !important;
                            width: 100% !important;
                            min-width: 0 !important;
                            max-width: 100% !important;
                            box-sizing: border-box !important;
                            margin: 0 !important;
                            overflow-x: hidden !important;
                        }
                        /* 휴대폰 가운데 메뉴의 가는 선만 제거합니다.
                           원래 헤더 테두리 및 활성 탭의 밑줄은 변경하지 않습니다. */
                        .mtv-phone-menu-shell,
                        .mtv-phone-menu-shell > .ewave-header__menu,
                        .mtv-phone-menu-shell .swiper-wrapper {
                            border: 0 !important;
                            box-shadow: none !important;
                            background-image: none !important;
                        }
                        .mtv-phone-menu-shell::before,
                        .mtv-phone-menu-shell::after,
                        .mtv-phone-menu-shell > .ewave-header__menu::before,
                        .mtv-phone-menu-shell > .ewave-header__menu::after,
                        .mtv-phone-menu-shell .swiper-wrapper::before,
                        .mtv-phone-menu-shell .swiper-wrapper::after {
                            content: none !important;
                            display: none !important;
                        }
                        .mtv-phone-menu-shell > .ewave-header__menu,
                        .mtv-phone-menu-shell .swiper-wrapper {
                            scrollbar-width: none !important;
                        }
                        .mtv-phone-menu-shell > .ewave-header__menu::-webkit-scrollbar,
                        .mtv-phone-menu-shell .swiper-wrapper::-webkit-scrollbar,
                        .mtv-phone-menu-shell .swiper-scrollbar {
                            display: none !important;
                        }
                        /* Swiper가 계산하는 슬라이드 폭과 실제 폭을 일치시킵니다.
                           좁은 화면에서 글자를 줄바꿈하거나 말줄임하지 않습니다. */
                        .mtv-phone-menu-shell .swiper-wrapper {
                            display: flex !important;
                            align-items: center !important;
                            flex-wrap: nowrap !important;
                            gap: 0 !important;
                            margin: 0 !important;
                            padding: 0 !important;
                        }
                        .mtv-phone-menu-shell .swiper-slide {
                            flex: 0 0 auto !important;
                            width: auto !important;
                            min-width: max-content !important;
                            max-width: none !important;
                            box-sizing: border-box !important;
                            white-space: nowrap !important;
                            overflow: visible !important;
                        }
                        .mtv-phone-menu-shell .swiper-slide > a {
                            display: inline-flex !important;
                            align-items: center !important;
                            justify-content: center !important;
                            box-sizing: border-box !important;
                            width: auto !important;
                            min-width: max-content !important;
                            max-width: none !important;
                            padding-inline: clamp(4px, 1.15vw, 9px) !important;
                            white-space: nowrap !important;
                            overflow: visible !important;
                            text-overflow: clip !important;
                            font-size: clamp(13px, 3.8vw, 16px) !important;
                            line-height: 1.35 !important;
                        }
                        .mtv-phone-menu-shell.mtv-phone-native-scroll > .ewave-header__menu {
                            overflow-x: auto !important;
                            scrollbar-width: none !important;
                            touch-action: pan-x pan-y !important;
                        }
                        .mtv-phone-menu-shell.mtv-phone-native-scroll .swiper-wrapper {
                            width: max-content !important;
                            min-width: 100% !important;
                            transform: none !important;
                            transition: none !important;
                        }
                        .mtv-phone-menu-shell > .mtv-phone-menu-home,
                        .mtv-phone-menu-shell > .mtv-phone-menu-action {
                            display: flex !important;
                            align-items: center !important;
                            justify-content: center !important;
                            grid-row: 1 !important;
                            align-self: stretch !important;
                            width: var(--mtv-side-width) !important;
                            min-width: var(--mtv-side-width) !important;
                            max-width: var(--mtv-side-width) !important;
                            min-height: 40px !important;
                            flex-shrink: 0 !important;
                            padding: 0 !important;
                            margin: 0 !important;
                            box-sizing: border-box !important;
                            border: none !important;
                            border-radius: 0 !important;
                            background: transparent !important;
                            line-height: 1 !important;
                            text-decoration: none !important;
                            font-size: 20px !important;
                            color: #fff !important;
                            cursor: pointer;
                            z-index: 1;
                        }
                        .mtv-phone-menu-shell > .mtv-phone-menu-home {
                            grid-column: 1 !important;
                            font-size: 24px !important;
                        }
                        .mtv-phone-menu-shell > .mtv-phone-menu-action {
                            grid-column: 3 !important;
                        }
                        .mtv-phone-menu-shell > #mtv-fullscreen-menu-btn {
                            color: #facc15 !important;
                        }
                        .mtv-phone-menu-shell > .mtv-phone-menu-home:focus-visible,
                        .mtv-phone-menu-shell > .mtv-phone-menu-action:focus-visible {
                            outline: 1px solid #facc15 !important;
                            outline-offset: -1px;
                        }
                        /* 원본 사이트에서 확인한 ul.ewave-page.text-center.clearfix.
                           clearfix 가상 요소가 배치에 끼어드는 문제를 제거합니다.
                           첫/마지막 페이지처럼 버튼이 3개인 경우도 자동으로 한 줄에 맞춥니다. */
                        html.mtv-phone-layout ul.ewave-page {
                            display: flex !important;
                            flex-wrap: nowrap !important;
                            align-items: stretch !important;
                            justify-content: center !important;
                            gap: clamp(3px, 1vw, 8px) !important;
                            width: 100% !important;
                            min-width: 0 !important;
                            max-width: 540px !important;
                            box-sizing: border-box !important;
                            margin-inline: auto !important;
                            padding-inline: 0 !important;
                        }
                        html.mtv-phone-layout ul.ewave-page::before,
                        html.mtv-phone-layout ul.ewave-page::after {
                            content: none !important;
                            display: none !important;
                        }
                        /* 사이트의 PC용 개별 페이지 번호는 휴대폰에서 숨깁니다. */
                        html.mtv-phone-layout ul.ewave-page > li.hide-mobile {
                            display: none !important;
                        }
                        html.mtv-phone-layout ul.ewave-page > li:not(.hide-mobile) {
                            display: flex !important;
                            align-items: stretch !important;
                            justify-content: center !important;
                            flex: 1 1 0 !important;
                            float: none !important;
                            width: auto !important;
                            min-width: 0 !important;
                            max-width: none !important;
                            min-height: 40px !important;
                            box-sizing: border-box !important;
                            padding: 0 !important;
                            margin: 0 !important;
                            list-style: none !important;
                            white-space: nowrap !important;
                        }
                        /* 원본 모바일 현재/전체 페이지 번호 (예: 2/42)는 조금 넓게. */
                        html.mtv-phone-layout ul.ewave-page > li.hide-pc:not(.hide-mobile) {
                            flex: 1.5 1 0 !important;
                        }
                        html.mtv-phone-layout ul.ewave-page > li:not(.hide-mobile) > a,
                        html.mtv-phone-layout ul.ewave-page > li:not(.hide-mobile) > span {
                            display: flex !important;
                            align-items: center !important;
                            justify-content: center !important;
                            width: 100% !important;
                            min-width: 0 !important;
                            max-width: none !important;
                            min-height: 40px !important;
                            box-sizing: border-box !important;
                            margin: 0 !important;
                            padding: 5px 2px !important;
                            font-size: clamp(13px, 3.8vw, 16px) !important;
                            line-height: 1.25 !important;
                            white-space: nowrap !important;
                            text-overflow: clip !important;
                        }
                        /* 검색 기능은 그대로 두고 좁은 화면에서 닫기 버튼 공간을 확보합니다. */
                        html.mtv-phone-layout #mtv-search-overlay .ewave-header__search,
                        html.mtv-phone-layout #mtv-search-overlay form#search,
                        html.mtv-phone-layout #mtv-search-overlay input[name="wd"] {
                            min-width: 0 !important;
                            box-sizing: border-box !important;
                        }
                        html.mtv-phone-layout #mtv-search-overlay .ewave-header__search,
                        html.mtv-phone-layout #mtv-search-overlay input[name="wd"] {
                            flex: 1 1 0 !important;
                            width: auto !important;
                        }
                        html.mtv-phone-layout #mtv-search-overlay #mtv-search-close-btn {
                            flex: 0 0 auto !important;
                            white-space: nowrap !important;
                        }
                        html.mtv-phone-immersive .ewave-header {
                            display: none !important;
                        }
                        .mtv-immersive-player {
                            position: fixed !important;
                            top: 0 !important;
                            left: 0 !important;
                            right: 0 !important;
                            bottom: 0 !important;
                            width: 100vw !important;
                            height: 100vh !important;
                            max-width: none !important;
                            max-height: none !important;
                            padding: 0 !important;
                            margin: 0 !important;
                            z-index: 2147483647 !important;
                            background: #000 !important;
                        }
                        .mtv-immersive-player iframe, .mtv-immersive-player video {
                            width: 100% !important;
                            height: 100% !important;
                            max-width: none !important;
                            max-height: none !important;
                            object-fit: contain;
                        }
                        #mtv-search-overlay {
                            display: none;
                            position: fixed;
                            top: 8px;
                            left: 8px;
                            right: 8px;
                            z-index: 999999;
                            background: #111827;
                            border: 1px solid #facc15;
                            border-radius: 8px;
                            padding: 6px 10px;
                        }
                        #mtv-search-overlay.open {
                            display: flex !important;
                            align-items: center;
                            gap: 6px;
                        }
                        #mtv-search-overlay .ewave-header__search {
                            display: block !important;
                            width: 100% !important;
                            margin: 0 !important;
                        }
                        #mtv-search-overlay form#search {
                            display: flex !important;
                            width: 100% !important;
                            gap: 6px;
                        }
                        #mtv-search-overlay input[name="wd"] {
                            flex: 1 !important;
                            width: 100% !important;
                            color: #111 !important;
                            background: #fff !important;
                            border-radius: 4px;
                            padding: 6px 8px;
                        }
                        #mtv-search-close-btn {
                            background: #374151;
                            color: #fff;
                            border: none;
                            border-radius: 4px;
                            padding: 6px 10px;
                        }
                    `;
                    (document.head || document.documentElement).appendChild(style);
                }

                // TV의 기존 메뉴 정리는 그대로 둡니다. 휴대폰은 메뉴 동기화 시에만 처리합니다.
                if (!$phoneMenuEnabled) {
                    document.querySelectorAll('.ewave-header__menu li.swiper-slide').forEach(function(li) {
                        var txt = (li.innerText || '').trim();
                        var a = li.querySelector('a');
                        var href = a ? (a.getAttribute('href') || '') : '';
                        if (txt.indexOf('링크동맹') !== -1 || href.indexOf('banner2') !== -1 || href.indexOf('type/999') !== -1) {
                            li.style.display = 'none';
                        }
                    });
                }

                function syncSearchMenu() {
                    var menuList = document.querySelector('.ewave-header__menu ul.swiper-wrapper');
                    var searchBox = document.querySelector('.ewave-header__search');
                    if (menuList && searchBox && document.body && !document.getElementById('mtv-search-toggle-btn')) {
                        var overlay = document.getElementById('mtv-search-overlay');
                        if (!overlay) {
                            overlay = document.createElement('div');
                            overlay.id = 'mtv-search-overlay';
                            overlay.appendChild(searchBox);
                            var closeBtn = document.createElement('button');
                            closeBtn.id = 'mtv-search-close-btn';
                            closeBtn.type = 'button';
                            closeBtn.innerText = '닫기';
                            closeBtn.onclick = function() { overlay.classList.remove('open'); };
                            overlay.appendChild(closeBtn);
                            document.body.appendChild(overlay);
                        }

                        var li = document.createElement('li');
                        li.className = 'swiper-slide';
                        var toggleBtn = document.createElement('button');
                        toggleBtn.id = 'mtv-search-toggle-btn';
                        toggleBtn.type = 'button';
                        toggleBtn.innerHTML = '&#128269;';
                        toggleBtn.onclick = function() {
                            overlay.classList.add('open');
                            var input = overlay.querySelector('input[name="wd"]');
                            if (input) setTimeout(function() { input.focus(); }, 100);
                        };
                        li.appendChild(toggleBtn);
                        menuList.appendChild(li);
                    }
                }
                if (!$phoneMenuEnabled) syncSearchMenu();

                // 휴대폰 전용: 가운데 기존 Swiper를 유지하고 홈/기능 버튼은 좌우에 고정합니다.
                if ($phoneMenuEnabled && location.origin === 'https://meetgo20.top') {
                    document.documentElement.classList.add('mtv-phone-layout');

                    function findPhonePlayer() {
                        var frames = Array.from(document.querySelectorAll('iframe'));
                        var found = frames.find(function(f) {
                            if (f.id === 'buffer' || f.id === 'install') return false;
                            try {
                                var u = new URL(f.getAttribute('src') || '', location.href);
                                var rect = f.getBoundingClientRect();
                                return u.origin === 'https://xiaoca.top' && u.pathname === '/one/onet.php' &&
                                    rect.width > 0 && rect.height > 0;
                            } catch (e) { return false; }
                        });
                        return found || document.querySelector('.ewave-player__video video');
                    }
                    window.__mtvFindPhonePlayer = findPhonePlayer;
                    function openPhoneFullscreen(event) {
                        event.preventDefault();
                        event.stopPropagation();
                        var player = findPhonePlayer();
                        if (!player) return;
                        var fallback = function() {
                            if (window.MtvMenu) window.MtvMenu.postMessage('fullscreen-fallback');
                        };
                        try {
                            // 실제 클릭 안에서 호출하여 사용자 활성화를 보존합니다.
                            var request = player.requestFullscreen || player.webkitRequestFullscreen;
                            if (!request) { fallback(); return; }
                            var result = request.call(player);
                            if (result && result.catch) result.catch(fallback);
                        } catch (e) { fallback(); }
                    }

                    function ensurePhoneSearchOverlay() {
                        var overlay = document.getElementById('mtv-search-overlay');
                        // 사이트가 검색 영역을 다시 생성하면 새 폼을 사용합니다.
                        var searchBox = document.querySelector('.ewave-header .ewave-header__search') ||
                                        document.querySelector('.ewave-header__search');
                        if (!searchBox || !document.body) return overlay;
                        if (!overlay) {
                            overlay = document.createElement('div');
                            overlay.id = 'mtv-search-overlay';
                            var closeBtn = document.createElement('button');
                            closeBtn.id = 'mtv-search-close-btn';
                            closeBtn.type = 'button';
                            closeBtn.innerText = '닫기';
                            closeBtn.onclick = function() { overlay.classList.remove('open'); };
                            overlay.appendChild(closeBtn);
                            document.body.appendChild(overlay);
                        }
                        if (!overlay.contains(searchBox)) {
                            var previous = overlay.querySelector('.ewave-header__search');
                            if (previous) previous.remove();
                            overlay.insertBefore(searchBox, overlay.firstChild);
                        }
                        return overlay;
                    }

                    function syncPhoneMenu() {
                        var list = document.querySelector('.ewave-header__menu ul.swiper-wrapper');
                        if (!list) return;
                        var menu = list.closest('.ewave-header__menu');
                        if (!menu || !menu.parentElement) return;
                        var hiddenChanged = false;
                        list.querySelectorAll('li.swiper-slide').forEach(function(li) {
                            var txt = (li.textContent || '').trim();
                            var a = li.querySelector('a');
                            var href = a ? (a.getAttribute('href') || '') : '';
                            if ((txt.indexOf('링크동맹') !== -1 || href.indexOf('banner2') !== -1 ||
                                href.indexOf('type/999') !== -1) && li.style.display !== 'none') {
                                li.style.display = 'none';
                                hiddenChanged = true;
                            }
                        });
                        var shell = menu.parentElement;
                        var created = false;
                        if (!shell.classList.contains('mtv-phone-menu-shell')) {
                            shell = document.createElement('div');
                            shell.className = 'mtv-phone-menu-shell';
                            menu.parentElement.insertBefore(shell, menu);
                            // 기존 Swiper 컨테이너와 내부 슬라이드는 함께 이동합니다.
                            shell.appendChild(menu);
                            created = true;
                        }
                        // 메뉴 DOM이 교체된 경우 남은 빈 컨테이너를 정리합니다.
                        document.querySelectorAll('.mtv-phone-menu-shell').forEach(function(other) {
                            if (other !== shell && !other.querySelector('.ewave-header__menu')) other.remove();
                        });
                        var home = shell.querySelector('.mtv-phone-menu-home');
                        if (!home) {
                            home = document.createElement('a');
                            home.className = 'mtv-phone-menu-home';
                            home.id = 'mtv-home-menu-btn';
                            home.href = 'https://meetgo20.top/';
                            home.title = '홈';
                            home.setAttribute('aria-label', '홈');
                            home.textContent = '⌂';
                            shell.insertBefore(home, menu);
                        }
                        var action = shell.querySelector('.mtv-phone-menu-action');
                        if (!action) {
                            action = document.createElement('button');
                            action.type = 'button';
                            action.className = 'mtv-phone-menu-action';
                            shell.appendChild(action);
                        }
                        var isPlay = location.pathname.indexOf('/vod/play/') !== -1;
                        var overlay = ensurePhoneSearchOverlay();
                        var buttonId = isPlay ? 'mtv-fullscreen-menu-btn' : 'mtv-search-toggle-btn';
                        if (action.id !== buttonId) {
                            action.id = buttonId;
                            action.title = isPlay ? '전체화면' : '검색';
                            action.setAttribute('aria-label', isPlay ? '영상 전체화면' : '검색');
                            action.textContent = isPlay ? '⛶' : '🔍';
                        }
                        if (isPlay) {
                            if (overlay) overlay.classList.remove('open');
                            action.onclick = openPhoneFullscreen;
                        } else {
                            action.onclick = function(event) {
                                event.preventDefault();
                                event.stopPropagation();
                                var box = ensurePhoneSearchOverlay();
                                if (!box) return;
                                box.classList.add('open');
                                var input = box.querySelector('input[name="wd"]');
                                if (input) setTimeout(function() { input.focus(); }, 100);
                            };
                        }
                        // 사이트 Swiper가 있으면 그대로 사용합니다. 미초기화 상태는 기본 가로 스크롤로 표시합니다.
                        var swiper = (list.parentElement && list.parentElement.swiper) || menu.swiper;
                        if (swiper && swiper.destroyed) swiper = null;
                        shell.classList.toggle('mtv-phone-native-scroll', !swiper);
                        var menuWidth = menu.clientWidth;
                        if (swiper && typeof swiper.update === 'function' && !swiper.destroyed &&
                            (created || hiddenChanged || shell.__mtvSwiper !== swiper ||
                             shell.__mtvMenuList !== list || shell.__mtvMenuWidth !== menuWidth ||
                             shell.__mtvMenuItems !== list.children.length)) {
                            shell.__mtvSwiper = swiper;
                            shell.__mtvMenuList = list;
                            shell.__mtvMenuWidth = menuWidth;
                            shell.__mtvMenuItems = list.children.length;
                            swiper.update();
                        }
                    }
                    // 목록 전체가 아닌 헤더/검색 영역만 감시합니다.
                    // 메뉴가 아직 생기지 않았을 때만 문서 전체를 임시 감시합니다.
                    if (typeof window.__mtvRefreshPhoneMenu !== 'function') {
                        var scheduled = false;
                        var observer = new MutationObserver(function(records) {
                            // Swiper 슬라이드 활성 클래스의 연속 변경에는 반응하지 않습니다.
                            var relevant = records.some(function(record) {
                                return record.type !== 'attributes' ||
                                    (record.target.matches &&
                                     record.target.matches('.ewave-header__menu'));
                            });
                            if (!relevant || scheduled) return;
                            scheduled = true;
                            setTimeout(function() {
                                scheduled = false;
                                refreshPhoneMenu();
                            }, 100);
                        });

                        function observePhoneMenu() {
                            var header = document.querySelector('.ewave-header');
                            if (!header) {
                                observer.observe(document.documentElement, {childList:true, subtree:true});
                                return;
                            }
                            observer.observe(header, {
                                childList:true, subtree:true, attributes:true, attributeFilter:['class']
                            });
                            // 헤더나 그 상위 요소가 교체되는 경우도 잡되,
                            // 상위 요소의 하위 포스터/목록 변경은 감시하지 않습니다.
                            for (var parent = header.parentElement; parent; parent = parent.parentElement) {
                                observer.observe(parent, {childList:true});
                            }
                            var overlay = document.getElementById('mtv-search-overlay');
                            if (overlay && !header.contains(overlay)) {
                                observer.observe(overlay, {childList:true, subtree:true});
                            }
                        }

                        function refreshPhoneMenu() {
                            // 우리가 만든 DOM 변경 때문에 계속 다시 호출되는 것을 방지합니다.
                            observer.disconnect();
                            try {
                                syncPhoneMenu();
                            } finally {
                                observePhoneMenu();
                            }
                        }

                        window.__mtvPhoneMenuObserver = observer;
                        window.__mtvRefreshPhoneMenu = refreshPhoneMenu;
                        window.addEventListener('popstate', refreshPhoneMenu);
                        // 회전/분할 화면의 폭 변경 시에만 Swiper를 다시 계산합니다.
                        var resizeTimer = null;
                        window.addEventListener('resize', function() {
                            clearTimeout(resizeTimer);
                            resizeTimer = setTimeout(refreshPhoneMenu, 150);
                        });
                    }
                    window.__mtvRefreshPhoneMenu();
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                } else if (isImmersionMode) {
                    toggleImmersionMode()
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (isTvMode) {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    if (isVodPlayUrl(webView.url) || customView != null || isImmersionMode) {
                        triggerFullscreenFromButton()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    tryBestEffortAutoPlay()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
