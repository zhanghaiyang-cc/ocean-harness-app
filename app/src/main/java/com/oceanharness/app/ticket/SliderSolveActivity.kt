package com.oceanharness.app.ticket

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import kotlin.random.Random

/**
 * 滑块透明承载页：加载阿里 nc.js（appkey/scene 按 2026-11-19 候补页抓包），
 * 向 WebView 注入拟人 MotionEvent 轨迹（加速-减速+抖动+末端过冲），DOM 事件 isTrusted=true。
 * 页面近乎全透明且不拦截用户触摸；求解完成即销毁。
 */
class SliderSolveActivity : Activity() {

    companion object {
        const val EXTRA_TOKEN = "nc_token"
        private const val MAX_ATTEMPTS = 3
        private const val PAGE_TIMEOUT_MS = 20_000L
    }

    private lateinit var webView: WebView
    private val handler = Handler(Looper.getMainLooper())
    private var token = ""
    private var attempts = 0
    private var finished = false

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = intent.getStringExtra(EXTRA_TOKEN).orEmpty()
        if (token.isBlank()) {
            finish()
            return
        }
        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.useWideViewPort = false
        webView.settings.loadWithOverviewMode = false
        webView.alpha = 0.01f
        webView.addJavascriptInterface(Bridge(), "OceanBridge")
        webView.webViewClient = WebViewClient()
        setContentView(webView)
        val safeToken = token.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        webView.loadDataWithBaseURL("https://kyfw.12306.cn/", pageHtml(safeToken), "text/html", "utf-8", null)
        handler.postDelayed({ fail() }, PAGE_TIMEOUT_MS)
    }

    private fun pageHtml(safeToken: String): String = """
        <!DOCTYPE html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
        <script src="https://g.alicdn.com/sd/ncpc/nc.js?t=2019121212"
            onload="boot()" onerror="OceanBridge.onError('load')"></script>
        </head><body style="margin:0">
        <div id="nc_box" style="width:320px;margin:40px auto"></div>
        <script>
        var nc=null;
        function reportRect(){
          var scale=document.querySelector('.nc_scale');
          var btn=document.querySelector('.btn_slide');
          if(!scale||!btn){OceanBridge.onError('dom');return;}
          var s=scale.getBoundingClientRect(),b=btn.getBoundingClientRect();
          OceanBridge.onReady(JSON.stringify({sx:b.left+b.width/2,sy:b.top+b.height/2,ex:s.right-b.width/2}));
        }
        function boot(){
          nc=new noCaptcha({renderTo:'#nc_box',appkey:'FFFF0N000000000085DE',scene:'nc_login',
            token:'$safeToken',customWidth:298,trans:{key1:'code0'},elementID:['usernameID'],
            is_Opt:0,language:'cn',isEnabled:true,timeout:3000,times:5,apimap:{},
            callback:function(data){OceanBridge.onPass(data.csessionid||'',data.sig||'');},
            error:function(){OceanBridge.onError('nc');}});
          setTimeout(reportRect,800);
        }
        function resetNc(){if(nc){nc.reset();setTimeout(reportRect,800);}}
        </script></body></html>
    """.trimIndent()

    inner class Bridge {
        @JavascriptInterface
        fun onReady(json: String) {
            handler.post { runCatching { startDrag(JSONObject(json)) } }
        }

        @JavascriptInterface
        fun onPass(sessionId: String, sig: String) {
            handler.post { succeed(sessionId, sig) }
        }

        @JavascriptInterface
        fun onError(tag: String) {
            handler.post { retryOrFail() }
        }
    }

    private fun startDrag(rect: JSONObject) {
        if (finished) return
        val sx = rect.getDouble("sx").toFloat()
        val sy = rect.getDouble("sy").toFloat()
        val ex = rect.getDouble("ex").toFloat()
        val distance = ex - sx
        if (distance <= 0) {
            retryOrFail()
            return
        }
        val duration = Random.nextLong(700, 1300)
        val steps = Random.nextInt(35, 55)
        val downTime = SystemClock.uptimeMillis()
        dispatch(MotionEvent.ACTION_DOWN, sx, sy, downTime)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val eased = if (t < 0.5f) 2 * t * t else 1 - (-2 * t + 2) * (-2 * t + 2) / 2f
            var x = sx + distance * eased
            if (t > 0.85f) x += (t - 0.85f) / 0.15f * 6f
            if (i == steps) x = ex
            val y = sy + Random.nextFloat() * 2f - 1f
            handler.postDelayed(
                { dispatch(MotionEvent.ACTION_MOVE, x, y, downTime) },
                (duration * t).toLong(),
            )
        }
        handler.postDelayed(
            { dispatch(MotionEvent.ACTION_UP, ex, sy, downTime) },
            duration + Random.nextLong(30, 120),
        )
    }

    private fun dispatch(action: Int, x: Float, y: Float, downTime: Long) {
        if (finished) return
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        runCatching { webView.dispatchTouchEvent(event) }
        event.recycle()
    }

    private fun retryOrFail() {
        if (finished) return
        attempts++
        if (attempts >= MAX_ATTEMPTS) {
            fail()
            return
        }
        webView.evaluateJavascript("resetNc()", null)
    }

    private fun succeed(sessionId: String, sig: String) {
        if (finished) return
        finished = true
        NcSliderSolver.complete(token, NcSliderSolver.Pass(sessionId, sig))
        finish()
    }

    private fun fail() {
        if (finished) return
        finished = true
        NcSliderSolver.complete(token, null)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (!finished) NcSliderSolver.complete(token, null)
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }
}