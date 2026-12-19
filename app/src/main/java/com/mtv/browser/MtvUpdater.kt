package com.mtv.browser

import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Native, user-initiated updater. Website JavaScript cannot invoke any of its methods.
 * Only this project's published GitHub Release is an update source.
 */
internal class MtvUpdater(private val activity: AppCompatActivity, private val tv: Boolean) {
    data class Release(val tag:String, val version:String, val code:Long, val asset:String, val size:Long, val sha256:String, val signerSha256:String)
    data class Check(val message:String, val release:Release?=null)

    private val repo="hhyk-627/mtv-browser"
    private val maxApkBytes=100L*1024*1024
    private val worker=Executors.newSingleThreadExecutor()
    private val generation=AtomicLong()
    private var progress:AlertDialog?=null
    @Volatile private var closed=false
    private val tagPattern=Regex("^v[0-9]{1,4}[.][0-9]{1,4}[.][0-9]{1,6}$")
    private val shaPattern=Regex("^[0-9a-f]{64}$")
    private val directory get()=File(activity.cacheDir,"mtv-updates")
    private val updateFilePattern=Regex("^mtv-v([0-9]+)-[^/]+[.]apk$")
    private val oldFileAge=24L*60*60*1000

    // Remove only completed/obsolete versioned downloads or stale temporary files.
    // Never delete an APK for a newer version while Android's installer may be reading it.
    private fun cleanupOldDownloads() {
        val installedCode=versionCode(activity.packageManager.getPackageInfo(activity.packageName,0))
        val now=System.currentTimeMillis()
        directory.listFiles()?.filter { file ->
            if(!file.isFile || !file.name.startsWith("mtv-") || !file.name.endsWith(".apk")) false
            else {
                val code=updateFilePattern.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull()
                (code!=null&&code<=installedCode)||now-file.lastModified()>oldFileAge
            }
        }?.forEach{it.delete()}
    }

    fun cleanupAfterInstall() {
        if(!closed)worker.execute{try{cleanupOldDownloads()}catch(_:Exception){/* retry on next check */}}
    }

    private fun alive(token:Long)=!closed && generation.get()==token
    private fun uiAlive(token:Long)=alive(token)&&!activity.isFinishing&&!activity.isDestroyed
    private fun requireActive(token:Long) { if(!alive(token)||Thread.currentThread().isInterrupted)throw IOException("cancelled") }

    @Suppress("DEPRECATION")
    private fun versionCode(info:PackageInfo):Long =
        if(Build.VERSION.SDK_INT>=28)info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signatureFlags() =
        if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun fingerprints(info:PackageInfo):Set<String> {
        val signatures=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map{hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))}.toSet()
    }

    private fun hex(bytes:ByteArray)=bytes.joinToString(""){ "%02x".format(it.toInt() and 255) }

    private fun assetUrl(tag:String,name:String)="https://github.com/$repo/releases/download/$tag/$name"

    // The initial endpoint is fixed. Redirects may only address GitHub-operated asset hosts.
    // No credentials, cookies, or website-supplied URLs are used.
    private fun connect(start:String, token:Long, api:Boolean=false):HttpURLConnection {
        var address=URL(start)
        val allowed=if(api)setOf("api.github.com") else setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com","releases.githubusercontent.com")
        repeat(6){
            requireActive(token)
            if(address.protocol!="https"||address.host !in allowed||address.userInfo!=null||(address.port!=-1&&address.port!=443))
                throw IOException("unexpected download address")
            val conn=address.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects=false
            conn.connectTimeout=12000
            conn.readTimeout=15000
            conn.setRequestProperty("User-Agent","MTV-Android")
            if(api)conn.setRequestProperty("Accept","application/vnd.github+json")
            try {
                val code=conn.responseCode
                if(code in setOf(301,302,303,307,308)){
                    if(api)throw IOException("unexpected API redirect")
                    val next=conn.getHeaderField("Location")?:throw IOException("missing redirect")
                    address=URL(address,next)
                    conn.disconnect()
                }else return conn
            }catch(e:Exception){conn.disconnect();throw e}
        }
        throw IOException("too many redirects")
    }

    private fun readJson(url:String, token:Long, api:Boolean, limit:Int):JSONObject? {
        val conn=connect(url,token,api)
        try {
            if(conn.responseCode==404&&api)return null
            if(conn.responseCode!=200)throw IOException("HTTP "+conn.responseCode)
            val buffer=ByteArray(8192)
            val result=java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                while(true){
                    requireActive(token)
                    val n=input.read(buffer)
                    if(n<0)break
                    if(result.size()+n>limit)throw IOException("metadata is too large")
                    result.write(buffer,0,n)
                }
            }
            return JSONObject(result.toString("UTF-8"))
        }finally{conn.disconnect()}
    }

    private fun checkRelease(token:Long):Check {
        val json=readJson("https://api.github.com/repos/$repo/releases/latest",token,true,1024*1024)
            ?:return Check("최신 버전  정식 배포 없음")
        val tag=json.optString("tag_name")
        if(!tagPattern.matches(tag)||json.optBoolean("draft",true)||json.optBoolean("prerelease",true))
            return Check("최신 버전  배포 정보 확인 실패")
        val version=tag.removePrefix("v")
        val asset="MTV-$tag.apk"
        val assets=json.optJSONArray("assets")?:return Check("최신 버전  $version (설치 파일 없음)")
        fun listed(name:String):Boolean {
            for(i in 0 until assets.length()){
                val a=assets.optJSONObject(i)?:continue
                if(a.optString("name")==name&&a.optString("browser_download_url")==assetUrl(tag,name)&&a.optString("state")=="uploaded")return true
            }
            return false
        }
        if(!listed("mtv-update.json")||!listed(asset))return Check("최신 버전  $version (설치 파일 준비 중)")
        val metadata=readJson(assetUrl(tag,"mtv-update.json"),token,false,16*1024)
            ?:throw IOException("missing update metadata")
        val code=metadata.optLong("versionCode",-1)
        val size=metadata.optLong("size",-1)
        val sha=metadata.optString("sha256")
        val signer=metadata.optString("signerSha256")
        if(metadata.optString("versionName")!=version||metadata.optString("package")!=activity.packageName||
            metadata.optString("apk")!=asset||code !in 1L..2100000000L||size !in 1L..maxApkBytes||!shaPattern.matches(sha)||!shaPattern.matches(signer))
            throw IOException("invalid update metadata")
        val installed=activity.packageManager.getPackageInfo(activity.packageName,signatureFlags())
        if(code<=versionCode(installed))return Check("최신 버전  $version · 현재 최신 상태")
        if(fingerprints(installed)!=setOf(signer))
            return Check("최신 버전  $version · 설치된 앱과 배포 서명이 다릅니다.")
        return Check("최신 버전  $version · 업데이트 가능",Release(tag,version,code,asset,size,sha,signer))
    }

    fun check(callback:(Check)->Unit) {
        if(closed)return
        val token=generation.incrementAndGet()
        worker.execute{
            val result=try{
                try{cleanupOldDownloads()}catch(_:Exception){/* cleanup is best effort */}
                checkRelease(token)
            }catch(_:Exception){Check("최신 버전  확인 실패 · 인터넷 연결을 확인하세요.")}
            activity.runOnUiThread{if(uiAlive(token))callback(result)}
        }
    }

    fun confirmDownload(release:Release) {
        if(closed||progress?.isShowing==true)return
        val d=AlertDialog.Builder(activity).setTitle("MTV 업데이트")
            .setMessage("V"+release.version+"을 다운로드하고 설치할까요?\n기존 시청기록과 설정은 동일한 서명의 업데이트일 때 유지됩니다.")
            .setNegativeButton("취소",null)
            .setPositiveButton("다운로드"){_,_-> 
                if(Build.VERSION.SDK_INT>=26&&!activity.packageManager.canRequestPackageInstalls()){
                    askInstallPermission()
                }else download(release)
            }.create()
        d.setOnShowListener{if(tv)d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()}
        d.show()
    }

    private fun askInstallPermission(){
        val d=AlertDialog.Builder(activity).setTitle("앱 설치 허용")
            .setMessage("최초 1회 Android 설정에서 MTV의 '알 수 없는 앱 설치 허용'을 켜야 합니다. 허용 후 MTV 설정에서 최신 버전을 확인하고 업데이트를 다시 선택하세요.")
            .setNegativeButton("취소",null)
            .setPositiveButton("설정 열기"){_,_->
                try{activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.packageName)))}
                catch(_:Exception){message("이 기기에서는 설치 권한 설정을 직접 열어야 합니다.")}
            }.create()
        d.setOnShowListener{if(tv)d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()}
        d.show()
    }

    private fun verifyApk(file:File, release:Release){
        val pm=activity.packageManager
        val candidate=pm.getPackageArchiveInfo(file.absolutePath,signatureFlags())?:throw IOException("APK 확인 실패")
        val installed=pm.getPackageInfo(activity.packageName,signatureFlags())
        if(candidate.packageName!=activity.packageName||versionCode(candidate)!=release.code||
            candidate.versionName!=release.version||versionCode(candidate)<=versionCode(installed))
            throw IOException("APK 패키지 또는 버전 정보가 일치하지 않습니다.")
        val old=fingerprints(installed)
        val next=fingerprints(candidate)
        if(old!=setOf(release.signerSha256)||next!=old)
            throw SignatureMismatch()
    }

    private class SignatureMismatch:IOException()

    private fun download(release:Release){
        if(closed||progress?.isShowing==true)return
        val token=generation.incrementAndGet()
        val content=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;val n=(20*resources.displayMetrics.density).toInt();setPadding(n,n,n,n)}
        val label=TextView(activity).apply{text="다운로드 준비 중";textSize=16f}
        val bar=ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;isIndeterminate=false}
        content.addView(label);content.addView(bar)
        val dialog=AlertDialog.Builder(activity).setTitle("MTV "+release.version).setView(content)
            .setNegativeButton("취소"){_,_->generation.incrementAndGet()}.create()
        dialog.setOnCancelListener{generation.incrementAndGet()}
        dialog.setOnDismissListener{if(progress===dialog)progress=null}
        progress=dialog
        dialog.setOnShowListener{if(tv)dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()}
        dialog.show()
        worker.execute{
            var tmp:File?=null
            try{
                requireActive(token)
                val dir=directory
                if(!dir.exists()&&!dir.mkdirs())throw IOException("저장 공간 준비 실패")
                // The serial worker never deletes its active download.
                try{cleanupOldDownloads()}catch(_:Exception){/* cleanup is best effort */}
                val file=File.createTempFile("mtv-v"+release.code+"-",".apk",dir)
                tmp=file
                val digest=MessageDigest.getInstance("SHA-256")
                val conn=connect(assetUrl(release.tag,release.asset),token)
                try{
                    if(conn.responseCode!=200)throw IOException("HTTP "+conn.responseCode)
                    val length=conn.getHeaderField("Content-Length")?.toLongOrNull()
                    if(length!=null&&length!=release.size)throw IOException("APK size differs")
                    var total=0L
                    var shown=-1
                    conn.inputStream.use{input->
                        file.outputStream().use{out->
                            val buffer=ByteArray(64*1024)
                            while(true){
                                requireActive(token)
                                val n=input.read(buffer)
                                if(n<0)break
                                total+=n
                                if(total>release.size||total>maxApkBytes)throw IOException("APK size exceeds limit")
                                digest.update(buffer,0,n);out.write(buffer,0,n)
                                val percent=(total*100/release.size).toInt()
                                if(percent!=shown){shown=percent;activity.runOnUiThread{if(uiAlive(token)&&dialog.isShowing){bar.progress=percent;label.text="다운로드 "+percent+"%"}}}
                            }
                        }
                    }
                    if(total!=release.size||hex(digest.digest())!=release.sha256)throw IOException("APK hash differs")
                }finally{conn.disconnect()}
                requireActive(token)
                activity.runOnUiThread{if(uiAlive(token)&&dialog.isShowing)label.text="서명 및 버전 확인 중…"}
                verifyApk(file,release)
                requireActive(token)
                activity.runOnUiThread{
                    if(!uiAlive(token)){file.delete();return@runOnUiThread}
                    dialog.dismiss()
                    install(file)
                }
                tmp=null // ownership transferred to installer/UI
            }catch(e:Exception){
                tmp?.delete()
                val result=if(e is SignatureMismatch)
                    "현재 앱과 배포 APK의 서명이 다릅니다. 기존 앱을 자동 삭제하지 않습니다. 최초 정식 설치 방법을 확인하세요."
                else "다운로드 또는 APK 검증에 실패했습니다. 다시 시도하세요."
                activity.runOnUiThread{if(uiAlive(token)){dialog.dismiss();message(result)}}
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun install(file:File){
        if(Build.VERSION.SDK_INT>=26&&!activity.packageManager.canRequestPackageInstalls()){
            file.delete();askInstallPermission();return
        }
        try{
            val uri=FileProvider.getUriForFile(activity,activity.packageName+".updates",file)
            val intent=Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData=android.content.ClipData.newRawUri("MTV update",uri)
            activity.startActivity(intent) // Android's own confirmation UI; never silent install.
        }catch(_:Exception){file.delete();message("시스템 설치 프로그램을 열 수 없습니다.")}
    }

    private fun message(s:String){
        if(!activity.isFinishing&&!activity.isDestroyed)
            AlertDialog.Builder(activity).setTitle("MTV 업데이트").setMessage(s).setPositiveButton("확인",null).show()
    }

    fun onStop(){
        generation.incrementAndGet()
        progress?.dismiss();progress=null
    }
    fun close(){
        if(closed)return
        closed=true
        onStop()
        worker.shutdownNow()
    }
}
