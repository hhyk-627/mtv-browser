package com.mtv.browser

import android.annotation.SuppressLint
import android.app.UiModeManager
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
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var rootLayout: FrameLayout
    private lateinit var customViewContainer: FrameLayout
    private lateinit var fullscreenBtn: Button

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isTvMode = false
    private var isAppFullscreen = false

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

        val btnBgNormal = GradientDrawable().apply {
            setColor(Color.parseColor("#CC111827"))
            cornerRadius = 12f
            setStroke(2, Color.parseColor("#FACC15"))
        }
        val btnBgFocused = GradientDrawable().apply {
            setColor(Color.parseColor("#F2FACC15"))
            cornerRadius = 12f
            setStroke(4, Color.WHITE)
        }

        val density = resources.displayMetrics.density
        val topOffsetPx = (96 * density).toInt() // 상단 메뉴 아래 위치
        val sideMarginPx = (16 * density).toInt()

        fullscreenBtn = Button(this).apply {
            text = "전체화면"
            textSize = if (isTvMode) 15f else 12f
            setTextColor(Color.WHITE)
            background = btnBgNormal
            setPadding(24, 10, 24, 10)
            isFocusable = true
            isFocusableInTouchMode = false
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, topOffsetPx, sideMarginPx, 0)
            }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    background = btnBgFocused
                    setTextColor(Color.BLACK)
                } else {
                    background = btnBgNormal
                    setTextColor(Color.WHITE)
                }
            }
            setOnClickListener {
                triggerFullscreenAction()
            }
        }

        rootLayout.addView(webView)
        rootLayout.addView(customViewContainer)
        rootLayout.addView(fullscreenBtn)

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
                isAppFullscreen = false
                injectCleanupCssAndDom()
                updateFullscreenButtonVisibility(url)
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                injectCleanupCssAndDom()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectCleanupCssAndDom()
                updateFullscreenButtonVisibility(url)

                // 플레이어가 늦게 생성되므로 단계적으로 자동 재생 및 버튼 숨김 재시도
                val delays = listOf(600L, 1500L, 2500L, 4000L)
                for (delay in delays) {
                    mainHandler.postDelayed({
                        injectCleanupCssAndDom()
                        tryAutoPlayVideo()
                        checkVideoPresenceAndToggleButton()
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
                fullscreenBtn.visibility = View.GONE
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
                checkVideoPresenceAndToggleButton()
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

    private fun updateFullscreenButtonVisibility(url: String?) {
        fullscreenBtn.visibility = if (isVodPlayUrl(url) && customView == null) View.VISIBLE else View.GONE
    }

    private fun checkVideoPresenceAndToggleButton() {
        if (customView != null) {
            fullscreenBtn.visibility = View.GONE
            return
        }
        val currentUrl = webView.url
        if (isVodPlayUrl(currentUrl)) {
            fullscreenBtn.visibility = View.VISIBLE
            return
        }
        val js = """
            (function() {
                if (location.href.indexOf('vod/play/') !== -1 || location.href.indexOf('/play/') !== -1) return true;
                if (document.querySelectorAll('video').length > 0) return true;
                var iframes = document.querySelectorAll('iframe');
                for (var i = 0; i < iframes.length; i++) {
                    var r = iframes[i].getBoundingClientRect();
                    if (r.width > 200 && r.height > 120) return true;
                }
                return false;
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { result ->
            fullscreenBtn.visibility = if (result == "true") View.VISIBLE else View.GONE
        }
    }

    private fun injectCleanupCssAndDom() {
        val tvPadding = if (isTvMode) "body { padding: 8px 16px !important; }" else ""
        val js = """
            (function() {
                if (!document.getElementById('mtv-clean-style')) {
                    var style = document.createElement('style');
                    style.id = 'mtv-clean-style';
                    style.innerHTML = `
                        .ewave-header__logo { display: none !important; }
                        .yk-pannela, .left_ban { display: none !important; }
                        a[href*="banner2"], a[href*="type/999"] { display: none !important; }
                        iframe[src*="ad"], [class*="banner"], [id*="banner"],
                        [class*="ranking"], [id*="ranking"], .rank-box, .notice-bar,
                        [class*="popup"], [id*="popup"],
                        [class*="ad-overlay"], [class*="preroll"], [id*="preroll"], [class*="skip-ad"] {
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
                            box-shadow: 0 6px 16px rgba(0,0,0,0.7);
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
                            cursor: pointer;
                        }
                        $tvPadding
                    `;
                    (document.head || document.documentElement).appendChild(style);
                }

                // 링크동맹 메뉴 숨김
                document.querySelectorAll('.ewave-header__menu li.swiper-slide').forEach(function(li) {
                    var txt = (li.innerText || '').trim();
                    var a = li.querySelector('a');
                    var href = a ? (a.getAttribute('href') || '') : '';
                    if (txt.indexOf('링크동맹') !== -1 || href.indexOf('banner2') !== -1 || href.indexOf('type/999') !== -1) {
                        li.style.display = 'none';
                    }
                });

                // 애니 뒤 돋보기 토글 검색 이동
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
                    closeBtn.onclick = function() {
                        overlay.classList.remove('open');
                    };
                    overlay.appendChild(closeBtn);
                    document.body.appendChild(overlay);

                    var li = document.createElement('li');
                    li.className = 'swiper-slide';
                    var toggleBtn = document.createElement('button');
                    toggleBtn.id = 'mtv-search-toggle-btn';
                    toggleBtn.type = 'button';
                    toggleBtn.innerHTML = '&#128269;';
                    toggleBtn.title = '검색';
                    toggleBtn.onclick = function() {
                        overlay.classList.add('open');
                        var input = overlay.querySelector('input[name="wd"]');
                        if (input) {
                            setTimeout(function() { input.focus(); }, 100);
                        }
                    };
                    li.appendChild(toggleBtn);
                    menuList.appendChild(li);
                }

                // 순위표 위젯 숨김
                document.querySelectorAll('div, section, aside').forEach(function(box) {
                    var t = (box.innerText || '');
                    if ((t.indexOf('주간 순위') !== -1 || t.indexOf('영화 주 순위') !== -1 || t.indexOf('인기 순위') !== -1) && box.children.length < 15) {
                        box.style.display = 'none';
                    }
                });

                // 재생 화면 아래 [새로고침, 공유, 이전, 다음] 버튼 숨김
                var targetLabels = ['새로고침', '공유', '이전', '다음'];
                document.querySelectorAll('a, button, span, div, li').forEach(function(el) {
                    var txt = (el.innerText || '').trim();
                    if (targetLabels.indexOf(txt) !== -1 && el.children.length === 0) {
                        el.style.setProperty('display', 'none', 'important');
                        var parent = el.parentElement;
                        if (parent) {
                            var pTxt = (parent.innerText || '').replace(/\s+/g, ' ').trim();
                            if (pTxt.length < 40 && (pTxt.indexOf('새로고침') !== -1 || pTxt.indexOf('공유') !== -1 || pTxt.indexOf('이전') !== -1 || pTxt.indexOf('다음') !== -1)) {
                                parent.style.setProperty('display', 'none', 'important');
                            }
                        }
                    }
                });
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun tryAutoPlayVideo() {
        val js = """
            (function() {
                // 스킵 버튼 클릭
                document.querySelectorAll('button, a, div, span').forEach(function(el) {
                    var txt = (el.innerText || '').trim();
                    if (txt === '광고 건너뛰기' || txt === '건너뛰기' || txt === 'SKIP' || txt === 'Skip Ad' || txt === 'Skip') {
                        try { el.click(); } catch (e) {}
                    }
                });

                // 화면에 떠 있는 재생 버튼 클릭 시도
                var playSelectors = [
                    '.vjs-big-play-button',
                    '.dplayer-play-icon',
                    '.art-icon-play',
                    '.jw-icon-display',
                    '[class*="play-btn"]',
                    '[class*="play_btn"]',
                    '[aria-label*="play" i]',
                    '[title*="재생"]'
                ];
                playSelectors.forEach(function(sel) {
                    document.querySelectorAll(sel).forEach(function(btn) {
                        try { btn.click(); } catch (e) {}
                    });
                });

                // video 요소 직접 재생 시도
                document.querySelectorAll('video').forEach(function(v) {
                    v.setAttribute('autoplay', 'true');
                    v.setAttribute('playsinline', 'false');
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

    private fun triggerFullscreenAction() {
        val js = """
            (function() {
                var handled = false;
                var v = document.querySelector('video');
                if (v) {
                    try {
                        if (v.requestFullscreen) { v.requestFullscreen(); handled = true; }
                        else if (v.webkitRequestFullscreen) { v.webkitRequestFullscreen(); handled = true; }
                        else if (v.webkitEnterFullscreen) { v.webkitEnterFullscreen(); handled = true; }
                    } catch (e) {}
                }
                if (!handled) {
                    var fsBtn = document.querySelector('.vjs-fullscreen-control, .dplayer-full-icon, .art-icon-fullscreen, [title*="전체"], [aria-label*="fullscreen" i], [aria-label*="전체"]');
                    if (fsBtn) {
                        try { fsBtn.click(); handled = true; } catch (e) {}
                    }
                }
                return handled ? "dom" : "app";
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { res ->
            if (res != "\"dom\"") {
                toggleAppFullscreenMode()
            }
        }
    }

    private fun toggleAppFullscreenMode() {
        isAppFullscreen = !isAppFullscreen
        if (isAppFullscreen) {
            hideSystemBars()
            if (!isTvMode) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            val js = """
                (function() {
                    var header = document.querySelector('header, .ewave-header, [class*="header"]');
                    if (header) header.style.setProperty('display', 'none', 'important');
                    var target = document.querySelector('video, iframe, [class*="player"], #player');
                    if (target) {
                        target.style.setProperty('position', 'fixed', 'important');
                        target.style.setProperty('top', '0', 'important');
                        target.style.setProperty('left', '0', 'important');
                        target.style.setProperty('width', '100vw', 'important');
                        target.style.setProperty('height', '100vh', 'important');
                        target.style.setProperty('z-index', '999998', 'important');
                        target.style.setProperty('background', '#000', 'important');
                    }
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
                    var target = document.querySelector('video, iframe, [class*="player"], #player');
                    if (target) {
                        target.style.removeProperty('position');
                        target.style.removeProperty('top');
                        target.style.removeProperty('left');
                        target.style.removeProperty('width');
                        target.style.removeProperty('height');
                        target.style.removeProperty('z-index');
                        target.style.removeProperty('background');
                    }
                })();
            """.trimIndent()
            webView.evaluateJavascript(js, null)
        }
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
                } else if (isAppFullscreen) {
                    toggleAppFullscreenMode()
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
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    webView.evaluateJavascript(
                        "var v=document.querySelector('video'); if(v){ if(v.paused) v.play(); else v.pause(); }",
                        null
                    )
                    return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    if (fullscreenBtn.visibility == View.VISIBLE) {
                        triggerFullscreenAction()
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
