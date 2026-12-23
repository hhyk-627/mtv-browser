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
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.BaseInputConnection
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
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject
import org.json.JSONArray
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
    private var immersionRequestPending = false
    private var tvSpeedMenuOpen = false
    private var backCheckPending = false
    private var backCheckToken = 0L
    private var lastBackNavigationAt = 0L
    private var watchHistoryDialog: AlertDialog? = null
    private var recordedWatchGeneration = -1L
    private var backNavigationStartedAt = 0L
    private var backPageVisible = false
    private var backMetricDestination: String? = null
    private var tvSearchDialog: AlertDialog? = null
    private var pageGeneration = 0L
    private var playbackPageStartedAt = 0L
    private var lastMenuKeyAt = 0L

    private fun logTvPerf(message: String) {
        if (isTvMode) { // Local timing-only logs; also useful in the signed release.
            android.util.Log.d("MTVPerf", message)
        }
    }
    private var injectedGeneration = -1L
    private var isDestroyed = false
    private var appStopped = false
    private var documentStartSupported = false
    private var legacyTvWebView = false
    private var legacyTvMaskGeneration = -1L
    private var legacyTvProbePending = false
    private val legacyTvHandler = Handler(Looper.getMainLooper())
    private var messageListenerSupported = false
    private var tvPlayerBridgeReady = false
    private val playbackWaitHandler = Handler(Looper.getMainLooper())
    private var playbackWaitGeneration = -1L
    private var playbackWaitScheduled = false
    private var playbackWaitBanner: android.widget.TextView? = null
    private var playbackWaitDialog: AlertDialog? = null
    // A user-requested retry has its own deadline, even if no new player reports readiness.
    private data class TvRetryAttempt(val id:Long,val url:String,var generation:Long=-1L)
    private var tvRetrySequence=0L
    private var tvRetryAttempt:TvRetryAttempt?=null
    private val tvRetryHandler=Handler(Looper.getMainLooper())
    private var tvRetryBanner:android.widget.TextView?=null
    private var tvRetryDialog:AlertDialog?=null
    private val listReturnHandler=Handler(Looper.getMainLooper())
    private var listReturnProgressDest:String?=null
    private var listReturnBanner:android.widget.TextView?=null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val historyReturnHandler = Handler(Looper.getMainLooper())
    private val defaultSiteUrl = "https://meetgo20.top/"
    private var targetUrl = defaultSiteUrl
    private val siteOrigin: String get() = targetUrl.removeSuffix("/")
    private val siteHost: String get() = Uri.parse(targetUrl).host.orEmpty()
    private var pendingSiteUrl: String? = null
    private var requestedSiteUrl: String? = null
    private var addressCheckPending = false
    private var connectionRecoveryView: View? = null
    private var addressChangeDialog: AlertDialog? = null

    private val adKeywords = listOf(
        "doubleclick", "googlesyndication", "adservice", "adnxs",
        "popads", "popcash", "exoclick", "bet", "casino",
        "t.me/dodotv_url", "t.me/akak988", "smartnote.blog/pp3"
    )

    // Native chrome stays attached while the single content WebView navigates.
    private lateinit var chrome: android.widget.LinearLayout
    private lateinit var menuPanel: android.widget.LinearLayout
    private lateinit var navButtons: android.widget.LinearLayout
    private lateinit var utilityRow: android.widget.LinearLayout
    private lateinit var clockLabel: android.widget.TextView
    private lateinit var fullButton: android.widget.TextView
    private val menuButtons = linkedMapOf<String, android.widget.TextView>()
    private val menuLinks = linkedMapOf<String, String>()
    private val categories = listOf("드라마", "영화", "예능", "시사교양", "애니")
    private var nativeShell = false
    private var sideLayout = false
    private var isTablet = false
    private var activeCategory = "홈"
    private var pendingMenuUrl: String? = null
    private var pendingMenuTime = 0L
    private var holdMenuFocus = false
    private var firstPosterDestination: String? = null
    private val updater by lazy { MtvUpdater(this, isTvMode) }
    private var browseUrl: String? = null
    private var browseCategory = "홈"
    private var browseHistoryIndex = -1
    private var browseHistoryUrl: String? = null
    private var historyReturnTarget: String? = null
    private var searchPostUrl:String?=null
    private var searchPostData:ByteArray?=null
    private var mainPageUrl: String? = null
    private var returnListUrl: String? = null
    private var restoreReturnContent = false
    private var returnNavigationAt = 0L
    private var restoringListGeneration = -1L
    private var fullscreenExitAt = 0L
    private var menuStartedAt = 0L
    private val menuPaintState = java.util.WeakHashMap<android.widget.TextView, String>()
    private var settingsDialog: AlertDialog? = null
    private val chromeHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("mtv_settings", MODE_PRIVATE) }
    private val gold = Color.rgb(231,185,98)
    private val ink = Color.rgb(22,22,24)
    private val clockTick = object : Runnable {
        override fun run() {
            if (isDestroyed || appStopped || !nativeShell) return
            val now = java.util.Date()
            val time = if (prefs.getBoolean("show_time",true)) java.text.SimpleDateFormat("HH:mm",java.util.Locale.KOREAN).format(now) else ""
            val date = if (prefs.getBoolean("show_date",true)) java.text.SimpleDateFormat("M월 d일 (E)",java.util.Locale.KOREAN).format(now) else ""
            val plain=listOf(time,date).filter { it.isNotEmpty() }.joinToString("\n")
            if(clockLabel.text.toString()!=plain){
                val styled=android.text.SpannableString(plain)
                if(time.isNotEmpty())styled.setSpan(android.text.style.RelativeSizeSpan(28f/18f),0,time.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if(date.isNotEmpty()){
                    val from=plain.length-date.length
                    styled.setSpan(android.text.style.RelativeSizeSpan(14f/18f),from,plain.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    styled.setSpan(android.text.style.ForegroundColorSpan(Color.WHITE),from,plain.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                clockLabel.text=styled
            }
            val visibility=if(sideLayout&&plain.isNotEmpty())View.VISIBLE else View.GONE
            if(clockLabel.visibility!=visibility)clockLabel.visibility=visibility
            chromeHandler.postDelayed(this, 60000L - (System.currentTimeMillis() % 60000L))
        }
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun desiredSide(config: Configuration = resources.configuration): Boolean {
        if (isTvMode) return true
        if (!isTablet) return false
        return when(prefs.getString("tablet_layout","auto")) {
            "side" -> true
            "top" -> false
            else -> config.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
    }
    private fun rounded(fill: Int, stroke: Int, width: Int = 1): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply { setColor(fill); cornerRadius=dp(7).toFloat(); setStroke(dp(width),stroke) }
    private class MenuGlyph(private val kind:String,private val color:Int,private val size:Int):android.graphics.drawable.Drawable(){
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{style=android.graphics.Paint.Style.STROKE;strokeWidth=1.8f;strokeCap=android.graphics.Paint.Cap.ROUND;strokeJoin=android.graphics.Paint.Join.ROUND;this.color=this@MenuGlyph.color}
        override fun getIntrinsicWidth()=size
        override fun getIntrinsicHeight()=size
        override fun setAlpha(alpha:Int){p.alpha=alpha;invalidateSelf()}
        override fun setColorFilter(filter:android.graphics.ColorFilter?){p.colorFilter=filter;invalidateSelf()}
        @Suppress("DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
        override fun draw(c:android.graphics.Canvas){
            c.save();c.translate(bounds.left.toFloat(),bounds.top.toFloat());c.scale(bounds.width()/24f,bounds.height()/24f)
            fun line(x:Float,y:Float,x2:Float,y2:Float){c.drawLine(x,y,x2,y2,p)}
            fun path(vararg xy:Float){val v=android.graphics.Path();v.moveTo(xy[0],xy[1]);for(i in 2 until xy.size step 2)v.lineTo(xy[i],xy[i+1]);c.drawPath(v,p)}
            when(kind){
                "홈"->path(3f,11f,12f,3f,21f,11f,21f,21f,3f,21f,3f,11f)
                "검색"->{c.drawCircle(10f,10f,6.5f,p);line(15f,15f,21f,21f)}
                "시청기록"->{c.drawArc(4f,4f,20f,20f,-125f,280f,false,p);path(3f,4f,3f,10f,9f,10f);path(12f,7f,12f,12f,15f,14f)}
                "설정"->{c.drawCircle(12f,12f,6.5f,p);c.drawCircle(12f,12f,2.6f,p);for(i in 0..7){val a=i*Math.PI/4;val dx=kotlin.math.cos(a).toFloat();val dy=kotlin.math.sin(a).toFloat();line(12f+6.5f*dx,12f+6.5f*dy,12f+9.5f*dx,12f+9.5f*dy)}}
                "전체화면"->{path(4f,9f,4f,4f,9f,4f);path(15f,4f,20f,4f,20f,9f);path(20f,15f,20f,20f,15f,20f);path(9f,20f,4f,20f,4f,15f)}
            }
            c.restore()
        }
    }
    private fun paintMenu(b: android.widget.TextView, selected: Boolean = false) {
        val label=menuButtons.entries.firstOrNull{it.value===b}?.key ?: if(::fullButton.isInitialized&&b===fullButton)"전체화면" else null
        val top=label!=null&&!sideLayout
        val state="$top:$selected:${b.hasFocus()}"
        if(label!=null&&menuPaintState[b]==state)return
        if(label!=null)menuPaintState[b]=state
        if(top&&label!=null){
            val iconOnly=label=="홈"||label=="검색"
            val utility=label in listOf("시청기록","설정","전체화면")
            val color=if(selected||utility)gold else Color.WHITE
            b.text=if(iconOnly)"" else label
            b.contentDescription=label
            b.setTextColor(color)
            b.setSingleLine(true)
            b.setPadding(dp(if(iconOnly)11 else 8),dp(3),dp(if(iconOnly)11 else 8),dp(3))
            val base=android.graphics.drawable.GradientDrawable().apply{setColor(Color.TRANSPARENT)}
            val layers=if(selected&&label in categories)android.graphics.drawable.LayerDrawable(arrayOf(base,android.graphics.drawable.GradientDrawable().apply{setColor(gold);cornerRadius=dp(2).toFloat()})).apply{
                setLayerHeight(1,dp(3));setLayerGravity(1,android.view.Gravity.BOTTOM);setLayerInset(1,dp(7),0,dp(7),dp(2))
            }else base
            b.background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff),layers,null)
            val icon=if(iconOnly||utility)MenuGlyph(label,color,dp(if(iconOnly)22 else 18)).apply{setBounds(0,0,intrinsicWidth,intrinsicHeight)}else null
            b.compoundDrawablePadding=dp(if(iconOnly)0 else 5)
            // Icon-only TextView has centered text/compound drawable group.
            b.setCompoundDrawables(icon,null,null,null)
            b.gravity=android.view.Gravity.CENTER
        }else{
            if(label!=null){
                b.text=label;b.contentDescription=label;b.setCompoundDrawables(null,null,null,null);b.setPadding(dp(9),dp(4),dp(9),dp(4));b.textSize=15f;b.minHeight=dp(42)
            }
            b.background = rounded(if(selected)gold else ink,if(b.hasFocus())Color.WHITE else if(selected)gold else Color.DKGRAY,if(b.hasFocus())3 else 1)
            b.setTextColor(if(selected)Color.BLACK else Color.WHITE)
        }
    }
    private fun actionLabel(label: String, click: () -> Unit): android.widget.TextView =
        android.widget.TextView(this).apply {
            id=View.generateViewId(); text=label; textSize=15f
            gravity=android.view.Gravity.CENTER; minHeight=dp(42)
            setPadding(dp(9),dp(4),dp(9),dp(4))
            isClickable=true; isFocusable=true
            setOnClickListener { click() }
            setOnFocusChangeListener { _, _ -> paintMenu(this,menuButtons[activeCategory]===this) }
            paintMenu(this)
        }
    private fun validMenuUrl(raw: String): String? {
        if (raw.length !in 1..2048) return null
        val u=firstPartyUrl(raw)?:return null
        if(!Regex("^/(?:index[.]php/)?vod/(?:show|type)(?:/|$)").containsMatchIn(u.path.orEmpty()))return null
        return u.buildUpon().fragment(null).build().toString()
    }
    private fun publishMenu(payload: String) {
        if (!nativeShell || payload.length > 16000) return
        val data=try { JSONObject(payload) } catch (_:Exception) { return }
        val page=data.optString("page")
        if (page != webView.url||!samePage(mainPageUrl,page)) return
        val items=data.optJSONArray("items") ?: return
        val edit=prefs.edit()
        var detected=""
        var changed=false
        for(i in 0 until minOf(20,items.length())){
            val item=items.optJSONObject(i)?:continue
            val name=item.optString("name")
            if(name !in categories)continue
            val link=validMenuUrl(item.optString("href"))?:continue
            if(menuLinks[name]!=link){menuLinks[name]=link;edit.putString("menu_"+name,link);changed=true}
            if(item.optBoolean("active"))detected=name
        }
        if(changed)edit.apply()
        if(isHomeUrl(page))activeCategory="홈"
        else if(detected.isNotEmpty())activeCategory=detected
        if(isListUrl(page)){browseUrl=page;browseCategory=activeCategory}
        updateChrome(page)
    }
    private fun navigateMenu(name: String) {
        if(connectionRecoveryView!=null){if(name=="홈")restartWithSite(targetUrl) else showSiteAddressDialog();return}
        val dest=if(name=="홈")targetUrl else menuLinks[name]
        if(dest==null){
            webView.evaluateJavascript(nativeMenuScript(),null)
            android.widget.Toast.makeText(this,"메뉴를 불러오는 중입니다. 잠시 후 다시 선택하세요.",android.widget.Toast.LENGTH_SHORT).show();return
        }
        clearTvRetry()
        clearListReturnProgress()
        holdMenuFocus=isTvMode
        activeCategory=name
        updateChrome(dest)
        if(isTvMode){
            menuButtons[name]?.requestFocus()
            firstPosterDestination=dest
        }
        val now=android.os.SystemClock.elapsedRealtime()
        if(pendingMenuUrl==dest&&now-pendingMenuTime<2000L)return
        if(webView.url==dest||(name=="홈"&&isHomeUrl(webView.url))){
            webView.evaluateJavascript("window.scrollTo(0,0); if(document.scrollingElement)document.scrollingElement.scrollTop=0;",null)
            completeMenuPosterFocus(webView.url)
            return
        }
        historyReturnHandler.removeCallbacksAndMessages(null);historyReturnTarget=null;returnListUrl=null;returnNavigationAt=0L;restoringListGeneration=-1L
        backNavigationStartedAt=0L;backMetricDestination=null
        pendingMenuUrl=dest;pendingMenuTime=now;menuStartedAt=now
        if(isVodPlayUrl(webView.url))webView.evaluateJavascript("window.__mtvLeavePlayer ? window.__mtvLeavePlayer() : (window.__mtvPauseMedia && window.__mtvPauseMedia());",null)
        addressCheckPending=true
        webView.loadUrl(dest)
    }
    private fun completeMenuPosterFocus(url:String?) {
        if(!isTvMode||!nativeShell||isDestroyed||appStopped||!samePage(firstPosterDestination,url))return
        firstPosterDestination=null
        holdMenuFocus=false
        webView.requestFocus()
        webView.evaluateJavascript("window.__mtvNativeMenuHoldingFocus=false; window.__mtvFirstPosterPending=true; window.__mtvFocusFirstPoster && window.__mtvFocusFirstPoster();",null)
    }
    private fun nativeMenuFocus() {
        if(!nativeShell||!isTvMode||isImmersionMode||customView!=null)return
        firstPosterDestination=null
        holdMenuFocus=true
        menuButtons[activeCategory]?.requestFocus() ?: menuButtons["홈"]?.requestFocus()
    }
    private fun nativeContentFocus() {
        firstPosterDestination=null
        holdMenuFocus=false
        webView.requestFocus()
        webView.evaluateJavascript("window.__mtvNativeMenuHoldingFocus=false; window.__mtvFocusContentFromMenu && window.__mtvFocusContentFromMenu();",null)
    }
    private fun addMenuButton(label: String, click: ()->Unit): android.widget.TextView {
        val b=actionLabel(label,click)
        menuButtons[label]=b
        b.setOnFocusChangeListener { _, has ->
            paintMenu(b,activeCategory==label)
            if(has&&isTvMode){
                firstPosterDestination=null
                holdMenuFocus=true
                webView.evaluateJavascript("window.__mtvNativeMenuHoldingFocus=true; window.__mtvFirstPosterPending=false;",null)
            }
        }
        b.setOnKeyListener { _, code, event ->
            if(isTvMode&&code==KeyEvent.KEYCODE_DPAD_RIGHT) {
                if(event.action==KeyEvent.ACTION_DOWN&&event.repeatCount==0)nativeContentFocus()
                true
            } else false
        }
        return b
    }
    private fun buildNativeChrome() {
        if(!nativeShell)return
        categories.forEach { name -> prefs.getString("menu_"+name,null)?.let { validMenuUrl(it) }?.let { menuLinks[name]=it } }
        chrome=android.widget.LinearLayout(this).apply { setBackgroundColor(Color.BLACK) }
        menuPanel=android.widget.LinearLayout(this).apply { orientation=android.widget.LinearLayout.VERTICAL;setBackgroundColor(Color.BLACK) }
        navButtons=android.widget.LinearLayout(this)
        utilityRow=android.widget.LinearLayout(this).apply { gravity=android.view.Gravity.END;orientation=android.widget.LinearLayout.HORIZONTAL }
        clockLabel=android.widget.TextView(this).apply { gravity=android.view.Gravity.CENTER; textSize=18f;setTextColor(gold);setPadding(dp(3),dp(8),dp(3),dp(8));isFocusable=false }
        fullButton=actionLabel("전체화면"){triggerFullscreenFromButton()}
        addMenuButton("검색"){showTvSearchDialog()}
        addMenuButton("홈"){navigateMenu("홈")}
        categories.forEach { name -> addMenuButton(name){navigateMenu(name)} }
        addMenuButton("시청기록"){showWatchHistory()}
        addMenuButton("설정"){showSettings()}
        if(isTvMode)addMenuButton("앱 종료"){showExitDialog()}
        rootLayout.removeView(webView)
        rootLayout.addView(chrome,0,FrameLayout.LayoutParams(-1,-1))
        chrome.addView(menuPanel)
        chrome.addView(webView)
        arrangeChrome()
        updateChrome(targetUrl)
    }
    private fun arrangeChrome() {
        if(!nativeShell||!::chrome.isInitialized)return
        // Only rearrange native controls; the WebView remains attached, including during rotation.
        menuButtons.values.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        (fullButton.parent as? ViewGroup)?.removeView(fullButton)
        (clockLabel.parent as? ViewGroup)?.removeView(clockLabel)
        (navButtons.parent as? ViewGroup)?.removeView(navButtons)
        (utilityRow.parent as? ViewGroup)?.removeView(utilityRow)
        menuPanel.removeAllViews()
        menuPaintState.clear()
        chrome.orientation=if(sideLayout)android.widget.LinearLayout.HORIZONTAL else android.widget.LinearLayout.VERTICAL
        menuPanel.layoutParams=if(sideLayout)android.widget.LinearLayout.LayoutParams(dp((resources.configuration.screenWidthDp*0.14f).toInt().coerceIn(110,200)),-1) else android.widget.LinearLayout.LayoutParams(-1,-2)
        webView.layoutParams=if(sideLayout)android.widget.LinearLayout.LayoutParams(0,-1,1f) else android.widget.LinearLayout.LayoutParams(-1,0,1f)
        menuPanel.setPadding(dp(5),dp(4),dp(5),dp(4))
        if(sideLayout){
            menuPanel.setBackgroundColor(ink)
            menuPanel.addView(clockLabel,android.widget.LinearLayout.LayoutParams(-1,-2))
            val scroll=android.widget.ScrollView(this).apply { isFillViewport=true;isFocusable=false }
            navButtons.orientation=android.widget.LinearLayout.VERTICAL
            navButtons.gravity=android.view.Gravity.CENTER_VERTICAL
            scroll.addView(navButtons,android.widget.FrameLayout.LayoutParams(-1,-2))
            menuPanel.addView(scroll,android.widget.LinearLayout.LayoutParams(-1,0,1f))
            val order=listOf("검색","홈")+categories+listOf("시청기록")
            order.forEach { name -> navButtons.addView(menuButtons.getValue(name),android.widget.LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(4)}) }
            listOf("앱 종료","설정").forEach { name -> menuButtons[name]?.let { menuPanel.addView(it,android.widget.LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)}) } }
            if(!isTvMode)menuPanel.addView(fullButton,android.widget.LinearLayout.LayoutParams(-1,-2))
            val ordered=order.mapNotNull{menuButtons[it]}+listOfNotNull(menuButtons["앱 종료"],menuButtons["설정"])
            ordered.forEachIndexed { i,b ->
                b.nextFocusUpId=ordered[(i-1).coerceAtLeast(0)].id
                b.nextFocusDownId=ordered[(i+1).coerceAtMost(ordered.lastIndex)].id
                b.nextFocusLeftId=b.id
            }
        }else{
            menuPanel.setBackgroundColor(Color.BLACK)
            menuPanel.setPadding(dp(4),0,dp(4),0)
            val header=android.widget.LinearLayout(this).apply { gravity=android.view.Gravity.CENTER_VERTICAL }
            header.addView(menuButtons.getValue("홈"),android.widget.LinearLayout.LayoutParams(dp(44),-2))
            val scroll=android.widget.HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false;isFillViewport=true}
            navButtons.orientation=android.widget.LinearLayout.HORIZONTAL
            navButtons.gravity=android.view.Gravity.CENTER_VERTICAL
            scroll.addView(navButtons,android.widget.FrameLayout.LayoutParams(-2,-2))
            // Home/search remain visible even on 320dp wide phones.
            (listOf("영화","드라마","예능","시사교양","애니")).forEach { name ->
                menuButtons.getValue(name).apply{textSize=15f;minHeight=dp(46)}
                navButtons.addView(menuButtons.getValue(name),android.widget.LinearLayout.LayoutParams(-2,-2))
            }
            header.addView(scroll,android.widget.LinearLayout.LayoutParams(0,-2,1f))
            header.addView(menuButtons.getValue("검색"),android.widget.LinearLayout.LayoutParams(dp(44),-2))
            listOf("홈","검색").forEach{menuButtons.getValue(it).minHeight=dp(46)}
            menuPanel.addView(header,android.widget.LinearLayout.LayoutParams(-1,-2))
            listOf(menuButtons.getValue("시청기록"),menuButtons.getValue("설정"),fullButton).forEach { b ->
                b.minHeight=dp(42);b.textSize=14f
                utilityRow.addView(b,android.widget.LinearLayout.LayoutParams(-2,-2).apply{leftMargin=dp(5)})
            }
            utilityRow.setPadding(0,0,dp(5),0)
            menuPanel.addView(utilityRow,android.widget.LinearLayout.LayoutParams(-1,-2))
        }
        menuButtons.forEach{(name,b)->paintMenu(b,name==activeCategory)}
        paintMenu(fullButton)
        chromeHandler.removeCallbacks(clockTick)
        chromeHandler.post(clockTick)
    }
    private fun updateChrome(url: String?) {
        if(!nativeShell||!::menuPanel.isInitialized)return
        if(isHomeUrl(url))activeCategory="홈"
        fun visible(v:View?,show:Boolean){if(v!=null){val desired=if(show)View.VISIBLE else View.GONE;if(v.visibility!=desired)v.visibility=desired}}
        visible(menuPanel,!isImmersionMode&&customView==null)
        menuButtons.forEach { (name,b) -> paintMenu(b,name==activeCategory) }
        val play=isVodPlayUrl(url)
        val home=isHomeUrl(url)
        visible(fullButton,play&&!isTvMode&&!sideLayout)
        if(!sideLayout){
            visible(menuButtons["시청기록"],home)
            visible(menuButtons["설정"],home)
            visible(utilityRow,home||play)
        }else{
            visible(menuButtons["시청기록"],true)
            visible(menuButtons["설정"],true)
        }
    }
    private fun changeLayoutIfNeeded(config: Configuration=resources.configuration,reload:Boolean) {
        if(isDestroyed||appStopped||connectionRecoveryView!=null||!nativeShell||!isTablet||isTvMode||isVodPlayUrl(webView.url)||isImmersionMode||customView!=null)return
        val next=desiredSide(config)
        if(next==sideLayout)return
        sideLayout=next;arrangeChrome();updateChrome(webView.url)
        if(reload)webView.reload()
    }
    private fun syncTabletPlaybackLayout(config: Configuration=resources.configuration) {
        if(isDestroyed||appStopped||!nativeShell||!isTablet||isTvMode||
            customView!=null||isImmersionMode||!isVodPlayUrl(webView.url))return
        val next=desiredSide(config)
        if(next==sideLayout)return
        sideLayout=next
        arrangeChrome()
        updateChrome(webView.url)
        webView.evaluateJavascript("window.__mtvTabletSide="+sideLayout+"; if(!window.__mtvTabletSide){document.documentElement.classList.remove('mtv-tv-layout','mtv-tv-mode');}",null)
        if(sideLayout)webView.evaluateJavascript(tvUiScript(),null)
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Fullscreen uses the current window size. Never reload/reparent its player on rotation.
        if(isTablet&&isVodPlayUrl(webView.url)){
            if(!isImmersionMode&&customView==null)syncTabletPlaybackLayout(newConfig)
        }else changeLayoutIfNeeded(newConfig,true)
    }
    private var exitDialog: AlertDialog? = null
    private fun showExitDialog() {
        if(isFinishing||isDestroyed||exitDialog?.isShowing==true)return
        val d=AlertDialog.Builder(this).setTitle("MTV").setMessage("앱을 종료하시겠습니까?")
            .setNegativeButton("취소",null).setPositiveButton("종료"){_,_->finish()}.create()
        exitDialog=d
        d.setOnDismissListener{if(exitDialog===d)exitDialog=null}
        d.setOnShowListener{d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()}
        d.show()
    }
    @Suppress("DEPRECATION")
    private fun showSettings() {
        if(isDestroyed||appStopped||settingsDialog?.isShowing==true)return
        val body=android.widget.LinearLayout(this).apply{orientation=android.widget.LinearLayout.VERTICAL;setPadding(dp(18),dp(10),dp(18),dp(12))}
        fun line(s:String):android.widget.TextView=android.widget.TextView(this).apply{text=s;textSize=15f;setPadding(0,dp(8),0,dp(8));body.addView(this)}
        val version=try{packageManager.getPackageInfo(packageName,0).versionName?:"1.0.36"}catch(_:Exception){"1.0.36"}
        line("현재 버전  "+version)
        val latest=line("최신 버전  확인 전")
        var selectedUpdate:MtvUpdater.Release?=null
        val install=actionLabel("앱 업데이트"){selectedUpdate?.let{updater.confirmDownload(it)}}
        install.visibility=View.GONE
        val checkVersion=actionLabel("최신 버전 확인"){
            latest.text="최신 버전  확인 중…"
            install.visibility=View.GONE
            selectedUpdate=null
            val sourceDialog=settingsDialog
            updater.check { result ->
                if(!isDestroyed&&settingsDialog===sourceDialog&&sourceDialog?.isShowing==true){
                    latest.text=result.message
                    selectedUpdate=result.release
                    install.visibility=if(result.release!=null)View.VISIBLE else View.GONE
                }
            }
        }
        body.addView(checkVersion)
        body.addView(install)
        line("현재 사이트 주소  "+targetUrl)
        body.addView(actionLabel("사이트 주소 변경"){settingsDialog?.dismiss();showSiteAddressDialog()})
        if(isTablet||isTvMode){
            line("기기 날짜/시간 자동 사용")
            listOf("show_time" to "시간 표시","show_date" to "날짜 표시").forEach{(key,label)->
                body.addView(android.widget.CheckBox(this).apply{
                    text=label;isChecked=prefs.getBoolean(key,true)
                    setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean(key,checked).apply();chromeHandler.removeCallbacks(clockTick);chronoTickNow()}
                })
            }
        }
        if(isTablet&&!isTvMode){
            line("태블릿 메뉴 배치")
            val group=android.widget.RadioGroup(this)
            listOf("auto" to "자동 (세로: 상단 / 가로: 왼쪽)","top" to "항상 상단","side" to "항상 왼쪽").forEach{(key,label)->
                val rb=android.widget.RadioButton(this).apply{id=View.generateViewId();text=label;tag=key}
                group.addView(rb)
                if(prefs.getString("tablet_layout","auto")==key)group.check(rb.id)
            }
            body.addView(group)
            group.setOnCheckedChangeListener{g,id->
                val mode=g.findViewById<View>(id)?.tag as? String ?: return@setOnCheckedChangeListener
                prefs.edit().putString("tablet_layout",mode).apply()
            }
        }
        body.addView(actionLabel("이미지 / 웹 캐시 정리"){
            val d=AlertDialog.Builder(this).setTitle("캐시 정리").setMessage("캐시를 정리합니다. 시청기록은 유지되며 다음 이미지 로딩은 느릴 수 있습니다.")
                .setNegativeButton("취소",null).setPositiveButton("정리"){_,_->webView.clearCache(true);android.widget.Toast.makeText(this,"캐시 정리 완료",android.widget.Toast.LENGTH_SHORT).show()}.create()
            d.setOnShowListener{d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()};d.show()
        })
        line("업데이트는 공식 MTV 배포 APK만 설치합니다.")
        val scroll=android.widget.ScrollView(this).apply{addView(body)}
        val dialog=AlertDialog.Builder(this).setTitle("설정").setView(scroll).setPositiveButton("닫기",null).create()
        settingsDialog=dialog
        dialog.setOnShowListener{if(isTvMode)checkVersion.requestFocus()}
        dialog.setOnDismissListener{settingsDialog=null;changeLayoutIfNeeded(reload=true);if(isTvMode&&nativeShell&&!isDestroyed&&!appStopped)menuButtons["설정"]?.requestFocus()}
        dialog.show()
    }
    private fun chronoTickNow(){if(nativeShell&&::clockLabel.isInitialized)chromeHandler.post(clockTick)}

    private fun nativeMenuScript(): String = """
        (function(){
            if(window!==window.top||location.origin!=='$siteOrigin'||!window.MtvMenu)return;
            var menu=document.querySelector('.ewave-header__menu');
            if(menu){
                var items=Array.from(menu.querySelectorAll('a[href]')).map(function(a){
                    var name=(a.textContent||a.title||'').replace(/\s+/g,'');
                    if(['드라마','영화','예능','시사교양','애니'].indexOf(name)<0)return null;
                    var u;try{u=new URL(a.href,location.href);}catch(e){return null;}
                    if(u.origin!==location.origin||!/^\/(?:index[.]php\/)?vod\/(?:type|show)(?:\/|$)/.test(u.pathname))return null;
                    return {name:name,href:u.href,active:u.pathname===location.pathname||!!a.closest('.active,.on,.current')};
                }).filter(Boolean);
                var payload=JSON.stringify({page:location.href,items:items});
                if(items.length&&window.__mtvMenuPayload!==payload){window.__mtvMenuPayload=payload;window.MtvMenu.postMessage('native-menu:'+payload);}
            }
            if(!window.__mtvSubmitNativeSearch)window.__mtvSubmitNativeSearch=function(value){
                var f=document.querySelector('.ewave-header__search form, #mtv-search-overlay form');
                if(!f)return false;
                var u;try{u=new URL(f.getAttribute('action')||location.href,location.href);}catch(e){return false;}
                var field=f.querySelector('input[name="wd"]'),q=String(value||'').trim();
                if(!field||!q||u.origin!==location.origin||u.pathname.indexOf('/vod/search')<0||f.__mtvSubmitting)return false;
                field.value=q;if(f.checkValidity&&!f.checkValidity())return false;
                f.__mtvSubmitting=true;
                try{
                    try{
                        if(String(f.method||'get').toLowerCase()==='post'){
                            var data=new URLSearchParams(new FormData(f)).toString();
                            if(data.length<=8000&&window.MtvMenu)window.MtvMenu.postMessage('native-search-post:'+JSON.stringify({url:u.href,body:data}));
                        }
                    }catch(ignore){}
                    var b=f.querySelector('button[type="submit"],input[type="submit"]');
                    if(f.requestSubmit){if(b)f.requestSubmit(b);else f.requestSubmit();}
                    else if(b)b.click();else HTMLFormElement.prototype.submit.call(f);
                }catch(e){f.__mtvSubmitting=false;return false;}
                setTimeout(function(){f.__mtvSubmitting=false;},1000);return true;
            };
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingSiteUrl=normalizeSiteAddress(savedInstanceState?.getString("mtv_candidate_site"))
        targetUrl=pendingSiteUrl?:storedSiteUrl()

        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        isTvMode = uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

        isTablet = !isTvMode && resources.configuration.smallestScreenWidthDp >= 600
        sideLayout = desiredSide()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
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
        updater.cleanupAfterInstall()
        buildNativeChrome()
        saveWatchHistory(readWatchHistory())
        setupBackNavigation()
        if (isTvMode) { if(nativeShell) nativeMenuFocus() else webView.requestFocus() }
        // Recover the current first-party page if Android must recreate the Activity.
        // Web media itself cannot survive process/Activity destruction.
        val savedPage=if(isTablet&&pendingSiteUrl==null)savedInstanceState?.getString("mtv_current_page") else null
        val resumePage=savedPage?.takeIf{firstPartyUrl(it)!=null&&(isListUrl(it)||isVodPlayUrl(it)||watchUrl(it,"detail")!=null)}?:targetUrl
        browseUrl=savedInstanceState?.getString("mtv_browse_page")?.takeIf{isListUrl(it)}
        browseCategory=savedInstanceState?.getString("mtv_browse_category")?.takeIf{it=="홈"||it in categories}?:"홈"
        activeCategory=savedInstanceState?.getString("mtv_active_category")?.takeIf{it=="홈"||it in categories}?:"홈"
        searchPostUrl=savedInstanceState?.getString("mtv_search_url")?.takeIf{isSearchUrl(it)}
        searchPostData=savedInstanceState?.getByteArray("mtv_search_post")?.takeIf{it.size<=8000}
        updateChrome(resumePage)
        addressCheckPending=isListUrl(resumePage)
        val restoredPost=searchPostData
        if(restoredPost!=null&&isSearchUrl(resumePage)&&samePage(searchPostUrl,resumePage))webView.postUrl(resumePage,restoredPost)
        else webView.loadUrl(resumePage)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        (requestedSiteUrl?:pendingSiteUrl)?.let{outState.putString("mtv_candidate_site",it)}
        if(isTablet&&::webView.isInitialized&&!isDestroyed){
            outState.putString("mtv_current_page",mainPageUrl?:webView.url)
            outState.putString("mtv_browse_page",browseUrl)
            outState.putString("mtv_browse_category",browseCategory)
            outState.putString("mtv_active_category",activeCategory)
            outState.putString("mtv_search_url",searchPostUrl)
            outState.putByteArray("mtv_search_post",searchPostData?.takeIf{it.size<=8000})
        }
        super.onSaveInstanceState(outState)
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun setupWebView() {
        WebView.setWebContentsDebuggingEnabled(false)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT // V13: HTTP 디스크 캐시/서버 유효기간 유지, 강제 캐시/영상 별도 저장 없음
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) safeBrowsingEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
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
                val req = request ?: return null
                // Do not allow a main-frame POST or initial navigation to bypass the URL policy.
                // The platform also blocks cleartext, including redirects and media requests.
                if ((req.isForMainFrame && firstPartyUrl(req.url.toString()) == null) ||
                    req.url.scheme.equals("http", ignoreCase = true)) {
                    return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden",
                        mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
                }
                val url = req.url.toString().lowercase()
                if (adKeywords.any { url.contains(it) }) {
                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val req = request ?: return true
                if (req.isForMainFrame) {
                    if(connectionRecoveryView!=null)return true
                    if (firstPartyUrl(req.url.toString()) != null) return false
                    val cleartext=req.url.scheme.equals("http",ignoreCase=true)
                    if(addressCheckPending && req.isRedirect && !req.hasGesture()){
                        val candidate=normalizeSiteAddress(req.url.toString())
                        showConnectionRecovery("사이트 주소가 변경되었거나 허용되지 않은 이동입니다. HTTPS로만 연결할 수 있습니다.")
                        if(candidate!=null&&candidate!=targetUrl)requestSiteChange(candidate)
                    }else if(addressCheckPending||pendingSiteUrl!=null){
                        showConnectionRecovery(if(cleartext)"보안을 위해 HTTP 연결을 차단했습니다. HTTPS 주소를 확인해 주세요." else "허용되지 않은 사이트 이동입니다.")
                    }else showBlockedNavigation()
                    return true
                }
                // Secure embedded player/navigation is permitted; no external-app, file or
                // HTTP URL may be launched from a subframe. Keep browser-local media URLs.
                return !allowedFrameNavigation(req.url)
            }

            override fun onReceivedSslError(view: WebView?, handler: android.webkit.SslErrorHandler?,
                error: android.net.http.SslError?) {
                handler?.cancel() // Never proceed through an invalid TLS certificate.
                val failed=error?.url
                if(failed!=null&&(failed==mainPageUrl||failed==targetUrl))showConnectionRecovery("HTTPS 인증서를 확인할 수 없습니다. 주소를 확인해 주세요.")
            }

            override fun onReceivedError(view: WebView?,request: WebResourceRequest?,error: android.webkit.WebResourceError?) {
                super.onReceivedError(view,request,error)
                if(request?.isForMainFrame==true&&(request.url.toString()==mainPageUrl||addressCheckPending||pendingSiteUrl!=null)){
                    val candidate=if(addressCheckPending&&request.url.scheme.equals("http",ignoreCase=true))normalizeSiteAddress(request.url.toString()) else null
                    showConnectionRecovery("사이트 연결에 실패했습니다. 네트워크와 주소를 확인해 주세요.")
                    if(candidate!=null&&candidate!=targetUrl)requestSiteChange(candidate)
                }
            }

            override fun onReceivedHttpError(view: WebView?,request: WebResourceRequest?,response: WebResourceResponse?) {
                super.onReceivedHttpError(view,request,response)
                if(request?.isForMainFrame==true&&(request.url.toString()==mainPageUrl||addressCheckPending||pendingSiteUrl!=null))
                    showConnectionRecovery("서버 연결 오류 (HTTP 상태 "+(response?.statusCode?:0)+"). 주소를 확인해 주세요.")
            }

            override fun onSafeBrowsingHit(view: WebView, request: WebResourceRequest,
                threatType: Int, callback: SafeBrowsingResponse) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    callback.backToSafety(false)
                    if(request.isForMainFrame)showConnectionRecovery("안전하지 않은 페이지가 차단되었습니다. 사이트 주소를 확인해 주세요.")
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if(connectionRecoveryView!=null){view?.stopLoading();return}
                // shouldOverrideUrlLoading is not called for every redirect/navigation.
                if (!guardMainFrame(view, url)) return
                val expected=historyReturnTarget
                if(expected!=null){
                    historyReturnHandler.removeCallbacksAndMessages(null)
                    historyReturnTarget=null
                    if(!samePage(expected,url)){
                        logTvPerf("back history route mismatch; explicit list fallback")
                        view?.stopLoading()
                        view?.loadUrl(expected)
                        return
                    }
                }
                if(backNavigationStartedAt>0L&&samePage(backMetricDestination,url))
                    logTvPerf("back page start: "+(android.os.SystemClock.elapsedRealtime()-backNavigationStartedAt)+"ms")
                updateScreenAwake(url)
                if (isTvMode) tvSpeedMenuOpen = false
                pageGeneration++
                clearTvPlaybackWait()
                tvRetryAttempt?.let{
                    if(samePage(it.url,url))it.generation=pageGeneration else clearTvRetry()
                }
                if(listReturnProgressDest!=null&&!samePage(listReturnProgressDest,url))clearListReturnProgress()
                tvPlayerBridgeReady = false
                beginLegacyTvMask()
                mainPageUrl=url
                if(returnListUrl!=null&&samePage(returnListUrl,url)){
                    restoringListGeneration=if(restoreReturnContent)pageGeneration else -1L
                    if(restoreReturnContent)holdMenuFocus=false
                } else if(returnListUrl!=null) {
                    // A redirect during the requested list load may change only the canonical URL.
                    if(isListUrl(url)&&!isHomeUrl(url)&&!isHomeUrl(returnListUrl)){
                        returnListUrl=url;restoringListGeneration=if(restoreReturnContent)pageGeneration else -1L
                    }else{restoringListGeneration=-1L;returnListUrl=null;returnNavigationAt=0L}
                }else restoringListGeneration=-1L
                playbackPageStartedAt = if (isTvMode && isVodPlayUrl(url)) android.os.SystemClock.elapsedRealtime() else 0L
                if(playbackPageStartedAt>0L && documentStartSupported && messageListenerSupported && tvRetryAttempt==null)
                    playbackWaitGeneration=pageGeneration
                backCheckPending = false
                backCheckToken++
                injectedGeneration = -1L
                mainHandler.removeCallbacksAndMessages(null)
                if (isImmersionMode) {
                    showSystemBars()
                    if (!isTvMode && !isTablet) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                isImmersionMode = false
                immersionRequestPending=false
                if(customView!=null)playerChromeClient.onHideCustomView()
                if(nativeShell){
                    if(restoringListGeneration==pageGeneration||isVodPlayUrl(url)||watchUrl(url.orEmpty(),"detail")!=null||Uri.parse(url.orEmpty()).path.orEmpty().contains("/vod/search")){
                        holdMenuFocus=false
                        if(isTvMode)webView.requestFocus()
                    }
                    if(isTablet&&!isTvMode&&!isVodPlayUrl(url)&&desiredSide()!=sideLayout){
                        sideLayout=desiredSide();arrangeChrome()
                    }
                    updateChrome(url)
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (view?.url == url && !isDestroyed && connectionRecoveryView==null) {
                    if (!guardMainFrame(view, url)) return
                    addressCheckPending = false
                    commitSiteAddress(url)
                    if(samePage(listReturnProgressDest,url))clearListReturnProgress()
                    prepareCachedListReturn(url)
                    if (playbackPageStartedAt > 0L) logTvPerf("video page visible: " + (android.os.SystemClock.elapsedRealtime() - playbackPageStartedAt) + "ms")
                    if (backNavigationStartedAt > 0L && !backPageVisible && samePage(backMetricDestination,url)) {
                        logTvPerf("back page visible: " + (android.os.SystemClock.elapsedRealtime() - backNavigationStartedAt) + "ms")
                        backPageVisible=true
                    }
                    commitRoute(url)
                    if(menuStartedAt>0L){logTvPerf("menu page visible: "+(android.os.SystemClock.elapsedRealtime()-menuStartedAt)+"ms");menuStartedAt=0L}
                    updateScreenAwake(url)
                    completeMenuPosterFocus(url)
                    installPageUi(url)
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (view?.url == url) updateScreenAwake(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view?.url != url || isDestroyed || connectionRecoveryView!=null) return
                if (!guardMainFrame(view, url)) return
                addressCheckPending=false
                if(samePage(listReturnProgressDest,url))clearListReturnProgress()
                prepareCachedListReturn(url)
                commitRoute(url)
                updateScreenAwake(url)
                completeMenuPosterFocus(url)
                installPageUi(url)
                if (backNavigationStartedAt>0L&&samePage(backMetricDestination,url)){
                    logTvPerf("back page finished: "+(android.os.SystemClock.elapsedRealtime()-backNavigationStartedAt)+"ms")
                    backNavigationStartedAt=0L;backMetricDestination=null
                    sampleTvMemory("list-finished")
                }
                if(nativeShell){pendingMenuUrl=null;updateChrome(url)}
                if(restoringListGeneration==pageGeneration&&!isTvMode)webView.evaluateJavascript("window.__mtvRestoreListScroll && window.__mtvRestoreListScroll();",null)
                if(isTvMode){
                    if(nativeShell)webView.evaluateJavascript(nativeMenuScript(),null)
                    webView.evaluateJavascript("if((window.__mtvFirstPosterPending || document.documentElement.classList.contains('mtv-tv-grid-pending')) && window.__mtvRefreshTv)window.__mtvRefreshTv(); window.__mtvTunePosters && window.__mtvTunePosters();",null)
                }else refreshPageUi()
                if (legacyTvWebView) revealLegacyTvAfterLayout(url)
                // 로딩 도중 뒤늦게 추가되는 메뉴/회차만 한 번 확인합니다.
                val generation = pageGeneration
                mainHandler.removeCallbacksAndMessages(null)
                // TV는 DOM의 실제 변경으로만 재갱신합니다. 휴대폰의 기존 동작은 유지합니다.
                if (!isTvMode) mainHandler.postDelayed({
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
                if (isDestroyed || connectionRecoveryView!=null || customView != null || view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                if(legacyTvWebView){
                    // Native fullscreen must not inherit the old sidebar/content offsets.
                    customViewContainer.layoutParams=FrameLayout.LayoutParams(-1,-1)
                    customViewContainer.translationX=0f;customViewContainer.translationY=0f
                    view.translationX=0f;view.translationY=0f
                    if (isVodPlayUrl(webView.url)) {
                        webView.scrollTo(0,0)
                        webView.evaluateJavascript("if(window.__mtvResetLegacyFullscreenOrigin)window.__mtvResetLegacyFullscreenOrigin(); document.documentElement.classList.add('mtv-legacy-fullscreen-origin');",null)
                    } else webView.evaluateJavascript("document.documentElement.classList.add('mtv-legacy-fullscreen-origin');",null)
                    customViewContainer.addView(view,FrameLayout.LayoutParams(-1,-1,android.view.Gravity.CENTER))
                    customViewContainer.requestLayout();view.requestLayout()
                }else customViewContainer.addView(view,FrameLayout.LayoutParams(-1,-1))
                customViewContainer.bringToFront()
                playbackWaitBanner?.bringToFront()
                customViewContainer.visibility = View.VISIBLE
                webView.visibility = View.GONE
                updateChrome(webView.url)
                if(legacyTvWebView){
                    // Ensure native controls are completely out of the fullscreen layout.
                    if(nativeShell&&::chrome.isInitialized)chrome.visibility=View.GONE
                    rootLayout.requestLayout()
                }
                if (isTvMode) {
                    customViewContainer.isFocusableInTouchMode = true
                    if (!view.requestFocus()) customViewContainer.requestFocus()
                    if (isVodPlayUrl(webView.url)) {
                        webView.evaluateJavascript("window.__mtvSetOuterFullscreen && window.__mtvSetOuterFullscreen(true);", null)
                    }
                }
                hideSystemBars()
                if (!isTvMode && !isTablet) {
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
                if (isTvMode) tvSpeedMenuOpen = false
                fullscreenExitAt=android.os.SystemClock.elapsedRealtime()
                holdMenuFocus=false
                if(legacyTvWebView&&nativeShell&&::chrome.isInitialized)chrome.visibility=View.VISIBLE
                webView.visibility = View.VISIBLE
                showSystemBars()
                isImmersionMode = false
                updateChrome(webView.url)
                webView.evaluateJavascript("document.documentElement.classList.remove('mtv-phone-immersive','mtv-legacy-fullscreen-origin'); document.querySelectorAll('.mtv-immersive-player').forEach(function(e){e.classList.remove('mtv-immersive-player');}); window.__mtvSetOuterFullscreen && window.__mtvSetOuterFullscreen(false);", null)
                if (isTvMode) {
                    webView.requestFocus()
                    restoreTvFocus(preferFullscreen = true)
                }
                if (!isTvMode && !isTablet) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                syncTabletPlaybackLayout()
                webView.evaluateJavascript("window.__mtvTunePosters && window.__mtvTunePosters();",null)
            }
        }
        webView.webChromeClient = playerChromeClient
    }

    private fun isVodPlayUrl(url: String?): Boolean {
        val uri = firstPartyUrl(url) ?: return false
        return uri.path.orEmpty().contains("/vod/play/")
    }

    // 영상 재생 페이지에서만 화면을 켜 두고, 목록/백그라운드에서는 기존 절전 정책을 유지합니다.
    // 네이티브 전체화면도 같은 Activity의 Window를 사용하므로 별도 WakeLock이 필요하지 않습니다.
    private fun updateScreenAwake(url: String?) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (!isDestroyed && !appStopped && connectionRecoveryView==null && isVodPlayUrl(url)) {
            window.addFlags(flag)
        } else {
            window.clearFlags(flag)
        }
    }

    // Old TV WebViews may expose unstyled site chrome before fallback JS has run.
    // Keep the cover bounded and release only after the actual TV layout is ready.
    private fun beginLegacyTvMask() {
        if (!legacyTvWebView || appStopped || isDestroyed) return
        legacyTvHandler.removeCallbacksAndMessages(null)
        val generation = pageGeneration
        legacyTvMaskGeneration = generation
        legacyTvProbePending=false
        webView.alpha = 0f
        legacyTvHandler.postDelayed({ finishLegacyTvMask(generation) }, 7000L)
    }

    private fun finishLegacyTvMask(generation: Long) {
        if (legacyTvMaskGeneration != generation || generation < 0L) return
        legacyTvMaskGeneration = -1L
        legacyTvProbePending=false
        legacyTvHandler.removeCallbacksAndMessages(null)
        if (::webView.isInitialized && !isDestroyed) webView.alpha = 1f
    }

    private fun revealLegacyTvAfterLayout(url: String?) {
        val generation = legacyTvMaskGeneration
        if (generation < 0L || generation != pageGeneration || url != webView.url || legacyTvProbePending) return
        legacyTvProbePending=true
        // Queue after existing UI scripts; reveal only once cleanup and layout run.
        webView.evaluateJavascript(
            "!!document.getElementById('mtv-clean-style') && !!document.getElementById('mtv-early-style') && window.__mtvTvUiReady===true"
        ) { ready ->
            if (ready == "true" && generation == pageGeneration && generation == legacyTvMaskGeneration &&
                url == webView.url && !isDestroyed && !appStopped) {
                // Wait one short rendering opportunity; the independent timeout still wins.
                legacyTvHandler.postDelayed({ finishLegacyTvMask(generation) }, 80L)
            }else if(generation==pageGeneration && generation==legacyTvMaskGeneration && !isDestroyed && !appStopped){
                legacyTvHandler.postDelayed({
                    if(generation==legacyTvMaskGeneration){legacyTvProbePending=false;revealLegacyTvAfterLayout(url)}
                }, 500L)
            }
        }
    }

    // TV-only delayed connection UI. A verified player bridge is required: without it,
    // an old external iframe may already be playing and cannot report its state.
    private fun clearTvPlaybackWait() {
        playbackWaitGeneration=-1L
        playbackWaitScheduled=false
        playbackWaitHandler.removeCallbacksAndMessages(null)
        playbackWaitBanner?.let{(it.parent as? ViewGroup)?.removeView(it)}
        playbackWaitBanner=null
        val dialog=playbackWaitDialog
        playbackWaitDialog=null
        dialog?.dismiss()
    }

    private fun validTvPlaybackWait(generation:Long):Boolean =
        isTvMode && !isDestroyed && !appStopped && playbackWaitGeneration==generation &&
            pageGeneration==generation && isVodPlayUrl(webView.url) && samePage(mainPageUrl,webView.url)

    private fun noteTvPlaybackStage(stage:String,retryEpoch:Long) {
        tvRetryAttempt?.let{attempt->
            // Same URL is insufficient: late signals from the abandoned document must not
            // cancel the independent retry timer. Only the new document's epoch can do so.
            if(attempt.generation==pageGeneration && retryEpoch==attempt.id &&
                samePage(attempt.url,webView.url)){
                tvPlayerBridgeReady=true
                if(stage=="playing"){
                    logTvPerf("retry player playing")
                    clearTvRetry()
                }
            }
            return
        }
        if(stage=="playing"){tvPlayerBridgeReady=true;clearTvPlaybackWait();return}
        tvPlayerBridgeReady=true
        val generation=playbackWaitGeneration
        if(generation<0L||!validTvPlaybackWait(generation)||playbackWaitScheduled)return
        playbackWaitScheduled=true
        val elapsed=(android.os.SystemClock.elapsedRealtime()-playbackPageStartedAt).coerceAtLeast(0L)
        playbackWaitHandler.postDelayed({
            if(validTvPlaybackWait(generation)){
                val banner=android.widget.TextView(this).apply{
                    text="영상 연결 중…";textSize=17f;setTextColor(Color.WHITE)
                    setBackgroundColor(0xe6222222.toInt());setPadding(dp(18),dp(10),dp(18),dp(10))
                    isFocusable=false;isClickable=false
                }
                playbackWaitBanner=banner
                rootLayout.addView(banner,FrameLayout.LayoutParams(-2,-2,android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply{bottomMargin=dp(28)})
                banner.bringToFront()
            }
        },(10000L-elapsed).coerceAtLeast(0L))
        playbackWaitHandler.postDelayed({
            if(validTvPlaybackWait(generation))showTvPlaybackWait(generation)
        },(20000L-elapsed).coerceAtLeast(0L))
    }

    private fun showTvPlaybackWait(generation:Long) {
        if(!validTvPlaybackWait(generation))return
        playbackWaitBanner?.let{(it.parent as? ViewGroup)?.removeView(it)}
        playbackWaitBanner=null
        val url=webView.url ?: return
        // Do not cover another native action dialog or interrupt remote speed selection.
        if(settingsDialog?.isShowing==true||watchHistoryDialog?.isShowing==true||
            tvSearchDialog?.isShowing==true||tvSpeedMenuOpen){clearTvPlaybackWait();return}
        val dialog=AlertDialog.Builder(this).setTitle("영상 연결 지연")
            .setMessage("영상 연결이 20초 이상 지연되고 있습니다.")
            .setPositiveButton("다시 시도"){_,_->
                if(validTvPlaybackWait(generation)&&samePage(url,webView.url)){
                    beginTvRetry(url)
                }
            }.setNegativeButton("계속 기다리기"){_,_->clearTvPlaybackWait()}
            .create()
        dialog.setOnCancelListener {
            if(validTvPlaybackWait(generation)){
                clearTvPlaybackWait()
                if(customView!=null)playerChromeClient.onHideCustomView()
                else if(isImmersionMode)toggleImmersionMode()
                fullscreenExitAt=0L // Explicit cancellation, not a second hardware Back.
                navigateBack()
            }
        }
        dialog.setOnDismissListener{if(playbackWaitDialog===dialog)playbackWaitDialog=null}
        playbackWaitDialog=dialog
        dialog.show()
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.requestFocus()
    }

    private fun showNativeWaitBanner(message:String):android.widget.TextView {
        val banner=android.widget.TextView(this).apply{
            text=message;textSize=17f;setTextColor(Color.WHITE)
            setBackgroundColor(0xe6222222.toInt());setPadding(dp(18),dp(10),dp(18),dp(10))
            isFocusable=false;isClickable=false
        }
        rootLayout.addView(banner,FrameLayout.LayoutParams(-2,-2,android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply{bottomMargin=dp(28)})
        banner.bringToFront()
        return banner
    }

    private fun clearTvRetry() {
        tvRetryAttempt=null
        tvRetryHandler.removeCallbacksAndMessages(null)
        tvRetryBanner?.let{(it.parent as? ViewGroup)?.removeView(it)}
        tvRetryBanner=null
        val dialog=tvRetryDialog
        tvRetryDialog=null
        dialog?.dismiss()
    }

    private fun validTvRetry(attempt:TvRetryAttempt):Boolean =
        isTvMode && !isDestroyed && !appStopped && tvRetryAttempt===attempt &&
            isVodPlayUrl(attempt.url) && samePage(attempt.url,mainPageUrl)

    private fun beginTvRetry(url:String) {
        if(!isTvMode||isDestroyed||appStopped||!isVodPlayUrl(url)||!samePage(url,mainPageUrl))return
        clearTvPlaybackWait()
        clearTvRetry()
        if(customView!=null)playerChromeClient.onHideCustomView()
        else if(isImmersionMode)toggleImmersionMode()
        val attempt=TvRetryAttempt(++tvRetrySequence,url)
        tvRetryAttempt=attempt
        tvPlayerBridgeReady=false
        tvRetryBanner=showNativeWaitBanner("영상 다시 연결 중…")
        // Timer is independent of main-frame load, iframe creation and player messages.
        tvRetryHandler.postDelayed({
            if(validTvRetry(attempt))showTvRetryTimeout(attempt)
        },20000L)
        logTvPerf("retry explicit episode load")
        webView.evaluateJavascript("window.__mtvLeavePlayer && window.__mtvLeavePlayer();",null)
        webView.stopLoading()
        webView.loadUrl(url)
    }

    private fun cancelTvRetryAndReturn(attempt:TvRetryAttempt) {
        if(!validTvRetry(attempt))return
        if(customView!=null)playerChromeClient.onHideCustomView()
        else if(isImmersionMode)toggleImmersionMode()
        fullscreenExitAt=0L
        lastBackNavigationAt=0L
        navigateBack()
    }

    private fun showTvRetryTimeout(attempt:TvRetryAttempt) {
        if(!validTvRetry(attempt))return
        tvRetryBanner?.let{(it.parent as? ViewGroup)?.removeView(it)}
        tvRetryBanner=null
        // Do not stack dialogs over settings/search/history or the speed selector.
        if(settingsDialog?.isShowing==true||watchHistoryDialog?.isShowing==true||
            tvSearchDialog?.isShowing==true||tvSpeedMenuOpen){
            tvRetryBanner=showNativeWaitBanner("연결 지연 · 뒤로가기로 목록 복귀")
            return
        }
        val dialog=AlertDialog.Builder(this).setTitle("영상 연결 지연")
            .setMessage("다시 연결한 뒤에도 20초 이상 지연되고 있습니다.")
            .setPositiveButton("다시 시도"){_,_->if(validTvRetry(attempt))beginTvRetry(attempt.url)}
            .setNegativeButton("목록으로 돌아가기"){_,_->cancelTvRetryAndReturn(attempt)}
            .setNeutralButton("계속 기다리기"){_,_->clearTvRetry()}
            .create()
        dialog.setOnCancelListener{cancelTvRetryAndReturn(attempt)}
        dialog.setOnDismissListener{if(tvRetryDialog===dialog)tvRetryDialog=null}
        tvRetryDialog=dialog
        dialog.show()
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.requestFocus()
    }

    private fun clearListReturnProgress() {
        listReturnHandler.removeCallbacksAndMessages(null)
        listReturnProgressDest=null
        listReturnBanner?.let{(it.parent as? ViewGroup)?.removeView(it)}
        listReturnBanner=null
    }

    private fun startListReturnProgress(dest:String) {
        clearListReturnProgress()
        listReturnProgressDest=dest
        listReturnHandler.postDelayed({
            if(!isDestroyed&&!appStopped&&samePage(listReturnProgressDest,dest))
                listReturnBanner=showNativeWaitBanner("목록으로 돌아가는 중…")
        },800L)
        // Non-modal: never block the native menu or introduce another automatic load.
        listReturnHandler.postDelayed({clearListReturnProgress()},12000L)
    }

    private fun installPageUi(url: String?) {
        if (connectionRecoveryView!=null || injectedGeneration == pageGeneration) return
        if (firstPartyUrl(url) == null) return
        injectedGeneration = pageGeneration
        // Old WebViews without document-start still receive the common style and history hooks.
        webView.evaluateJavascript(commonEarlyStyleScript(), null)
        webView.evaluateJavascript(watchHistoryScript(), null)
        webView.evaluateJavascript(listScrollScript(),null)
        injectCleanupCssAndDom()
        if (isVodPlayUrl(url)) ensurePhoneAutoplayPermission()
        tvRetryAttempt?.let{
            if(it.generation==pageGeneration&&samePage(it.url,url)){
                webView.evaluateJavascript("window.__mtvRetryEpoch="+it.id+"; window.__mtvReportRetryPlaying && window.__mtvReportRetryPlaying();",null)
            }
        }
        if(nativeShell)webView.evaluateJavascript(nativeMenuScript(),null)
        webView.evaluateJavascript("window.__mtvNativeMenuHoldingFocus="+holdMenuFocus+"; window.__mtvReturningToList="+(restoringListGeneration==pageGeneration)+";",null)
        if(isTablet)webView.evaluateJavascript("window.__mtvTabletSide="+sideLayout+";",null)
        if (sideLayout) webView.evaluateJavascript(tvUiScript(), null)
        if (legacyTvWebView) revealLegacyTvAfterLayout(url)
        if(restoringListGeneration==pageGeneration&&!isTvMode)webView.evaluateJavascript("window.__mtvRestoreListScroll && window.__mtvRestoreListScroll();",null)
    }

    private fun refreshPageUi() {
        if(connectionRecoveryView!=null||firstPartyUrl(webView.url)==null)return
        if(nativeShell)webView.evaluateJavascript(nativeMenuScript(),null)
        webView.evaluateJavascript("""
            (function() {
                if (window.__mtvRefreshPhoneMenu) window.__mtvRefreshPhoneMenu();
                if (window.__mtvRefreshTv) window.__mtvRefreshTv();
                else if (window.__mtvTunePosters) window.__mtvTunePosters();
            })();
        """.trimIndent(), null)
    }

    private fun restoreTvFocus(preferFullscreen: Boolean = false) {
        if (isTvMode && !isDestroyed && !(nativeShell&&holdMenuFocus)) {
            val script = if (preferFullscreen && isVodPlayUrl(webView.url))
                "window.__mtvNativeMenuHoldingFocus=false; if(window.__mtvFocusPlaybackFullscreen){window.__mtvFocusPlaybackFullscreen();}else if(window.__mtvRestoreTvFocus){window.__mtvRestoreTvFocus();}"
            else "window.__mtvNativeMenuHoldingFocus=false; window.__mtvRestoreTvFocus && window.__mtvRestoreTvFocus();"
            webView.evaluateJavascript(script, null)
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
            fullscreenExitAt=android.os.SystemClock.elapsedRealtime()
            holdMenuFocus=false
            updateChrome(webView.url)
            if (isTvMode) tvSpeedMenuOpen = false
            webView.evaluateJavascript("""
                (function() {
                    document.documentElement.classList.remove('mtv-phone-immersive','mtv-legacy-fullscreen-origin');
                    document.querySelectorAll('.mtv-immersive-player').forEach(function(el) {
                        el.classList.remove('mtv-immersive-player');
                    });
                    if (window.__mtvSetOuterFullscreen) window.__mtvSetOuterFullscreen(false);
                })();
            """.trimIndent(), null)
            showSystemBars()
            if (!isTvMode && !isTablet) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            syncTabletPlaybackLayout()
            webView.evaluateJavascript("window.__mtvTunePosters && window.__mtvTunePosters();",null)
            if(isTvMode)webView.requestFocus()
            restoreTvFocus(preferFullscreen = true)
            return
        }
        if (!isVodPlayUrl(webView.url) || customView != null || immersionRequestPending) return
        immersionRequestPending=true
        if (legacyTvWebView) webView.scrollTo(0,0)
        val generation = pageGeneration
        webView.evaluateJavascript("""
            (function() {
                var target = window.__mtvFindPlayer && window.__mtvFindPlayer();
                if (!target) return false;
                var box = target.closest('.ewave-player__video') || target;
                if($legacyTvWebView && window.__mtvResetLegacyFullscreenOrigin)window.__mtvResetLegacyFullscreenOrigin(target);
                box.classList.add('mtv-immersive-player');
                document.documentElement.classList.add('mtv-phone-immersive');
                if($legacyTvWebView){
                    document.documentElement.classList.add('mtv-legacy-fullscreen-origin');
                    if(window.__mtvResetLegacyFullscreenOrigin){
                        window.__mtvResetLegacyFullscreenOrigin(target);
                        // Old WebViews may apply scroll anchoring on the next layout/frame.
                        requestAnimationFrame(function(){
                            if(!document.documentElement.classList.contains('mtv-phone-immersive'))return;
                            window.__mtvResetLegacyFullscreenOrigin(target);
                            requestAnimationFrame(function(){
                                if(document.documentElement.classList.contains('mtv-phone-immersive'))
                                    window.__mtvResetLegacyFullscreenOrigin(target);
                            });
                        });
                    }
                }
                if (window.__mtvSetOuterFullscreen) window.__mtvSetOuterFullscreen(true);
                return true;
            })();
        """.trimIndent()) { result ->
            if(generation==pageGeneration)immersionRequestPending=false
            if (result == "true" && generation == pageGeneration && customView == null && !isImmersionMode && !isDestroyed) {
                isImmersionMode = true
                updateChrome(webView.url)
                hideSystemBars()
                if (!isTvMode && !isTablet) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    // AndroidX WebKit의 출처 제한 기능으로 실제 플레이어 프레임에서만 실행합니다.
    // 일반 evaluateJavascript는 최상위 문서에만 실행되므로 외부 플레이어에는 닿지 않습니다.
    private fun setupPlayback() {
        documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        messageListenerSupported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        // Isolate old TV WebViews by actual features and OS, not device brand.
        legacyTvWebView = isTvMode && (Build.VERSION.SDK_INT < 28 || !documentStartSupported || !messageListenerSupported)
        nativeShell = messageListenerSupported
        if(!nativeShell)sideLayout=isTvMode

        if (messageListenerSupported) {
            WebViewCompat.addWebMessageListener(
                webView, "MtvMenu", setOf(siteOrigin)
            ) { _, message, sourceOrigin, isMainFrame, _ ->
                if (isDestroyed || connectionRecoveryView!=null || (isTvMode && appStopped) || !isMainFrame || sourceOrigin.scheme != "https" ||
                    sourceOrigin.host != siteHost || (sourceOrigin.port!=-1 && sourceOrigin.port!=443)) return@addWebMessageListener
                if(firstPartyUrl(webView.url)==null)return@addWebMessageListener
                val rawMessage = message.data.orEmpty()
                if(rawMessage.startsWith("native-search-post:")){
                    val data=try{JSONObject(rawMessage.removePrefix("native-search-post:").take(12000))}catch(_:Exception){null}
                    val u=data?.optString("url").orEmpty()
                    val encoded=data?.optString("body").orEmpty()
                    if(isSearchUrl(u)&&encoded.length in 1..8000){
                        searchPostUrl=u;searchPostData=encoded.toByteArray(Charsets.UTF_8)
                    }
                    return@addWebMessageListener
                }
                if(rawMessage.startsWith("native-menu:")){
                    publishMenu(rawMessage.removePrefix("native-menu:"));return@addWebMessageListener
                }
                if(rawMessage=="native-menu-focus"){
                    nativeMenuFocus();return@addWebMessageListener
                }
                if (rawMessage == "watch-history-open") {
                    if (customView == null && !isImmersionMode) showWatchHistory()
                    return@addWebMessageListener
                }
                if (rawMessage.startsWith("watch-history-record:")) {
                    recordWatchHistory(rawMessage.removePrefix("watch-history-record:"))
                    return@addWebMessageListener
                }
                if (isTvMode && message.data == "tv-search") {
                    if (customView == null && !isImmersionMode) showTvSearchDialog()
                    return@addWebMessageListener
                }
                if (isTvMode && message.data == "tv-exit") {
                    if (customView == null && !isImmersionMode) {
                        showExitDialog()
                    }
                    return@addWebMessageListener
                }
                val metric = message.data.orEmpty()
                if (isTvMode && metric.matches(Regex("tv-(focus|layout)-ms:[0-9]{1,6}"))) {
                    logTvPerf(metric)
                    return@addWebMessageListener
                }
                if (!isVodPlayUrl(webView.url)) return@addWebMessageListener
                if (isTvMode && metric.matches(Regex("tv-player-(ready|play-request|playing|loadedmetadata|loadeddata|canplay|waiting|stalled|leave):[0-9]{1,6}"))) {
                    if (playbackPageStartedAt > 0L) logTvPerf(metric + ", page elapsed=" + (android.os.SystemClock.elapsedRealtime() - playbackPageStartedAt) + "ms")
                    return@addWebMessageListener
                }
                if(isTvMode&&rawMessage.startsWith("tv-playback-state:")){
                    val state=try{JSONObject(rawMessage.removePrefix("tv-playback-state:").take(8192))}catch(_:Exception){null}
                    val stage=state?.optString("stage").orEmpty()
                    val from=state?.optString("url").orEmpty()
                    if(stage in listOf("ready","play-request","playing","loadedmetadata","loadeddata","canplay","waiting","stalled")&&
                        samePage(from,mainPageUrl)&&samePage(from,webView.url))noteTvPlaybackStage(stage,state?.optLong("retryEpoch",-1L) ?: -1L)
                    return@addWebMessageListener
                }
                when (message.data) {
                    "tv-fullscreen" -> if (isTvMode && customView == null && !isImmersionMode) triggerFullscreenFromButton()
                    "tv-speed-open" -> if (isTvMode && tvFullscreenActive()) tvSpeedMenuOpen = true
                    "tv-speed-closed" -> if (isTvMode) tvSpeedMenuOpen = false
                    "tablet-fullscreen" -> if(isTablet&&customView==null&&!isImmersionMode)toggleImmersionMode()
                    "touch-fullscreen" -> if(!isTvMode&&customView==null&&!isImmersionMode)toggleImmersionMode()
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
            WebViewCompat.addDocumentStartJavaScript(
                webView, commonEarlyStyleScript(), setOf(siteOrigin)
            )
            WebViewCompat.addDocumentStartJavaScript(
                webView, watchHistoryScript(), setOf(siteOrigin)
            )
            WebViewCompat.addDocumentStartJavaScript(webView,listScrollScript(),setOf(siteOrigin))
            // 반드시 최초 loadUrl() 전에 등록합니다.
            WebViewCompat.addDocumentStartJavaScript(
                webView, phonePermissionScript(), setOf(siteOrigin)
            )
            WebViewCompat.addDocumentStartJavaScript(
                webView, phonePlayerScript(), setOf("https://xiaoca.top")
            )
        }
    }

    // TV 키보드의 검색 액션을 직접 처리하되 제출은 사이트의 원래 form을 사용합니다.
    private fun showTvSearchDialog() {
        if ((!isTvMode && !nativeShell) || isDestroyed || appStopped || tvSearchDialog?.isShowing == true) return
        val generation = pageGeneration
        val input = EditText(this).apply {
            hint = "검색어를 입력하세요"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText("")
            setSelection(0)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val content = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("검색")
            .setView(content)
            .setNegativeButton("취소", null)
            .setPositiveButton("검색", null)
            .create()
        tvSearchDialog = dialog
        var submitted = false
        fun submit() {
            if (submitted || isDestroyed || appStopped || generation != pageGeneration) return
            val query = input.text.toString().trim()
            if (query.isBlank()) {
                input.error = "검색어를 입력하세요"
                return
            }
            submitted = true
            searchPostUrl=null;searchPostData=null
            dialog.dismiss()
            webView.evaluateJavascript(
                "(window.__mtvSubmitNativeSearch || window.__mtvSubmitTvSearch || function(){return false;})(" + JSONObject.quote(query) + ");"
            ) { result ->
                if(result!="true"&&!isDestroyed)android.widget.Toast.makeText(this,"검색 준비가 되지 않았습니다. 다시 시도하세요.",android.widget.Toast.LENGTH_SHORT).show()
            }
            holdMenuFocus=false
            if(isTvMode)webView.requestFocus()
        }
        input.setOnEditorActionListener { _, action, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER || event?.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            val searchAction = action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE ||
                action == EditorInfo.IME_ACTION_GO
            if (searchAction) {
                submit()
                true
            } else if (enter) {
                // 조합 중인 한글 입력은 IME가 먼저 확정할 수 있도록 합니다.
                if (BaseInputConnection.getComposingSpanStart(input.text) >= 0) false
                else {
                    if (event != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) submit()
                    true
                }
            } else false
        }
        dialog.setOnDismissListener {
            if (tvSearchDialog === dialog) tvSearchDialog = null
            if (!submitted && !isDestroyed && !appStopped) { if(nativeShell&&isTvMode)menuButtons["검색"]?.requestFocus() else restoreTvFocus() }
        }
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener { submit() }
            input.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.show()
        input.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        input.post {
            if (dialog.isShowing && !isDestroyed) {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    // V1.0.22: device-only history; retain latest episode per verified work URL.
    private data class WatchEntry(val title: String, val episode: String, val detail: String,
                                  val play: String, val watchedAt: Long)

    private fun watchUrl(raw: String, kind: String): String? {
        if (raw.length !in 1..2048) return null
        val u = firstPartyUrl(raw) ?: return null
        val path = u.path.orEmpty()
        if (!path.startsWith("/index.php/vod/" + kind + "/") &&
            !path.startsWith("/vod/" + kind + "/")) return null
        return u.buildUpon().fragment(null).build().toString()
    }

    private fun watchHistoryPrefsName():String = if(targetUrl==defaultSiteUrl) "mtv_watch_history" else "mtv_watch_history_"+siteHost

    private fun readWatchHistory(): MutableList<WatchEntry> {
        val entries = mutableListOf<WatchEntry>()
        try {
            val data = JSONArray(getSharedPreferences(watchHistoryPrefsName(), MODE_PRIVATE)
                .getString("entries", "[]") ?: "[]")
            for (i in 0 until minOf(data.length(), 10)) {
                val obj = data.optJSONObject(i) ?: continue
                val play = watchUrl(obj.optString("play"), "play") ?: continue
                val detail = watchUrl(obj.optString("detail"), "detail").orEmpty()
                entries.add(WatchEntry(obj.optString("title").take(150).ifBlank { "작품명 미확인" },
                    obj.optString("episode").take(60), detail, play, obj.optLong("watchedAt")))
            }
        } catch (_: Exception) { }
        return entries
    }

    private fun saveWatchHistory(entries: List<WatchEntry>) {
        val data = JSONArray()
        entries.take(10).forEach { item ->
            data.put(JSONObject().put("title", item.title).put("episode", item.episode)
                .put("detail", item.detail).put("play", item.play).put("watchedAt", item.watchedAt))
        }
        getSharedPreferences(watchHistoryPrefsName(), MODE_PRIVATE).edit()
            .putString("entries", data.toString()).apply()
    }

    private fun recordWatchHistory(payload: String) {
        if (isDestroyed || appStopped || recordedWatchGeneration == pageGeneration || payload.length > 7000) return
        val current = watchUrl(webView.url.orEmpty(), "play") ?: return
        val obj = try { JSONObject(payload) } catch (_: Exception) { return }
        val play = watchUrl(obj.optString("play"), "play") ?: return
        if (current != play) return
        val detail = watchUrl(obj.optString("detail"), "detail").orEmpty()
        val title = obj.optString("title").trim().take(150).ifBlank { "작품명 미확인" }
        val episode = obj.optString("episode").trim().take(60)
        val entries = readWatchHistory()
        // Some site links have randomized IDs. Only merge exact verified detail URLs or
        // identical meaningful work titles when both detail links were verified.
        entries.removeAll { it.play == play ||
            (detail.isNotEmpty() && it.detail == detail) ||
            (detail.isNotEmpty() && it.detail.isNotEmpty() && title != "작품명 미확인" &&
                it.title == title) }
        entries.add(0, WatchEntry(title, episode, detail, play, System.currentTimeMillis()))
        saveWatchHistory(entries)
        recordedWatchGeneration = pageGeneration
    }

    private fun showWatchHistory(deleteMode: Boolean = false) {
        if (isDestroyed || appStopped || watchHistoryDialog?.isShowing == true) return
        val entries=readWatchHistory()
        val body=android.widget.LinearLayout(this).apply {
            orientation=android.widget.LinearLayout.VERTICAL;setBackgroundColor(Color.rgb(16,16,16))
            setPadding(dp(14),dp(12),dp(14),dp(12))
        }
        val header=android.widget.LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL}
        val heading=android.widget.TextView(this).apply { text="시청기록 ("+entries.size+"/10)";textSize=19f;setTextColor(Color.WHITE) }
        header.addView(heading,android.widget.LinearLayout.LayoutParams(0,-2,1f))
        body.addView(header)
        val dialog=AlertDialog.Builder(this).setView(body).create()
        watchHistoryDialog=dialog
        fun confirmDelete(item:WatchEntry?){
            dialog.dismiss()
            val d=AlertDialog.Builder(this).setTitle(if(item==null)"전체 삭제" else "시청기록 삭제")
                .setMessage(if(item==null)"이 기기의 모든 시청기록을 삭제하시겠습니까?" else item.title+" 기록을 삭제하시겠습니까?")
                .setNegativeButton("취소"){_,_->showWatchHistory()}
                .setPositiveButton("삭제"){_,_->
                    val current=readWatchHistory()
                    if(item==null)current.clear() else current.removeAll{it.play==item.play}
                    saveWatchHistory(current);showWatchHistory()
                }.create()
            d.setOnCancelListener{showWatchHistory()}
            d.setOnShowListener{d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()}
            d.show()
        }
        val clear=actionLabel("전체 삭제"){confirmDelete(null)}
        clear.isEnabled=entries.isNotEmpty();header.addView(clear,android.widget.LinearLayout.LayoutParams(-2,-2))
        val list=android.widget.LinearLayout(this).apply{orientation=android.widget.LinearLayout.VERTICAL;setPadding(0,dp(6),0,dp(6))}
        val scroll=android.widget.ScrollView(this).apply{isFillViewport=false;isFocusable=false;addView(list)}
        val maxHeight=(resources.displayMetrics.heightPixels*0.55f).toInt()
        body.addView(scroll,android.widget.LinearLayout.LayoutParams(-1,if(entries.size>4)maxHeight else -2))
        val close=actionLabel("닫기"){dialog.dismiss()}
        val format=java.text.SimpleDateFormat("MM/dd HH:mm",java.util.Locale.getDefault())
        val rows=mutableListOf<android.widget.TextView>()
        val deletes=mutableListOf<android.widget.TextView>()
        if(entries.isEmpty())list.addView(android.widget.TextView(this).apply{text="시청기록이 없습니다.";textSize=16f;setTextColor(Color.LTGRAY);setPadding(dp(8),dp(18),dp(8),dp(18))})
        entries.forEach{item->
            val row=android.widget.LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(0,dp(3),0,dp(3))}
            val main=actionLabel(item.title+(if(item.episode.isNotBlank())" · "+item.episode else "")+"\n"+format.format(java.util.Date(item.watchedAt))){
                dialog.dismiss()
                holdMenuFocus=false
                if(isTvMode)webView.requestFocus()
                if(item.detail.isNotEmpty())webView.loadUrl(item.detail)
                else {
                    val d=AlertDialog.Builder(this).setTitle("회차 목록 미확인")
                        .setMessage("이 작품의 상세 페이지 주소를 확인하지 못했습니다. 마지막 재생 화면을 여시겠습니까?")
                        .setNegativeButton("취소"){_,_->showWatchHistory()}
                        .setPositiveButton("재생 화면 열기"){_,_->webView.loadUrl(item.play)}.create()
                    d.setOnCancelListener{showWatchHistory()};d.show()
                }
            }.apply{gravity=android.view.Gravity.CENTER_VERTICAL;minHeight=dp(63);maxLines=3;textSize=15f}
            val del=actionLabel("삭제"){confirmDelete(item)}
            rows.add(main);deletes.add(del)
            row.addView(main,android.widget.LinearLayout.LayoutParams(0,-2,1f))
            row.addView(del,android.widget.LinearLayout.LayoutParams(-2,-2).apply{leftMargin=dp(7)})
            list.addView(row,android.widget.LinearLayout.LayoutParams(-1,-2))
        }
        body.addView(close,android.widget.LinearLayout.LayoutParams(-1,-2))
        rows.forEachIndexed{i,r->
            val d=deletes[i]
            r.nextFocusRightId=d.id;d.nextFocusLeftId=r.id
            r.nextFocusUpId=rows.getOrNull(i-1)?.id?:clear.id
            r.nextFocusDownId=rows.getOrNull(i+1)?.id?:close.id
            d.nextFocusUpId=deletes.getOrNull(i-1)?.id?:clear.id
            d.nextFocusDownId=deletes.getOrNull(i+1)?.id?:close.id
        }
        clear.nextFocusDownId=rows.firstOrNull()?.id?:close.id
        close.nextFocusUpId=rows.lastOrNull()?.id?:clear.id
        dialog.setOnShowListener { if(isTvMode)(rows.firstOrNull()?:close).requestFocus() }
        dialog.setOnDismissListener{
            if(watchHistoryDialog===dialog)watchHistoryDialog=null
            if(isTvMode&&!isDestroyed&&!appStopped){
                if(nativeShell&&holdMenuFocus)menuButtons["시청기록"]?.requestFocus()
                else restoreTvFocus()
            }
        }
        dialog.show()
    }

    private fun watchHistoryScript(): String = """
        (function(){
            if(window!==window.top||location.origin!=='$siteOrigin'||window.__mtvWatchHistory)return;
            window.__mtvWatchHistory=true;
            var detailPage=location.pathname.indexOf('/vod/detail/')!==-1;
            var playPage=location.pathname.indexOf('/vod/play/')!==-1;
            var intentKey='mtv-watch-intent-v22', context=null, sent=false, scheduled=0;
            function link(raw,kind){
                try{
                    if(!raw)return '';
                    var u=new URL(raw,location.href);
                    if(u.origin!==location.origin||u.protocol!=='https:'||u.username||u.password||
                        !new RegExp('^/(?:index[.]php/)?vod/'+kind+'/').test(u.pathname))return '';
                    u.hash='';return u.href;
                }catch(e){return '';}
            }
            function clean(t,max){return String(t||'').replace(/\s+/g,' ').trim().slice(0,max||150);}
            function text(el){return clean(el&&(el.textContent||el.title));}
            function pageTitle(){
                var h=document.querySelector('.ewave-content__detail .title,.ewave-content__detail h1,.ewave-content__detail h2,.ewave-player__detail h1,.ewave-player__detail .title,.ewave-player__detail h3');
                return text(h)||clean(document.title);
            }
            function episodeText(t){
                var m=clean(t).match(/(?:제\s*)?\d+(?:\.\d+)?\s*(?:화|회|부|편)/);
                return m?m[0]:'';
            }
            function workTitle(t){return clean(t).replace(/\s*[:：>\-]?\s*(?:제\s*)?\d+(?:\.\d+)?\s*(?:화|회|부|편)\s*$/, '').trim();}
            function breadcrumb(){
                var links=Array.from(document.querySelectorAll('.breadcrumb a[href],.ewave-breadcrumb a[href],.ewave-player__detail a[href*="/vod/detail/"]'));
                return links.filter(function(a){return !!link(a.href,'detail');}).pop()||null;
            }
            function readIntent(){
                try{
                    var row=JSON.parse(sessionStorage.getItem(intentKey)||'null');
                    if(row&&row.play===link(location.href,'play')&&Date.now()-Number(row.at)<600000&&Date.now()>=Number(row.at))return row;
                }catch(e){}
                return null;
            }
            if(playPage)context=readIntent();
            function currentContext(){
                var crumb=breadcrumb();
                var heading=pageTitle();
                var c=context||{};
                return {detail:link(c.detail,'detail')||link(crumb&&crumb.href,'detail'),
                    title:workTitle(c.title||text(crumb)||heading),
                    episode:clean(c.episode,60)||episodeText(heading)};
            }
            document.addEventListener('click',function(e){
                if(!e.target||!e.target.closest||e.defaultPrevented||
                    (typeof e.button==='number'&&e.button!==0)||e.ctrlKey||e.altKey||e.metaKey||e.shiftKey)return;
                var a=e.target.closest('a[href]'),dest=a&&link(a.href,'play');
                if(!dest)return;
                var data=null;
                if(detailPage){
                    data={detail:link(location.href,'detail'),title:workTitle(pageTitle()),episode:episodeText(text(a))};
                }else if(playPage&&a.closest('.ewave-content__playlist,.ewave-playlist,.playlist,.vod-play-list,.mtv-tv-episodes,.more-btn')){
                    data=currentContext();data.episode=episodeText(text(a));
                }else{
                    var row=a.closest('ul.ewave-vodlist__media > li,.ewave-vodlist__box');
                    var d=row&&row.querySelector('a[href*="/vod/detail/"]');
                    if(d)data={detail:link(d.href,'detail'),title:workTitle(text(row.querySelector('h3,h4,.title'))||text(d)),episode:episodeText(text(a))};
                }
                if(data){
                    data.play=dest;data.at=Date.now();
                    try{sessionStorage.setItem(intentKey,JSON.stringify(data));}catch(err){}
                }
            },true);
            window.__mtvRecordPlaying=function(){
                if(!playPage||sent||scheduled||!window.MtvMenu)return;
                function send(){
                    scheduled=0;if(sent||!window.MtvMenu)return;
                    var data=currentContext();data.play=link(location.href,'play');
                    if(!data.play)return;
                    sent=true;
                    try{window.MtvMenu.postMessage('watch-history-record:'+JSON.stringify(data));}catch(e){sent=false;}
                }
                if(document.readyState==='loading')scheduled=setTimeout(send,300);
                else send();
            };
            document.addEventListener('playing',function(e){
                if(e.target&&e.target.tagName==='VIDEO')window.__mtvRecordPlaying();
            },true);
            window.addEventListener('pagehide',function(){if(scheduled)clearTimeout(scheduled);scheduled=0;});
        })();
    """.trimIndent()

    private fun tvFullscreenActive(): Boolean =
        isTvMode && (customView != null || isImmersionMode) && isVodPlayUrl(webView.url)

    private fun sendTvPlaybackKey(key: String) {
        if (!isDestroyed && !appStopped && tvFullscreenActive()) {
            webView.evaluateJavascript(
                "window.__mtvTvPlayerKey && window.__mtvTvPlayerKey(" + JSONObject.quote(key) + ");",
                null
            )
        }
    }

    private fun commonEarlyStyleScript(): String = """
        (function(){
            if (window !== window.top || location.origin !== '$siteOrigin') return;
            var tv=$isTvMode, native=$nativeShell, tablet=$isTablet, legacy=$legacyTvWebView;
            function install(){
                var root=document.documentElement;
                if (!root) return false;
                if (document.getElementById('mtv-early-style')) return true;
                var s=document.createElement('style');
                s.id='mtv-early-style';
                root.classList.add('mtv-poster-boot');
                if(native)root.classList.add('mtv-native-chrome');
                if(tablet)root.classList.add('mtv-tablet');
                if(tv)root.classList.add('mtv-tv-grid-pending','mtv-tv-five-cols');
                s.textContent=`
                    html .ewave-header__logo{display:none!important}
                    html .ewave-vodlist__thumb{background-color:#181818!important}
                    html .ewave-vodlist__thumb[data-original]{
                        opacity:1!important;transition:none!important;animation:none!important;
                    }
                    html.mtv-poster-boot .ewave-vodlist__thumb[data-original]:not(img):not(.mtv-poster-ready),
                    html .ewave-vodlist__thumb:not(img).mtv-poster-waiting{background-image:none!important}
                    html .ewave-vodlist__thumb:not(img).mtv-poster-ready{background-image:var(--mtv-poster-image)!important}
                `;
                if(native)s.textContent+=`
                    html.mtv-native-chrome header#header-top,
                    html.mtv-native-chrome header.ewave-header__top,
                    html.mtv-native-chrome .ewave-header,
                    html.mtv-native-chrome #mtv-phone-home-tools,
                    html.mtv-native-chrome .mtv-phone-menu-shell,
                    html.mtv-native-chrome.mtv-tv-layout .mtv-tv-sidebar {display:none!important}
                    html.mtv-tablet:not(.mtv-tv-layout) .mtv-tv-actions,
                    html.mtv-tablet:not(.mtv-tv-layout) .mtv-tv-episodes{display:none!important}
                    html.mtv-native-chrome:not(.mtv-tv-layout):not(.mtv-phone-immersive) body{padding-top:8px!important;margin-top:0!important}
                    html.mtv-native-chrome.mtv-tv-layout:not(.mtv-phone-immersive) body{padding-left:var(--mtv-gap,12px)!important}
                    @media(min-width:540px){
                        html.mtv-tablet.mtv-native-chrome:not(.mtv-tv-layout) ul.ewave-vodlist > li:has(.ewave-vodlist__box),
                        html.mtv-tablet.mtv-native-chrome:not(.mtv-tv-layout) .tab-content.ewave-pannel_bd > li:has(.ewave-vodlist__box) {width:25%!important;clear:none!important}
                    }
                    @media(min-width:900px){
                        html.mtv-tablet.mtv-native-chrome:not(.mtv-tv-layout) ul.ewave-vodlist > li:has(.ewave-vodlist__box),
                        html.mtv-tablet.mtv-native-chrome:not(.mtv-tv-layout) .tab-content.ewave-pannel_bd > li:has(.ewave-vodlist__box) {width:20%!important;clear:none!important}
                    }
                `;
                if(tv)s.textContent+=`
                    html:not(.mtv-tv-header-fallback) header#header-top,
                    html:not(.mtv-tv-header-fallback) header.ewave-header__top{visibility:hidden!important}
                    html.mtv-tv-grid-pending:not(.mtv-tv-header-fallback) body > .container,
                    html.mtv-tv-grid-pending:not(.mtv-tv-header-fallback) .ewave-vodlist,
                    html.mtv-tv-grid-pending:not(.mtv-tv-header-fallback) .tab-content.ewave-pannel_bd {
                        opacity:0!important;pointer-events:none!important
                    }
                `;
                if(tv)s.textContent+=`
                    @supports selector(:has(*)){
                        html.mtv-tv-five-cols ul.ewave-vodlist:not(.ewave-vodlist__text):not(.ewave-vodlist__media):has(>li .ewave-vodlist__thumb),
                        html.mtv-tv-five-cols .tab-content.ewave-pannel_bd:has(>li .ewave-vodlist__thumb){
                            display:grid!important;grid-template-columns:repeat(5,minmax(0,1fr))!important;
                            grid-auto-flow:row!important;align-items:start!important;gap:clamp(12px,1.6vw,24px)!important;
                            box-sizing:border-box!important;margin:0!important;width:100%!important;
                            padding:6px clamp(10px,1.3vw,24px)!important;
                        }
                        html.mtv-tv-five-cols ul.ewave-vodlist:not(.ewave-vodlist__text):not(.ewave-vodlist__media):has(>li .ewave-vodlist__thumb)>li,
                        html.mtv-tv-five-cols .tab-content.ewave-pannel_bd:has(>li .ewave-vodlist__thumb)>li{
                            float:none!important;clear:none!important;width:auto!important;min-width:0!important;max-width:none!important;
                            margin:0!important;padding:0!important;grid-column:auto!important;
                        }
                        html.mtv-tv-five-cols ul.ewave-vodlist:not(.ewave-vodlist__text):not(.ewave-vodlist__media):has(>li .ewave-vodlist__thumb)::before,
                        html.mtv-tv-five-cols ul.ewave-vodlist:not(.ewave-vodlist__text):not(.ewave-vodlist__media):has(>li .ewave-vodlist__thumb)::after,
                        html.mtv-tv-five-cols .tab-content.ewave-pannel_bd:has(>li .ewave-vodlist__thumb)::before,
                        html.mtv-tv-five-cols .tab-content.ewave-pannel_bd:has(>li .ewave-vodlist__thumb)::after{content:none!important;display:none!important}
                    }
                `;
                if(legacy)s.textContent+=`
                    html iframe#buffer[src*="/ad/"], html iframe[src*="/ad/index.html"]{display:none!important}
                    html.mtv-legacy-fullscreen-origin,html.mtv-legacy-fullscreen-origin body{
                        margin:0!important;padding:0!important;width:100%!important;max-width:none!important;overflow:hidden!important;
                        scroll-behavior:auto!important;overflow-anchor:none!important
                    }
                    html.mtv-legacy-fullscreen-origin .mtv-tv-sidebar,
                    html.mtv-legacy-fullscreen-origin .mtv-tv-actions{display:none!important}
                `;
                (document.head||root).appendChild(s);
                // Poster loading fallback and TV grid fallback are separate: a late
                // image does not delay the grid, and a missing DOM cannot hide forever.
                setTimeout(function(){root.classList.remove('mtv-poster-boot');},4000);
                if(tv)setTimeout(function(){
                    root.classList.remove('mtv-tv-grid-pending');
                    if(!window.__mtvTvUiReady&&window.__mtvRefreshTv)window.__mtvRefreshTv();
                    if(!root.classList.contains('mtv-tv-layout'))root.classList.add('mtv-tv-header-fallback');
                },7000);
                return true;
            }
            if(!install()){
                var ob=new MutationObserver(function(){if(install())ob.disconnect();});
                ob.observe(document,{childList:true,subtree:true});
            }
        })();
    """.trimIndent()

    private fun ensurePhoneAutoplayPermission() {
        // document-start 미지원 기기 및 늦게 생성된 iframe에 대한 보조 처리입니다.
        // 외부 플레이어 자체의 스크립트 실행은 미지원 기기에서 보장할 수 없습니다.
        webView.evaluateJavascript(phonePermissionScript(), null)
    }

    private fun phonePermissionScript(): String = """
        (function() {
            if (window !== window.top || location.origin !== '$siteOrigin' ||
                location.pathname.indexOf('/vod/play/') === -1) return;
            function isPlayer(frame) {
                if (!frame || frame.tagName !== 'IFRAME' || frame.id === 'buffer' || frame.id === 'install') return false;
                try {
                    var u = new URL(frame.getAttribute('src') || '', location.href);
                    return u.origin === 'https://xiaoca.top' && u.pathname === '/one/onet.php';
                } catch (e) { return false; }
            }
            var mtvTvBridge = $isTvMode, mtvTablet = $isTablet, cachedFrame = null;
            function findFrame() {
                if (mtvTvBridge && cachedFrame && cachedFrame.isConnected && isPlayer(cachedFrame) &&
                    shown(cachedFrame)) return cachedFrame;
                var list = Array.from(document.querySelectorAll('iframe')).filter(isPlayer);
                function shown(frame) {
                    var rect = frame.getBoundingClientRect();
                    return rect.width > 0 && rect.height > 0;
                }
                var selected = list.find(function(f) {return f.closest('.ewave-player__video') && shown(f);}) ||
                    list.find(shown) || list[0];
                if (mtvTvBridge) cachedFrame=selected;
                return selected;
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
            // A legacy fixed/fullscreen layer can inherit a scrolled page's origin.
            // Reset only outer-page scroll containers, never the iframe's video or controls.
            if($legacyTvWebView)window.__mtvResetLegacyFullscreenOrigin=function(player){
                var target=player||window.__mtvFindPlayer();
                if(!target||!target.isConnected)return;
                var active=document.activeElement;
                if(active&&active.closest('.mtv-tv-actions'))active.blur();
                var el=target.parentElement;
                while(el&&el!==document.body&&el!==document.documentElement){
                    if(el.scrollTop)el.scrollTop=0;
                    if(el.scrollLeft)el.scrollLeft=0;
                    el=el.parentElement;
                }
                window.scrollTo(0,0);
                if(document.scrollingElement){document.scrollingElement.scrollTop=0;document.scrollingElement.scrollLeft=0;}
                if(document.documentElement){document.documentElement.scrollTop=0;document.documentElement.scrollLeft=0;}
                if(document.body){document.body.scrollTop=0;document.body.scrollLeft=0;}
                // Synchronous layout read before requesting native/CSS fullscreen.
                target.getBoundingClientRect();
            };
            var outer = false, hadNative = false, fallbackRequested = false;
            function post(type, value) {
                var frame = findFrame();
                if (frame && frame.contentWindow) {
                    frame.contentWindow.postMessage({mtv: type, value: value}, 'https://xiaoca.top');
                }
            }
            if (mtvTvBridge) window.__mtvTvPlayerKey = function(key) {
                if (outer && ['center','play','pause','left','right','left-repeat','right-repeat','up','down','seek-commit','back'].indexOf(key)!==-1)
                    post('tv-key',key);
            };
            window.__mtvSetOuterFullscreen = function(value) {
                outer = !!value;
                if (!outer) {hadNative = false;fallbackRequested = false;}
                post('outer-fullscreen', outer);
            };
            function notifyNative(value) {
                if (window.MtvMenu) window.MtvMenu.postMessage(value);
            }
            var retryPlaying=false;
            function notifyPlaybackState(stage){
                if(mtvTvBridge){
                    if(stage==='playing')retryPlaying=true;
                    notifyNative('tv-playback-state:'+JSON.stringify({stage:stage,url:location.href,retryEpoch:window.__mtvRetryEpoch||-1}));
                }
            }
            if(mtvTvBridge)window.__mtvReportRetryPlaying=function(){
                if(retryPlaying)notifyPlaybackState('playing');
            };
            function requestFallback() {
                if (!outer || hadNative || fallbackRequested) return;
                fallbackRequested = true;
                if (window.MtvMenu) notifyNative('fullscreen-fallback');
                else window.__mtvSetOuterFullscreen(false);
            }
            window.__mtvOpenFullscreen = function() {
                var player = window.__mtvFindPlayer();
                if (!player || outer) return;
                if (mtvTablet && window.MtvMenu) {notifyNative('tablet-fullscreen');return;}
                if($legacyTvWebView&&window.__mtvResetLegacyFullscreenOrigin)window.__mtvResetLegacyFullscreenOrigin(player);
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
                if (event.data.mtv === 'media-playing'){
                    if(window.__mtvRecordPlaying)window.__mtvRecordPlaying();
                    notifyPlaybackState('playing');
                }
                if (!mtvTvBridge && event.data.mtv === 'inline-scroll' && !outer &&
                    !document.fullscreenElement && !document.webkitFullscreenElement) {
                    var delta=event.data.value;
                    if(typeof delta==='number'&&Number.isFinite(delta))window.scrollBy(0,Math.max(-160,Math.min(160,delta)));
                }
                if (!mtvTvBridge && event.data.mtv === 'touch-fullscreen' && !outer && !document.fullscreenElement && !document.webkitFullscreenElement && window.MtvMenu)
                    notifyNative('touch-fullscreen');
                if (event.data.mtv === 'player-ready') {
                    window.__mtvPlayerBridgeReady=true;
                    post('outer-fullscreen', outer);
                    if(mtvTvBridge){
                        notifyNative('tv-player-ready:0');notifyPlaybackState('ready');
                        if($legacyTvWebView&&window.__mtvRefreshTv)window.__mtvRefreshTv();
                    }
                }
                if(mtvTvBridge&&event.data.mtv==='tv-perf'&&event.data.value&&
                    ['play-request','playing','loadedmetadata','loadeddata','canplay','waiting','stalled','leave'].indexOf(event.data.value.stage)!==-1){
                    var elapsed=Number(event.data.value.elapsed);
                    if(Number.isFinite(elapsed)&&elapsed>=0&&elapsed<=999999){
                        notifyNative('tv-player-'+event.data.value.stage+':'+Math.floor(elapsed));
                        if(event.data.value.stage!=='leave')notifyPlaybackState(event.data.value.stage);
                    }
                }
                if (mtvTvBridge && outer && event.data.mtv === 'tv-speed-menu') {
                    notifyNative(event.data.value === true ? 'tv-speed-open' : 'tv-speed-closed');
                }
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
            var leaving=false;
            window.__mtvLeavePlayer=function(){
                if(leaving)return;
                leaving=true;
                document.querySelectorAll('video,audio').forEach(function(v){if(!v.paused)v.pause();});
                post('leave-playback',true);
            };
            var observer = new MutationObserver(function(records) {
                records.forEach(function(record) {
                    if (record.type === 'attributes') {
                        if (record.target.tagName === 'IFRAME') grant(record.target);
                        return;
                    }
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
                window.__mtvLeavePlayer();
                observer.disconnect();cachedFrame=null;
            });
            window.addEventListener('pageshow',function(e){
                if(e.persisted){leaving=false;observer.observe(document,{childList:true,subtree:true,attributes:true,attributeFilter:['src']});}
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
                    Array.from(location.ancestorOrigins).indexOf('$siteOrigin') !== -1) ||
                    (document.referrer && new URL(document.referrer).origin === '$siteOrigin');
            } catch (e) {}
            if (!permittedParent) return;
            // 부모에서 시작한 전체화면만 플레이어 축소 버튼과 동기화합니다.
            // 플레이어 자체 전체화면은 사이트 원래 클릭 동작을 유지합니다.
            var mtvOuter = false;
            var mtvTv = $isTvMode, mtvTablet = $isTablet, mtvNative = $nativeShell;
            var autoplayWindowMs = $legacyTvWebView ? 40000 : 25000;
            var tvOsd = null, osdMode = '', hideTimer = null, seekTimer = null, seekTarget = null;
            var speedIndex = 1, speeds = [0.75,1,1.25,1.5,1.75,2], tvVideo = null;
            function clock(seconds) {
                if (!Number.isFinite(seconds)) return '--:--';
                var n=Math.max(0,Math.floor(seconds)), h=Math.floor(n/3600), m=Math.floor(n/60)%60, sec=n%60;
                function pad(x){return ('0'+x).slice(-2);}
                return (h ? h+':' : '')+pad(m)+':'+pad(sec);
            }
            function buildTvOsd() {
                if (tvOsd && tvOsd.isConnected) return tvOsd;
                if (!document.body) return null;
                var box=document.createElement('div');
                box.id='mtv-tv-playback-osd';
                box.setAttribute('aria-hidden','true');
                box.style.cssText='position:fixed;z-index:2147483646;left:5%;right:5%;bottom:5%;box-sizing:border-box;padding:16px 20px;background:rgba(10,10,10,.92);color:white;border-radius:10px;font:600 18px/1.5 sans-serif;pointer-events:none;display:none;box-shadow:0 3px 14px #000;';
                box.innerHTML='<div id="mtv-osd-state" style="font-size:20px;margin-bottom:6px"></div><div style="display:flex;justify-content:space-between"><span id="mtv-osd-current"></span><span id="mtv-osd-total"></span></div><div style="height:7px;background:#555;border-radius:4px;margin:5px 0 12px;overflow:hidden"><div id="mtv-osd-bar" style="height:100%;width:0;background:#e7b962"></div></div><div id="mtv-osd-speed" style="display:none;gap:8px;flex-wrap:wrap;margin-bottom:8px"></div><div id="mtv-osd-help" style="font-size:15px;color:#eee;display:flex;flex-wrap:wrap;align-items:center"></div>';
                var parent=document.fullscreenElement || document.webkitFullscreenElement;
                if (!parent || parent.tagName==='VIDEO' || parent.tagName==='IFRAME') parent=document.body;
                parent.appendChild(box);
                tvOsd=box;
                return box;
            }
            function updateOsdHelp(mode) {
                var help=tvOsd.querySelector('#mtv-osd-help');
                if(help.getAttribute('data-mode')===mode)return;
                help.setAttribute('data-mode',mode);
                help.textContent='';
                var groups=mode==='speed'?
                    [['◀ ▶','속도 선택',''],['OK','적용',''],['뒤로','취소','']]:
                    [['◀ ▶','10초 이동','길게: 빠른 탐색'],['OK','재생 / 일시정지',''],['▼','배속 선택','']];
                groups.forEach(function(group,i){
                    var item=document.createElement('div');
                    item.style.cssText='display:flex;align-items:center;min-height:28px;margin:4px 22px 4px 0;padding-right:20px;white-space:nowrap;'+(i<groups.length-1?'border-right:1px solid #777;':'');
                    var key=document.createElement('span');
                    key.style.cssText='display:inline-block;color:#e7b962;border:1px solid #9c814c;border-radius:4px;padding:1px 7px;margin-right:8px;font-weight:700;';
                    key.textContent=group[0];item.appendChild(key);
                    var label=document.createElement('span');label.textContent=group[1];item.appendChild(label);
                    if(group[2]){
                        var sub=document.createElement('span');sub.style.cssText='font-size:12px;color:#bbb;margin-left:8px;';
                        sub.textContent=group[2];item.appendChild(sub);
                    }
                    help.appendChild(item);
                });
            }
            function updateTvOsd() {
                if (!mtvTv || !mtvOuter || !osdMode || !tvOsd) return;
                var v=selectVideo();
                var time=seekTarget!==null?seekTarget:(v?v.currentTime:NaN), duration=v?v.duration:NaN;
                var state=tvOsd.querySelector('#mtv-osd-state');
                state.textContent=osdMode==='speed'?'재생 속도 선택':(!v?'영상 준비 중':(v.paused?'일시정지':'재생 중')+'  ·  '+v.playbackRate+'x');
                tvOsd.querySelector('#mtv-osd-current').textContent=clock(time);
                tvOsd.querySelector('#mtv-osd-total').textContent=clock(duration);
                tvOsd.querySelector('#mtv-osd-bar').style.width=(Number.isFinite(time)&&Number.isFinite(duration)&&duration>0?Math.max(0,Math.min(100,100*time/duration)):0)+'%';
                var speedBox=tvOsd.querySelector('#mtv-osd-speed');
                speedBox.style.display=osdMode==='speed'?'flex':'none';
                if (osdMode==='speed') {
                    if (!speedBox.children.length) speeds.forEach(function(rate) {
                        var item=document.createElement('span');item.textContent=rate+'x';
                        item.style.cssText='padding:6px 12px;border-radius:5px;border:2px solid transparent;white-space:nowrap';
                        speedBox.appendChild(item);
                    });
                    Array.from(speedBox.children).forEach(function(el,i){
                        el.style.background=i===speedIndex?'#e7b962':'#333';
                        el.style.color=i===speedIndex?'#111':'#fff';
                        el.style.borderColor=i===speedIndex?'#fff2cb':'transparent';
                    });
                }
                updateOsdHelp(osdMode==='speed'?'speed':'info');
            }
            function changeOsd(mode) {
                if (!mtvTv) return;
                var wasSpeed=osdMode==='speed';
                osdMode=mode;
                if (hideTimer!==null) {clearTimeout(hideTimer);hideTimer=null;}
                var box=mode?buildTvOsd():tvOsd;
                if (box) box.style.display=mode?'block':'none';
                if (wasSpeed!==(mode==='speed')) {
                    window.parent.postMessage({mtv:'tv-speed-menu',value:mode==='speed'},'$siteOrigin');
                }
                if (!mode) return;
                updateTvOsd();
                if (mode!=='speed') hideTimer=setTimeout(function(){changeOsd('');},3800);
            }
            function clearTvSeek() {
                if (seekTimer!==null) {clearTimeout(seekTimer);seekTimer=null;}
                seekTarget=null;
            }
            function seekableTarget(v,wanted) {
                if (!v || !Number.isFinite(wanted) || !v.seekable || !v.seekable.length) return null;
                // 허용된 탐색 범위만 사용하며 VOD/라이브의 범위 차이를 존중합니다.
                var best=null, distance=Infinity;
                for (var i=0;i<v.seekable.length;i++) {
                    var start=v.seekable.start(i),end=v.seekable.end(i);
                    var t=Math.max(start,Math.min(end,wanted)),d=Math.abs(t-wanted);
                    if (d<distance) {best=t;distance=d;}
                }
                return best;
            }
            function commitTvSeek() {
                var wanted=seekTarget;clearTvSeek();
                if (wanted===null || !mtvOuter) return;
                var v=selectVideo(),target=seekableTarget(v,wanted);
                if (target!==null) {try {v.currentTime=target;}catch(e){}}
                if (osdMode==='info') changeOsd('info');
            }
            function seekBy(delta) {
                var v=selectVideo();
                if (!v || !Number.isFinite(v.currentTime)) {changeOsd('info');return;}
                var target=seekableTarget(v,(seekTarget===null?v.currentTime:seekTarget)+delta);
                if (target===null) {
                    changeOsd('info');
                    if(tvOsd){var help=tvOsd.querySelector('#mtv-osd-help');help.removeAttribute('data-mode');
                        help.textContent='현재 영상의 탐색 범위를 확인할 수 없습니다.';}
                    return;
                }
                seekTarget=target;
                if (seekTimer!==null) clearTimeout(seekTimer);
                // 길게 누를 때 여러 HLS 탐색 요청이 겹치지 않게 마지막 위치만 적용합니다.
                seekTimer=setTimeout(commitTvSeek,520);
                changeOsd('info');
            }
            function showSpeed(v) {
                commitTvSeek();
                var rate=v?v.playbackRate:1;
                speedIndex=0;
                for(var i=1;i<speeds.length;i++) if(Math.abs(speeds[i]-rate)<Math.abs(speeds[speedIndex]-rate))speedIndex=i;
                changeOsd('speed');
            }
            function safePlay(v) {
                if (!v) return;
                try {var result=v.play();if(result&&result.catch)result.catch(function(){});}catch(e){}
            }
            function tvCommand(key) {
                if (!mtvTv || !mtvOuter) return;
                var v=selectVideo();
                if (key==='back') {if(osdMode==='speed')changeOsd('info');else changeOsd('');return;}
                if (osdMode==='speed') {
                    if (key==='left'||key==='left-repeat'||key==='right'||key==='right-repeat') {
                        speedIndex=Math.max(0,Math.min(speeds.length-1,speedIndex+(key.indexOf('left')===0?-1:1)));
                        updateTvOsd();
                    } else if (key==='center') {
                        if(v) {try{v.playbackRate=speeds[speedIndex];}catch(e){}}
                        changeOsd('info');
                    } else if (key==='down'||key==='up') changeOsd('info');
                    else if(key==='play'||key==='pause') {if(key==='play')safePlay(v);else if(v)v.pause();changeOsd('info');}
                    return;
                }
                switch(key) {
                    case 'center':
                        commitTvSeek();
                        // 사용자의 명시적 조작 이후는 자동재생 재시도가 일시정지를 되돌리지 않게 합니다.
                        stop();
                        if(v){if(v.paused||v.ended)safePlay(v);else v.pause();}
                        changeOsd('info');break;
                    case 'play':stop();safePlay(v);changeOsd('info');break;
                    case 'pause':stop();if(v)v.pause();changeOsd('info');break;
                    case 'left':seekBy(-10);break;
                    case 'right':seekBy(10);break;
                    case 'left-repeat':seekBy(-30);break;
                    case 'right-repeat':seekBy(30);break;
                    case 'seek-commit':commitTvSeek();break;
                    case 'up':changeOsd('info');break;
                    case 'down':showSpeed(v);break;
                }
            }
            if (mtvTv) {
                // Android가 키를 직접 전달하지 못하는 경우에만 iframe 내부 키 처리가 보조합니다.
                document.addEventListener('keydown',function(e){
                    if (!mtvOuter || e.altKey || e.ctrlKey || e.metaKey) return;
                    var map={Enter:'center',' ':'center',ArrowLeft:'left',ArrowRight:'right',ArrowUp:'up',ArrowDown:'down'};
                    var k=map[e.key];if(!k)return;
                    e.preventDefault();e.stopImmediatePropagation();
                    if(!e.repeat)tvCommand(k);
                    else if(k==='left'||k==='right')tvCommand(k+'-repeat');
                },true);
                document.addEventListener('keyup',function(e){
                    if(mtvOuter&&(e.key==='ArrowLeft'||e.key==='ArrowRight')){e.preventDefault();e.stopImmediatePropagation();commitTvSeek();}
                },true);
                ['play','pause','playing','timeupdate','durationchange','ratechange','seeked'].forEach(function(name){
                    document.addEventListener(name,function(e){
                        if(e.target&&e.target.tagName==='VIDEO'&&osdMode&&mtvOuter)updateTvOsd();
                    },true);
                });
                // Leaving is handled once by the shared pagehide/leave routine below.
            }
            var mtvFsSelector = '.art-control-fullscreen, [aria-label="Exit fullscreen"], [title="Exit fullscreen"]';
            window.addEventListener('message', function(event) {
                if (event.source !== window.parent || event.origin !== '$siteOrigin' ||
                    !event.data || typeof event.data !== 'object') return;
                if (event.data.mtv === 'outer-fullscreen') {
                    var changed = mtvOuter !== (event.data.value === true);
                    mtvOuter = event.data.value === true;
                    if(mtvTablet&&document.documentElement)document.documentElement.classList.toggle('mtv-tablet-outer',mtvOuter);
                    if (mtvTv) {
                        if (document.documentElement) document.documentElement.classList.toggle('mtv-tv-outer',mtvOuter);
                        if (changed && mtvOuter) changeOsd('info');
                        if (!mtvOuter) {clearTvSeek();changeOsd('');}
                    }
                }
                if (event.data.mtv === 'leave-playback') {leavePlayback();return;}
                if (mtvTv && event.data.mtv === 'tv-key') {tvCommand(event.data.value);return;}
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
                if (!e.target || !e.target.closest || !e.target.closest(mtvFsSelector)) return;
                if(!mtvOuter&&(mtvTv||!mtvNative||document.fullscreenElement||document.webkitFullscreenElement))return;
                if (e.type === 'keydown' && e.key !== 'Enter' && e.key !== ' ') return;
                e.preventDefault();
                e.stopImmediatePropagation();
                if(!mtvOuter){
                    window.parent.postMessage({mtv:'touch-fullscreen'},'$siteOrigin');
                    return;
                }
                mtvOuter = false;
                if(mtvTablet&&document.documentElement)document.documentElement.classList.remove('mtv-tablet-outer');
                if (mtvTv) {clearTvSeek();changeOsd('');if(document.documentElement)document.documentElement.classList.remove('mtv-tv-outer');}
                window.parent.postMessage({mtv:'exit-outer-fullscreen'}, '$siteOrigin');
            }
            document.addEventListener('click', exitOuter, true);
            document.addEventListener('keydown', exitOuter, true);
            // Phone/tablet surface policy, both inline and fullscreen. Native system Back
            // is not intercepted; the player does not receive surface swipe-to-seek events.
            if(!mtvTv){
                var gesture=null, pointerId=null, suppressTapUntil=0, suppressTarget=null;
                var shownPlayer=null, controlsTimer=null, activeControl=null;
                var controls='.art-bottom,.art-controls,.art-control,[class*=art-control-]:not(.art-video-player),.art-progress,.art-settings,.art-setting,.art-contextmenus,.art-volume,.art-lock,button,a,input,select,[role="slider"],[role="button"]';
                function inlineMode(){
                    return !mtvOuter&&!document.fullscreenElement&&!document.webkitFullscreenElement;
                }
                function playerOf(t){return t&&t.closest?t.closest('.art-video-player'):null;}
                function barVisible(player){
                    if(!player||!player.classList||!player.querySelector)return false;
                    if(player.classList.contains('mtv-controls-hidden'))return false;
                    if(player.classList.contains('mtv-controls-visible'))return true;
                    var bar=player.querySelector('.art-bottom');
                    if(!bar)return false;
                    try{
                        var css=getComputedStyle(bar);
                        return css.display!=='none'&&css.visibility!=='hidden'&&Number(css.opacity)>0.55;
                    }catch(e){return player.classList.contains('art-control-show')||player.classList.contains('art-hover');}
                }
                function clearControls(){
                    if(controlsTimer!==null){clearTimeout(controlsTimer);controlsTimer=null;}
                    if(shownPlayer&&shownPlayer.classList){
                        shownPlayer.classList.remove('mtv-controls-visible');
                        shownPlayer.classList.remove('mtv-controls-hidden');
                    }
                    shownPlayer=null;activeControl=null;
                }
                function armControls(player,v,reveal){
                    if(!player||!player.classList||!v||!player.querySelector('.art-bottom'))return false;
                    if(shownPlayer!==player){clearControls();shownPlayer=player;}
                    if(reveal){
                        player.classList.remove('mtv-controls-hidden');
                        player.classList.add('mtv-controls-visible');
                    }
                    if(controlsTimer!==null)clearTimeout(controlsTimer);
                    controlsTimer=null;
                    if(v.paused)return true;
                    function hideWhenIdle(){
                        controlsTimer=null;
                        if(shownPlayer!==player||v.paused)return;
                        if(activeControl===player||v.seeking||
                            player.classList.contains('art-setting-show')||player.classList.contains('art-settings-show')||
                            player.classList.contains('art-selector-show')){
                            controlsTimer=setTimeout(hideWhenIdle,500);return;
                        }
                        // Real hidden state wins over the site's hover/control-show classes.
                        player.classList.remove('mtv-controls-visible');
                        player.classList.add('mtv-controls-hidden');
                    }
                    controlsTimer=setTimeout(hideWhenIdle,3000);
                    return true;
                }
                function revealControls(player,v){return armControls(player,v,true);}
                function surface(t){
                    var player=playerOf(t);
                    if(!player||!t.closest)return false;
                    if(t.closest(controls)){
                        // Invisible seek/control elements must not receive accidental taps.
                        // Visible controls always retain the original handling.
                        if(!t.closest('.art-bottom')||barVisible(player))return false;
                    }
                    return true;
                }
                function swallow(e){if(e.cancelable)e.preventDefault();e.stopImmediatePropagation();}
                window.addEventListener('pointerdown',function(e){
                    if(e.pointerType==='touch'&&surface(e.target)){
                        pointerId=e.pointerId;e.stopImmediatePropagation();
                    }
                },true);
                ['pointermove','pointerup','pointercancel'].forEach(function(name){
                    window.addEventListener(name,function(e){
                        if(pointerId===null||e.pointerId!==pointerId)return;
                        e.stopImmediatePropagation();
                        if(name!=='pointermove')pointerId=null;
                    },true);
                });
                function coordinate(t,key){return Number.isFinite(t['screen'+key])?t['screen'+key]:t['client'+key];}
                window.addEventListener('touchstart',function(e){
                    if(gesture){gesture.mode='cancel';swallow(e);return;}
                    if(!surface(e.target)){
                        suppressTapUntil=0;suppressTarget=null;
                        var p=playerOf(e.target);
                        if(p&&barVisible(p)){
                            revealControls(p,p.querySelector('video')||selectVideo());
                            activeControl=p;
                        }
                        return;
                    }
                    if(e.touches.length!==1)return;
                    var t=e.touches[0],x=coordinate(t,'X'),y=coordinate(t,'Y'),player=playerOf(e.target);
                    gesture={id:t.identifier,x:x,y:y,lastY:y,mode:'pending',at:Date.now(),
                        inline:inlineMode(),player:player,wasVisible:barVisible(player),target:e.target};
                    // Revealing controls or scrolling must not cancel a pending autoplay request.
                    swallow(e);
                },{capture:true,passive:false});
                window.addEventListener('touchmove',function(e){
                    if(!gesture)return;
                    var g=gesture;
                    swallow(e);
                    if(g.inline!==inlineMode()||e.touches.length!==1){g.mode='cancel';return;}
                    var t=Array.from(e.touches).find(function(t){return t.identifier===g.id;});
                    if(!t)return;
                    var x=coordinate(t,'X'),y=coordinate(t,'Y'),dx=x-g.x,dy=y-g.y;
                    if(g.mode==='pending'&&Math.max(Math.abs(dx),Math.abs(dy))>=12)
                        g.mode=g.inline&&Math.abs(dy)>Math.abs(dx)*1.15?'scroll':'ignore';
                    if(g.mode==='scroll'){
                        var delta=g.lastY-y;
                        if(delta)window.parent.postMessage({mtv:'inline-scroll',value:Math.max(-160,Math.min(160,delta))},'$siteOrigin');
                        g.lastY=y;
                    }
                },{capture:true,passive:false});
                function touchEnd(e){
                    if(!gesture){
                        if(activeControl){
                            var p=activeControl;activeControl=null;
                            revealControls(p,p.querySelector('video')||selectVideo());
                        }
                        return;
                    }
                    var g=gesture;gesture=null;swallow(e);
                    suppressTapUntil=Date.now()+450;suppressTarget=g.target;
                    var t=e.changedTouches&&Array.from(e.changedTouches).find(function(t){return t.identifier===g.id;});
                    if(e.type!=='touchend'||g.inline!==inlineMode()||g.mode!=='pending'||!t||Date.now()-g.at>450||
                        Math.max(Math.abs(coordinate(t,'X')-g.x),Math.abs(coordinate(t,'Y')-g.y))>=12)return;
                    var v=g.player&&g.player.querySelector?g.player.querySelector('video'):null;
                    if(!v)v=selectVideo();
                    if(!v)return;
                    // On a normal surface, first tap only reveals controls; once visible,
                    // another tap toggles the video. Keep the direct controls operational.
                    // If the unknown player has no Artplayer bar, keep simple play/pause fallback.
                    var revealed=revealControls(g.player,v);
                    if(g.wasVisible||!revealed){
                        stop();
                        if(v.paused||v.ended)safePlay(v);else v.pause();
                        if(revealed)revealControls(g.player,v);
                    }
                }
                window.addEventListener('touchend',touchEnd,{capture:true,passive:false});
                window.addEventListener('touchcancel',touchEnd,{capture:true,passive:false});
                window.addEventListener('click',function(e){
                    if(Date.now()<suppressTapUntil&&(surface(e.target)||e.target===suppressTarget))swallow(e);
                },true);
                // Native player control interactions and resume restart the same timer.
                ['play','playing','pause','seeked'].forEach(function(name){
                    document.addEventListener(name,function(e){
                        if(!e.target||e.target.tagName!=='VIDEO')return;
                        var p=playerOf(e.target)||(shownPlayer&&shownPlayer.contains(e.target)?shownPlayer:null);
                        if(!p)return;
                        armControls(p,e.target,name==='pause'||barVisible(p));
                    },true);
                });
                document.addEventListener('click',function(e){
                    var p=playerOf(e.target);
                    if(p&&!surface(e.target)&&barVisible(p))revealControls(p,p.querySelector('video')||selectVideo());
                },true);
                window.addEventListener('pagehide',clearControls);
                function installTouchStyle(){
                    if(!document.documentElement)return false;
                    if(document.getElementById('mtv-touch-style'))return true;
                    var style=document.createElement('style');style.id='mtv-touch-style';
                    // Both the visible and hidden states override the site's transient bar state.
                    // Do not modify the site's control handlers or intercept direct seek touches.
                    style.textContent='.art-video-player.mtv-controls-visible .art-bottom{opacity:1!important;visibility:visible!important}.art-video-player.mtv-controls-visible .art-controls,.art-video-player.mtv-controls-visible .art-progress{transform:translateY(0)!important}.art-video-player.mtv-controls-hidden .art-bottom{opacity:0!important;visibility:hidden!important;pointer-events:none!important}.art-video-player.mtv-controls-hidden .art-bottom *{pointer-events:none!important}';
                    if(mtvTablet)style.textContent+='html.mtv-tablet-outer,html.mtv-tablet-outer body{background:#000!important;overflow:hidden!important}html.mtv-tablet-outer video{object-fit:contain!important}';
                    (document.head||document.documentElement).appendChild(style);return true;
                }
                if(!installTouchStyle())document.addEventListener('DOMContentLoaded',installTouchStyle,{once:true});
            }
            window.parent.postMessage({mtv:'player-ready'}, '$siteOrigin');

            window.__mtvPhonePlayer = true;
            var started = Date.now(), attempts = 0, pending = false, done = false;
            var lastAttempt = 0, timer = null, reportedPlaying=false;
            function tvPerf(stage) {
                if(mtvTv)window.parent.postMessage({mtv:'tv-perf',value:{stage:stage,elapsed:Math.min(999999,Math.max(0,Date.now()-started))}},'$siteOrigin');
            }
            function hasSource(v) {
                return !!(v && (v.currentSrc || v.getAttribute('src') || v.srcObject ||
                    v.querySelector('source[src]')));
            }
            function stop() {
                done = true;
                if (timer !== null) { clearInterval(timer); timer = null; }
            }
            function selectVideo() {
                if (mtvTv && tvVideo && tvVideo.isConnected && hasSource(tvVideo)) return tvVideo;
                var all = Array.from(document.querySelectorAll('video'));
                if (!all.length) return null;
                // 큰 실제 재생 영역을 우선하되, 아직 레이아웃이 없는 단일 video도 인식합니다.
                all.sort(function(a, b) {
                    var ra = a.getBoundingClientRect(), rb = b.getBoundingClientRect();
                    return rb.width * rb.height - ra.width * ra.height;
                });
                if (mtvTv) tvVideo=all[0];
                return all[0];
            }
            function check() {
                if (done || pending || document.hidden) return;
                var v = selectVideo();
                if (Date.now() - started >= autoplayWindowMs) {
                    stop(); return;
                }
                if (!v || !hasSource(v)) return;
                if (!v.paused && !v.ended) {
                    if(mtvTv&&!reportedPlaying&&v.currentTime>0&&v.readyState>=2){
                        reportedPlaying=true;tvPerf('playing');
                        window.parent.postMessage({mtv:'media-playing'},'$siteOrigin');
                    }
                    stop(); return;
                }
                if (v.ended || attempts >= 3) { stop(); return; }
                if (Date.now() - lastAttempt < 1200) return;
                // 소스가 지정된 뒤 요청합니다. preload=none인 플레이어의 경우 play()가 로딩을 시작합니다.
                if (v.readyState === 0 && Date.now() - started < 1000 && !(mtvTv && v.preload==='none')) return;
                lastAttempt = Date.now(); attempts++; pending = true;
                if(attempts===1)tvPerf('play-request');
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
                    if(!reportedPlaying){
                        reportedPlaying=true;tvPerf('playing');
                        window.parent.postMessage({mtv:'media-playing'},'$siteOrigin');
                    }
                    stop();
                }
            }, true);
            ['pointerdown', 'keydown'].forEach(function(name) {
                document.addEventListener(name, function(e) {
                    if (e.isTrusted && !done) { stop(); }
                }, true);
            });
            if(mtvTv){
                var stages=new Set();
                ['loadedmetadata','loadeddata','canplay','waiting','stalled'].forEach(function(name){
                    document.addEventListener(name,function(e){
                        if(e.target&&e.target.tagName==='VIDEO'&&!stages.has(name)){stages.add(name);tvPerf(name);}
                    },true);
                });
            }
            ['loadedmetadata', 'canplay'].forEach(function(name) {
                document.addEventListener(name, check, true);
            });
            var playerLeaving=false;
            function leavePlayback(){
                if(playerLeaving)return;
                playerLeaving=true;
                stop();clearTvSeek();changeOsd('');
                var old=selectVideo();
                if(old&&!old.paused)try{old.pause();}catch(e){}
                tvVideo=null;
                tvPerf('leave');
                // The departing iframe's lifecycle releases its decoder and HLS/MSE
                // resources. Do not trigger another load() from pagehide on TV: that
                // resets the pipeline during the critical path and may delay navigation.
            }
            window.addEventListener('pagehide',function(){leavePlayback();});
            window.addEventListener('pageshow',function(e){if(e.persisted){playerLeaving=false;}});
            timer = setInterval(function() {
                // play() Promise가 오래 pending이어도 관찰 종료 시간을 넘기지 않습니다.
                if (!done && Date.now() - started >= autoplayWindowMs) {
                    stop();
                } else { check(); }
            }, 350);
            check();
        })();
    """.trimIndent()

    private fun injectCleanupCssAndDom() {
        val phoneMenuEnabled = !sideLayout && !nativeShell
        val js = """
            (function() {
                if (location.origin !== "$siteOrigin" || window !== window.top) return;
                if (!document.getElementById('mtv-clean-style')) {
                    var style = document.createElement('style');
                    style.id = 'mtv-clean-style';
                    style.innerHTML = `
                        .ewave-header__logo { display: none !important; }
                        .yk-pannela, .left_ban { display: none !important; }
                        a[href*="banner2"], a[href*="type/999"] { display: none !important; }
                        .more-btn { display: none !important; }
                        .mtv-redundant-detail-play { display:none !important; }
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
                        .mtv-phone-home-tools {display:flex;justify-content:flex-end;padding:5px 12px;gap:5px;background:#000;}
                        .mtv-phone-home-tools button {color:#e7b962;background:#1c1c1c;border:1px solid #444;border-radius:6px;padding:6px 12px;font-size:13px;}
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
                        html.mtv-phone-immersive,html.mtv-phone-immersive body {
                            overflow:hidden!important;background:#000!important;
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

                // Detail only: retain the direct play action unless a usable episode link is visible.
                if (location.pathname.indexOf('/vod/detail/')!==-1) {
                    if (!window.__mtvRefreshDetailPlayButton) {
                        var playlistSelector='.ewave-content__playlist,.ewave-playlist,ul.playlist,ol.playlist,.vod-play-list';
                        function isDetailPlayLink(a){
                            try {
                                var u=new URL(a.getAttribute('href')||'',location.href);
                                return u.origin===location.origin && u.pathname.indexOf('/vod/play/')!==-1;
                            } catch(e){return false;}
                        }
                        function detailPlayLabel(a){return (a.textContent||'').replace(/\s+/g,'').trim();}
                        function isDirectPlayLabel(a){
                            return ['영상보기','영상재생','재생하기'].indexOf(detailPlayLabel(a))!==-1;
                        }
                        function usableEpisode(a,known){
                            var label=detailPlayLabel(a);
                            if(!isDetailPlayLink(a)||!label||label.length>50||isDirectPlayLabel(a)||
                               a.closest('[hidden],[aria-hidden="true"],.more-btn,.ewave-vodlist__box'))return false;
                            if(!known&&!/^제?\d+(?:\.\d+)?(?:화|회|부|편)$/.test(label))return false;
                            var r=a.getBoundingClientRect(), cs=getComputedStyle(a);
                            return r.width>0&&r.height>0&&cs.visibility!=='hidden'&&cs.display!=='none';
                        }
                        function refreshDetailPlayButton(){
                            if(location.pathname.indexOf('/vod/detail/')===-1)return;
                            var groups=Array.from(document.querySelectorAll(playlistSelector));
                            var hasEpisode=groups.some(function(g){
                                return Array.from(g.querySelectorAll('a[href]')).some(function(a){return usableEpisode(a,true);});
                            });
                            if(!hasEpisode){
                                hasEpisode=Array.from(document.querySelectorAll('ul,ol')).some(function(g){
                                    if(g.closest('header,.ewave-header,.ewave-vodlist__box,.mtv-tv-sidebar,.more-btn'))return false;
                                    var links=Array.from(g.querySelectorAll('a[href]'));
                                    return links.length>0&&links.filter(function(a){return usableEpisode(a,false);}).length>=Math.ceil(links.length*0.65);
                                });
                            }
                            document.querySelectorAll('a[href*="/vod/play/"],a.mtv-redundant-detail-play').forEach(function(a){
                                var hide=hasEpisode&&isDetailPlayLink(a)&&isDirectPlayLabel(a)&&
                                    !a.closest(playlistSelector+',.ewave-vodlist__box,.ewave-vodlist__media,.mtv-tv-episodes,.more-btn,header,.ewave-header');
                                a.classList.toggle('mtv-redundant-detail-play',hide);
                            });
                        }
                        var detailPlayTimer=0;
                        var detailPlayObserver=new MutationObserver(function(records){
                            var relevant=records.some(function(r){
                                if(r.type==='childList')return true;
                                return r.target.matches&&r.target.matches(playlistSelector+',.tab-pane');
                            });
                            if(!relevant||detailPlayTimer)return;
                            detailPlayTimer=setTimeout(function(){detailPlayTimer=0;refreshDetailPlayButton();},120);
                        });
                        window.__mtvRefreshDetailPlayButton=refreshDetailPlayButton;
                        function observeDetailPlay(){
                            if(document.body)detailPlayObserver.observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['class','style','hidden','aria-hidden']});
                            refreshDetailPlayButton();
                        }
                        window.addEventListener('pagehide',function(){detailPlayObserver.disconnect();if(detailPlayTimer)clearTimeout(detailPlayTimer);detailPlayTimer=0;});
                        window.addEventListener('pageshow',observeDetailPlay);
                        observeDetailPlay();
                    }else window.__mtvRefreshDetailPlayButton();
                }

                // V13 공통: 현재 홈/카테고리는 새 문서를 요청하지 않고 최상단으로 이동합니다.
                // 다른 카테고리, 검색, 페이지 번호, 회차, 쿼리 변경, 링크의 해시 동작은 그대로 둡니다.
                if (!window.__mtvSameMenuGuard) {
                    window.__mtvSameMenuGuard = true;
                    var pendingMenuHref='', pendingMenuAt=0;
                    window.addEventListener('pageshow',function(){pendingMenuHref='';pendingMenuAt=0;});
                    window.addEventListener('click',function(e){
                        if(e.defaultPrevented || (typeof e.button==='number'&&e.button!==0) ||
                           e.ctrlKey||e.metaKey||e.shiftKey||e.altKey||!e.target||!e.target.closest)return;
                        var a=e.target.closest('#mtv-home-menu-btn[href], .mtv-tv-nav-main a[href], .ewave-header__menu a[href]');
                        if(!a || a.hasAttribute('download') || (a.target && a.target!=='_self'))return;
                        var u;
                        try {u=new URL(a.getAttribute('href'),location.href);} catch(error){return;}
                        if(u.origin!==location.origin || u.protocol!=='https:' || u.hash)return;
                        if(u.pathname===location.pathname && u.search===location.search){
                            if(a.closest('.mtv-tv-nav-main')) {
                                if(window.__mtvFocusFirstPoster)window.__mtvFocusFirstPoster();
                            }
                            e.preventDefault();e.stopImmediatePropagation();
                            pendingMenuHref='';pendingMenuAt=0;
                            window.scrollTo(0,0);
                            if(document.scrollingElement)document.scrollingElement.scrollTop=0;
                            return;
                        }
                        // 기존 화면에서 같은 목적지를 연속 클릭할 때만 짧게 중복 요청 방지.
                        var now=Date.now();
                        if(pendingMenuHref===u.href && now-pendingMenuAt<1200){
                            e.preventDefault();e.stopImmediatePropagation();return;
                        }
                        pendingMenuHref=u.href;pendingMenuAt=now;
                        // 실제로 선택한 TV 메뉴와 목적지를 기록하여 새 문서에서 한 번만 사용합니다.
                        if(a.closest('.mtv-tv-nav-main'))try{
                            sessionStorage.setItem('mtv-tv-menu-intent',JSON.stringify([u.href,(a.textContent||'').trim(),now]));
                        }catch(error){}
                    },true);
                }

                // V1.0.22: 사이트 로더의 실제 URL을 한 번만 고정하고, 아직 미지정인
                // 화면 근처 포스터만 지연 보조합니다. 원본 backgroundImage를 덮어쓰지 않습니다.
                if(!window.__mtvTunePosters){
                    var posterSelector='.ewave-vodlist__thumb[data-original],.ewave-vodlist__media img[data-original],.ewave-vodlist__thumb img[data-original]';
                    var posterStates=new WeakMap(), watchedPosters=new WeakSet(), activePosters=new Set(), pendingPosters=new Set();
                    var posterTimer=0, posterObserver=null, styleObserver=null, fallbackBound=false;
                    var recentUrls=new Set();
                    try{var prior=JSON.parse(sessionStorage.getItem('mtv-poster-recent-v23')||'[]');
                        if(Array.isArray(prior))prior.slice(-80).forEach(function(u){if(typeof u==='string'&&u.length<2048)recentUrls.add(u);});
                    }catch(e){}
                    function rememberImage(u){
                        if(!u||u.length>=2048||recentUrls.has(u))return;
                        recentUrls.add(u);
                        if(recentUrls.size>80)recentUrls.delete(recentUrls.values().next().value);
                    }
                    function source(raw){
                        try{
                            var u=new URL(raw||'',location.href);
                            return raw&&u.protocol==='https:'&&!u.username&&!u.password?u.href:'';
                        }catch(e){return '';}
                    }
                    function rawBackground(el){
                        var m=String(el.style.backgroundImage||'').match(/^url\(\s*["']?(.*?)["']?\s*\)$/i);
                        return m?source(m[1]):'';
                    }
                    function near(el){
                        var r=el.getBoundingClientRect(),h=window.innerHeight||document.documentElement.clientHeight;
                        return r.width>0&&r.height>0&&r.bottom>=0&&r.top<=h+220;
                    }
                    function lock(el,st){
                        if(st.ready||!el.isConnected)return;
                        st.ready=true;
                        rememberImage(st.url);
                        if(el.tagName==='IMG'){
                            if(source(el.getAttribute('src'))!==st.url)el.setAttribute('src',st.url);
                        }else el.style.setProperty('--mtv-poster-image','url('+JSON.stringify(st.url)+')');
                        el.classList.add('mtv-poster-ready');el.classList.remove('mtv-poster-waiting');
                        pendingPosters.delete(el);activePosters.delete(el);
                        if(posterObserver)posterObserver.unobserve(el);
                    }
                    function register(el){
                        var u=source(el.getAttribute('data-original')),st=posterStates.get(el);
                        if(!u){
                            // Some loaders remove data-original after selecting the real image.
                            if(st&&(el.tagName==='IMG'?source(el.getAttribute('src')):rawBackground(el))===st.url){lock(el,st);return;}
                            if(st){el.classList.remove('mtv-poster-ready','mtv-poster-waiting');el.style.removeProperty('--mtv-poster-image');posterStates.delete(el);}
                            pendingPosters.delete(el);activePosters.delete(el);
                            if(posterObserver)posterObserver.unobserve(el);
                            return;
                        }
                        if(!st||st.url!==u){
                            st={url:u,ready:false,nearSince:0};posterStates.set(el,st);
                            el.classList.remove('mtv-poster-ready');el.style.removeProperty('--mtv-poster-image');
                            el.classList.add('mtv-poster-waiting');
                        }
                        if(!st.ready)activePosters.add(el);
                        if(styleObserver&&!watchedPosters.has(el)){
                            watchedPosters.add(el);
                            styleObserver.observe(el,{attributes:true,attributeFilter:['style','data-original','src']});
                        }
                        if(posterObserver&&!st.ready)posterObserver.observe(el);
                        // The existing site lazy loader has already selected this real image.
                        var current=el.tagName==='IMG'?source(el.getAttribute('src')):rawBackground(el);
                        if(!st.ready&&(current===u||(recentUrls.has(u)&&near(el))))lock(el,st);
                        else if(st.ready&&el.tagName==='IMG'&&current!==u&&near(el))el.setAttribute('src',u);
                    }
                    function schedule(){
                        if(!posterTimer&&pendingPosters.size&&!document.hidden&&!document.documentElement.classList.contains('mtv-phone-immersive'))posterTimer=setTimeout(batch,120);
                    }
                    function batch(){
                        posterTimer=0;if(document.hidden||document.documentElement.classList.contains('mtv-phone-immersive'))return;
                        var count=0,now=Date.now(),height=window.innerHeight||document.documentElement.clientHeight;
                        // Prefer posters intersecting the actual viewport before near-screen prefetch.
                        var queue=Array.from(pendingPosters).map(function(el){
                            var r=el.getBoundingClientRect();return {el:el,visible:r.top<height&&r.bottom>0,top:r.top};
                        }).sort(function(a,b){return Number(b.visible)-Number(a.visible)||a.top-b.top;});
                        for(var item of queue){
                            var el=item.el;
                            if(!el.isConnected||!near(el)){pendingPosters.delete(el);continue;}
                            register(el);
                            var st=posterStates.get(el);
                            if(!st||st.ready){pendingPosters.delete(el);continue;}
                            if(!st.nearSince)st.nearSince=now;
                            // The original lazy-loader has a short head start, not a mandatory 1.8s delay.
                            if((recentUrls.has(st.url)||now-st.nearSince>=(item.visible?320:950))&&count<6){lock(el,st);count++;}
                        }
                        schedule();
                    }
                    function collect(){
                        if(document.hidden)return;
                        activePosters.forEach(function(el){
                            if(!el.isConnected){activePosters.delete(el);pendingPosters.delete(el);return;}
                            var st=posterStates.get(el);
                            if(st&&!st.ready&&near(el)){if(!st.nearSince)st.nearSince=Date.now();pendingPosters.add(el);}
                        });
                        schedule();
                    }
                    function initializeObserver(){
                        if(!posterObserver&&typeof IntersectionObserver==='function'){
                            posterObserver=new IntersectionObserver(function(entries){
                                entries.forEach(function(entry){
                                    var el=entry.target,st=posterStates.get(el);
                                    if(entry.isIntersecting&&st&&!st.ready){if(!st.nearSince)st.nearSince=Date.now();pendingPosters.add(el);}
                                    else if(!entry.isIntersecting){pendingPosters.delete(el);if(st)st.nearSince=0;}
                                });schedule();
                            },{root:null,rootMargin:'0px 0px 220px 0px',threshold:0});
                        }else if(!posterObserver&&!fallbackBound){
                            fallbackBound=true;
                            var queued=0;function onScroll(){if(!queued)queued=setTimeout(function(){queued=0;collect();},150);}
                            window.addEventListener('scroll',onScroll,{passive:true});
                            window.addEventListener('resize',onScroll,{passive:true});
                        }
                        if(!styleObserver){
                            styleObserver=new MutationObserver(function(records){
                                records.forEach(function(rec){
                                    var el=rec.target;
                                    if(rec.type==='attributes'){
                                        if(posterStates.has(el)||(el.matches&&el.matches(posterSelector)))register(el);
                                        return;
                                    }
                                    rec.addedNodes.forEach(function(n){
                                        if(n.nodeType!==1)return;
                                        if(n.matches(posterSelector))register(n);
                                        n.querySelectorAll(posterSelector).forEach(register);
                                    });
                                    if(Array.from(rec.removedNodes).some(function(n){return n.nodeType===1&&(n.matches(posterSelector)||n.querySelector(posterSelector));})){
                                        activePosters.forEach(function(p){if(!p.isConnected){
                                            activePosters.delete(p);pendingPosters.delete(p);
                                            if(posterObserver)posterObserver.unobserve(p);
                                        }});
                                    }
                                });
                            });
                            // Attributes only on known poster nodes, not the video or whole document.
                            if(document.body)styleObserver.observe(document.body,{childList:true,subtree:true});
                        }
                    }
                    window.__mtvTunePosters=function(){
                        if(document.hidden||document.documentElement.classList.contains('mtv-phone-immersive'))return;
                        initializeObserver();
                        document.querySelectorAll(posterSelector).forEach(function(el){
                            register(el);
                        });
                        document.documentElement.classList.remove('mtv-poster-boot');
                        if(!posterObserver)collect();
                        schedule();
                    };
                    window.addEventListener('pagehide',function(){
                        try{sessionStorage.setItem('mtv-poster-recent-v23',JSON.stringify(Array.from(recentUrls)));}catch(e){}
                        if(posterTimer)clearTimeout(posterTimer);posterTimer=0;
                        pendingPosters.clear();activePosters.forEach(function(el){var st=posterStates.get(el);if(st)st.nearSince=0;});activePosters.clear();
                        if(posterObserver)posterObserver.disconnect();posterObserver=null;
                        if(styleObserver)styleObserver.disconnect();styleObserver=null;watchedPosters=new WeakSet();
                    });
                    window.addEventListener('pageshow',function(e){if(e.persisted)window.__mtvTunePosters();});
                    document.addEventListener('visibilitychange',function(){if(!document.hidden){window.__mtvTunePosters();schedule();}});
                }
                window.__mtvTunePosters();

                // 휴대폰 전용: 가운데 기존 Swiper를 유지하고 홈/기능 버튼은 좌우에 고정합니다.
                if ($phoneMenuEnabled && location.origin === '$siteOrigin') {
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
                            home.href = '$targetUrl';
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
                                if (input) {
                                    input.value='';
                                    setTimeout(function() { input.focus(); }, 100);
                                }
                            };
                        }
                        // 홈에서만 시청기록 버튼을 별도 행으로 배치하여 기존 탭 폭을 유지합니다.
                        var tools=document.getElementById('mtv-phone-home-tools');
                        var homePage=(location.pathname==='/'||location.pathname==='/index.php'||location.pathname==='/index.php/')&&!location.search;
                        if(homePage&&window.MtvMenu){
                            if(!tools){
                                tools=document.createElement('div');tools.id='mtv-phone-home-tools';tools.className='mtv-phone-home-tools';
                                var history=document.createElement('button');history.type='button';history.textContent='시청기록';
                                history.onclick=function(){window.MtvMenu.postMessage('watch-history-open');};
                                tools.appendChild(history);
                            }
                            var firstPoster=document.querySelector('.ewave-vodlist__thumb');
                            var content=firstPoster&&firstPoster.closest('body > .container');
                            if(content){if(content.firstElementChild!==tools)content.insertBefore(tools,content.firstChild);}
                            else if(shell.nextElementSibling!==tools)shell.parentElement.insertBefore(tools,shell.nextSibling);
                        } else if(tools)tools.remove();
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
            if (window !== window.top || location.origin !== '$siteOrigin') return;
            if (window.__mtvRefreshTv) { window.__mtvRefreshTv(); return; }
            var root = document.documentElement;
            root.classList.add('mtv-tv-mode');
            if($isTvMode)root.classList.add('mtv-tv-five-cols');
            var playPage = location.pathname.indexOf('/vod/play/') !== -1;
            var playerBridgeAvailable = $documentStartSupported, nativeChrome=$nativeShell, remote=$isTvMode, legacy=$legacyTvWebView;
            if(remote&&playPage)root.classList.add('mtv-tv-play-page');
            var detailPage = location.pathname.indexOf('/vod/detail/') !== -1;
            var searchPage = location.pathname.indexOf('/vod/search') !== -1;
            var isBackNavigation=!!window.__mtvReturningToList;
            try {var navigation=performance.getEntriesByType('navigation')[0];isBackNavigation=isBackNavigation||!!navigation&&navigation.type==='back_forward';} catch(e){}
            try {history.scrollRestoration='manual';}catch(e){}
            var focusTargets=[], navigationRects=null, visibleTargets=null;
            var clockTimer=0, initialRightFromMenu=null, lastDirectionAt=0, returnCenterTimer=0;

            var categories = ['드라마','영화','예능','시사교양','애니'];
            // 2026-12-18 실제 웹사이트 구조: header#header-top.ewave-header__top,
            // .ewave-vodlist__thumb DIV > a.thumb-link, UL.ewave-content__playlist.
            var headerSelector = 'header#header-top,header.ewave-header__top,.ewave-header';
            var posterSelector = '.ewave-vodlist__thumb a.thumb-link[href],a.ewave-vodlist__thumb[href]';
            var nav = null, episodes = null, sourceList = null, sourcePanel = null, actions = null;
            var lastFocus = null, initialFocus = false, episodeSignature = '', navSignature = '';
            var frameBox = null, overlay = null, scheduled = false, observer = null, raf = 0;
            var lastBeforePages = null, lastPlayerFocus = null;
            var style = document.createElement('style');
            style.id = 'mtv-tv-style';
            style.textContent = `
                html.mtv-tv-layout {
                    --mtv-nav: clamp(110px,14vw,220px);
                    --mtv-gap: clamp(10px,1.2vw,24px);
                    background:#000 !important;
                }
                html.mtv-tv-layout body {
                    box-sizing:border-box !important; width:100% !important; max-width:none !important;
                    margin:0 !important; padding:var(--mtv-gap) var(--mtv-gap) var(--mtv-gap)
                        calc(var(--mtv-nav) + var(--mtv-gap)) !important;
                    overflow-x:hidden !important;
                }
                /* 모바일에서는 이미 숨겨지는 데스크톱 보조 텍스트 목록만 제외합니다. */
                html.mtv-tv-layout ul.ewave-vodlist__text.hidden-xs {display:none !important;}
                html.mtv-tv-layout .mtv-tv-old-header { display:none !important; }
                html.mtv-tv-layout body > .container {
                    box-sizing:border-box !important; width:100% !important; max-width:none !important;
                    margin-left:auto !important; margin-right:auto !important;
                }
                html.mtv-tv-layout .mtv-tv-sidebar {
                    position:fixed !important; top:0 !important; bottom:0 !important;
                    margin:0 !important; box-sizing:border-box !important;
                    padding:clamp(12px,2.2vh,28px) 8px 12px !important;
                    overflow-y:auto !important; overflow-x:hidden !important;
                    background:#121212 !important; border-right:1px solid #383838 !important;
                    z-index:10000 !important; display:flex !important; flex-direction:column !important;
                    gap:8px !important; scrollbar-width:thin;
                }
                html.mtv-tv-layout .mtv-tv-sidebar {
                    left:0 !important; width:var(--mtv-nav) !important;
                    padding-top:clamp(14px,3vh,36px) !important;
                    padding-bottom:clamp(14px,3vh,36px) !important;
                }
                .mtv-tv-brand {
                    flex:0 0 auto; text-align:center; color:#e7b962;
                    font-weight:800; margin:0; padding:8px 0; pointer-events:none;
                }
                .mtv-tv-clock-time {font-size:clamp(20px,2.8vw,38px); line-height:1.1; font-variant-numeric:tabular-nums;}
                .mtv-tv-clock-date {font-size:clamp(11px,1.25vw,19px); line-height:1.35; color:#ccc; font-weight:500; margin-top:5px; white-space:nowrap;}
                .mtv-tv-nav-main {
                    flex:0 0 auto; display:flex; flex-direction:column; gap:8px;
                    margin-top:auto; margin-bottom:auto;
                }
                .mtv-tv-sidebar #mtv-tv-exit {
                    background:transparent !important; color:#c9c9c9 !important;
                    font-size:clamp(13px,1.35vw,20px) !important;
                }
                html.mtv-tv-layout .mtv-tv-episodes {
                    position:relative !important; width:100% !important; box-sizing:border-box;
                    margin:10px 0 16px !important; padding:5px 0 2px !important;
                    background:transparent !important; clear:both;
                }
                .mtv-tv-episode-strip {
                    display:flex; flex-wrap:nowrap; gap:8px; width:100%;
                    overflow-x:auto; overflow-y:hidden; padding:5px 4px 9px;
                    box-sizing:border-box; scrollbar-width:thin;
                }
                .mtv-tv-episodes .mtv-tv-episode-strip a {flex:0 0 clamp(86px,10vw,150px) !important; width:auto !important;}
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
                    color:#e7b962; font-size:clamp(16px,1.65vw,25px); font-weight:bold; text-align:left;
                    padding:0 4px 4px;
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
                html.mtv-tv-layout .mtv-tv-detail-episodes {
                    max-height:55vh !important; overflow-y:auto !important; overflow-x:hidden !important;
                    scroll-behavior:auto!important; overscroll-behavior:contain; padding-bottom:6px!important;
                }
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
                /* 일반 재생은 좌측 메뉴 한 개만 남겨 넓게 표시하고, 회차 줄 공간을 확보합니다.
                   aspect-ratio 미지원 WebView에서는 위의 기존 Bootstrap 방식으로 돌아갑니다. */
                @supports (aspect-ratio:16 / 9) {
                    html.mtv-tv-mode:not(.mtv-phone-immersive) .mtv-tv-video-box.embed-responsive {
                        width:100% !important; max-width:110.22vh !important; height:auto !important;
                        padding:0 !important; aspect-ratio:16/9 !important; margin:0 auto !important;
                    }
                }
                /* Only actual TV playback pages: reserve an entire episode row using
                   measured CSS pixels; explicit dimensions also work before aspect-ratio support. */
                html.mtv-tv-layout.mtv-tv-play-page:not(.mtv-phone-immersive):not(.mtv-legacy-fullscreen-origin) .mtv-tv-video-box.mtv-tv-fit-player {
                    width:var(--mtv-fit-width) !important; max-width:100% !important;
                    height:var(--mtv-fit-height) !important; padding:0 !important;
                    aspect-ratio:auto !important; margin:0 auto !important;
                }
                html.mtv-tv-layout.mtv-tv-play-page:not(.mtv-phone-immersive) .mtv-tv-actions {margin:0 0 5px !important;}
                html.mtv-tv-layout.mtv-tv-play-page:not(.mtv-phone-immersive) .mtv-tv-episodes {margin:5px 0 12px !important;padding:2px 0 !important;}
                html.mtv-tv-layout.mtv-tv-play-page:not(.mtv-phone-immersive) .mtv-tv-episode-strip {padding:4px 4px 8px;}
                html.mtv-tv-layout.mtv-tv-play-page:not(.mtv-phone-immersive) .breadcrumb,
                html.mtv-tv-layout.mtv-tv-play-page:not(.mtv-phone-immersive) .ewave-breadcrumb {margin-top:0 !important;margin-bottom:6px !important;padding-top:4px !important;padding-bottom:4px !important;}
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
                    position:fixed !important; inset:0 !important; width:100vw !important; max-width:none !important;
                    height:100vh !important; padding:0 !important; aspect-ratio:auto !important; z-index:2147483647 !important;
                }
                html.mtv-legacy-fullscreen-origin .mtv-immersive-player {
                    position:fixed!important;top:0!important;left:0!important;right:0!important;bottom:0!important;
                    margin:0!important;padding:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;
                }
                html.mtv-legacy-fullscreen-origin .mtv-tv-video-frame {margin:0!important;object-fit:contain!important;}
                html.mtv-tv-layout .mtv-tv-poster-grid {
                    display:grid !important; grid-template-columns:repeat(5,minmax(0,1fr)) !important;
                    box-sizing:border-box !important;
                    gap:clamp(12px,1.6vw,24px) !important; padding:6px clamp(10px,1.3vw,24px) !important;
                    margin:0 !important; width:100% !important;
                }
                html.mtv-tv-layout .mtv-tv-poster-grid::before, html.mtv-tv-layout .mtv-tv-poster-grid::after {content:none !important;display:none !important;}
                html.mtv-tv-layout .mtv-tv-poster-grid > li, html.mtv-tv-layout .mtv-tv-poster-grid > .mtv-tv-grid-item {
                    width:auto !important; max-width:none !important; min-width:0 !important; padding:0 !important;
                    margin:0 !important; float:none !important; clear:none !important; grid-column:auto !important;
                }
                html.mtv-tv-layout .mtv-tv-poster-grid .ewave-vodlist__thumb {width:100% !important;}
                html.mtv-tv-layout .mtv-tv-poster-grid .ewave-vodlist__detail .title {
                    overflow:hidden; text-overflow:ellipsis; white-space:nowrap;
                }
                @media (max-width:750px) {html.mtv-tv-layout:not(.mtv-tv-five-cols) .mtv-tv-poster-grid {grid-template-columns:repeat(4,minmax(0,1fr)) !important;gap:10px !important;}}
                @media (max-width:560px) {html.mtv-tv-layout:not(.mtv-tv-five-cols) .mtv-tv-poster-grid {grid-template-columns:repeat(3,minmax(0,1fr)) !important;}}
                html.mtv-tv-layout.mtv-tv-five-cols .mtv-tv-poster-grid {grid-template-columns:repeat(5,minmax(0,1fr)) !important;grid-auto-flow:row !important;align-items:start !important;}
                html.mtv-tv-layout .mtv-tv-poster-grid .ewave-vodlist__box {max-width:100% !important;}
                html.mtv-tv-layout .mtv-tv-search-row {scroll-margin:12px;}
                html.mtv-tv-layout .mtv-tv-search-row a[data-mtv-kind="search-detail"] {
                    color:#fff !important;background:#282828 !important;border:1px solid #777 !important;
                }
                html.mtv-tv-layout .mtv-tv-search-row a[data-mtv-kind="search-play"] {
                    color:#171717 !important;background:#e7b962 !important;border:1px solid #e7b962 !important;
                }
                html.mtv-tv-layout .mtv-tv-search-row a[data-mtv-kind="search-detail"]:focus,
                html.mtv-tv-layout .mtv-tv-search-row a[data-mtv-kind="search-play"]:focus {
                    outline:3px solid #ffe19b !important;outline-offset:2px !important;
                }
                @media (max-height:500px) {
                    html.mtv-tv-layout .mtv-tv-sidebar { gap:4px !important; padding-top:8px !important; padding-bottom:8px !important; }
                    .mtv-tv-nav-main {gap:4px;}
                    .mtv-tv-brand {padding:2px 0;}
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
            function rectOf(el) {
                if (!navigationRects) return el.getBoundingClientRect();
                var r=navigationRects.get(el);
                if(!r){r=el.getBoundingClientRect();navigationRects.set(el,r);}
                return r;
            }
            function visible(el) {
                if (!el || !el.isConnected || el.disabled || el.closest('[hidden],[aria-hidden="true"]')) return false;
                var r = rectOf(el), cs = getComputedStyle(el);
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
                return el.dataset.mtvFocusKey || el.id || (el.dataset.mtvKind || '') + ':' + (el.getAttribute('href') || el.textContent.trim());
            }
            function remember() {
                if (!lastFocus || !keyOf(lastFocus)) return;
                try {
                    var rows = JSON.parse(sessionStorage.getItem('mtv-tv-focus') || '[]');
                    rows = rows.filter(function(row) { return row[0] !== location.pathname + location.search; });
                    rows.unshift([location.pathname + location.search, keyOf(lastFocus), Math.max(0,window.scrollY||0),
                        lastFocus.dataset.mtvPosterTitle||'',lastFocus.dataset.mtvKind||'']);
                    sessionStorage.setItem('mtv-tv-focus', JSON.stringify(rows.slice(0,20)));
                } catch(e) {}
            }
            function scrollTopOfPage() {
                window.scrollTo(0,0);
                if(document.scrollingElement)document.scrollingElement.scrollTop=0;
            }
            function setFocus(el) {
                if (!visible(el)) return false;
                try { el.focus({preventScroll:true}); } catch(e) { el.focus(); }
                if (document.activeElement!==el) return false;
                var poster=el.dataset.mtvKind==='poster';
                var scrollEl=poster?(el.closest('.ewave-vodlist__box')||el.closest('.mtv-tv-grid-item')||el.closest('li')||el.closest('.mtv-tv-poster-host')||el):
                    (el.closest('.mtv-tv-search-row,.mtv-tv-poster-host') || el);
                var strip=el.closest('.mtv-tv-episode-strip');
                if (strip) scrollEpisodeIntoView(el,strip);
                if(el.dataset.mtvKind==='episode-original')scrollDetailEpisodeIntoView(el);
                var panel=el.closest('.mtv-tv-sidebar');
                if (panel) {
                    var er=el.getBoundingClientRect(),pr=panel.getBoundingClientRect();
                    if (er.bottom>pr.bottom) panel.scrollTop+=er.bottom-pr.bottom+6;
                    if (er.top<pr.top) panel.scrollTop-=pr.top-er.top+6;
                } else {
                    var r=scrollEl.getBoundingClientRect(), h=window.innerHeight||document.documentElement.clientHeight, margin=poster?20:12;
                    var top=r.top,bottom=r.bottom;
                    if(poster){
                        // A floated detail block can exceed the wrapper's own box.
                        var detail=scrollEl.querySelector('.ewave-vodlist__detail');
                        if(detail){var dr=detail.getBoundingClientRect();bottom=Math.max(bottom,dr.bottom);}
                    }
                    if(poster&&bottom-top>h-2*margin){
                        // On exceptionally short screens, prioritize the selected title.
                        if(bottom>h-margin||bottom<margin)window.scrollBy(0,bottom-h+margin);
                    }else if(top<margin||bottom-top>h-2*margin)window.scrollBy(0,top-margin);
                    else if(bottom>h-margin)window.scrollBy(0,bottom-h+margin);
                }
                return true;
            }
            // Center the saved TV poster AND its labels on list return only.
            // Document scrolling naturally clamps the first/last rows.
            function centerRestoredPoster(el) {
                if(!remote||playPage||detailPage||searchPage||!el||el.dataset.mtvKind!=='poster'||
                    document.activeElement!==el||document.hidden||window.__mtvNativeMenuHoldingFocus||
                    !visible(el)||root.classList.contains('mtv-phone-immersive'))return;
                var card=el.closest('.ewave-vodlist__box')||el.closest('.mtv-tv-grid-item')||
                    el.closest('li')||el.closest('.mtv-tv-poster-host')||el;
                var r=card.getBoundingClientRect(), top=r.top,bottom=r.bottom;
                var detail=card.querySelector('.ewave-vodlist__detail');
                if(detail)bottom=Math.max(bottom,detail.getBoundingClientRect().bottom);
                var h=window.innerHeight||root.clientHeight;
                if(h<=0||bottom<=top)return;
                var delta=bottom-top>h-40?bottom-h+20:(top+bottom-h)/2;
                if(Math.abs(delta)>2)window.scrollBy(0,Math.round(delta));
            }
            function cancelReturnCenter(){
                if(returnCenterTimer)clearTimeout(returnCenterTimer);
                returnCenterTimer=0;
            }
            function centerOnListReturn(el){
                if(!remote||!isBackNavigation||playPage||detailPage||searchPage||el.dataset.mtvKind!=='poster')return;
                cancelReturnCenter();
                centerRestoredPoster(el);
                // One bounded second check after layout/history restoration. No scroll
                // tracking or repeat recentering; user key/click cancels this check.
                returnCenterTimer=setTimeout(function(){returnCenterTimer=0;centerRestoredPoster(el);},320);
            }
            function scrollDetailEpisodeIntoView(el){
                // Site's scrollable playlist or nested tab pane must move before document scroll.
                for(var p=el.parentElement;p&&p!==document.body&&p!==root;p=p.parentElement){
                    var cs=getComputedStyle(p);
                    if(p.scrollHeight>p.clientHeight+2 && /auto|scroll|hidden/.test(cs.overflowY)){
                        var er=el.getBoundingClientRect(),pr=p.getBoundingClientRect(),m=5;
                        var top=pr.top+(p.clientTop||0),bottom=top+p.clientHeight;
                        if(er.bottom>bottom-m)p.scrollTop+=er.bottom-bottom+m;
                        if(er.top<top+m)p.scrollTop-=top+m-er.top;
                    }
                }
            }
            function scrollEpisodeIntoView(el,strip) {
                var er=el.getBoundingClientRect(), sr=strip.getBoundingClientRect(), margin=5;
                if(er.left<sr.left+margin)strip.scrollLeft-=sr.left+margin-er.left;
                else if(er.right>sr.right-margin)strip.scrollLeft+=er.right-sr.right+margin;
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
                var input=form.querySelector('input[name="wd"]');
                if(input) {
                    input.setAttribute('enterkeyhint','search');
                    if(!input.__mtvTvSearchBound) {
                        input.__mtvTvSearchBound=true;
                        input.addEventListener('keydown',function(e){
                            if(e.key==='Enter'&&!e.isComposing&&e.keyCode!==229) {
                                e.preventDefault();e.stopPropagation();
                                window.__mtvSubmitTvSearch(input.value);
                            }
                        });
                    }
                }
                // native 입력창은 검색어만 전달합니다. 원래 사이트의 action/method/입력 필드를 존중합니다.
                window.__mtvSubmitTvSearch=function(value) {
                    var q=String(value||'').trim(),f=overlay&&overlay.querySelector('form');
                    if(!q||!f||f.__mtvSubmitting)return false;
                    var u;
                    try {u=new URL(f.getAttribute('action')||location.href,location.href);}catch(e){return false;}
                    if(u.origin!==location.origin||u.pathname.indexOf('/vod/search')===-1)return false;
                    var field=f.querySelector('input[name="wd"]');if(!field)return false;
                    field.value=q;
                    if(f.checkValidity&&!f.checkValidity())return false;
                    f.__mtvSubmitting=true;
                    overlay.classList.remove('open');
                    field.blur();
                    var submitter=f.querySelector('button[type="submit"],input[type="submit"]');
                    try{
                        if(f.requestSubmit) {if(submitter)f.requestSubmit(submitter);else f.requestSubmit();}
                        else if(submitter)submitter.click();
                        else HTMLFormElement.prototype.submit.call(f);
                    }catch(e){f.__mtvSubmitting=false;return false;}
                    setTimeout(function(){f.__mtvSubmitting=false;},1000);
                    return true;
                };
                return true;
            }
            function updateClock(){
                if(clockTimer)clearTimeout(clockTimer);
                clockTimer=0;
                if(nativeChrome||document.hidden||!nav||!nav.isConnected)return;
                var time=nav.querySelector('.mtv-tv-clock-time'), date=nav.querySelector('.mtv-tv-clock-date');
                if(!time||!date)return;
                var now=new Date(), pad=function(n){return ('0'+n).slice(-2);};
                var timeText=pad(now.getHours())+':'+pad(now.getMinutes());
                var dateText=(now.getMonth()+1)+'월 '+now.getDate()+'일 ('+['일','월','화','수','목','금','토'][now.getDay()]+')';
                if(time.textContent!==timeText)time.textContent=timeText;
                if(date.textContent!==dateText)date.textContent=dateText;
                clockTimer=setTimeout(updateClock,Math.max(250,60000-now.getSeconds()*1000-now.getMilliseconds()+50));
            }
            document.addEventListener('visibilitychange',updateClock);
            function setupNav() {
                if(nativeChrome){
                    if(!remote&&window.__mtvTabletSide===false){root.classList.remove('mtv-tv-layout','mtv-tv-mode');return;}
                    root.classList.add('mtv-tv-mode');
                    root.classList.add('mtv-tv-layout');
                    root.classList.remove('mtv-tv-header-fallback');
                    return;
                }
                var oldMenu = document.querySelector('.ewave-header__menu');
                var header = oldMenu && (oldMenu.closest(headerSelector) || oldMenu.closest('header'));
                if (!oldMenu || !header || !document.body) {
                    if(document.readyState==='complete'&&!nav)root.classList.add('mtv-tv-header-fallback');
                    return;
                }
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
                    if(document.readyState!=='complete'&&!nav)return;
                    header.classList.remove('mtv-tv-old-header');
                    root.classList.add('mtv-tv-header-fallback');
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
                    var brand=document.createElement('div');
                    brand.className='mtv-tv-brand';
                    var clockTime=document.createElement('div'),clockDate=document.createElement('div');
                    clockTime.className='mtv-tv-clock-time';clockDate.className='mtv-tv-clock-date';
                    brand.appendChild(clockTime);brand.appendChild(clockDate);
                    nav.appendChild(brand);
                    if(!nativeChrome)updateClock();
                    var main=document.createElement('div');
                    main.className='mtv-tv-nav-main';
                    nav.appendChild(main);
                    var search = document.createElement('button');
                    search.id = 'mtv-tv-search';
                    search.type = 'button';
                    search.textContent = '검색';
                    target(search,'menu');
                    search.onclick = function() {
                        if (!overlay) return;
                        if(window.MtvMenu && window.__mtvSubmitTvSearch) {
                            window.MtvMenu.postMessage('tv-search');return;
                        }
                        overlay.classList.add('open');
                        var input = overlay.querySelector('input[name="wd"],input[type="search"],input[type="text"]');
                        if (input) {input.value='';input.focus();}
                    };
                    main.appendChild(search);
                    var home = document.createElement('a');
                    home.id = 'mtv-tv-home';
                    home.href = location.origin + '/';
                    home.textContent = '홈';
                    target(home,'menu');
                    if ((location.pathname==='/'||location.pathname==='/index.php'||location.pathname==='/index.php/')&&!location.search) home.classList.add('mtv-tv-selected');
                    main.appendChild(home);
                    items.forEach(function(item) {
                        var a = document.createElement('a');
                        a.href = item.href;
                        a.textContent = item.name;
                        if (item.active) a.classList.add('mtv-tv-selected');
                        target(a,'menu');
                        main.appendChild(a);
                    });
                    if(window.MtvMenu) {
                        var history=document.createElement('button');
                        history.id='mtv-tv-history';history.type='button';history.textContent='시청기록';
                        target(history,'menu');history.onclick=function(){window.MtvMenu.postMessage('watch-history-open');};
                        main.appendChild(history);
                        var exit=document.createElement('button');
                        exit.id='mtv-tv-exit';exit.type='button';exit.textContent='앱 종료';
                        target(exit,'menu');
                        exit.onclick=function(){window.MtvMenu.postMessage('tv-exit');};
                        nav.appendChild(exit);
                    }
                    navSignature = signature;
                    if (oldKey && initialFocus) {
                        var oldFocus = Array.from(nav.querySelectorAll(".mtv-tv-focus-target")).find(function(el){return keyOf(el) === oldKey;});
                        if (oldFocus) setFocus(oldFocus);
                    }
                }
                root.classList.add('mtv-tv-layout');
                root.classList.remove('mtv-tv-header-fallback');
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
                if(detailPage&&!playPage){
                    found.group.classList.add('mtv-tv-detail-episodes');
                }
                if (!playPage || !root.classList.contains('mtv-tv-layout') || !frameBox || !frameBox.isConnected || !frameBox.parentElement) return;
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
                    episodes = document.createElement('section');
                    episodes.className = 'mtv-tv-episodes';
                    episodes.setAttribute('aria-label','회차 리스트');
                }
                // iframe은 이동시키지 않고 회차 선택만 플레이어의 바로 다음 위치에 삽입합니다.
                if(frameBox.nextElementSibling!==episodes)frameBox.parentElement.insertBefore(episodes,frameBox.nextSibling);
                if (sig !== episodeSignature) {
                    var oldKey = episodes.contains(document.activeElement) ? keyOf(document.activeElement) : '';
                    episodes.textContent = '';
                    var heading = document.createElement('div');
                    heading.className = 'mtv-tv-episode-heading';
                    heading.textContent = '회차 리스트';
                    episodes.appendChild(heading);
                    var strip=document.createElement('div');
                    strip.className='mtv-tv-episode-strip';
                    episodes.appendChild(strip);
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
                        strip.appendChild(link);
                    });
                    episodeSignature = sig;
                    var current = episodes.querySelector('.mtv-tv-selected');
                    if (current) scrollEpisodeIntoView(current,strip);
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
                var bridge=playerBridgeAvailable&&(!legacy||window.__mtvPlayerBridgeReady===true);
                if (frame.tagName === 'IFRAME' && bridge) {
                    frame.tabIndex = -1;
                    if(legacy){frame.classList.remove('mtv-tv-focus-target');delete frame.dataset.mtvKind;}
                }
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
                    if (bridge || frame.tagName === 'VIDEO') actions.appendChild(toggle);
                    else if(legacy){
                        // A real click transfers focus to the original iframe; the
                        // site's keyboard support determines what happens next.
                        toggle.id='mtv-tv-player-control';toggle.textContent='플레이어 조작';
                        toggle.onclick=function(){var actual=window.__mtvFindPlayer&&window.__mtvFindPlayer();if(actual)actual.focus();};
                        actions.appendChild(toggle);
                    }
                    var full = document.createElement('button');
                    full.id = 'mtv-tv-fullscreen';
                    full.type = 'button';
                    full.textContent = '전체화면';
                    full.onclick = function() {
                        // TV 전용 전체화면은 동일 WebView에서 CSS로 확장하여 D-pad의 일관된 경로를 보장합니다.
                        if(remote&&playerBridgeAvailable&&(!legacy||window.__mtvPlayerBridgeReady===true) && window.MtvMenu)window.MtvMenu.postMessage('tv-fullscreen');
                        else if(window.__mtvOpenFullscreen)window.__mtvOpenFullscreen();
                    };
                    target(full,'player');
                    actions.appendChild(full);
                }
                if(legacy&&bridge){
                    var control=actions.querySelector('#mtv-tv-player-control');
                    if(control){
                        control.id='mtv-tv-toggle-play';control.textContent='재생 / 일시정지';
                        control.onclick=function(){if(window.__mtvTogglePlayback)window.__mtvTogglePlayback();};
                    }
                }
                if (actions.nextElementSibling !== box && box.parentElement) box.parentElement.insertBefore(actions,box);
            }
            var fitTimer=0;
            function fitTvPlayback(){
                if(!remote||!playPage||document.hidden||!frameBox||!frameBox.isConnected||
                    !root.classList.contains('mtv-tv-layout')||root.classList.contains('mtv-phone-immersive')||
                    root.classList.contains('mtv-legacy-fullscreen-origin')||document.fullscreenElement||
                    document.webkitFullscreenElement)return;
                var h=window.innerHeight||root.clientHeight, parent=frameBox.parentElement;
                if(!h||!parent)return;
                var cs=getComputedStyle(parent);
                var availableWidth=parent.clientWidth-(parseFloat(cs.paddingLeft)||0)-(parseFloat(cs.paddingRight)||0);
                if(availableWidth<=0)return;
                var boxRect=frameBox.getBoundingClientRect();
                // Document position, not viewport position after the user scrolls.
                var top=Math.max(0,boxRect.top+(window.scrollY||window.pageYOffset||0));
                var tail=episodes&&episodes.isConnected?
                    Math.max(0,episodes.getBoundingClientRect().bottom-boxRect.bottom):0;
                var safety=Math.max(16,Math.round(h*0.035));
                // Keep a usable player if an unusually tall site header makes fitting impossible.
                // Existing vertical scrolling remains available in that case.
                var minHeight=Math.min(h*0.32,availableWidth*9/16);
                var height=Math.min(availableWidth*9/16,h*0.62,
                    Math.max(minHeight,h-top-tail-safety));
                var width=Math.floor(height*16/9);
                height=width*9/16;
                if(width<1||height<1)return;
                var w=width+'px', v=height+'px';
                if(frameBox.style.getPropertyValue('--mtv-fit-width')!==w)frameBox.style.setProperty('--mtv-fit-width',w);
                if(frameBox.style.getPropertyValue('--mtv-fit-height')!==v)frameBox.style.setProperty('--mtv-fit-height',v);
                frameBox.classList.add('mtv-tv-fit-player');
                visibleTargets=null;
            }
            function scheduleTvPlaybackFit(){
                if(!remote||!playPage)return;
                if(fitTimer)clearTimeout(fitTimer);
                fitTimer=setTimeout(function(){fitTimer=0;fitTvPlayback();},100);
            }
            window.addEventListener('resize',scheduleTvPlaybackFit,{passive:true});
            window.addEventListener('load',scheduleTvPlaybackFit,{once:true});
            function setupFocusTargets() {
                if(searchPage) {
                    // 실제 검색 결과: UL.ewave-vodlist__media > LI > DIV.detail > P > 두 버튼.
                    // 난수 href는 다시 요청하면 바뀔 수 있으므로 작품 이름/행 번호/버튼 역할로 포커스를 복원합니다.
                    document.querySelectorAll('ul.ewave-vodlist__media > li').forEach(function(row,index){
                        var links=Array.from(row.querySelectorAll('a.btn[href]'));
                        var play=links.find(function(a){return !!safeLink(a,'/vod/play/')&&episodeLabel(a)==='영상보기';});
                        var detail=links.find(function(a){return !!safeLink(a,'/vod/detail/')&&episodeLabel(a)==='상세보기';});
                        if(!play&&!detail)return;
                        row.classList.add('mtv-tv-search-row');
                        row.dataset.mtvRow=String(index);
                        var heading=row.querySelector('h3,h4,.title'), label=heading?episodeLabel(heading):'';
                        [[play,'search-play'],[detail,'search-detail']].forEach(function(pair){
                            if(!pair[0])return;
                            target(pair[0],pair[1]);pair[0].dataset.mtvFocusKey='search:'+index+':'+label+':'+pair[1];
                        });
                        // 검색 결과는 두 버튼만 선택할 수 있도록 중복 포스터·제목 링크를 제외합니다.
                        row.querySelectorAll('a[href]').forEach(function(a){
                            if(a!==play&&a!==detail&&safeLink(a,'/vod/detail/')){
                                a.tabIndex=-1;a.classList.remove('mtv-tv-focus-target','mtv-tv-poster');delete a.dataset.mtvKind;
                            }
                        });
                    });
                }
                // 웹사이트는 포스터 링크와 제목 링크에 서로 다른 난수 ID를 사용합니다.
                // 같은 URL이라고 가정하지 않고, 실제 카드 단위로 제목 링크를 제외합니다.
                var cardGroups=new Map();
                document.querySelectorAll('.ewave-vodlist__box').forEach(function(card,index) {
                    if(card.closest('.mtv-tv-search-row')||card.closest('.mtv-tv-sidebar,.mtv-tv-episodes'))return;
                    var links=Array.from(card.querySelectorAll('a[href]'));
                    var poster=card.querySelector(posterSelector);
                    if (!poster || !safeLink(poster,'/vod/detail/')) return;
                    var host=poster.closest('.ewave-vodlist__thumb');
                    if (host && host!==poster) host.classList.add('mtv-tv-poster-host');
                    target(poster,'poster');
                    poster.classList.add('mtv-tv-poster');
                    var title=card.querySelector('.ewave-vodlist__detail .title,.title,h3,h4');
                    var name=String(title&&title.textContent||poster.title||poster.getAttribute('aria-label')||'').replace(/\s+/g,' ').trim();
                    if(name){
                        poster.dataset.mtvPosterTitle=name;
                        poster.dataset.mtvFocusKey='poster:'+index+':'+name;
                    }
                    // 추천/일반 목록: 카드가 포함된 직접 자식 LI 또는 DIV 단위로 부모를 판별합니다.
                    var cell=card.closest('li')||card;
                    if(cell===card&&card.parentElement&&card.parentElement.tagName==='DIV'&&card.parentElement.children.length===1)
                        cell=card.parentElement;
                    var group=cell.parentElement;
                    if(group&&/^(UL|OL|DIV)$/.test(group.tagName)&&!group.closest('.mtv-tv-search-row,.mtv-tv-sidebar,.mtv-tv-episodes,.ewave-content__playlist')){
                        if(!cardGroups.has(group))cardGroups.set(group,new Set());
                        cardGroups.get(group).add(cell);
                    }
                    links.forEach(function(a) {
                        if (a!==poster && safeLink(a,'/vod/detail/')) {
                            a.tabIndex=-1;
                            a.classList.remove('mtv-tv-focus-target','mtv-tv-poster');
                            delete a.dataset.mtvKind;
                        }
                    });
                });
                // 홈 최신업데이트는 DIV.tab-content.ewave-pannel_bd이며 직접 LI 카드로 구성됩니다.
                // 일반 UL과 해당 DIV를 모두 정규화하되 다른 종류의 목록에는 그리드를 적용하지 않습니다.
                function applyPosterGrid(list,cells){
                    if(cells.size<(remote?1:2))return;
                    var children=Array.from(list.children);
                    var extras=children.filter(function(el){return !cells.has(el);});
                    function emptyPlaceholder(el){
                        return (el.matches('.clearfix,.clear')||(remote&&el.matches('li,div')&&el.children.length===0))&&
                            !el.textContent.trim()&&!el.querySelector('a,button,input,img,video,iframe');
                    }
                    // Do not turn an unrelated mixed-content list into a poster grid.
                    if(extras.some(function(el){return !el.hidden&&getComputedStyle(el).display!=='none'&&!emptyPlaceholder(el);}))return;
                    if(Array.from(cells).some(function(el){return el.querySelectorAll(posterSelector).length!==1;}))return;
                    list.classList.add('mtv-tv-poster-grid');
                    cells.forEach(function(el){el.classList.add('mtv-tv-grid-item');});
                    extras.forEach(function(el){
                        if(emptyPlaceholder(el))el.style.setProperty('display','none','important');
                    });
                }
                document.querySelectorAll('ul.ewave-vodlist,ul.tab-content.ewave-pannel_bd,div.tab-content.ewave-pannel_bd').forEach(function(list) {
                    var children=Array.from(list.children);
                    var cells=new Set(children.filter(function(li){return li.tagName==='LI'&&li.querySelectorAll(posterSelector).length===1;}));
                    applyPosterGrid(list,cells);
                });
                cardGroups.forEach(function(cells,group){applyPosterGrid(group,cells);});
                document.querySelectorAll('ul.ewave-page > li').forEach(function(li){
                    var active=li.classList.contains('active');
                    var a=li.querySelector('a[href]') || (active&&li.querySelector('span.num'));
                    if(!a || !visible(li) || (!active&&!safeLink(a)))return;
                    target(a,'page');
                    if(active)a.setAttribute('aria-current','page');
                });
                document.querySelectorAll('.ewave-screen a[href], .ewave-pannel__head a[href], .ewave-vodlist__head a[href], a.btn[href*="/vod/play/"]').forEach(function(a) {
                    if (!a.dataset.mtvKind && !a.closest(headerSelector + ',.mtv-tv-original-episodes,.more-btn,.mtv-tv-search-row') && safeLink(a)) target(a,'other');
                });
                focusTargets=Array.from(document.querySelectorAll('.mtv-tv-focus-target'));
                visibleTargets=null;
                // Ready only after poster grid classes are assigned, not merely after
                // the sidebar class appears. Empty/search/detail pages can finish normally.
                var pendingGrid=false;
                if(remote&&!searchPage&&!detailPage&&!playPage)
                    cardGroups.forEach(function(cells,group){
                        var known=group.matches('ul.ewave-vodlist,.tab-content.ewave-pannel_bd');
                        if((known||cells.size>1)&&group.getBoundingClientRect().width>0&&
                            getComputedStyle(group).display!=='none'&&!group.classList.contains('mtv-tv-poster-grid'))pendingGrid=true;
                    });
                return !pendingGrid && (cardGroups.size>0||searchPage||detailPage||playPage||document.readyState==='complete');
            }
            function candidates() {
                // DOM 재구성/리사이즈 시 무효화. 입력마다 모든 카드의 크기/스타일을 다시 읽지 않습니다.
                if(!visibleTargets)visibleTargets=focusTargets.filter(visible);
                return visibleTargets;
            }
            window.addEventListener('resize',function(){visibleTargets=null;},{passive:true});
            function newestEpisode(all){
                var eps=all.filter(function(el){return el.dataset.mtvKind==='episode-original';});
                if(!eps.length)return null;
                var numbered=eps.map(function(el){
                    var m=episodeLabel(el).match(/(?:제\s*)?(\d+(?:\.\d+)?)\s*(?:화|회|부|편)/);
                    return {el:el,number:m?Number(m[1]):-1};
                });
                // 사이트 순서를 기본으로 하되 모두 회차 숫자로 비교 가능할 때 가장 큰 회차를 선택.
                if(numbered.every(function(item){return item.number>=0;}))
                    return numbered.reduce(function(a,b){return b.number>a.number?b:a;}).el;
                return eps[0];
            }
            function savedFocus(all){
                if(!isBackNavigation)return null;
                try {
                    var rows=JSON.parse(sessionStorage.getItem('mtv-tv-focus')||'[]');
                    var saved=rows.find(function(row){return row[0]===location.pathname+location.search;});
                    if(!saved)return null;
                    var el=all.find(function(item){return keyOf(item)===saved[1];});
                    if(!el&&saved[3]&&saved[4]==='poster')el=all.find(function(item){
                        return item.dataset.mtvKind==='poster'&&item.dataset.mtvPosterTitle===saved[3];
                    });
                    if(el){
                        window.scrollTo(0,Math.max(0,Number(saved[2])||0));
                        return el;
                    }
                }catch(e){}
                return null;
            }
            function menuIntent(all){
                if(isBackNavigation)return null;
                try{
                    var raw=sessionStorage.getItem('mtv-tv-menu-intent');
                    if(!raw)return null;
                    var intent=JSON.parse(raw);
                    if(!intent||Date.now()-Number(intent[2])>60000){sessionStorage.removeItem('mtv-tv-menu-intent');return null;}
                    var dest=new URL(intent[0],location.href);
                    if(dest.origin!==location.origin||dest.pathname!==location.pathname||dest.search!==location.search)return null;
                    var menu=all.find(function(el){
                        return el.dataset.mtvKind==='menu'&&el.getAttribute('href')&&
                            new URL(el.getAttribute('href'),location.href).href===dest.href;
                    });
                    if(menu){
                        sessionStorage.removeItem('mtv-tv-menu-intent');
                        window.__mtvFirstPosterPending=true;
                        // A fresh menu choice takes precedence over saved scroll/focus.
                        focusFirstPoster();
                        return true;
                    }
                }catch(e){}
                return null;
            }
            function restoreFocus(initial) {
                if (root.classList.contains('mtv-phone-immersive') || (overlay && overlay.classList.contains('open'))) return false;
                var all=candidates();
                if(!all.length)return false;
                if(!initial){
                    if(all.indexOf(document.activeElement)!==-1&&visible(document.activeElement))return true;
                    if(all.indexOf(lastFocus)!==-1&&setFocus(lastFocus))return true;
                }
                // A fresh play-page focus always targets fullscreen, including legacy TV.
                // Do not restore a stale episode/player focus over the initial target.
                if(initial&&playPage){
                    var firstFull=all.find(function(el){return el.id==='mtv-tv-fullscreen';});
                    if(!firstFull)return false;
                    scrollTopOfPage();
                    return setFocus(firstFull);
                }
                if(initial&&menuIntent(all))return true;
                var saved=savedFocus(all);
                if(saved&&setFocus(saved)){if(initial)centerOnListReturn(saved);return true;}
                if(isBackNavigation&&window.__mtvReturningToList&&document.readyState!=='complete')return false;
                // 페이지 최초 진입 시 사이트/브라우저가 먼저 만든 포커스보다 명시적 목표를 우선.
                var next=null;
                if(playPage){
                    next=all.find(function(el){return el.id==='mtv-tv-fullscreen';});
                    if(!next)return false;
                }else if(detailPage){
                    next=newestEpisode(all);
                    if(!next&&document.readyState!=='complete')return false;
                    if(!next)next=all.find(function(el){return el.dataset.mtvKind==='other'&&safeLink(el,'/vod/play/');});
                }else if(searchPage){
                    next=all.find(function(el){return el.dataset.mtvKind==='search-play';});
                    if(!next&&document.readyState!=='complete')return false;
                    if(!isBackNavigation)scrollTopOfPage();
                }else if(initial&&!isBackNavigation){
                    next=all.find(function(el){return el.dataset.mtvKind==='menu'&&el.classList.contains('mtv-tv-selected');});
                    if(next)initialRightFromMenu=next;
                }
                next=next||all.find(function(el){return el.dataset.mtvKind==='search-play';})||
                    all.find(function(el){return el.dataset.mtvKind==='player';})||
                    all.find(function(el){return el.dataset.mtvKind==='episode'&&el.classList.contains('mtv-tv-selected');})||
                    all.find(function(el){return el.dataset.mtvKind==='poster'||el.dataset.mtvKind==='episode-original';})||
                    all.find(function(el){return el.classList.contains('mtv-tv-selected');})||all[0];
                return !!next&&setFocus(next);
            }
            window.__mtvRestoreTvFocus = restoreFocus;
            if(remote)window.addEventListener('keydown',cancelReturnCenter,true);
            function spatial(from, list, direction) {
                var r = rectOf(from), x = (r.left+r.right)/2, y=(r.top+r.bottom)/2;
                var best=null, bestScore=Infinity;
                list.forEach(function(el) {
                    if (el===from) return;
                    var b=rectOf(el), dx=(b.left+b.right)/2-x, dy=(b.top+b.bottom)/2-y;
                    var main = direction==='ArrowRight'?dx:direction==='ArrowLeft'?-dx:direction==='ArrowDown'?dy:-dy;
                    var side = direction==='ArrowLeft'||direction==='ArrowRight'?Math.abs(dy):Math.abs(dx);
                    if (main <= 2) return;
                    var score = main + side*3 + (side > main ? side*2 : 0);
                    if (score<bestScore) {bestScore=score;best=el;}
                });
                return best;
            }
            function onKey(e) {
                if (!remote || !root.classList.contains('mtv-tv-layout') || root.classList.contains('mtv-phone-immersive')) return;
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
                window.__mtvFirstPosterPending=false;
                var keyAt=Date.now(), logIdle=lastDirectionAt>0&&keyAt-lastDirectionAt>=60000;
                lastDirectionAt=keyAt;
                navigationRects=new Map();
                try {
                var all = candidates(), current=active;
                if (all.indexOf(current)===-1) {
                    visibleTargets=null;
                    if(restoreFocus(!initialFocus)){initialFocus=true;e.preventDefault();e.stopImmediatePropagation();}
                    return;
                }
                var menu=all.filter(function(el){return el.dataset.mtvKind==='menu';});
                var eps=all.filter(function(el){return el.dataset.mtvKind==='episode';});
                var other=all.filter(function(el){return el.dataset.mtvKind!=='menu'&&el.dataset.mtvKind!=='episode';});
                initialFocus=true;
                var kind=current.dataset.mtvKind, next=null;
                var players=other.filter(function(el){return el.dataset.mtvKind==='player';});
                var pages=other.filter(function(el){return el.dataset.mtvKind==='page';});
                var content=other.filter(function(el){return el.dataset.mtvKind!=='page'&&el.dataset.mtvKind!=='player';});
                function selected(items) {return items.find(function(el){return el.classList.contains('mtv-tv-selected');});}
                var activePage=pages.find(function(el){return el.getAttribute('aria-current')==='page';})||pages[0];
                var mainMenu=selected(menu)||spatial(current,menu,'ArrowLeft')||menu[0];
                var currentEpisode=selected(eps)||eps[0];
                var player=players.indexOf(lastPlayerFocus)!==-1?lastPlayerFocus:players[0];
                if (kind==='menu') {
                    if (key==='ArrowRight') {
                        next=(playPage&&(player||currentEpisode))||
                            (current===initialRightFromMenu&&other.find(function(el){return el.dataset.mtvKind==='poster';}))||
                            spatial(current,other,key)||other[0];
                        initialRightFromMenu=null;
                    }
                    else if (key==='ArrowUp'||key==='ArrowDown') next=spatial(current,menu,key);
                } else if (kind==='player'&&playPage) {
                    if(key==='ArrowLeft')next=spatial(current,players,key)||mainMenu;
                    else if(key==='ArrowRight')next=spatial(current,players,key);
                    else if(key==='ArrowDown')next=currentEpisode||spatial(current,content,key);
                    // 위 방향의 경계는 페이지 최상단, 추천 포스터로 이동하지 않습니다.
                } else if (kind==='episode-original') {
                    var original=other.filter(function(el){return el.dataset.mtvKind==='episode-original';});
                    if(key==='ArrowLeft'||key==='ArrowRight'){
                        var rr=rectOf(current);
                        next=spatial(current,original.filter(function(el){
                            var r=rectOf(el);return Math.min(rr.bottom,r.bottom)-Math.max(rr.top,r.top)>2;
                        }),key);
                        if(!next&&key==='ArrowLeft')next=mainMenu;
                    } else {
                        next=spatial(current,original,key);
                        if(!next)next=spatial(current,other.filter(function(el){return el.dataset.mtvKind!=='episode-original';}),key);
                    }
                } else if (kind==='episode') {
                    var ei=eps.indexOf(current);
                    if(key==='ArrowLeft')next=eps[ei-1]||mainMenu;
                    else if(key==='ArrowRight')next=eps[ei+1];
                    else if(key==='ArrowUp')next=player;
                    else if(key==='ArrowDown')next=spatial(current,content,key)||(!content.length?activePage:null);
                } else if (kind==='page') {
                    var pi=pages.indexOf(current);
                    if(key==='ArrowLeft')next=pages[pi-1]||mainMenu;
                    else if(key==='ArrowRight')next=pages[pi+1];
                    else if(key==='ArrowUp')next=content.indexOf(lastBeforePages)!==-1?lastBeforePages:spatial(current,content,key);
                } else if (kind==='search-play'||kind==='search-detail') {
                    var row=current.closest('.mtv-tv-search-row');
                    var searchItems=other.filter(function(el){return el.dataset.mtvKind==='search-play'||el.dataset.mtvKind==='search-detail';});
                    if (key==='ArrowLeft'||key==='ArrowRight') {
                        var opposite=kind==='search-play'?'search-detail':'search-play';
                        if((key==='ArrowRight'&&kind==='search-play')||(key==='ArrowLeft'&&kind==='search-detail'))
                            next=searchItems.find(function(el){return el.dataset.mtvKind===opposite&&el.closest('.mtv-tv-search-row')===row;});
                        if(key==='ArrowLeft'&&!next)next=selected(menu)||spatial(current,menu,key)||menu[0];
                    } else {
                        next=spatial(current,searchItems.filter(function(el){return el.dataset.mtvKind===kind;}),key);
                        if(!next&&key==='ArrowDown')next=spatial(current,other.filter(function(el){return searchItems.indexOf(el)===-1;}),key);
                    }
                } else {
                    var directional = other;
                    if (kind==='poster' && (key==='ArrowLeft'||key==='ArrowRight')) {
                        var pos=rectOf(current);
                        directional=other.filter(function(el){
                            var r=rectOf(el);
                            return el.dataset.mtvKind==='poster' && Math.min(pos.bottom,r.bottom)-Math.max(pos.top,r.top)>2;
                        });
                    }
                    next=spatial(current,directional,key);
                    if (key==='ArrowLeft' && (!next || (kind==='poster' && next.dataset.mtvKind!=='poster'))) {
                        next=mainMenu||next;
                    }
                }
                // 목록 아래로 이동하면 첫 페이지 아이콘이 아닌 현재 페이지를 선택합니다.
                if(key==='ArrowDown'&&kind!=='page'&&next&&next.dataset.mtvKind==='page'){
                    lastBeforePages=current;
                    next=activePage||next;
                }
                if(playPage&&kind==='poster'&&key==='ArrowUp'&&currentEpisode){
                    var above=next&&next.dataset.mtvKind==='poster';
                    if(!above)next=currentEpisode;
                }
                // 위쪽에 선택 가능한 버튼이 없어도 문서 최상단(제목/포스터/소개)까지 올라갈 수 있습니다.
                if (!next && key==='ArrowUp' && kind!=='menu' && kind!=='episode') scrollTopOfPage();
                if(!next&&key==='ArrowLeft'&&nativeChrome&&window.MtvMenu){
                    window.__mtvNativeMenuHoldingFocus=true;
                    window.MtvMenu.postMessage('native-menu-focus');
                    e.preventDefault();e.stopImmediatePropagation();return;
                }
                // 검색 첫 행으로 복귀할 때는 검색 결과의 제목까지 복원합니다.
                navigationRects=null;
                // 캐시 이후 대상이 숨겨졌으면 다음 입력에서 후보를 다시 계산합니다.
                if(next&&!visible(next)){visibleTargets=null;next=null;}
                if (!next || setFocus(next)) {
                    if(next&&key==='ArrowUp'&&(next.dataset.mtvKind==='search-play'||next.dataset.mtvKind==='search-detail')) {
                        var topRow=next.closest('.mtv-tv-search-row');
                        if(topRow&&topRow.dataset.mtvRow==='0')scrollTopOfPage();
                    }
                    e.preventDefault();
                    e.stopImmediatePropagation();
                }
                } finally {
                    navigationRects=null;
                    var elapsed=Date.now()-keyAt;
                    if((logIdle||elapsed>=200)&&window.MtvMenu)window.MtvMenu.postMessage('tv-focus-ms:'+Math.min(999999,Math.max(0,elapsed)));
                }
            }
            window.addEventListener('keydown',onKey,true);
            var markedPoster=null;
            document.addEventListener('focusin',function(e) {
                if (markedPoster) {markedPoster.classList.remove('mtv-tv-poster-focused');markedPoster=null;}
                if (e.target && e.target.classList && e.target.classList.contains('mtv-tv-focus-target')) {
                    lastFocus=e.target;
                    if(e.target.dataset.mtvKind==='player')lastPlayerFocus=e.target;
                    markedPoster=e.target.closest('.mtv-tv-poster-host');
                    if(markedPoster) markedPoster.classList.add('mtv-tv-poster-focused');
                }
            });
            document.addEventListener('focusout',function(e) {
                if (markedPoster && markedPoster.contains(e.target)) {
                    markedPoster.classList.remove('mtv-tv-poster-focused');markedPoster=null;
                }
            });
            document.addEventListener('click',function(e){
                cancelReturnCenter();
                if(e.target&&e.target.closest) {
                    var currentPage=e.target.closest('[data-mtv-kind="page"][aria-current="page"]');
                    if(currentPage){e.preventDefault();e.stopImmediatePropagation();return;}
                }
                remember();
            },true);
            window.addEventListener('pagehide',function(e) {
                cancelReturnCenter();
                remember();
                if(clockTimer)clearTimeout(clockTimer);
                clockTimer=0;visibleTargets=null;initialRightFromMenu=null;
                if(observer)observer.disconnect();
                if(raf)clearTimeout(raf);
                if(fitTimer)clearTimeout(fitTimer);fitTimer=0;
                scheduled=false;raf=0;
            });
            window.addEventListener('pageshow',function(e){
                if(e.persisted){isBackNavigation=true;initialFocus=false;window.__mtvFirstPosterPending=false;updateClock();refresh();}
            });
            function refresh() {
                if(raf)clearTimeout(raf);
                raf=0;scheduled=false;
                if(document.hidden||root.classList.contains('mtv-phone-immersive')||(!remote&&window.__mtvTabletSide===false))return;
                if (observer) observer.disconnect();
                var refreshAt=Date.now();
                try {
                    setupNav();
                    if (!root.classList.contains('mtv-tv-layout')) {
                        if(document.readyState==='complete'&&root.classList.contains('mtv-tv-header-fallback')){
                            root.classList.remove('mtv-tv-grid-pending');window.__mtvTvUiReady=true;
                        }
                        return;
                    }
                    setupPlayer();
                    setupEpisodes();
                    if(detailPage&&window.__mtvRefreshDetailPlayButton)window.__mtvRefreshDetailPlayButton();
                    fitTvPlayback();
                    var gridReady=setupFocusTargets();
                    if(gridReady){root.classList.remove('mtv-tv-grid-pending');window.__mtvTvUiReady=true;}
                    visibleTargets=null;
                    if(!root.classList.contains('mtv-tv-grid-pending')){
                        if(remote&&!window.__mtvNativeMenuHoldingFocus&&window.__mtvFirstPosterPending)focusFirstPoster();
                        else if (remote && !window.__mtvNativeMenuHoldingFocus && !initialFocus) initialFocus=restoreFocus(true);
                    }
                } finally {
                    if(remote&&window.MtvMenu&&Date.now()-refreshAt>=100)window.MtvMenu.postMessage("tv-layout-ms:"+Math.min(999999,Date.now()-refreshAt));
                    // DOM 직접 추가 및 실제 목록/헤더 변경만 감시하고 반복적인 player UI 갱신은 제외합니다.
                    if(observer&&document.body){
                        observer.observe(document.body,{childList:true});
                        var head=document.querySelector(headerSelector);
                        if(head)observer.observe(head,{childList:true,subtree:true});
                        document.querySelectorAll('body > .container, .mtv-tv-search').forEach(function(box){
                            observer.observe(box,{childList:true,subtree:true});
                        });
                        if(!head||!root.classList.contains('mtv-tv-layout'))observer.observe(document.body,{childList:true,subtree:true});
                    }
                }
            }
            // DOM의 동적 변경을 120ms 단위로 모읍니다. 이미지 src/class 변경은 감시하지 않습니다.
            observer=new MutationObserver(function(records) {
                if (document.hidden||(!remote&&window.__mtvTabletSide===false)) return;
                var relevant=records.some(function(record) {
                    if (record.target.closest && record.target.closest('.mtv-tv-sidebar,.mtv-tv-episodes,.mtv-tv-actions,#mtv-search-overlay')) return false;
                    var insidePlayer=record.target.closest&&record.target.closest('.ewave-player__video');
                    return Array.from(record.addedNodes).concat(Array.from(record.removedNodes)).some(function(node) {
                        if(insidePlayer)return node.nodeType===1&&(node.matches('iframe,video')||node.querySelector('iframe,video'));
                        if(node.nodeType!==1)return false;
                        var watched='iframe,video,header,.ewave-header__top,.ewave-header,.ewave-vodlist__box,.ewave-vodlist__thumb,.ewave-content__playlist,.ewave-page,.ewave-vodlist__media,.ewave-screen,.ewave-pannel__head,a.btn[href*="/vod/play/"]';
                        if(node.matches(watched)||node.querySelector(watched))return true;
                        return !!(record.target.closest&&record.target.closest(headerSelector+',.ewave-vodlist,.ewave-vodlist__media,.ewave-content__playlist,.ewave-page,.ewave-screen,.ewave-pannel__head')&&
                            (node.matches('a[href],li,ul')||node.querySelector('a[href]')));
                    });
                });
                if (relevant && !scheduled) {visibleTargets=null;scheduled=true;raf=setTimeout(refresh,220);}
            });
            function focusFirstPoster(){
                if(!remote||playPage||detailPage||searchPage||window.__mtvNativeMenuHoldingFocus)return false;
                var next=candidates().find(function(el){return el.dataset.mtvKind==='poster';});
                if(!next)return false;
                scrollTopOfPage();
                if(!setFocus(next))return false;
                initialFocus=true;isBackNavigation=false;window.__mtvFirstPosterPending=false;
                return true;
            }
            window.__mtvFocusFirstPoster=function(){
                window.__mtvFirstPosterPending=true;
                visibleTargets=null;
                if(!focusFirstPoster())refresh();
            };
            window.__mtvFocusContentFromMenu=function(){
                window.__mtvFirstPosterPending=false;
                window.__mtvNativeMenuHoldingFocus=false;
                visibleTargets=null;
                var all=candidates();
                var next=playPage?all.find(function(el){return el.id==='mtv-tv-fullscreen';}):
                    detailPage?newestEpisode(all):
                    searchPage?all.find(function(el){return el.dataset.mtvKind==='search-play';}):
                    all.find(function(el){return el.dataset.mtvKind==='poster';});
                initialFocus=next?setFocus(next):restoreFocus(true);
                if(!initialFocus)refresh();
            };
            window.__mtvFocusPlaybackFullscreen=function(){
                if(!remote||!playPage||window.__mtvNativeMenuHoldingFocus||
                    root.classList.contains('mtv-phone-immersive'))return;
                fitTvPlayback();
                visibleTargets=null;
                var full=candidates().find(function(el){return el.id==='mtv-tv-fullscreen';});
                if(!full){refresh();full=candidates().find(function(el){return el.id==='mtv-tv-fullscreen';});}
                if(full){scrollTopOfPage();initialFocus=setFocus(full);}
            };
            window.__mtvRefreshTv=refresh;
            window.__mtvRestoreTvFocus=function(){
                if(!remote||window.__mtvNativeMenuHoldingFocus)return;
                if(window.__mtvFirstPosterPending){window.__mtvFocusFirstPoster();return;}
                visibleTargets=null;
                if(initialFocus&&restoreFocus(false))return;
                if(!initialFocus&&restoreFocus(true)){initialFocus=true;return;}
                refresh();
            };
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
                if (isDestroyed) return
                if(connectionRecoveryView!=null){showExitDialog();return}
                if (isTvMode && tvFullscreenActive() && tvSpeedMenuOpen) {
                    tvSpeedMenuOpen = false
                    sendTvPlaybackKey("back")
                } else if (customView != null) {
                    playerChromeClient.onHideCustomView()
                } else if (isImmersionMode) {
                    toggleImmersionMode()
                } else if (nativeShell || (isTvMode && messageListenerSupported)) {
                    // Native TV search is an AlertDialog and handles Back itself. No WebView round trip.
                    navigateBack()
                } else {
                    if (backCheckPending) return
                    backCheckPending = true
                    val token = ++backCheckToken
                    val generation = pageGeneration
                    fun complete(closedOverlay: Boolean) {
                        if (!backCheckPending || token != backCheckToken || generation != pageGeneration || isDestroyed) return
                        backCheckPending = false
                        if (!closedOverlay) navigateBack()
                    }
                    val timeout = Runnable { complete(false) }
                    mainHandler.postDelayed(timeout, 500L)
                    webView.evaluateJavascript("""
                        (function(){
                            var overlay=document.getElementById('mtv-search-overlay');
                            if (!overlay || !overlay.classList.contains('open')) return false;
                            var active=document.activeElement;
                            if(active&&overlay.contains(active)&&active.blur)active.blur();
                            var close=document.getElementById('mtv-search-close-btn');
                            if(close)close.click();else overlay.classList.remove('open');
                            return true;
                        })();
                    """.trimIndent()) { result ->
                        mainHandler.removeCallbacks(timeout)
                        complete(result == "true")
                    }
                }
            }
        })
    }

    // Site addresses are origins only. HTTP text is converted before any network use.
    private fun normalizeSiteAddress(raw:String?):String? {
        val value=raw?.trim()?.takeIf{it.isNotEmpty()&&it.length<=2048}?:return null
        return try {
            val u=java.net.URI(if(value.contains("://"))value else "https://"+value)
            val scheme=u.scheme?.lowercase(java.util.Locale.ROOT)?:return null
            val host=u.host?.lowercase(java.util.Locale.ROOT)?:return null
            if(scheme!="https"&&scheme!="http")return null
            val port=if(scheme=="https")443 else 80
            if(u.port!=-1&&u.port!=port)return null
            if(!u.rawAuthority.equals(host,ignoreCase=true)&&!u.rawAuthority.equals(host+":"+port,ignoreCase=true))return null
            if(u.rawUserInfo!=null||u.rawQuery!=null||u.rawFragment!=null||
                u.rawPath.orEmpty() !in setOf("","/","/index.php","/index.php/"))return null
            val labels=host.split('.')
            if(host.length>253||labels.size<2||!labels.last().matches(Regex("[a-z]{2,63}"))||
                labels.any{!it.matches(Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"))})return null
            "https://"+host+"/"
        }catch(_:Exception){null}
    }

    private fun storedSiteUrl():String=normalizeSiteAddress(prefs.getString("site_url",defaultSiteUrl))?:defaultSiteUrl

    // Recreate WebView to register exactly one authorized origin, including the player parent.
    // The pending candidate is passed in Activity state and stored only on a successful HTTPS commit.
    private fun restartWithSite(raw:String){
        val candidate=normalizeSiteAddress(raw)?:return
        if(isFinishing||isDestroyed||requestedSiteUrl!=null)return
        requestedSiteUrl=candidate
        recreate()
    }

    private fun commitSiteAddress(url:String?){
        val candidate=pendingSiteUrl?:return
        if(connectionRecoveryView!=null||firstPartyUrl(url)==null||!isListUrl(url))return
        val previous=storedSiteUrl()
        prefs.edit().putString("site_url",candidate).apply()
        pendingSiteUrl=null
        if(previous!=candidate)android.widget.Toast.makeText(this,"HTTPS 사이트 주소가 저장되었습니다.",android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun requestSiteChange(candidate:String){
        if(isFinishing||isDestroyed||addressChangeDialog?.isShowing==true)return
        val dialog=AlertDialog.Builder(this).setTitle("사이트 주소 변경 감지")
            .setMessage("새 주소가 감지되었습니다.\n\n"+candidate+"\n\n신뢰하는 주소이면 HTTPS로 연결합니다. 연결 성공 후 저장됩니다.")
            .setNegativeButton("취소",null)
            .setPositiveButton("HTTPS로 연결"){_,_->restartWithSite(candidate)}.create()
        addressChangeDialog=dialog
        dialog.setOnDismissListener{if(addressChangeDialog===dialog)addressChangeDialog=null}
        dialog.setOnShowListener{dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()}
        dialog.show()
    }

    private fun showSiteAddressDialog(){
        if(isFinishing||isDestroyed||addressChangeDialog?.isShowing==true)return
        val input=EditText(this).apply{
            setSingleLine(true);inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(targetUrl);setSelection(text.length)
        }
        val box=android.widget.LinearLayout(this).apply{
            orientation=android.widget.LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(4));addView(input)
        }
        val dialog=AlertDialog.Builder(this).setTitle("사이트 주소 변경")
            .setMessage("신뢰하는 사이트 주소만 입력해 주세요. 실제 HTTP 통신은 차단되며 HTTPS 연결 성공 후 저장됩니다.")
            .setView(box).setNegativeButton("취소",null).setPositiveButton("연결",null).create()
        addressChangeDialog=dialog
        dialog.setOnDismissListener{if(addressChangeDialog===dialog)addressChangeDialog=null}
        dialog.setOnShowListener{
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener{
                val candidate=normalizeSiteAddress(input.text.toString())
                if(candidate==null){input.error="올바른 사이트 기본 주소를 입력하세요.";return@setOnClickListener}
                dialog.dismiss();restartWithSite(candidate)
            }
            input.requestFocus()
        }
        dialog.show()
    }

    // Native recovery is independent of DOM, player frame, and WebView feature support.
    private fun showConnectionRecovery(message:String){
        if(isFinishing||isDestroyed||connectionRecoveryView!=null)return
        addressCheckPending=false
        pageGeneration++;injectedGeneration=-1L;backCheckPending=false;backCheckToken++
        mainHandler.removeCallbacksAndMessages(null)
        historyReturnHandler.removeCallbacksAndMessages(null);historyReturnTarget=null
        returnListUrl=null;returnNavigationAt=0L;firstPosterDestination=null;pendingMenuUrl=null
        clearTvPlaybackWait();clearTvRetry();clearListReturnProgress()
        finishLegacyTvMask(legacyTvMaskGeneration)
        if(customView!=null)playerChromeClient.onHideCustomView()
        else if(isImmersionMode){isImmersionMode=false;showSystemBars()}
        immersionRequestPending=false
        tvSpeedMenuOpen=false;playbackPageStartedAt=0L
        updateScreenAwake(null)
        val scroll=android.widget.ScrollView(this).apply{
            isFillViewport=true;setBackgroundColor(Color.BLACK);isFocusable=false
        }
        val panel=android.widget.LinearLayout(this).apply{
            orientation=android.widget.LinearLayout.VERTICAL;gravity=android.view.Gravity.CENTER
            setPadding(dp(24),dp(16),dp(24),dp(16))
        }
        fun line(value:String,size:Float,color:Int){
            panel.addView(android.widget.TextView(this).apply{
                text=value;textSize=size;setTextColor(color);gravity=android.view.Gravity.CENTER
                setPadding(0,dp(8),0,dp(8))
            },android.widget.LinearLayout.LayoutParams(-1,-2))
        }
        line("사이트에 연결할 수 없습니다",22f,Color.WHITE)
        line(message+"\n\n현재 주소: "+targetUrl,15f,Color.LTGRAY)
        val actions=mutableListOf<android.widget.TextView>()
        fun add(label:String,action:()->Unit){
            val button=actionLabel(label,action).apply{isFocusableInTouchMode=true}
            actions.add(button)
            panel.addView(button,android.widget.LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
        }
        add("다시 연결"){restartWithSite(targetUrl)}
        add("사이트 주소 변경"){showSiteAddressDialog()}
        add("설정 / 앱 업데이트"){showSettings()}
        if(targetUrl!=storedSiteUrl())add("기존 주소로 돌아가기"){restartWithSite(storedSiteUrl())}
        add("앱 종료"){showExitDialog()}
        actions.forEachIndexed{i,v->
            v.nextFocusUpId=actions[(i-1).coerceAtLeast(0)].id
            v.nextFocusDownId=actions[(i+1).coerceAtMost(actions.lastIndex)].id
            v.nextFocusLeftId=v.id;v.nextFocusRightId=v.id
        }
        scroll.addView(panel,FrameLayout.LayoutParams(-1,-1))
        connectionRecoveryView=scroll
        webView.visibility=View.INVISIBLE
        rootLayout.addView(scroll,FrameLayout.LayoutParams(-1,-1))
        webView.stopLoading()
        if(isTvMode||sideLayout)actions.first().requestFocus()
    }

    private fun firstPartyUrl(url:String?):Uri? {
        if(url.isNullOrBlank()||url.length>4096)return null
        return try {
            val parsed=java.net.URI(url)
            // Match the full authority (not a substring or a decoded host); reject
            // user-info, ambiguous hosts, non-standard ports and malformed URLs.
            if(parsed.scheme.equals("https",ignoreCase=true) &&
                (parsed.rawAuthority.equals(siteHost,ignoreCase=true) ||
                 parsed.rawAuthority.equals(siteHost+":443",ignoreCase=true)) &&
                parsed.host.equals(siteHost,ignoreCase=true) && parsed.rawUserInfo==null)
                Uri.parse(url) else null
        } catch(_:java.net.URISyntaxException){null}
    }

    private fun allowedFrameNavigation(u:Uri):Boolean {
        return when(u.scheme?.lowercase(java.util.Locale.ROOT)){
            "https" -> !u.host.isNullOrBlank() && u.userInfo==null && (u.port==-1||u.port==443)
            "about" -> u.toString() in setOf("about:blank","about:srcdoc")
            "blob","data" -> true // browser-local player documents; no external app launch
            else -> false
        }
    }

    private fun showBlockedNavigation(){
        if(!isDestroyed&&!appStopped)
            android.widget.Toast.makeText(this,"안전을 위해 외부 페이지 이동을 차단했습니다.",android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun guardMainFrame(view:WebView?,url:String?):Boolean {
        if(connectionRecoveryView!=null)return false
        if(firstPartyUrl(url)!=null)return true
        if(isDestroyed||appStopped)return false
        val candidate=if(addressCheckPending)normalizeSiteAddress(url) else null
        showConnectionRecovery("보안을 위해 허용되지 않은 사이트 연결을 차단했습니다.")
        if(candidate!=null&&candidate!=targetUrl)requestSiteChange(candidate)
        return false
    }

    private fun samePage(a:String?,b:String?):Boolean {
        val x=firstPartyUrl(a)?:return false
        val y=firstPartyUrl(b)?:return false
        return x.buildUpon().fragment(null).build()==y.buildUpon().fragment(null).build()||
            (isHomeUrl(a)&&isHomeUrl(b))
    }
    private fun isHomeUrl(url: String?): Boolean {
        val u=firstPartyUrl(url)?:return false
        return u.query.isNullOrEmpty()&&(u.path.orEmpty() in setOf("/","/index.php","/index.php/",""))
    }
    private fun isSearchUrl(url:String?):Boolean {
        val u=firstPartyUrl(url)?:return false
        return Regex("^/(?:index[.]php/)?vod/search(?:/|[.]html|$)").containsMatchIn(u.path.orEmpty())
    }
    private fun isListUrl(url: String?): Boolean {
        if(isHomeUrl(url))return true
        val u=firstPartyUrl(url)?:return false
        return Regex("^/(?:index[.]php/)?vod/(?:show|type|search|index)(?:/|[.]html|$)").containsMatchIn(u.path.orEmpty())
    }
    private fun commitRoute(url:String?){
        if(url.isNullOrBlank())return
        mainPageUrl=url
        if(isListUrl(url)){
            browseUrl=url
            if(isHomeUrl(url))browseCategory="홈" else browseCategory=activeCategory
            if(isTvMode){
                // The committed main-frame page must match the browser's actual current item.
                val history=webView.copyBackForwardList()
                val item=history.currentItem
                if(item!=null&&samePage(item.url,url)){
                    browseHistoryIndex=history.currentIndex
                    browseHistoryUrl=url
                }else{browseHistoryIndex=-1;browseHistoryUrl=null}
            }
        }
        if(returnListUrl!=null&&samePage(returnListUrl,url)){
            // Keep restoringListGeneration for UI installation even after unlocking Back.
            returnListUrl=null;returnNavigationAt=0L
        }
    }
    private fun prepareCachedListReturn(url:String?) {
        if(historyReturnTarget==null||!samePage(historyReturnTarget,url))return
        historyReturnHandler.removeCallbacksAndMessages(null)
        historyReturnTarget=null
        pageGeneration++
        injectedGeneration=-1L
        restoringListGeneration=pageGeneration
        holdMenuFocus=false
        playbackPageStartedAt=0L
    }

    private fun verifiedListHistoryOffset(dest:String,current:String?):Int? {
        if(!isTvMode||!isVodPlayUrl(current)||isSearchUrl(dest)||!samePage(browseHistoryUrl,dest))return null
        val history=webView.copyBackForwardList()
        val currentIndex=history.currentIndex
        val index=browseHistoryIndex
        if(index<0||index>=currentIndex||index>=history.size)return null
        if(!samePage(history.currentItem?.url,current)||!samePage(history.getItemAtIndex(index)?.url,dest))return null
        // Jump directly to the exact recorded list entry. Never take a blind one-step Back
        // through episode/iframe history. Search POST and uncertain records use explicit loads.
        val offset=index-currentIndex
        return offset.takeIf{webView.canGoBackOrForward(it)}
    }

    private fun navigateBack() {
        val now=android.os.SystemClock.elapsedRealtime()
        if(returnListUrl!=null&&now-returnNavigationAt<8000L)return
        if(fullscreenExitAt>0L&&now-fullscreenExitAt<250L)return
        if(lastBackNavigationAt>0L&&now-lastBackNavigationAt<450L)return
        // mainPageUrl is set by main-frame callbacks, never by the iframe's history.
        val current=mainPageUrl?:webView.url
        if(isHomeUrl(current)){
            // Only the confirmed Home screen requests exit. Fullscreen/overlays are handled first.
            showExitDialog()
            return
        }
        val retryReturn=tvRetryAttempt!=null
        clearTvRetry()
        clearListReturnProgress()
        lastBackNavigationAt=now
        firstPosterDestination=null
        backNavigationStartedAt=if(isTvMode)now else 0L
        backPageVisible=false
        val fromPlayback=isVodPlayUrl(current)
        // Page age is a conservative proxy for long viewing; keep the verified history
        // path for short sessions, but avoid restoring a potentially heavy renderer history
        // entry after 5 minutes or when leaving a failed retry.
        val longTvReturn=isTvMode&&fromPlayback&&playbackPageStartedAt>0L&&now-playbackPageStartedAt>=300000L
        val directTvReturn=isTvMode&&fromPlayback&&(longTvReturn||retryReturn)
        val fromDetail=watchUrl(current.orEmpty(),"detail")!=null
        val fromWork=fromPlayback||fromDetail
        val previous=browseUrl?.takeIf{isListUrl(it)}
        val dest=if(fromWork)previous?:menuLinks[activeCategory]?.takeIf{isListUrl(it)}?:targetUrl else targetUrl
        backMetricDestination=if(isTvMode)dest else null
        if(isTvMode){
            logTvPerf("back accepted; playback="+fromPlayback+"; page age="+(if(playbackPageStartedAt>0L)now-playbackPageStartedAt else 0L)+"ms")
            if(fromPlayback)sampleTvMemory("before-back")
        }
        if(fromPlayback){
            clearTvPlaybackWait()
            // Stop current playback and navigate main frame in the same Back operation.
            webView.evaluateJavascript("window.__mtvLeavePlayer ? window.__mtvLeavePlayer() : (window.__mtvPauseMedia && window.__mtvPauseMedia());",null)
        }
        returnListUrl=dest;returnNavigationAt=now;restoreReturnContent=fromWork
        if(fromWork){
            activeCategory=if(isHomeUrl(dest))"홈" else browseCategory
            holdMenuFocus=false
            if(isTvMode)webView.requestFocus()
        }else{
            activeCategory="홈"
            if(nativeShell&&isTvMode)nativeMenuFocus()
        }
        updateChrome(dest)
        if(directTvReturn){
            startListReturnProgress(dest)
            logTvPerf("back direct list route; long-view="+longTvReturn+"; retry="+retryReturn)
            webView.stopLoading()
        }
        val offset=if(fromPlayback&&!directTvReturn)verifiedListHistoryOffset(dest,current) else null
        if(offset!=null){
            historyReturnTarget=dest
            logTvPerf("back verified list history offset="+offset)
            try{
                webView.goBackOrForward(offset)
                logTvPerf("back history dispatched: "+(android.os.SystemClock.elapsedRealtime()-now)+"ms")
                // Do not race a legitimate slow load: fallback only if no main-frame
                // start/commit/finish acknowledged the requested history restoration.
                historyReturnHandler.postDelayed({
                    if(!isDestroyed&&!appStopped&&samePage(historyReturnTarget,dest)){
                        if(samePage(webView.url,dest)){
                            prepareCachedListReturn(dest)
                            commitRoute(dest);updateScreenAwake(dest);updateChrome(dest)
                            installPageUi(dest);refreshPageUi();restoreTvFocus()
                        }else{
                            historyReturnTarget=null
                            logTvPerf("back history no acknowledgement; explicit list fallback")
                            webView.loadUrl(dest)
                        }
                    }
                },2200L)
                return
            }catch(e:Exception){historyReturnTarget=null}
        }
        // Keep the established explicit list routing and POST restoration fallback.
        if(isTvMode)logTvPerf("back explicit list load")
        val post=searchPostData
        if(fromWork&&post!=null&&isSearchUrl(dest)&&samePage(searchPostUrl,dest))webView.postUrl(dest,post)
        else {addressCheckPending=isListUrl(dest);webView.loadUrl(dest)}
        if(isTvMode)logTvPerf("back load dispatched: "+(android.os.SystemClock.elapsedRealtime()-now)+"ms")
    }

    private fun sampleTvMemory(stage:String) {
        if(!isTvMode)return
        // Sample away from the UI thread; host JVM and system available RAM only (not renderer PSS).
        Thread {
            try {
                val am=getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val m=android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(m)
                val rt=Runtime.getRuntime()
                logTvPerf("memory "+stage+": systemAvailableMiB="+(m.availMem/1048576L)+
                    ", lowMemory="+m.lowMemory+", appHeapMiB="+((rt.totalMemory()-rt.freeMemory())/1048576L))
            }catch(_:Exception){}
        }.start()
    }

    private fun listScrollScript():String = """
        (function(){
            if(window!==window.top||location.origin!=='$siteOrigin'||window.__mtvListScroll)return;
            var path=location.pathname;
            if(path!=='/'&&path!=='/index.php'&&path!=='/index.php/'&&!/^\/(?:index[.]php\/)?vod\/(?:show|type|search|index)(?:\/|[.]html|$)/.test(path))return;
            window.__mtvListScroll=true;
            var key='mtv-list-scroll-v24',name=path+location.search,restored=false;
            function save(){
                try{
                    var rows=JSON.parse(sessionStorage.getItem(key)||'[]');
                    rows=rows.filter(function(x){return x[0]!==name;});
                    rows.unshift([name,Math.max(0,window.scrollY||0)]);
                    sessionStorage.setItem(key,JSON.stringify(rows.slice(0,20)));
                }catch(e){}
            }
            window.addEventListener('pagehide',save);
            document.addEventListener('click',function(e){
                if(e.target&&e.target.closest&&e.target.closest('a[href*="/vod/detail/"],a[href*="/vod/play/"]'))save();
            },true);
            window.__mtvRestoreListScroll=function(){
                if(restored||!window.__mtvReturningToList)return;
                try{
                    var rows=JSON.parse(sessionStorage.getItem(key)||'[]'),row=rows.find(function(x){return x[0]===name;});
                    if(!row){restored=true;return;}
                    window.scrollTo(0,Math.max(0,Number(row[1])||0));
                    if(Math.abs((window.scrollY||0)-Number(row[1]))<8||document.readyState==='complete')restored=true;
                }catch(e){}
            };
        })();
    """.trimIndent()

    override fun onStart() {
        super.onStart()
        appStopped = false
        if(nativeShell){chromeHandler.removeCallbacks(clockTick);chromeHandler.post(clockTick)}
        if (::webView.isInitialized && !isDestroyed) {
            updateScreenAwake(webView.url)
            webView.onResume()
            syncTabletPlaybackLayout()
            refreshPageUi()
        }
    }

    override fun onStop() {
        if (isTvMode && tvSpeedMenuOpen && tvFullscreenActive()) sendTvPlaybackKey("back")
        appStopped = true
        clearTvPlaybackWait()
        clearTvRetry()
        clearListReturnProgress()
        finishLegacyTvMask(legacyTvMaskGeneration)
        firstPosterDestination=null
        updater.onStop()
        historyReturnHandler.removeCallbacksAndMessages(null)
        if(historyReturnTarget!=null){historyReturnTarget=null;returnListUrl=null;returnNavigationAt=0L}
        chromeHandler.removeCallbacksAndMessages(null)
        settingsDialog?.dismiss()
        tvSearchDialog?.dismiss()
        if (isTvMode) {
            tvSearchDialog?.dismiss()
            tvSpeedMenuOpen = false
        }
        watchHistoryDialog?.dismiss()
        watchHistoryDialog = null
        backCheckPending = false
        backCheckToken++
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
        addressChangeDialog?.dismiss();addressChangeDialog=null
        clearTvPlaybackWait()
        clearTvRetry()
        clearListReturnProgress()
        legacyTvHandler.removeCallbacksAndMessages(null)
        updater.close()
        historyReturnHandler.removeCallbacksAndMessages(null)
        chromeHandler.removeCallbacksAndMessages(null)
        settingsDialog?.dismiss()
        tvSearchDialog?.dismiss()
        tvSearchDialog = null
        watchHistoryDialog?.dismiss()
        watchHistoryDialog = null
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
        if(connectionRecoveryView!=null)return super.dispatchKeyEvent(event)
        if (tvFullscreenActive() && documentStartSupported && (!legacyTvWebView||tvPlayerBridgeReady)) {
            val key = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "center"
                KeyEvent.KEYCODE_DPAD_LEFT -> "left"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
                KeyEvent.KEYCODE_DPAD_UP -> "up"
                KeyEvent.KEYCODE_DPAD_DOWN -> "down"
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "center"
                KeyEvent.KEYCODE_MEDIA_PLAY -> "play"
                KeyEvent.KEYCODE_MEDIA_PAUSE -> "pause"
                else -> null
            }
            if (key != null) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount == 0) sendTvPlaybackKey(key)
                    else if ((key == "left" || key == "right") && event.repeatCount % 3 == 0)
                        sendTvPlaybackKey(key + "-repeat")
                } else if (event.action == KeyEvent.ACTION_UP && (key == "left" || key == "right")) {
                    sendTvPlaybackKey("seek-commit")
                }
                return true
            }
        }
        if (isTvMode && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT && !isVodPlayUrl(webView.url)) {
                val now = android.os.SystemClock.uptimeMillis()
                val delay = (now - event.eventTime).coerceAtLeast(0L)
                if ((lastMenuKeyAt > 0L && now - lastMenuKeyAt >= 60_000L) || delay >= 200L) logTvPerf("menu key dispatch: " + delay + "ms")
                lastMenuKeyAt = now
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> if (isVodPlayUrl(webView.url) || customView != null || isImmersionMode) {
                    triggerFullscreenFromButton()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (isVodPlayUrl(webView.url) && (!legacyTvWebView||tvPlayerBridgeReady)) {
                    webView.evaluateJavascript("window.__mtvTogglePlayback && window.__mtvTogglePlayback();", null)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

}
