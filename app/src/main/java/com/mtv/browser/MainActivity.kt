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
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private val targetUrl = "https://meetgo20.top/"

    private val adKeywords = listOf(
        "doubleclick", "googlesyndication", "adservice", "adnxs",
        "popads", "popcash", "exoclick", "bet", "casino",
        "t.me/dodotv_url", "t.me/akak988", "smartnote.blog/pp3"
    )

    inner class DiagBridge {
        @JavascriptInterface
        fun onDiagResult(jsonText: String) {
            runOnUiThread {
                diagText.setText(jsonText)
                diagPanel.visibility = View.VISIBLE
            }
        }
    }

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

        // 상단 메뉴 바로 아래 배치되는 리모컨 대응 전체화면 버튼 (기존 겹침 오버레이 대체)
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
        rootLayout.addView(topBarFullscreenBtn)
        rootLayout.addView(diagTriggerBtn)
        rootLayout.addView(diagPanel)

        setContentView(rootLayout)

        setupWebView()
        setupBackNavigation()
        webView.loadUrl(targetUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.addJavascriptInterface(DiagBridge(), "MtvDiag")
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
                isImmersionMode = false
                injectCleanupCssAndDom()
                updatePlayButtonsVisibility(url)
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                injectCleanupCssAndDom()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectCleanupCssAndDom()
                enableIframeAutoplayPermission()
                updatePlayButtonsVisibility(url)

                // xiaoca.top iframe 로딩을 기다리며 권한 적용 및 자동 재생 시도
                val delays = listOf(800L, 1800L, 3200L)
                for (delay in delays) {
                    mainHandler.postDelayed({
                        injectCleanupCssAndDom()
                        enableIframeAutoplayPermission()
                        tryBestEffortAutoPlay()
                        updatePlayButtonsVisibility(view?.url)
                    }, delay)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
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
        return url.contains("vod/play/") || url.contains("/play/")
    }

    private fun updatePlayButtonsVisibility(url: String?) {
        val isPlay = isVodPlayUrl(url)
        val inCustomView = customView != null
        topBarFullscreenBtn.visibility = if (isPlay && !inCustomView && !isImmersionMode) View.VISIBLE else View.GONE
        diagTriggerBtn.visibility = if (isPlay && !inCustomView) View.VISIBLE else View.GONE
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
                    iframes: iframes
                }, null, 2);
                if (window.MtvDiag && window.MtvDiag.onDiagResult) {
                    window.MtvDiag.onDiagResult(payload);
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun injectCleanupCssAndDom() {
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

                var menuList = document.querySelector('.ewave-header__menu ul.swiper-wrapper');
                var searchBox = document.querySelector('.ewave-header__search');
                if (menuList && searchBox && !document.getElementById('mtv-search-toggle-btn')) {
                    var overlay = document.createElement('div');
                    overlay.id = 'mtv-search-overlay';
                    overlay.appendChild(searchBox);

                    var closeBtn = document.createElement('button');
                    closeBtn.id = 'mtv-search-close-btn';
                    closeBtn.type = 'button';
                    closeBtn.innerText = '닫기';
                    closeBtn.onclick = function() { overlay.classList.remove('open'); };
                    overlay.appendChild(closeBtn);
                    document.body.appendChild(overlay);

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
