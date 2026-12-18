package com.mtv.browser

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SafeBrowsingResponse
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
    private lateinit var playerChromeClient: WebChromeClient

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isTvMode = false
    private var isImmersionMode = false
    private var pageGeneration = 0L
    private var injectedGeneration = -1L
    private var isDestroyed = false
    private var appStopped = false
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
        isTvMode = uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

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

        rootLayout.addView(webView)
        rootLayout.addView(customViewContainer)

        setContentView(rootLayout)

        setupWebView()
        setupBackNavigation()
        if (isTvMode) webView.requestFocus()
        webView.loadUrl(targetUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT // HTTP 캐시 및 원래 서버의 유효기간 정책 유지
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) safeBrowsingEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = false
        }

        setupPlayback()
        // 외부 페이지가 파일을 자동 다운로드하지 않게 합니다.
        webView.setDownloadListener { _, _, _, _, _ -> }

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

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                // 특정 도메인 제한은 적용하지 않습니다. 파일 및 앱 실행 URL만 차단합니다.
                if (request?.isForMainFrame != true) return false
                return request.url.scheme?.lowercase() !in setOf("https", "http", "about")
            }

            override fun onSafeBrowsingHit(view: WebView, request: WebResourceRequest,
                threatType: Int, callback: SafeBrowsingResponse) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    callback.backToSafety(false)
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                updateScreenAwake(url)
                pageGeneration++
                injectedGeneration = -1L
                mainHandler.removeCallbacksAndMessages(null)
                if (isImmersionMode) {
                    showSystemBars()
                    if (!isTvMode) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                isImmersionMode = false
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (view?.url == url && !isDestroyed) {
                    updateScreenAwake(url)
                    installPageUi(url)
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (view?.url == url) updateScreenAwake(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view?.url != url || isDestroyed) return
                updateScreenAwake(url)
                installPageUi(url)
                refreshPageUi()
                // 로딩 도중 뒤늦게 추가되는 메뉴/회차만 한 번 확인합니다.
                val generation = pageGeneration
                mainHandler.removeCallbacksAndMessages(null)
                mainHandler.postDelayed({
                    if (!isDestroyed && !appStopped && generation == pageGeneration && webView.url == url) {
                        refreshPageUi()
                    }
                }, 800L)
            }
        }

        playerChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                request.deny()
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                callback?.invoke(origin, false, false)
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (isDestroyed || customView != null || view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                customViewContainer.addView(view)
                customViewContainer.visibility = View.VISIBLE
                webView.visibility = View.GONE
                if (isTvMode) {
                    customViewContainer.isFocusableInTouchMode = true
                    if (!view.requestFocus()) customViewContainer.requestFocus()
                }
                hideSystemBars()
                if (!isTvMode) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }

            override fun onHideCustomView() {
                if (customView == null || isDestroyed) return
                customViewContainer.removeView(customView)
                customViewContainer.visibility = View.GONE
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                webView.visibility = View.VISIBLE
                showSystemBars()
                isImmersionMode = false
                webView.evaluateJavascript("document.documentElement.classList.remove('mtv-phone-immersive'); document.querySelectorAll('.mtv-immersive-player').forEach(function(e){e.classList.remove('mtv-immersive-player');}); window.__mtvSetOuterFullscreen && window.__mtvSetOuterFullscreen(false);", null)
                if (isTvMode) {
                    webView.requestFocus()
                    restoreTvFocus()
                }
                if (!isTvMode) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
        webView.webChromeClient = playerChromeClient
    }

    private fun isVodPlayUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = Uri.parse(url)
        val path = uri.path.orEmpty()
        return uri.scheme == "https" && uri.host == "meetgo20.top" &&
            path.contains("/vod/play/")
    }

    // 영상 재생 페이지에서만 화면을 켜 두고, 목록/백그라운드에서는 기존 절전 정책을 유지합니다.
    // 네이티브 전체화면도 같은 Activity의 Window를 사용하므로 별도 WakeLock이 필요하지 않습니다.
    private fun updateScreenAwake(url: String?) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (!isDestroyed && !appStopped && isVodPlayUrl(url)) {
            window.addFlags(flag)
        } else {
            window.clearFlags(flag)
        }
    }

    private fun installPageUi(url: String?) {
        if (injectedGeneration == pageGeneration) return
        if (Uri.parse(url.orEmpty()).host != "meetgo20.top") return
        injectedGeneration = pageGeneration
        injectCleanupCssAndDom()
        if (isVodPlayUrl(url)) ensurePhoneAutoplayPermission()
        if (isTvMode) webView.evaluateJavascript(tvUiScript(), null)
    }

    private fun refreshPageUi() {
        webView.evaluateJavascript("""
            (function() {
                if (window.__mtvRefreshPhoneMenu) window.__mtvRefreshPhoneMenu();
                if (window.__mtvRefreshTv) window.__mtvRefreshTv();
                else if (window.__mtvTunePosters) window.__mtvTunePosters();
            })();
        """.trimIndent(), null)
    }

    private fun restoreTvFocus() {
        if (isTvMode && !isDestroyed) {
            webView.evaluateJavascript("window.__mtvRestoreTvFocus && window.__mtvRestoreTvFocus();", null)
        }
    }

    private fun triggerFullscreenFromButton() {
        if (customView != null) {
            playerChromeClient.onHideCustomView()
        } else if (isImmersionMode) {
            toggleImmersionMode()
        } else if (isVodPlayUrl(webView.url)) {
            // 리모컨 메뉴 키는 DOM 클릭 활성화가 없을 수 있어 안전한 CSS 전체화면 사용.
            toggleImmersionMode()
        }
    }

    private fun toggleImmersionMode() {
        if (isImmersionMode) {
            isImmersionMode = false
            webView.evaluateJavascript("""
                (function() {
                    document.documentElement.classList.remove('mtv-phone-immersive');
                    document.querySelectorAll('.mtv-immersive-player').forEach(function(el) {
                        el.classList.remove('mtv-immersive-player');
                    });
                    if (window.__mtvSetOuterFullscreen) window.__mtvSetOuterFullscreen(false);
                })();
            """.trimIndent(), null)
            showSystemBars()
            if (!isTvMode) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            restoreTvFocus()
            return
        }
        if (!isVodPlayUrl(webView.url) || customView != null) return
        val generation = pageGeneration
        webView.evaluateJavascript("""
            (function() {
                var target = window.__mtvFindPlayer && window.__mtvFindPlayer();
                if (!target) return false;
                var box = target.closest('.ewave-player__video') || target;
                box.classList.add('mtv-immersive-player');
                document.documentElement.classList.add('mtv-phone-immersive');
                if (window.__mtvSetOuterFullscreen) window.__mtvSetOuterFullscreen(true);
                return true;
            })();
        """.trimIndent()) { result ->
            if (result == "true" && generation == pageGeneration && customView == null && !isImmersionMode && !isDestroyed) {
                isImmersionMode = true
                hideSystemBars()
                if (!isTvMode) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    // AndroidX WebKit의 출처 제한 기능으로 실제 플레이어 프레임에서만 실행합니다.
    // 일반 evaluateJavascript는 최상위 문서에만 실행되므로 외부 플레이어에는 닿지 않습니다.
    private fun setupPlayback() {
        documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        messageListenerSupported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

        if (messageListenerSupported) {
            WebViewCompat.addWebMessageListener(
                webView, "MtvMenu", setOf("https://meetgo20.top")
            ) { _, message, sourceOrigin, isMainFrame, _ ->
                if (isDestroyed || !isMainFrame || sourceOrigin.scheme != "https" ||
                    sourceOrigin.host != "meetgo20.top" || !isVodPlayUrl(webView.url)) return@addWebMessageListener
                when (message.data) {
                    "fullscreen-fallback" -> if (customView == null && !isImmersionMode) toggleImmersionMode()
                    "fullscreen-exit" -> {
                        if (customView != null) playerChromeClient.onHideCustomView()
                        else if (isImmersionMode) toggleImmersionMode()
                        else restoreTvFocus()
                    }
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
            if (window !== window.top || location.origin !== 'https://meetgo20.top' ||
                location.pathname.indexOf('/vod/play/') === -1) return;
            function isPlayer(frame) {
                if (!frame || frame.tagName !== 'IFRAME' || frame.id === 'buffer' || frame.id === 'install') return false;
                try {
                    var u = new URL(frame.getAttribute('src') || '', location.href);
                    return u.origin === 'https://xiaoca.top' && u.pathname === '/one/onet.php';
                } catch (e) { return false; }
            }
            function findFrame() {
                var list = Array.from(document.querySelectorAll('iframe')).filter(isPlayer);
                function shown(frame) {
                    var rect = frame.getBoundingClientRect();
                    return rect.width > 0 && rect.height > 0;
                }
                return list.find(function(f) {return f.closest('.ewave-player__video') && shown(f);}) ||
                    list.find(shown) || list[0];
            }
            function grant(frame) {
                if (!isPlayer(frame)) return;
                var current = frame.getAttribute('allow') || '';
                if (!/(^|;)\s*autoplay(?:\s|;|$)/i.test(current)) {
                    frame.setAttribute('allow', current.trim().replace(/;\s*$/, '') +
                        (current.trim() ? '; ' : '') + 'autoplay');
                }
                // 원본 sandbox와 다른 권한은 그대로 유지하고 iframe 재로딩 금지.
            }
            document.querySelectorAll('iframe').forEach(grant);
            if (window.__mtvPhonePermissionObserver) return;
            window.__mtvFindPlayer = function() {
                return findFrame() || document.querySelector('.ewave-player__video video');
            };
            var outer = false, hadNative = false, fallbackRequested = false;
            function post(type, value) {
                var frame = findFrame();
                if (frame && frame.contentWindow) {
                    frame.contentWindow.postMessage({mtv: type, value: value}, 'https://xiaoca.top');
                }
            }
            window.__mtvSetOuterFullscreen = function(value) {
                outer = !!value;
                if (!outer) {hadNative = false;fallbackRequested = false;}
                post('outer-fullscreen', outer);
            };
            function notifyNative(value) {
                if (window.MtvMenu) window.MtvMenu.postMessage(value);
            }
            function requestFallback() {
                if (!outer || hadNative || fallbackRequested) return;
                fallbackRequested = true;
                if (window.MtvMenu) notifyNative('fullscreen-fallback');
                else window.__mtvSetOuterFullscreen(false);
            }
            window.__mtvOpenFullscreen = function() {
                var player = window.__mtvFindPlayer();
                if (!player || outer) return;
                window.__mtvSetOuterFullscreen(true);
                var fallback = requestFallback;
                try {
                    var request = player.requestFullscreen || player.webkitRequestFullscreen;
                    if (!request) { fallback(); return; }
                    var result = request.call(player);
                    if (result && result.catch) result.catch(fallback);
                } catch (e) { fallback(); }
            };
            function stateChanged() {
                if (!outer) return;
                if (document.fullscreenElement || document.webkitFullscreenElement) {
                    hadNative = true;
                    post('outer-fullscreen', true);
                } else if (hadNative) {
                    window.__mtvSetOuterFullscreen(false);
                }
            }
            document.addEventListener('fullscreenchange', stateChanged);
            document.addEventListener('webkitfullscreenchange', stateChanged);
            document.addEventListener('fullscreenerror', requestFallback);
            document.addEventListener('webkitfullscreenerror', requestFallback);
            window.addEventListener('message', function(event) {
                var frame = findFrame();
                if (!frame || event.origin !== 'https://xiaoca.top' || event.source !== frame.contentWindow ||
                    !event.data || typeof event.data !== 'object') return;
                if (event.data.mtv === 'player-ready') post('outer-fullscreen', outer);
                if (event.data.mtv === 'exit-outer-fullscreen' && outer) {
                    var exit = document.exitFullscreen || document.webkitExitFullscreen;
                    window.__mtvSetOuterFullscreen(false);
                    try {
                        if (exit && (document.fullscreenElement || document.webkitFullscreenElement)) {
                            var result = exit.call(document);
                            if (result && result.catch) result.catch(function() {});
                        }
                    } catch (e) {}
                    notifyNative('fullscreen-exit');
                }
            });
            window.__mtvTogglePlayback = function() {
                var v = document.querySelector('.ewave-player__video video');
                if (v) {
                    if (v.paused) { var p = v.play(); if (p && p.catch) p.catch(function(){}); }
                    else v.pause();
                } else post('toggle-playback', true);
            };
            window.__mtvPauseMedia = function() {
                document.querySelectorAll('video,audio').forEach(function(v) { v.pause(); });
                post('pause-playback', true);
            };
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
            window.addEventListener('pagehide', function(e) {
                if (!e.persisted) observer.disconnect();
            });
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
            // 부모에서 시작한 전체화면만 플레이어 축소 버튼과 동기화합니다.
            // 플레이어 자체 전체화면은 사이트 원래 클릭 동작을 유지합니다.
            var mtvOuter = false;
            var mtvTv = $isTvMode;
            function tvControls() {
                if (!mtvTv || !mtvOuter) return [];
                var all = Array.from(document.querySelectorAll('.art-control, .art-control-fullscreen, .art-video-player button'));
                return all.filter(function(el) {
                    var r=el.getBoundingClientRect();
                    if (r.width<=0 || r.height<=0 || getComputedStyle(el).visibility==='hidden') return false;
                    if (!el.hasAttribute('tabindex')) el.tabIndex=0;
                    return true;
                });
            }
            function enableTvPlayerFocus() {
                if (!mtvTv || !mtvOuter) return;
                if (!document.getElementById('mtv-tv-player-style')) {
                    var css=document.createElement('style');
                    css.id='mtv-tv-player-style';
                    css.textContent='.mtv-tv-outer .art-control:focus,.mtv-tv-outer button:focus{outline:3px solid #ffe19b!important;outline-offset:-2px!important}.mtv-tv-outer .art-controls:focus-within,.mtv-tv-outer .art-bottom:focus-within{opacity:1!important;visibility:visible!important;transform:none!important}';
                    (document.head||document.documentElement).appendChild(css);
                }
                var all=tvControls();
                if (all.length && all.indexOf(document.activeElement)<0) {
                    try {all[0].focus({preventScroll:true});} catch(e) {all[0].focus();}
                }
            }
            document.addEventListener('keydown',function(e) {
                if (!mtvTv || !mtvOuter || ['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].indexOf(e.key)<0) return;
                var all=tvControls();
                if (!all.length) return;
                var i=all.indexOf(document.activeElement);
                var delta=e.key==='ArrowLeft'||e.key==='ArrowUp'?-1:1;
                var next=all[i<0?0:Math.max(0,Math.min(all.length-1,i+delta))];
                e.preventDefault(); e.stopPropagation(); next.focus();
            },true);
            document.addEventListener('keydown',function(e) {
                if (!mtvTv || !mtvOuter || (e.key!=='Enter' && e.key!==' ')) return;
                var el=document.activeElement;
                if (el && el.matches('.art-control:not(button):not(a)') && !el.closest(mtvFsSelector)) {
                    e.preventDefault();e.stopPropagation();el.click();
                }
            },true);
            var mtvFsSelector = '.art-control-fullscreen, [aria-label="Exit fullscreen"], [title="Exit fullscreen"]';
            window.addEventListener('message', function(event) {
                if (event.source !== window.parent || event.origin !== 'https://meetgo20.top' ||
                    !event.data || typeof event.data !== 'object') return;
                if (event.data.mtv === 'outer-fullscreen') {
                    mtvOuter = event.data.value === true;
                    if (mtvTv) {
                        if (document.documentElement) document.documentElement.classList.toggle('mtv-tv-outer',mtvOuter);
                        if (mtvOuter) enableTvPlayerFocus();
                    }
                }
                if (event.data.mtv === 'toggle-playback' || event.data.mtv === 'pause-playback') {
                    var v = selectVideo();
                    if (!v) return;
                    if (event.data.mtv === 'pause-playback' || !v.paused) v.pause();
                    else {
                        try { var p = v.play(); if (p && p.catch) p.catch(function(){}); } catch(e) {}
                    }
                }
            });
            function exitOuter(e) {
                if (!mtvOuter || !e.target || !e.target.closest || !e.target.closest(mtvFsSelector)) return;
                if (e.type === 'keydown' && e.key !== 'Enter' && e.key !== ' ') return;
                e.preventDefault();
                e.stopImmediatePropagation();
                mtvOuter = false;
                if (mtvTv && document.documentElement) document.documentElement.classList.remove('mtv-tv-outer');
                window.parent.postMessage({mtv:'exit-outer-fullscreen'}, 'https://meetgo20.top');
            }
            document.addEventListener('click', exitOuter, true);
            document.addEventListener('keydown', exitOuter, true);
            window.parent.postMessage({mtv:'player-ready'}, 'https://meetgo20.top');

            window.__mtvPhonePlayer = true;
            var started = Date.now(), attempts = 0, pending = false, done = false;
            var lastAttempt = 0, timer = null;
            function hasSource(v) {
                return !!(v && (v.currentSrc || v.getAttribute('src') || v.srcObject ||
                    v.querySelector('source[src]')));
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
                if (Date.now() - started >= 25000) {
                    stop(); return;
                }
                if (!v || !hasSource(v)) return;
                if (!v.paused && !v.ended) { stop(); return; }
                if (v.ended || attempts >= 3) { stop(); return; }
                if (Date.now() - lastAttempt < 1200) return;
                // 소스가 지정된 뒤 요청합니다. preload=none인 플레이어의 경우 play()가 로딩을 시작합니다.
                if (v.readyState === 0 && Date.now() - started < 1000) return;
                lastAttempt = Date.now(); attempts++; pending = true;
                function rejected(error) {
                    pending = false;
                    var name = error && error.name || 'Error';
                    // 정책 거부 시 사용자 클릭을 흉내 내거나 음소거를 강요하지 않습니다.
                    if (name === 'NotAllowedError' || name === 'NotSupportedError' || attempts >= 3) stop();
                }
                try {
                    var promise = v.play();
                    if (promise && typeof promise.then === 'function') {
                        promise.then(function() {
                            pending = false;
                            stop();
                        }).catch(rejected);
                    } else { pending = false; }
                } catch (error) { rejected(error); }
            }
            document.addEventListener('playing', function(e) {
                if (e.target && e.target.tagName === 'VIDEO') {
                    stop();
                }
            }, true);
            ['pointerdown', 'keydown'].forEach(function(name) {
                document.addEventListener(name, function(e) {
                    if (e.isTrusted && !done) { stop(); }
                }, true);
            });
            ['loadedmetadata', 'canplay'].forEach(function(name) {
                document.addEventListener(name, check, true);
            });
            window.addEventListener('pagehide', stop, {once:true});
            timer = setInterval(function() {
                // play() Promise가 오래 pending이어도 관찰 종료 시간을 넘기지 않습니다.
                if (!done && Date.now() - started >= 25000) {
                    stop();
                } else { check(); }
            }, 350);
            check();
        })();
    """.trimIndent()

    private fun injectCleanupCssAndDom() {
        val phoneMenuEnabled = !isTvMode
        val js = """
            (function() {
                if (location.origin !== "https://meetgo20.top" || window !== window.top) return;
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

                // 기본 HTTP 캐시를 그대로 사용하고, 실제 img 포스터에만 로딩 힌트를 줍니다.
                // 사이트의 data-src/lazy 로더 또는 CSS background 이미지 주소는 교체하지 않습니다.
                window.__mtvTunePosters = function() {
                    if (location.pathname.indexOf('/vod/play/') !== -1) return;
                    var imgs = document.querySelectorAll('.ewave-vodlist img, .ewave-vodlist__box img, img.ewave-vodlist__thumb');
                    var limit = Math.max(window.innerHeight, 400) * 1.5;
                    imgs.forEach(function(img) {
                        if (!img.hasAttribute('decoding')) img.setAttribute('decoding', 'async');
                        var rect = img.getBoundingClientRect();
                        if (rect.width > 0 && rect.top > limit && !img.complete && !img.hasAttribute('loading')) {
                            img.setAttribute('loading', 'lazy');
                        }
                    });
                };
                window.__mtvTunePosters();


                // 휴대폰 전용: 가운데 기존 Swiper를 유지하고 홈/기능 버튼은 좌우에 고정합니다.
                if ($phoneMenuEnabled && location.origin === 'https://meetgo20.top') {
                    document.documentElement.classList.add('mtv-phone-layout');

                    function openPhoneFullscreen(event) {
                        event.preventDefault();
                        event.stopPropagation();
                        if (window.__mtvOpenFullscreen) window.__mtvOpenFullscreen();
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

    // TV 전용 DOM. 원래 URL/검색 폼/플레이어 iframe은 보존합니다.
    private fun tvUiScript(): String = """
        (function() {
            if (window !== window.top || location.origin !== 'https://meetgo20.top') return;
            if (window.__mtvRefreshTv) { window.__mtvRefreshTv(); return; }
            var root = document.documentElement;
            root.classList.add('mtv-tv-mode');
            var playPage = location.pathname.indexOf('/vod/play/') !== -1;
            var playerBridgeAvailable = $documentStartSupported;
            var detailPage = location.pathname.indexOf('/vod/detail/') !== -1;
            var categories = ['드라마','영화','예능','시사교양','애니'];
            // 2026-12-18 실제 웹사이트 구조: header#header-top.ewave-header__top,
            // .ewave-vodlist__thumb DIV > a.thumb-link, UL.ewave-content__playlist.
            var headerSelector = 'header#header-top,header.ewave-header__top,.ewave-header';
            var posterSelector = '.ewave-vodlist__thumb a.thumb-link[href],a.ewave-vodlist__thumb[href]';
            var nav = null, episodes = null, sourceList = null, sourcePanel = null, actions = null;
            var lastFocus = null, initialFocus = false, episodeSignature = '', navSignature = '';
            var frameBox = null, overlay = null, scheduled = false, observer = null, raf = 0;
            var style = document.createElement('style');
            style.id = 'mtv-tv-style';
            style.textContent = `
                html.mtv-tv-layout {
                    --mtv-nav: clamp(110px,14vw,220px);
                    --mtv-episodes: clamp(140px,20vw,310px);
                    --mtv-gap: clamp(10px,1.2vw,24px);
                    background:#000 !important;
                }
                html.mtv-tv-layout body {
                    box-sizing:border-box !important; width:100% !important; max-width:none !important;
                    margin:0 !important; padding:var(--mtv-gap) var(--mtv-gap) var(--mtv-gap)
                        calc(var(--mtv-nav) + var(--mtv-gap)) !important;
                    overflow-x:hidden !important;
                }
                html.mtv-tv-layout.mtv-tv-has-episodes body {
                    padding-left:calc(var(--mtv-nav) + var(--mtv-episodes) + var(--mtv-gap)) !important;
                }
                html.mtv-tv-layout .mtv-tv-old-header { display:none !important; }
                html.mtv-tv-layout body > .container {
                    box-sizing:border-box !important; width:100% !important; max-width:none !important;
                    margin-left:auto !important; margin-right:auto !important;
                }
                html.mtv-tv-layout .mtv-tv-sidebar, html.mtv-tv-layout .mtv-tv-episodes {
                    position:fixed !important; top:0 !important; bottom:0 !important;
                    margin:0 !important; box-sizing:border-box !important;
                    padding:clamp(12px,2.2vh,28px) 8px 12px !important;
                    overflow-y:auto !important; overflow-x:hidden !important;
                    background:#121212 !important; border-right:1px solid #383838 !important;
                    z-index:10000 !important; display:flex !important; flex-direction:column !important;
                    gap:8px !important; scrollbar-width:thin;
                }
                html.mtv-tv-layout .mtv-tv-sidebar { left:0 !important; width:var(--mtv-nav) !important; }
                html.mtv-tv-layout .mtv-tv-episodes {
                    left:var(--mtv-nav) !important; width:var(--mtv-episodes) !important; z-index:9999 !important;
                    background:#191919 !important;
                }
                .mtv-tv-sidebar a, .mtv-tv-sidebar button, .mtv-tv-episodes a, .mtv-tv-actions button {
                    display:flex !important; justify-content:center !important; align-items:center !important;
                    flex:0 0 auto !important; min-height:clamp(38px,6vh,56px) !important;
                    box-sizing:border-box !important; width:100% !important;
                    border:1px solid #424242 !important; border-radius:6px !important;
                    padding:7px 5px !important; margin:0 !important;
                    background:#202020 !important; color:#fff !important;
                    text-decoration:none !important; line-height:1.25 !important;
                    font-size:clamp(15px,1.65vw,24px) !important;
                    font-weight:600 !important; white-space:normal !important;
                    text-align:center !important; cursor:pointer;
                }
                .mtv-tv-sidebar .mtv-tv-selected, .mtv-tv-episodes .mtv-tv-selected {
                    color:#131313 !important; background:#e7b962 !important; border-color:#e7b962 !important;
                }
                .mtv-tv-episode-heading {
                    color:#e7b962; font-size:clamp(16px,1.65vw,25px); font-weight:bold; text-align:center;
                    flex:none; padding:5px 0 9px;
                }
                html.mtv-tv-mode .mtv-tv-focus-target:focus {
                    outline:3px solid #ffe19b !important; outline-offset:-3px !important;
                    box-shadow:0 0 0 2px #dba74e, 0 0 10px #dba74e !important;
                    text-decoration:none !important;
                }
                /* thumb-link는 빈 절대위치 a입니다. 포커스 시 relative/scale을 적용하면
                   포커스 후보의 좌표와 높이가 달라지므로 원래 전체 포스터 영역을 유지합니다. */
                html.mtv-tv-mode .mtv-tv-poster-host {position:relative !important;}
                html.mtv-tv-mode .mtv-tv-poster-host > a.thumb-link.mtv-tv-poster {
                    display:block !important; position:absolute !important; top:0 !important; right:0 !important;
                    bottom:0 !important; left:0 !important; width:100% !important; height:100% !important;
                    padding:0 !important; margin:0 !important; transform:none !important;
                }
                html.mtv-tv-mode .mtv-tv-poster-host:focus-within,
                html.mtv-tv-mode .mtv-tv-poster-host.mtv-tv-poster-focused {
                    outline:4px solid #ffe19b !important; outline-offset:1px !important;
                }
                html.mtv-tv-mode a.mtv-tv-poster:focus {
                    outline:4px solid #ffe19b !important; outline-offset:-4px !important;
                    transform:none !important;
                }
                html.mtv-tv-layout .mtv-tv-original-episodes { display:none !important; }
                html.mtv-tv-mode .mtv-tv-video-box {
                    width:100% !important; max-width:none !important; height:auto !important;
                    aspect-ratio:16/9; position:relative !important; margin:0 !important; padding:0 !important;
                    background:#000 !important;
                }
                /* 실제 player는 Bootstrap embed-responsive + MacPlayer 구조입니다.
                   aspect-ratio 미지원 TV도 16:9가 유지되도록 원래 padding 방식 사용. */
                html.mtv-tv-mode .mtv-tv-video-box.embed-responsive {
                    height:0 !important; padding:0 0 56.25% !important; aspect-ratio:auto !important;
                }
                html.mtv-tv-mode .mtv-tv-video-box > .mtv-tv-video-wrapper {
                    width:100% !important; height:100% !important; position:absolute !important; top:0 !important; left:0 !important; right:0 !important; bottom:0 !important;
                    padding:0 !important; margin:0 !important;
                }
                html.mtv-tv-mode .mtv-tv-video-wrapper > .mtv-tv-video-wrapper {
                    width:100% !important; height:100% !important; position:relative !important;
                    padding:0 !important; margin:0 !important;
                }
                html.mtv-tv-mode .mtv-tv-video-frame {
                    display:block !important; width:100% !important; height:100% !important;
                    aspect-ratio:16/9; border:0 !important; margin:0 !important;
                }
                html.mtv-tv-mode .mtv-tv-actions {
                    display:flex !important; justify-content:flex-end; flex-wrap:wrap; gap:8px;
                    margin:0 0 10px !important;
                }
                html.mtv-tv-mode .mtv-tv-actions button {
                    width:auto !important; min-height:34px !important; padding:6px 14px !important;
                }
                html.mtv-tv-layout .mtv-tv-search {
                    top:var(--mtv-gap) !important; left:calc(var(--mtv-nav) + var(--mtv-gap)) !important;
                    right:var(--mtv-gap) !important; z-index:20000 !important;
                }
                html.mtv-tv-layout .mtv-tv-search .ewave-header__search {
                    flex:1; min-width:0; position:relative !important; float:none !important;
                    inset:auto !important; width:auto !important; max-width:none !important;
                }
                html.mtv-tv-layout .mtv-tv-search form#search {width:100% !important; min-width:0 !important;}
                html.mtv-tv-layout .mtv-tv-search button {flex:0 0 auto !important;}
                html.mtv-tv-layout .mtv-tv-search input[name="wd"] {width:auto !important; flex:1 1 0 !important;}
                html.mtv-tv-layout .mtv-tv-search input { min-width:0; }
                html.mtv-tv-mode ul.ewave-page {
                    display:flex !important; justify-content:center; flex-wrap:nowrap !important;
                    gap:6px; padding:0; width:100% !important; margin:16px auto !important;
                }
                html.mtv-tv-mode ul.ewave-page::before, html.mtv-tv-mode ul.ewave-page::after {
                    display:none !important; content:none !important;
                }
                html.mtv-tv-mode ul.ewave-page > li { float:none !important; min-width:0; flex:0 1 auto; }
                html.mtv-tv-layout.mtv-phone-immersive body { padding:0 !important; overflow:hidden !important; }
                html.mtv-tv-layout.mtv-phone-immersive .mtv-tv-sidebar,
                html.mtv-tv-layout.mtv-phone-immersive .mtv-tv-episodes,
                html.mtv-tv-layout.mtv-phone-immersive .mtv-tv-actions { display:none !important; }
                html.mtv-tv-mode.mtv-phone-immersive .mtv-immersive-player {
                    position:fixed !important; inset:0 !important; width:100vw !important;
                    height:100vh !important; padding:0 !important; aspect-ratio:auto !important; z-index:2147483647 !important;
                }
                html.mtv-tv-layout .mtv-tv-poster-grid {
                    display:grid !important; grid-template-columns:repeat(4,minmax(0,1fr)) !important;
                    gap:12px !important; padding:0 !important; margin:0 !important; width:100% !important;
                }
                html.mtv-tv-layout .mtv-tv-poster-grid::before, html.mtv-tv-layout .mtv-tv-poster-grid::after {content:none !important;display:none !important;}
                html.mtv-tv-layout .mtv-tv-poster-grid > li {width:auto !important; max-width:none !important; min-width:0 !important; padding:0 !important; margin:0 !important; float:none !important;}
                @media (min-width:1450px) {html.mtv-tv-layout .mtv-tv-poster-grid {grid-template-columns:repeat(5,minmax(0,1fr)) !important;}}
                @media (max-width:750px) {html.mtv-tv-layout .mtv-tv-poster-grid {grid-template-columns:repeat(3,minmax(0,1fr)) !important;}}
                @media (max-height:500px) {
                    html.mtv-tv-layout .mtv-tv-sidebar, html.mtv-tv-layout .mtv-tv-episodes { gap:4px !important; padding-top:8px !important; }
                    .mtv-tv-sidebar a, .mtv-tv-sidebar button, .mtv-tv-episodes a { min-height:30px !important; }
                }
            `;
            (document.head || root).appendChild(style);
            function safeLink(a, part) {
                if (!a) return null;
                try {
                    var u = new URL(a.getAttribute('href') || '', location.href);
                    if (u.origin !== location.origin || (part && u.pathname.indexOf(part) === -1)) return null;
                    return u;
                } catch (e) { return null; }
            }
            function visible(el) {
                if (!el || !el.isConnected || el.disabled || el.closest('[hidden],[aria-hidden="true"]')) return false;
                var r = el.getBoundingClientRect(), cs = getComputedStyle(el);
                return r.width > 0 && r.height > 0 && cs.visibility !== 'hidden' && cs.display !== 'none';
            }
            function target(el, kind) {
                if (!el) return;
                el.classList.add('mtv-tv-focus-target');
                el.dataset.mtvKind = kind;
                el.tabIndex = 0;
            }
            function keyOf(el) {
                if (!el) return '';
                return el.id || (el.dataset.mtvKind || '') + ':' + (el.getAttribute('href') || el.textContent.trim());
            }
            function remember() {
                if (!lastFocus || !keyOf(lastFocus)) return;
                try {
                    var rows = JSON.parse(sessionStorage.getItem('mtv-tv-focus') || '[]');
                    rows = rows.filter(function(row) { return row[0] !== location.pathname + location.search; });
                    rows.unshift([location.pathname + location.search, keyOf(lastFocus)]);
                    sessionStorage.setItem('mtv-tv-focus', JSON.stringify(rows.slice(0,20)));
                } catch(e) {}
            }
            function setFocus(el) {
                if (!visible(el)) return false;
                try { el.focus({preventScroll:true}); } catch(e) { el.focus(); }
                var scrollEl=el.closest('.mtv-tv-poster-host') || el;
                var panel=el.closest('.mtv-tv-sidebar,.mtv-tv-episodes');
                if (panel) {
                    var er=el.getBoundingClientRect(),pr=panel.getBoundingClientRect();
                    if (er.bottom>pr.bottom) panel.scrollTop+=er.bottom-pr.bottom+6;
                    if (er.top<pr.top) panel.scrollTop-=pr.top-er.top+6;
                } else {
                    scrollEl.scrollIntoView({block:'nearest', inline:'nearest', behavior:'auto'});
                }
                return document.activeElement === el;
            }
            function makeSearch(header) {
                var searchBox = header.querySelector('.ewave-header__search');
                if (!searchBox) return overlay && overlay.isConnected;
                var form = searchBox.querySelector('form');
                if (!form) return false;
                if (!overlay) {
                    overlay = document.createElement('div');
                    overlay.id = 'mtv-search-overlay';
                    overlay.className = 'mtv-tv-search';
                    var close = document.createElement('button');
                    close.id = 'mtv-search-close-btn';
                    close.type = 'button';
                    close.textContent = '닫기';
                    close.onclick = function() { overlay.classList.remove('open'); setFocus(document.getElementById('mtv-tv-search')); };
                    overlay.appendChild(close);
                    document.body.appendChild(overlay);
                }
                var old = overlay.querySelector('.ewave-header__search');
                if (old && old !== searchBox) old.remove();
                if (!overlay.contains(searchBox)) overlay.insertBefore(searchBox, overlay.firstChild);
                return true;
            }
            function setupNav() {
                var oldMenu = document.querySelector('.ewave-header__menu');
                var header = oldMenu && (oldMenu.closest(headerSelector) || oldMenu.closest('header'));
                if (!oldMenu || !header || !document.body) return;
                var links = Array.from(oldMenu.querySelectorAll('a[href]'));
                var items = categories.map(function(name) {
                    var a = links.find(function(link) {
                        return (link.textContent || link.title || '').replace(/\s+/g,'') === name && safeLink(link);
                    });
                    if (!a) return null;
                    return {name:name, href:safeLink(a).href, active: safeLink(a).pathname === location.pathname || !!a.closest('.active,.on,.current')};
                });
                // 사이트 구조가 바뀌어 메뉴를 정확하게 식별하지 못하면 원래 헤더를 보존합니다.
                if (items.some(function(item) {return !item;}) || !makeSearch(header)) {
                    header.classList.remove('mtv-tv-old-header');
                    if (nav) { nav.remove(); nav=null; navSignature=''; }
                    if (episodes) {episodes.remove();episodes=null;episodeSignature='';}
                    if (sourceList) sourceList.classList.remove('mtv-tv-original-episodes');
                    if (sourcePanel) sourcePanel.classList.remove('mtv-tv-original-episodes');
                    root.classList.remove('mtv-tv-layout','mtv-tv-has-episodes');
                    // 세로 메뉴가 준비되지 않으면 원본 포커스를 가로채지 않습니다.
                    if (overlay && overlay.isConnected) {
                        var oldSearch=overlay.querySelector('.ewave-header__search');
                        var side=header.querySelector('.ewave-header__side');
                        if(oldSearch && side && !side.querySelector('.ewave-header__search')) side.appendChild(oldSearch);
                        overlay.remove();overlay=null;
                    }
                    return;
                }
                var signature = items.map(function(item) {return item.href + ':' + item.active;}).join('|');
                if (!nav) {
                    nav = document.createElement('nav');
                    nav.className = 'mtv-tv-sidebar';
                    nav.setAttribute('aria-label','메인 메뉴');
                    document.body.appendChild(nav);
                }
                if (navSignature !== signature) {
                    var oldKey = nav.contains(document.activeElement) ? keyOf(document.activeElement) : '';
                    nav.textContent = '';
                    var search = document.createElement('button');
                    search.id = 'mtv-tv-search';
                    search.type = 'button';
                    search.textContent = '검색';
                    target(search,'menu');
                    search.onclick = function() {
                        if (!overlay) return;
                        overlay.classList.add('open');
                        var input = overlay.querySelector('input[name="wd"],input[type="search"],input[type="text"]');
                        if (input) input.focus();
                    };
                    nav.appendChild(search);
                    var home = document.createElement('a');
                    home.id = 'mtv-tv-home';
                    home.href = location.origin + '/';
                    home.textContent = '홈';
                    target(home,'menu');
                    if (location.pathname === '/') home.classList.add('mtv-tv-selected');
                    nav.appendChild(home);
                    items.forEach(function(item) {
                        var a = document.createElement('a');
                        a.href = item.href;
                        a.textContent = item.name;
                        if (item.active) a.classList.add('mtv-tv-selected');
                        target(a,'menu');
                        nav.appendChild(a);
                    });
                    navSignature = signature;
                    if (oldKey) {
                        var oldFocus = Array.from(nav.children).find(function(el){return keyOf(el) === oldKey;});
                        if (oldFocus) setFocus(oldFocus);
                    }
                }
                root.classList.add('mtv-tv-layout');
                header.classList.add('mtv-tv-old-header');
            }
            function episodeLabel(a) {
                return (a.textContent || '').replace(/\s+/g,' ').trim();
            }
            function episodeLinks(group, known) {
                return Array.from(group.querySelectorAll('a[href]')).filter(function(a) {
                    var txt = episodeLabel(a);
                    return !!safeLink(a,'/vod/play/') && txt.length > 0 && txt.length < 50 &&
                        (known || /^제?\s*\d+\s*(화|회|부|편)(?:\s|$)/.test(txt));
                });
            }
            function findEpisodeList() {
                var known = Array.from(document.querySelectorAll(
                    '.ewave-content__playlist, .ewave-playlist, ul.playlist, ol.playlist, .vod-play-list'
                ));
                var active = known.find(function(g) {
                    var pane=g.closest('.tab-pane');
                    return pane && pane.classList.contains('active') && episodeLinks(g,true).length;
                });
                if (active) return {group:active,links:episodeLinks(active,true)};
                var shown=known.find(function(g){return visible(g) && episodeLinks(g,true).length;});
                if (shown) return {group:shown,links:episodeLinks(shown,true)};
                // 자체적으로 이미 이동한 목록은 숨겨진 상태에서도 계속 사용할 수 있습니다.
                if (sourceList && sourceList.isConnected && episodeLinks(sourceList,true).length)
                    return {group:sourceList,links:episodeLinks(sourceList,true)};
                for (var i=0;i<known.length;i++) {
                    var links = episodeLinks(known[i],true);
                    if (links.length) return {group:known[i],links:links};
                }
                var groups = Array.from(document.querySelectorAll('ul,ol')).filter(function(g) {
                    return !g.closest(headerSelector + ',.mtv-tv-sidebar,.mtv-tv-episodes,.more-btn');
                });
                var best = null;
                groups.forEach(function(group) {
                    var links = episodeLinks(group,false);
                    if (links.length && links.length >= Math.ceil(group.querySelectorAll('a[href]').length * 0.65) &&
                        (!best || links.length > best.links.length)) best = {group:group,links:links};
                });
                return best;
            }
            function setupEpisodes() {
                if (!(playPage || detailPage)) return;
                var found = findEpisodeList();
                if (!found) {
                    if (episodes) { episodes.remove(); episodes=null; episodeSignature=''; }
                    if (sourceList) sourceList.classList.remove('mtv-tv-original-episodes');
                    if (sourcePanel) sourcePanel.classList.remove('mtv-tv-original-episodes');
                    root.classList.remove('mtv-tv-has-episodes');
                    return;
                }
                found.links.forEach(function(a) { target(a,'episode-original'); });
                if (!playPage || !root.classList.contains('mtv-tv-layout')) return;
                function episodeKey(path) {
                    var m=path.match(/\/sid\/([^/]+)\/nid\/([^/.]+)/i);
                    return m ? m[1] + '/' + m[2] : path;
                }
                function isCurrent(a) {
                    return !!a.closest('li.active,li.on,a.active,a.on') ||
                        episodeKey(safeLink(a).pathname) === episodeKey(location.pathname);
                }
                var sig = found.links.map(function(a) { return safeLink(a).href + ':' + episodeLabel(a) + ':' + isCurrent(a); }).join('|');
                if (!episodes) {
                    episodes = document.createElement('aside');
                    episodes.className = 'mtv-tv-episodes';
                    episodes.setAttribute('aria-label','회차 리스트');
                    document.body.appendChild(episodes);
                }
                if (sig !== episodeSignature) {
                    var oldKey = episodes.contains(document.activeElement) ? keyOf(document.activeElement) : '';
                    episodes.textContent = '';
                    var heading = document.createElement('div');
                    heading.className = 'mtv-tv-episode-heading';
                    heading.textContent = '회차 리스트';
                    episodes.appendChild(heading);
                    found.links.forEach(function(a) {
                        var u = safeLink(a);
                        var link = document.createElement('a');
                        link.href = u.href;
                        link.textContent = episodeLabel(a);
                        if (isCurrent(a)) {
                            link.classList.add('mtv-tv-selected');
                            link.setAttribute('aria-current','true');
                        }
                        target(link,'episode');
                        episodes.appendChild(link);
                    });
                    episodeSignature = sig;
                    var current = episodes.querySelector('.mtv-tv-selected');
                    if (current) episodes.scrollTop = Math.max(0,current.offsetTop-episodes.clientHeight/2);
                    if (oldKey) {
                        var previous = Array.from(episodes.querySelectorAll('a')).find(function(el){return keyOf(el) === oldKey;});
                        if (previous) setFocus(previous);
                    }
                }
                if (sourceList && sourceList !== found.group) sourceList.classList.remove('mtv-tv-original-episodes');
                sourceList = found.group;
                sourceList.classList.add('mtv-tv-original-episodes');
                // 회차 패널에 다른 실사용 링크/버튼(서버 선택 등)이 없다면 제목까지 숨깁니다.
                var panel=sourceList.closest('.ewave-pannel-box');
                if (sourcePanel && sourcePanel !== panel) sourcePanel.classList.remove('mtv-tv-original-episodes');
                if (panel) {
                    var extra=Array.from(panel.querySelectorAll('a[href],button,select')).some(function(el){
                        return !el.closest('.ewave-content__playlist') && visible(el);
                    });
                    if (!extra) {sourcePanel=panel;panel.classList.add('mtv-tv-original-episodes');}
                }
                root.classList.add('mtv-tv-has-episodes');
            }
            function setupPlayer() {
                if (!playPage) return;
                var frame = window.__mtvFindPlayer && window.__mtvFindPlayer();
                if (!frame || !frame.isConnected) return;
                var box = frame.closest('.ewave-player__video');
                if (!box) box = frame;
                if (frameBox !== box) {
                    frameBox = box;
                    box.classList.add('mtv-tv-video-box');
                    frame.classList.add('mtv-tv-video-frame');
                    var p = frame.parentElement;
                    while (p && p !== box && box.contains(p)) {p.classList.add('mtv-tv-video-wrapper');p=p.parentElement;}
                }
                // iframe은 원래 위치를 유지합니다. DOM 이동에 따른 영상 재시작을 방지합니다.
                if (frame.tagName === 'IFRAME' && playerBridgeAvailable) frame.tabIndex = -1;
                else if (frame.tagName === 'IFRAME') target(frame,'player');
                if (!actions) {
                    actions = document.createElement('div');
                    actions.className = 'mtv-tv-actions';
                    var toggle = document.createElement('button');
                    toggle.id = 'mtv-tv-toggle-play';
                    toggle.type = 'button';
                    toggle.textContent = '재생 / 일시정지';
                    toggle.onclick = function() {if (window.__mtvTogglePlayback) window.__mtvTogglePlayback();};
                    target(toggle,'player');
                    if (playerBridgeAvailable || frame.tagName === 'VIDEO') actions.appendChild(toggle);
                    var full = document.createElement('button');
                    full.id = 'mtv-tv-fullscreen';
                    full.type = 'button';
                    full.textContent = '전체화면';
                    full.onclick = function() {if (window.__mtvOpenFullscreen) window.__mtvOpenFullscreen();};
                    target(full,'player');
                    actions.appendChild(full);
                }
                if (actions.nextElementSibling !== box && box.parentElement) box.parentElement.insertBefore(actions,box);
            }
            function setupFocusTargets() {
                // 웹사이트는 포스터 링크와 제목 링크에 서로 다른 난수 ID를 사용합니다.
                // 같은 URL이라고 가정하지 않고, 실제 카드 단위로 제목 링크를 제외합니다.
                document.querySelectorAll('.ewave-vodlist__box').forEach(function(card) {
                    var links=Array.from(card.querySelectorAll('a[href]'));
                    var poster=card.querySelector(posterSelector);
                    if (!poster || !safeLink(poster,'/vod/detail/')) return;
                    var host=poster.closest('.ewave-vodlist__thumb');
                    if (host && host!==poster) host.classList.add('mtv-tv-poster-host');
                    target(poster,'poster');
                    poster.classList.add('mtv-tv-poster');
                    links.forEach(function(a) {
                        if (a!==poster && safeLink(a,'/vod/detail/')) {
                            a.tabIndex=-1;
                            a.classList.remove('mtv-tv-focus-target','mtv-tv-poster');
                            delete a.dataset.mtvKind;
                        }
                    });
                });
                // 홈의 실제 최신 업데이트 목록은 UL.tab-content.ewave-pannel_bd 입니다.
                // 일반 목록(UL.ewave-vodlist)과 함께 직접 자식 카드만 균등 열로 표시합니다.
                document.querySelectorAll('ul.ewave-vodlist,ul.tab-content.ewave-pannel_bd').forEach(function(list) {
                    var children=Array.from(list.children);
                    if (children.length>1 && children.every(function(li) {
                        return li.tagName==='LI' && li.querySelectorAll(posterSelector).length===1;
                    })) list.classList.add('mtv-tv-poster-grid');
                });
                document.querySelectorAll('ul.ewave-page a[href], .ewave-screen a[href], .ewave-pannel__head a[href], .ewave-vodlist__head a[href], a.btn[href*="/vod/play/"]').forEach(function(a) {
                    if (!a.dataset.mtvKind && !a.closest(headerSelector + ',.mtv-tv-original-episodes,.more-btn') && safeLink(a)) target(a,'other');
                });
            }
            function candidates() {
                return Array.from(document.querySelectorAll('.mtv-tv-focus-target')).filter(visible);
            }
            function restoreFocus() {
                if (root.classList.contains('mtv-phone-immersive') || (overlay && overlay.classList.contains('open'))) return;
                var all = candidates();
                if (all.indexOf(document.activeElement) !== -1) return;
                if (all.indexOf(lastFocus)!==-1 && setFocus(lastFocus)) return;
                var saved = '';
                try {
                    var rows = JSON.parse(sessionStorage.getItem('mtv-tv-focus') || '[]');
                    var row = rows.find(function(entry){return entry[0] === location.pathname + location.search;});
                    if (row) saved = row[1];
                } catch(e) {}
                var next = all.find(function(el){return saved && keyOf(el) === saved;}) ||
                    all.find(function(el){return el.dataset.mtvKind === 'episode' && el.classList.contains('mtv-tv-selected');}) ||
                    all.find(function(el){return el.dataset.mtvKind === 'poster' || el.dataset.mtvKind === 'episode-original';}) ||
                    all.find(function(el){return el.dataset.mtvKind === 'player';}) ||
                    all.find(function(el){return el.classList.contains('mtv-tv-selected');}) || all[0];
                if (next) setFocus(next);
            }
            window.__mtvRestoreTvFocus = restoreFocus;
            function spatial(from, list, direction) {
                var r = from.getBoundingClientRect(), x = (r.left+r.right)/2, y=(r.top+r.bottom)/2;
                var best=null, bestScore=Infinity;
                list.forEach(function(el) {
                    if (el===from) return;
                    var b=el.getBoundingClientRect(), dx=(b.left+b.right)/2-x, dy=(b.top+b.bottom)/2-y;
                    var main = direction==='ArrowRight'?dx:direction==='ArrowLeft'?-dx:direction==='ArrowDown'?dy:-dy;
                    var side = direction==='ArrowLeft'||direction==='ArrowRight'?Math.abs(dy):Math.abs(dx);
                    if (main <= 2) return;
                    var score = main + side*3 + (side > main ? side*2 : 0);
                    if (score<bestScore) {bestScore=score;best=el;}
                });
                return best;
            }
            function onKey(e) {
                if (!root.classList.contains('mtv-tv-layout') || root.classList.contains('mtv-phone-immersive')) return;
                var key=e.key, active=document.activeElement;
                if (['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].indexOf(key)<0) {
                    key={37:'ArrowLeft',38:'ArrowUp',39:'ArrowRight',40:'ArrowDown'}[e.keyCode] || key;
                }
                if (overlay && overlay.classList.contains('open')) {
                    if (key==='Escape') {overlay.classList.remove('open');setFocus(document.getElementById('mtv-tv-search'));e.preventDefault();}
                    return; // 검색 입력/IME의 키는 원래대로 전달
                }
                if (active && active.matches('input,textarea,select,[contenteditable="true"]')) return;
                if (['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].indexOf(key)<0) return;
                var all = candidates(), current=active;
                if (all.indexOf(current)===-1) {
                    restoreFocus();
                    if (all.indexOf(document.activeElement)!==-1) { e.preventDefault();e.stopImmediatePropagation(); }
                    return;
                }
                var menu=all.filter(function(el){return el.dataset.mtvKind==='menu';});
                var eps=all.filter(function(el){return el.dataset.mtvKind==='episode';});
                var other=all.filter(function(el){return el.dataset.mtvKind!=='menu'&&el.dataset.mtvKind!=='episode';});
                var kind=current.dataset.mtvKind, next=null;
                function selected(items) {return items.find(function(el){return el.classList.contains('mtv-tv-selected');});}
                if (kind==='menu') {
                    if (key==='ArrowRight') next=selected(eps)||eps[0]||spatial(current,other,key)||other[0];
                    else if (key==='ArrowUp'||key==='ArrowDown') next=spatial(current,menu,key);
                } else if (kind==='episode') {
                    if (key==='ArrowLeft') next=selected(menu)||spatial(current,menu,key)||menu[0];
                    else if (key==='ArrowRight') next=spatial(current,other,key)||other[0];
                    else next=spatial(current,eps,key);
                } else {
                    var directional = other;
                    if (kind==='poster' && (key==='ArrowLeft'||key==='ArrowRight')) {
                        var pos=current.getBoundingClientRect();
                        directional=other.filter(function(el){
                            var r=el.getBoundingClientRect();
                            return el.dataset.mtvKind==='poster' && Math.min(pos.bottom,r.bottom)-Math.max(pos.top,r.top)>2;
                        });
                    }
                    next=spatial(current,directional,key);
                    if (key==='ArrowLeft' && (!next || (kind==='poster' && next.dataset.mtvKind!=='poster'))) {
                        next=selected(eps)||eps[0]||selected(menu)||spatial(current,menu,key)||menu[0]||next;
                    }
                }
                // 정상 후보에서 경계에 도달한 경우 현재 포커스를 유지합니다.
                // 실제 포커스 이동에 실패한 경우에는 웹뷰 기본 동작을 허용합니다.
                if (!next || setFocus(next)) {
                    e.preventDefault();
                    e.stopImmediatePropagation();
                }
            }
            window.addEventListener('keydown',onKey,true);
            var markedPoster=null;
            document.addEventListener('focusin',function(e) {
                if (markedPoster) {markedPoster.classList.remove('mtv-tv-poster-focused');markedPoster=null;}
                if (e.target && e.target.classList && e.target.classList.contains('mtv-tv-focus-target')) {
                    lastFocus=e.target;
                    markedPoster=e.target.closest('.mtv-tv-poster-host');
                    if(markedPoster) markedPoster.classList.add('mtv-tv-poster-focused');
                }
            });
            document.addEventListener('focusout',function(e) {
                if (markedPoster && markedPoster.contains(e.target)) {
                    markedPoster.classList.remove('mtv-tv-poster-focused');markedPoster=null;
                }
            });
            document.addEventListener('click',remember,true);
            window.addEventListener('pagehide',function(e) {
                remember();
                if (!e.persisted) { if(observer) observer.disconnect(); if(raf) clearTimeout(raf); }
            });
            function refresh() {
                scheduled=false;
                if (observer) observer.disconnect();
                try {
                    setupNav();
                    if (!root.classList.contains('mtv-tv-layout')) return;
                    setupEpisodes();
                    setupPlayer();
                    setupFocusTargets();
                    if (window.__mtvTunePosters) window.__mtvTunePosters();
                    if (!initialFocus) {restoreFocus(); initialFocus=candidates().indexOf(document.activeElement)!==-1;}
                } finally {
                    if(observer && document.body) observer.observe(document.body, {childList:true,subtree:true});
                }
            }
            // DOM의 동적 변경을 120ms 단위로 모읍니다. 이미지 src/class 변경은 감시하지 않습니다.
            observer=new MutationObserver(function(records) {
                if (document.hidden) return;
                var relevant=records.some(function(record) {
                    if (record.target.closest && record.target.closest('.mtv-tv-sidebar,.mtv-tv-episodes,.mtv-tv-actions,#mtv-search-overlay')) return false;
                    return Array.from(record.addedNodes).concat(Array.from(record.removedNodes)).some(function(node) {
                        return node.nodeType===1 && (node.matches('a,li,ul,iframe,video,header,.ewave-header__top,.ewave-header,.ewave-vodlist__box') ||
                            node.querySelector('a[href],iframe,video'));
                    });
                });
                if (relevant && !scheduled) {scheduled=true;raf=setTimeout(refresh,120);}
            });
            window.__mtvRefreshTv=refresh;
            refresh();
        })();
    """.trimIndent()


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
                    playerChromeClient.onHideCustomView()
                } else if (isImmersionMode) {
                    toggleImmersionMode()
                } else if (isTvMode) {
                    val generation = pageGeneration
                    webView.evaluateJavascript("""
                        (function(){
                            var overlay=document.getElementById('mtv-search-overlay');
                            if (!overlay || !overlay.classList.contains('open')) return false;
                            var close=document.getElementById('mtv-search-close-btn');
                            if(close) close.click();
                            else overlay.classList.remove('open');
                            return true;
                        })();
                    """.trimIndent()) { result ->
                        if (!isDestroyed && generation == pageGeneration && result != "true") navigateBack()
                    }
                } else {
                    navigateBack()
                }
            }
        })
    }

    private fun navigateBack() {
        if (webView.canGoBack()) webView.goBack() else finish()
    }

    override fun onStart() {
        super.onStart()
        appStopped = false
        if (::webView.isInitialized && !isDestroyed) {
            updateScreenAwake(webView.url)
            webView.onResume()
            refreshPageUi()
        }
    }

    override fun onStop() {
        appStopped = true
        updateScreenAwake(null)
        mainHandler.removeCallbacksAndMessages(null)
        if (::webView.isInitialized && !isDestroyed) {
            if (!isChangingConfigurations) webView.evaluateJavascript("window.__mtvPauseMedia && window.__mtvPauseMedia();", null)
            webView.onPause()
        }
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 일반 사용 중 캐시 삭제 금지. 숨겨진 앱이 메모리 압박을 받을 때 RAM 캐시만 정리.
        if (appStopped && level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND &&
            ::webView.isInitialized && !isDestroyed) {
            webView.clearCache(false)
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        updateScreenAwake(null)
        mainHandler.removeCallbacksAndMessages(null)
        if (::webView.isInitialized) {
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
            customViewContainer.removeAllViews()
            customView = null
            webView.stopLoading()
            webView.onPause()
            if (messageListenerSupported) WebViewCompat.removeWebMessageListener(webView, "MtvMenu")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isTvMode && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> if (isVodPlayUrl(webView.url) || customView != null || isImmersionMode) {
                    triggerFullscreenFromButton()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (isVodPlayUrl(webView.url)) {
                    webView.evaluateJavascript("window.__mtvTogglePlayback && window.__mtvTogglePlayback();", null)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

}
