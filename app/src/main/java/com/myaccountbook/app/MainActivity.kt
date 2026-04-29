package com.myaccountbook.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.graphics.drawable.GradientDrawable
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.webkit.*
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import android.webkit.JavascriptInterface
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var splashView: android.view.ViewGroup
    private lateinit var splashSymbol: ImageView
    private lateinit var splashTitle: TextView
    private lateinit var splashSubtitle: TextView
    private lateinit var dotsLayout: android.view.ViewGroup
    private val dotAnimators = mutableListOf<ObjectAnimator>()

    private var storedStatusBarPx = 28
    private var storedNavBarPx = 0
    private var splashStartTime = 0L

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null
    private val FILE_CHOOSER_REQUEST = 1001

    inner class AndroidBridge {
        @JavascriptInterface
        fun saveJsonFile(base64: String, filename: String) = saveFile(base64, filename, "application/json")

        @JavascriptInterface
        fun saveCsvFile(base64: String, filename: String) = saveFile(base64, filename, "text/csv")

        @JavascriptInterface
        fun setStatusBarColor(color: String) {
            Handler(Looper.getMainLooper()).post {
                try {
                    val c = if (color.equals("#1D2C55", ignoreCase = true)) "#364B6D" else color
                    window.statusBarColor = Color.parseColor(c)
                } catch (e: Exception) {}
            }
        }

        @JavascriptInterface
        fun scheduleNotification(time: String) {
            Handler(Looper.getMainLooper()).post {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(this@MainActivity,
                            android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                        ActivityCompat.requestPermissions(this@MainActivity,
                            arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1002)
                    }
                }
                NotificationReceiver.schedule(this@MainActivity, time)
            }
        }

        @JavascriptInterface
        fun cancelNotification() {
            NotificationReceiver.cancel(this@MainActivity)
        }

        @JavascriptInterface
        fun setSystemBarsDark(dark: String) {
            this@MainActivity.runOnUiThread {
                val isDark = dark == "true"
                val win = this@MainActivity.window
                win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
                win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                win.statusBarColor     = if (isDark) Color.parseColor("#0F172A") else Color.parseColor("#364B6D")
                win.navigationBarColor = if (isDark) Color.parseColor("#0d1117") else Color.WHITE
                val ctrl = WindowInsetsControllerCompat(win, win.decorView)
                ctrl.isAppearanceLightStatusBars     = !isDark
                ctrl.isAppearanceLightNavigationBars = !isDark
            }
        }

        @JavascriptInterface
        fun setNavBarColor(color: String) {
            Handler(Looper.getMainLooper()).post {
                try {
                    window.navigationBarColor = Color.parseColor(color)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val lum = Color.luminance(Color.parseColor(color))
                        val flags = window.decorView.systemUiVisibility
                        window.decorView.systemUiVisibility = if (lum > 0.5f) {
                            flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        } else {
                            flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                        }
                    }
                } catch (e: Exception) {}
            }
        }

        private fun saveFile(base64: String, filename: String, mimeType: String) {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, filename)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    uri?.let {
                        contentResolver.openOutputStream(it)?.use { stream -> stream.write(bytes) }
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        contentResolver.update(it, values, null, null)
                    }
                } else {
                    val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    java.io.File(dir, filename).writeBytes(bytes)
                }
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@MainActivity, "다운로드 폴더에 저장됐어요 ✅", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@MainActivity, "저장 실패: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView        = findViewById(R.id.webView)
        splashView     = findViewById(R.id.splashView)
        splashSymbol   = findViewById(R.id.splashSymbol)
        splashTitle    = findViewById(R.id.splashTitle)
        splashSubtitle = findViewById(R.id.splashSubtitle)
        dotsLayout = findViewById(R.id.dotsLayout)

        // 점 3개 원형 배경 설정
        listOf<View>(
            findViewById(R.id.dot1),
            findViewById(R.id.dot2),
            findViewById(R.id.dot3)
        ).forEach { dot ->
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(android.graphics.Color.WHITE)
            }
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val density = resources.displayMetrics.density
            val statusPx = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val navPx    = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            storedStatusBarPx = if (statusPx > 0) Math.round(statusPx / density) else 28
            storedNavBarPx    = Math.round(navPx / density)
            insets
        }

        val splashColor = "#364B6D"
        window.statusBarColor     = Color.parseColor(splashColor)
        window.navigationBarColor = Color.parseColor(splashColor)
        window.decorView.setBackgroundColor(Color.parseColor(splashColor))
        webView.setBackgroundColor(Color.parseColor(splashColor))

        val insetsCtrl = WindowInsetsControllerCompat(window, window.decorView)
        insetsCtrl.isAppearanceLightStatusBars     = false
        insetsCtrl.isAppearanceLightNavigationBars = false

        // 초기 상태 (투명)
        val dp = resources.displayMetrics.density
        splashSymbol.alpha       = 0f
        splashSymbol.scaleX      = 0.8f
        splashSymbol.scaleY      = 0.8f
        splashTitle.alpha        = 0f
        splashTitle.translationY = 25f * dp
        splashSubtitle.alpha     = 0f

        splashStartTime = System.currentTimeMillis()
        splashSymbol.post {
            // ₩ 기호: 커지면서 나타남
            splashSymbol.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(500)
                .setInterpolator(DecelerateInterpolator())
                .start()

            // 앱 이름: 아래서 올라오며 나타남
            splashTitle.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(600)
                .setStartDelay(200)
                .setInterpolator(DecelerateInterpolator())
                .start()

            // 부제목: 조용히 페이드인
            splashSubtitle.animate()
                .alpha(1f)
                .setDuration(500)
                .setStartDelay(500)
                .setInterpolator(DecelerateInterpolator())
                .start()

            // 점 펄싱: 부제목 이후 순서대로 시작
            dotsLayout.alpha = 0f
            dotsLayout.animate()
                .alpha(1f)
                .setStartDelay(700)
                .setDuration(400)
                .start()

            val dots = listOf<View>(
                findViewById(R.id.dot1),
                findViewById(R.id.dot2),
                findViewById(R.id.dot3)
            )
            dots.forEachIndexed { i, dot ->
                val scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.6f, 1f)
                val scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.6f, 1f)
                val alpha  = PropertyValuesHolder.ofFloat(View.ALPHA, 0.4f, 1f, 0.4f)
                val anim = ObjectAnimator.ofPropertyValuesHolder(dot, scaleX, scaleY, alpha).apply {
                    duration = 900
                    startDelay = 700 + i * 300L
                    repeatCount = ObjectAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                    start()
                }
                dotAnimators.add(anim)
            }
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        }

        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {}
            override fun onPageFinished(view: WebView?, url: String?) {
                val statusBarPx = storedStatusBarPx
                val navBarPx    = storedNavBarPx

                view?.evaluateJavascript("""
                    (function(){
                        var isDark = document.body.classList.contains('dark');
                        var path = window.location.pathname;
                        var isAuth = path.indexOf('login.php') >= 0
                                  || path.indexOf('register.php') >= 0
                                  || path.indexOf('forgot_password.php') >= 0;
                        var statusBg = isAuth ? '#F3F5FA' : (isDark ? '#0F172A' : '#364B6D');
                        var navBg    = isAuth ? '#F3F5FA' : (isDark ? '#0d1117' : '#ffffff');
                        var stripBg  = isDark ? '#1E293B' : '#364B6D';
                        var colsBot  = isDark ? '#0d1117' : '#F8FAFC';

                        var header = document.getElementById('appHeader');
                        var strip  = document.getElementById('sumStrip');
                        var nav    = document.getElementById('monthNav');
                        var cols   = document.getElementById('sumCols');
                        if (header && strip && nav && cols) {
                            header.style.paddingBottom = '';
                            header.style.paddingTop    = '${statusBarPx}px';
                            strip.style.background     = stripBg;
                            nav.style.background       = 'transparent';
                            nav.style.paddingTop       = '0px';
                            nav.style.paddingBottom    = '10px';
                            nav.style.marginTop        = '0';
                            cols.style.marginTop       = '0';
                            cols.style.background      = isDark
                            ? 'linear-gradient(to bottom,' + stripBg + ' 50%,' + colsBot + ' 50%)'
                            : 'linear-gradient(to bottom, #364B6D 50%, #F8FAFC 50%)';
                            cols.style.paddingBottom   = '0';
                        }

                        var st = document.getElementById('_safeTop');
                        if (!st) { st = document.createElement('div'); st.id='_safeTop'; document.body.appendChild(st); }
                        st.style.cssText = 'position:fixed;top:0;left:0;right:0;height:${statusBarPx}px;z-index:99999;pointer-events:none;background:'+statusBg;

                        var sb = document.getElementById('_safeBottom');
                        if (!sb) { sb = document.createElement('div'); sb.id='_safeBottom'; document.body.appendChild(sb); }
                        sb.style.cssText = 'position:fixed;bottom:0;left:0;right:0;height:${navBarPx}px;z-index:99999;pointer-events:none;background:'+navBg;

                        return JSON.stringify({d: isDark ? 1 : 0, a: isAuth ? 1 : 0});
                    })();
                """.trimIndent()) { result ->
                    val isDark = result?.contains("\"d\":1") == true
                    val isAuth = result?.contains("\"a\":1") == true
                    runOnUiThread {
                        window.statusBarColor = when {
                            isAuth -> Color.parseColor("#F3F5FA")
                            isDark -> Color.parseColor("#0F172A")
                            else   -> Color.parseColor("#364B6D")
                        }
                        window.navigationBarColor = when {
                            isAuth -> Color.parseColor("#F3F5FA")
                            isDark -> Color.parseColor("#0d1117")
                            else   -> Color.WHITE
                        }
                        val ctrl = WindowInsetsControllerCompat(window, window.decorView)
                        ctrl.isAppearanceLightStatusBars     = !isDark || isAuth
                        ctrl.isAppearanceLightNavigationBars = !isDark || isAuth
                    }
                }

                android.webkit.CookieManager.getInstance().flush()
                dotAnimators.forEach { it.cancel() }
                dotAnimators.clear()
                // 입장 애니메이션(~800ms)이 끝날 때까지 스플래시 유지
                val elapsed = System.currentTimeMillis() - splashStartTime
                val delay = maxOf(300L, 1000L - elapsed)
                splashView.animate()
                    .alpha(0f)
                    .setStartDelay(delay)
                    .setDuration(500)
                    .withEndAction { splashView.visibility = View.GONE }
                    .start()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                if (fileChooserParams?.isCaptureEnabled() == true) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    }
                    cameraImageUri = contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                    )
                    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra(MediaStore.EXTRA_OUTPUT, cameraImageUri)
                    }
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST)
                } else {
                    val acceptTypes = fileChooserParams?.acceptTypes ?: emptyArray()
                    val isJson = acceptTypes.any { it.contains("json", ignoreCase = true) }
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = if (isJson) "*/*" else "image/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                    }
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST)
                }
                return true
            }
        }

        webView.loadUrl("https://smart-account-book.infinityfreeapp.com/public/")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack()
                else finish()
            }
        })
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FILE_CHOOSER_REQUEST) {
            val results: Array<Uri>? = when {
                resultCode != Activity.RESULT_OK -> null
                cameraImageUri != null && (data == null || data.data == null) -> arrayOf(cameraImageUri!!)
                else -> WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            }
            filePathCallback?.onReceiveValue(results)
            filePathCallback = null
            cameraImageUri = null
        }
    }
}
