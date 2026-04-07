package com.myaccountbook.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.*
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var splashView: LinearLayout
    private lateinit var splashBar: View
    private var barAnimator: ValueAnimator? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView    = findViewById(R.id.webView)
        splashView = findViewById(R.id.splashView)
        splashBar  = findViewById(R.id.splashBar)

        webView.setBackgroundColor(Color.parseColor("#364B6D"))
        window.decorView.setBackgroundColor(Color.parseColor("#364B6D"))

        // 로딩바 서서히 채우기 (0→80% 동안, 페이지 완료 시 100%)
        val barWidth = resources.displayMetrics.density * 180  // 180dp in px
        barAnimator = ValueAnimator.ofFloat(0f, barWidth * 0.8f).apply {
            duration = 2500
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                splashBar.layoutParams.width = v.toInt()
                splashBar.requestLayout()
            }
            start()
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {}
            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript("""
                    (function(){
                        var header = document.getElementById('appHeader');
                        var strip  = document.getElementById('sumStrip');
                        var nav    = document.getElementById('monthNav');
                        var cols   = document.getElementById('sumCols');
                        if (!header || !strip || !nav || !cols) return;
                        header.style.paddingBottom = '';
                        strip.style.marginTop      = '0';
                        strip.style.zIndex         = '90';
                        strip.style.background              = '#364B6D';
                        strip.style.borderBottomLeftRadius  = '20px';
                        strip.style.borderBottomRightRadius = '20px';
                        strip.style.overflow                = 'hidden';
                        nav.style.background    = 'transparent';
                        nav.style.paddingTop    = '6px';
                        nav.style.paddingBottom = '10px';
                        nav.style.marginTop     = '0';
                        cols.style.marginTop  = '0';
                        cols.style.background = 'linear-gradient(to bottom, transparent 35px, #F8FAFC 35px)';
                    })();
                """.trimIndent(), null)

                // 로딩바 100% 채우고 스플래시 페이드아웃
                barAnimator?.cancel()
                val barWidth = resources.displayMetrics.density * 180
                ObjectAnimator.ofFloat(splashBar, "scaleX", 1f).apply {
                    splashBar.layoutParams.width = barWidth.toInt()
                    splashBar.requestLayout()
                }
                splashView.animate()
                    .alpha(0f)
                    .setStartDelay(300)
                    .setDuration(500)
                    .withEndAction { splashView.visibility = View.GONE }
                    .start()
            }
        }

        webView.webChromeClient = WebChromeClient()
        webView.loadUrl("https://smart-account-book.infinityfreeapp.com/public/")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack()
                else finish()
            }
        })
    }
}
