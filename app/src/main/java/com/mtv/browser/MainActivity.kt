package com.mtv.browser

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var rootLayout: FrameLayout
    private lateinit var customViewContainer: FrameLayout
    private lateinit var topBarFullscreenBtn: Button
    private lateinit var diagTriggerBtn: Button
    private lateinit var diagPanel: LinearLayout
    private lateinit var diagText: EditText

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isTvMode = false
    private var isImmersionMode = false
    private var pageGeneration = 0L
    private var currentPageUrl: String? = null
    private var documentStartSupported = false
    private var messageListenerSupported = false
    private val playerEvents = ArrayList<JSONObject>()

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

        // 앱 완성 전까지 유지하는 우측 하단 [진단] 버튼
        diagTriggerBtn = Button(this).apply {
            text = "진단"
            textSize = 12f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#FACC15"))
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            isFocusable = true
            isFocusableInTouchMode = false
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, (12 * density).toInt(), (16 * density).toInt())
            }
            setOnClickListener {
                runDiagDump()
            }
        }

        diagPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F2111827"))
            setPadding((12 * density).toInt(), (12 * density).toInt(), (12 * density).toInt(), (12 * density).toInt())
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.65).toInt()
            ).apply {
                gravity = Gravity.BOTTOM
            }
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val copyBtn = Button(this).apply {
            text = "복사"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("MTV_DIAG", diagText.text.toString()))
                Toast.makeText(this@MainActivity, "진단 결과를 복사했습니다.", Toast.LENGTH_SHORT).show()
            }
        }

        val closeBtn = Button(this).apply {
            text = "닫기"
            setOnClickListener {
                diagPanel.visibility = View.GONE
            }
        }

        actionRow.addView(copyBtn)
        actionRow.addView(closeBtn)

        diagText = EditText(this).apply {
            setTextColor(Color.parseColor("#86EFAC"))
            textSize = 11f
            setBackgroundColor(Color.parseColor("#FF030712"))
            gravity = Gravity.TOP or Gravity.START
            isFocusable = true
            isFocusableInTouchMode = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = (8 * density).toInt()
            }
        }

        diagPanel.addView(actionRow)
        diagPanel.addView(diagText)

        rootLayout.addView(webView)
        rootLayout.addView(customViewContainer)
        if (isTvMode) rootLayout.addView(topBarFullscreenBtn)
        rootLayout.addView(diagTriggerBtn)
        rootLayout.addView(diagPanel)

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
                currentPageUrl = url
                mainHandler.removeCallbacksAndMessages(null)
                playerEvents.clear()
                if (isImmersionMode && !isTvMode) {
                    showSystemBars()
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                isImmersionMode = false
                diagPanel.visibility = View.GONE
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
                val delays = listOf(800L, 1800L, 3200L)
                for (delay in delays) {
                    mainHandler.postDelayed({
                        if (generation == pageGeneration && webView.url == url) {
                            injectCleanupCssAndDom()
                            if (isTvMode) {
                                enableIframeAutoplayPermission()
                                tryBestEffortAutoPlay()
                            } else if (isVodPlayUrl(url)) {
                                ensurePhoneAutoplayPermission()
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
                diagTriggerBtn.visibility = View.GONE
                diagPanel.visibility = View.GONE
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
        diagTriggerBtn.visibility = if (isPlay && !inCustomView && (!isImmersionMode || isTvMode)) View.VISIBLE else View.GONE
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
                webView, "MtvPlayerEvents", setOf("https://xiaoca.top")
            ) { _, message, sourceOrigin, isMainFrame, _ ->
                // 진단 데이터만 수신합니다. 외부 프레임에 앱 제어 권한을 제공하지 않습니다.
                if (!isMainFrame && sourceOrigin.scheme == "https" &&
                    sourceOrigin.host == "xiaoca.top" && isVodPlayUrl(currentPageUrl)) {
                    val data = message.data.orEmpty()
                    if (data.length <= 4000) {
                        try {
                            playerEvents.add(JSONObject(data))
                            while (playerEvents.size > 30) playerEvents.removeAt(0)
                        } catch (_: Exception) { }
                    }
                }
            }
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
                diagPanel.visibility = View.GONE
                diagTriggerBtn.visibility = View.GONE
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

    private fun runDiagDump() {
        val js = """
            (function() {
                var keywords = ['새로고침', '공유', '이전', '다음'];
                var matched = [];
                document.querySelectorAll('a,button,div,span,li,p,ul').forEach(function(el) {
                    var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                    if (!txt) return;
                    var hit = keywords.some(function(k) { return txt.indexOf(k) !== -1; });
                    if (hit && txt.length < 80) {
                        var p = el.parentElement;
                        matched.push({
                            txt: txt,
                            tag: el.tagName,
                            cls: el.className || '',
                            parentTag: p ? p.tagName : '',
                            parentCls: p ? (p.className || '') : '',
                            outer: el.outerHTML.slice(0, 260)
                        });
                    }
                });
                var iframes = Array.from(document.querySelectorAll('iframe')).map(function(f) {
                    var r = f.getBoundingClientRect();
                    return {
                        id: f.id || '',
                        cls: f.className || '',
                        src: f.src || '',
                        allow: f.getAttribute('allow') || '',
                        sandbox: f.getAttribute('sandbox') || '',
                        loading: f.getAttribute('loading') || '',
                        referrerpolicy: f.getAttribute('referrerpolicy') || '',
                        w: Math.round(r.width),
                        h: Math.round(r.height),
                        outer: f.outerHTML.slice(0, 1000)
                    };
                });
                var payload = JSON.stringify({
                    url: location.href,
                    matchedCount: matched.length,
                    matched: matched.slice(0, 10),
                    iframes: iframes,
                    menuFound: !!document.querySelector('.ewave-header__menu ul.swiper-wrapper'),
                    fullscreenMenuPresent: !!document.getElementById('mtv-fullscreen-menu-btn'),
                    parentVideoCount: document.querySelectorAll('video').length
                }, null, 2);
                return payload;
            })();
        """.trimIndent()
        val generation = pageGeneration
        webView.evaluateJavascript(js) { response ->
            if (generation == pageGeneration) {
                try {
                    val raw = JSONTokener(response ?: "null").nextValue() as? String
                    val payload = if (raw != null) JSONObject(raw) else JSONObject()
                    payload.put("phoneDocumentStartSupported", documentStartSupported)
                    payload.put("playerMessageListenerSupported", messageListenerSupported)
                    payload.put("playerEvents", JSONArray(playerEvents.toList()))
                    diagText.setText(payload.toString(2))
                } catch (e: Exception) {
                    diagText.setText("진단 오류: " + e.message)
                }
                diagPanel.visibility = View.VISIBLE
            }
        }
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

                document.querySelectorAll('.ewave-header__menu li.swiper-slide').forEach(function(li) {
                    var txt = (li.innerText || '').trim();
                    var a = li.querySelector('a');
                    var href = a ? (a.getAttribute('href') || '') : '';
                    if (txt.indexOf('링크동맹') !== -1 || href.indexOf('banner2') !== -1 || href.indexOf('type/999') !== -1) {
                        li.style.display = 'none';
                    }
                });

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
                syncSearchMenu();

                // 휴대폰 전용: 웹사이트 메뉴의 실제 swiper 목록에 삽입합니다.
                if ($phoneMenuEnabled && location.origin === 'https://meetgo20.top') {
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
                    function syncFullscreenMenu() {
                        var list = document.querySelector('.ewave-header__menu ul.swiper-wrapper');
                        var existing = document.getElementById('mtv-fullscreen-menu-item');
                        var isPlay = location.pathname.indexOf('/vod/play/') !== -1;
                        if (!isPlay || !list) {
                            if (existing) existing.remove();
                            return;
                        }
                        if (existing && existing.parentElement === list) {
                            var currentSearch = document.getElementById('mtv-search-toggle-btn');
                            var currentSearchItem = currentSearch && currentSearch.closest('li');
                            if (currentSearchItem && currentSearchItem.parentElement === list &&
                                currentSearchItem.nextSibling !== existing) {
                                list.insertBefore(existing, currentSearchItem.nextSibling);
                            }
                            return;
                        }
                        if (existing) existing.remove();
                        var item = document.createElement('li');
                        item.id = 'mtv-fullscreen-menu-item';
                        item.className = 'swiper-slide';
                        var button = document.createElement('button');
                        button.id = 'mtv-fullscreen-menu-btn';
                        button.type = 'button';
                        button.textContent = '⛶';
                        button.title = '전체화면';
                        button.setAttribute('aria-label', '영상 전체화면');
                        button.onclick = function(event) {
                            event.preventDefault();
                            event.stopPropagation();
                            var player = findPhonePlayer();
                            if (!player) return;
                            var fallback = function() {
                                if (window.MtvMenu) window.MtvMenu.postMessage('fullscreen-fallback');
                            };
                            try {
                                // 실제 사용자의 클릭 처리 안에서 직접 호출하여 사용자 활성화를 보존합니다.
                                var request = player.requestFullscreen || player.webkitRequestFullscreen;
                                if (!request) { fallback(); return; }
                                var result = request.call(player);
                                if (result && result.catch) result.catch(fallback);
                            } catch (e) { fallback(); }
                        };
                        item.appendChild(button);
                        var search = document.getElementById('mtv-search-toggle-btn');
                        var searchItem = search && search.closest('li');
                        if (searchItem && searchItem.parentElement === list) {
                            list.insertBefore(item, searchItem.nextSibling);
                        } else { list.appendChild(item); }
                        // 기존 Swiper가 동적 항목의 너비를 다시 계산할 수 있도록 합니다.
                        var container = list.parentElement;
                        if (container && container.swiper && typeof container.swiper.update === 'function') {
                            container.swiper.update();
                        }
                    }
                    syncFullscreenMenu();
                    if (!window.__mtvPhoneMenuObserver) {
                        var scheduled = false;
                        var observer = new MutationObserver(function() {
                            if (scheduled) return;
                            scheduled = true;
                            setTimeout(function() {
                                scheduled = false;
                                syncSearchMenu();
                                syncFullscreenMenu();
                            }, 100);
                        });
                        observer.observe(document.documentElement, {childList:true, subtree:true});
                        window.__mtvPhoneMenuObserver = observer;
                        window.addEventListener('popstate', syncFullscreenMenu);
                    }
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
                if (diagPanel.visibility == View.VISIBLE) {
                    diagPanel.visibility = View.GONE
                } else if (customView != null) {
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
