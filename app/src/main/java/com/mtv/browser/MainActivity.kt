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

    private val mainHandler = Handler(Looper.getMainLooper())
    private val targetUrl = "https://meetgo20.top/"

    // 광고 네트워크/배너 차단 키워드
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

        // 방안 A: 영상 재생 화면에서만 나타나는 전체화면 버튼 (TV 리모컨 포커스 강조 포함)
        val btnBgNormal = GradientDrawable().apply {
            setColor(Color.parseColor("#B3000000"))
            cornerRadius = 12f
            setStroke(2, Color.parseColor("#88FFFFFF"))
        }
        val btnBgFocused = GradientDrawable().apply {
            setColor(Color.parseColor("#E6FACC15"))
            cornerRadius = 12f
            setStroke(4, Color.WHITE)
        }

        fullscreenBtn = Button(this).apply {
            text = "전체화면"
            textSize = if (isTvMode) 15f else 12f
            setTextColor(Color.WHITE)
            background = btnBgNormal
            setPadding(28, 14, 28, 14)
            isFocusable = true
            isFocusableInTouchMode = false
            visibility = View.GONE // 기본 목록 화면에서는 숨김
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, 32, 32)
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
                toggleVideoFullscreenByJs()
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
            mediaPlaybackRequiresUserGesture = false // 회차 클릭 시 자동 재생 허용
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
                // 깜빡임 최소화: 로딩 시작 시점부터 CSS 먼저 주입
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

                // 동적으로 늦게 뜨는 광고/비디오 감지를 위해 짧은 지연 후 재실행
                mainHandler.postDelayed({
                    injectCleanupCssAndDom()
                    checkVideoPresenceAndToggleButton()
                }, 800)
                mainHandler.postDelayed({
                    checkVideoPresenceAndToggleButton()
                }, 2000)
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

    private fun updateFullscreenButtonVisibility(url: String?) {
        val isPlayPage = url != null && (url.contains("/play/") || url.contains("vod/play"))
        fullscreenBtn.visibility = if (isPlayPage && customView == null) View.VISIBLE else View.GONE
    }

    private fun checkVideoPresenceAndToggleButton() {
        if (customView != null) {
            fullscreenBtn.visibility = View.GONE
            return
        }
        val js = """
            (function() {
                var url = location.href;
                if (url.indexOf('/play/') !== -1 || url.indexOf('vod/play') !== -1) return true;
                var videos = document.querySelectorAll('video');
                if (videos.length > 0) return true;
                var iframes = document.querySelectorAll('iframe');
                for (var i = 0; i < iframes.length; i++) {
                    var r = iframes[i].getBoundingClientRect();
                    if (r.width > 200 && r.height > 120) return true;
                }
                return false;
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { result ->
            val show = result == "true"
            fullscreenBtn.visibility = if (show) View.VISIBLE else View.GONE
        }
    }

    private fun injectCleanupCssAndDom() {
        val tvPadding = if (isTvMode) "body { padding: 8px 16px !important; }" else ""
        val js = """
            (function() {
                // 1. 깜빡임 방지용 CSS 즉시 주입 (이미 있으면 중복 추가 방지)
                if (!document.getElementById('mtv-clean-style')) {
                    var style = document.createElement('style');
                    style.id = 'mtv-clean-style';
                    style.innerHTML = `
                        /* 상단 meet 로고 숨김 */
                        .ewave-header__logo {
                            display: none !important;
                        }
                        /* 상단 메뉴와 포스터 사이 4칸 배너 숨김 */
                        .yk-pannela, .left_ban {
                            display: none !important;
                        }
                        /* 링크동맹 메뉴 즉시 숨김 */
                        a[href*="banner2"], a[href*="type/999"] {
                            display: none !important;
                        }
                        /* 공통 배너/순위/팝업 숨김 */
                        iframe[src*="ad"], [class*="banner"], [id*="banner"],
                        [class*="ranking"], [id*="ranking"], .rank-box, .notice-bar,
                        [class*="popup"], [id*="popup"] {
                            display: none !important;
                        }
                        /* 상단 메뉴 1줄 정렬 및 여백 조정 */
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
                        /* 돋보기 토글 검색 UI */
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

                // 2. 링크동맹이 포함된 li.swiper-slide 자체를 숨김
                document.querySelectorAll('.ewave-header__menu li.swiper-slide').forEach(function(li) {
                    var txt = (li.innerText || '').trim();
                    var a = li.querySelector('a');
                    var href = a ? (a.getAttribute('href') || '') : '';
                    if (txt.indexOf('링크동맹') !== -1 || href.indexOf('banner2') !== -1 || href.indexOf('type/999') !== -1) {
                        li.style.display = 'none';
                    }
                });

                // 3. 검색창(.ewave-header__search)을 숨기고, 애니 뒤 돋보기 클릭 시 열리는 구조로 이동
                var menuList = document.querySelector('.ewave-header__menu ul.swiper-wrapper');
                var searchBox = document.querySelector('.ewave-header__search');
                if (menuList && searchBox && !document.getElementById('mtv-search-toggle-btn')) {
                    // 기존 위치 검색창을 오버레이 안으로 이동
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

                    // 애니 메뉴 뒤에 돋보기 버튼 추가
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

                // 4. 순위표 위젯 숨김
                document.querySelectorAll('div, section, aside').forEach(function(box) {
                    var t = (box.innerText || '');
                    if ((t.indexOf('주간 순위') !== -1 || t.indexOf('영화 주 순위') !== -1 || t.indexOf('인기 순위') !== -1) && box.children.length < 15) {
                        box.style.display = 'none';
                    }
                });

                // 5. 앞단 6초 광고 레이어 제거/스킵 보조 + 본 영상 자동 재생
                function handlePreRollAds() {
                    // 스킵/닫기 버튼 자동 클릭
                    document.querySelectorAll('button, a, div, span').forEach(function(el) {
                        var txt = (el.innerText || '').trim();
                        if (txt === '광고 건너뛰기' || txt === '건너뛰기' || txt === 'SKIP' || txt === 'Skip Ad' || txt === 'Skip') {
                            try { el.click(); } catch (e) {}
                        }
                    });
                    // 플레이어 앞단 광고 오버레이 숨김
                    document.querySelectorAll('[class*="ad-overlay"], [class*="preroll"], [id*="preroll"], [class*="skip-ad"]').forEach(function(el) {
                        el.style.display = 'none';
                    });
                    // 영상 자동 재생 시도
                    var videos = document.querySelectorAll('video');
                    videos.forEach(function(v) {
                        v.setAttribute('autoplay', 'true');
                        v.setAttribute('playsinline', 'false');
                        if (v.paused) {
                            v.play().catch(function(){});
                        }
                    });
                }

                handlePreRollAds();
                if (!window.__mtvObserverStarted && document.body) {
                    window.__mtvObserverStarted = true;
                    var mo = new MutationObserver(function() {
                        handlePreRollAds();
                    });
                    mo.observe(document.body, { childList: true, subtree: true });
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun toggleVideoFullscreenByJs() {
        val js = """
            (function() {
                var v = document.querySelector('video');
                if (v) {
                    if (v.requestFullscreen) v.requestFullscreen();
                    else if (v.webkitRequestFullscreen) v.webkitRequestFullscreen();
                } else {
                    var fsBtn = document.querySelector('.vjs-fullscreen-control, .dplayer-full-icon, [title*="전체"], [aria-label*="fullscreen"], [aria-label*="전체"]');
                    if (fsBtn) fsBtn.click();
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
                        toggleVideoFullscreenByJs()
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
