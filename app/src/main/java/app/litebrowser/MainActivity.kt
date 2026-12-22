package app.litebrowser

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import androidx.webkit.*
import java.io.File

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("s", MODE_PRIVATE) }
    private val tabs = mutableListOf<WebView>()
    private var current = 0
    private val web get() = tabs[current]
    private lateinit var holder: FrameLayout
    private lateinit var address: EditText
    private lateinit var tabButton: TextView
    private var upload: ValueCallback<Array<Uri>>? = null

    private val engines = listOf(
        "Google" to "https://www.google.com/search?q=",
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Brave" to "https://search.brave.com/search?q=",
        "Bing" to "https://www.bing.com/search?q=")
    private val styles = listOf("🐾 Лапа", "🎀 Фембой", "🦊 Лис", "🐺 Волк", "🐱 Котик")
    private val accents = listOf("#E8833A", "#F17CB0", "#D9541E", "#5B7DB1", "#8E6CC9")
    private val engine get() = engines[prefs.getInt("engine", 0)]
    private val style get() = prefs.getInt("style", 0)
    private val dark get() = prefs.getBoolean("dark", true)
    private val bg get() = Color.parseColor(if (dark) "#121214" else "#FFFFFF")
    private val card get() = Color.parseColor(if (dark) "#242428" else "#F0F0F3")
    private val fg get() = if (dark) Color.WHITE else Color.BLACK
    private val accent get() = Color.parseColor(accents[style])

    override fun onCreate(state: Bundle?) {
        setTheme(if (dark) android.R.style.Theme_DeviceDefault_NoActionBar
                 else android.R.style.Theme_DeviceDefault_Light_NoActionBar)
        super.onCreate(state)

        address = EditText(this).apply {
            setSingleLine()
            textSize = 15f
            imeOptions = EditorInfo.IME_ACTION_GO
            setTextColor(fg)
            setHintTextColor(Color.GRAY)
            background = round(card)
            setPadding(36, 24, 36, 24)
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, _, _ -> open(text.toString()); true }
        }
        hint()
        val avatar = chip(styles[style].substringBefore(' ')) { settings() }
        avatar.background = round(accent)
        val photo = File(filesDir, "avatar.png")
        if (photo.exists()) BitmapFactory.decodeFile(photo.path)?.let {
            avatar.text = ""
            avatar.background = BitmapDrawable(resources, it)
        }
        avatar.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height)
        }
        avatar.clipToOutline = true

        val size = (44 * resources.displayMetrics.density).toInt()
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 12, 16, 12)
            addView(avatar, size, size)
            addView(address, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 16 })
            addView(chip("✨") { assistant() }, size, size)
        }
        holder = FrameLayout(this)
        holder.background = BitmapDrawable(resources, wallpaper())
        tabButton = chip("") { tabList() }
        val bar = LinearLayout(this)
        val plus = chip("+") { newTab(home()) }.apply {
            textSize = 30f
            setTextColor(Color.WHITE)
            includeFontPadding = false
            background = round(accent)
        }
        val middle = FrameLayout(this).apply { addView(plus, FrameLayout.LayoutParams(size, size, Gravity.CENTER)) }
        listOf<View>(
            chip("←") { if (web.canGoBack()) web.goBack() },
            chip("→") { if (web.canGoForward()) web.goForward() },
            middle,
            tabButton,
            chip("☰") { settings() }
        ).forEach { bar.addView(it, LinearLayout.LayoutParams(0, size, 1f)) }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(bg)
            addView(top, -1, -2)
            addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar, -1, -2)
        })
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (!dark) window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        applyProxy()
        val saved = prefs.getString("tabs", "").orEmpty().split("\n").filter { it.startsWith("https://") || it == "about:blank" }
        val last = prefs.getInt("current", 0)
        saved.forEach { newTab(it) }
        if (tabs.isEmpty()) newTab(home()) else show(last.coerceIn(0, tabs.size - 1))
        if (state == null) intent?.dataString?.let { newTab(secure(it)) }
    }

    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 60f }
    private fun chip(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(fg)
        setOnClickListener { action() }
    }
    private fun hint() { address.hint = "Поиск в ${engine.first} или адрес" }
    private fun home() = "about:blank"
    private fun secure(url: String) =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
    private fun menu(title: String, items: List<String>, pick: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setItems(items.toTypedArray()) { _, i -> pick(i) }.show()
    }

    private fun newTab(url: String) {
        val w = WebView(this)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = false
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING))
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(w.settings, dark)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url.toString()
                if (u.startsWith("https://")) return false
                if (u.startsWith("http://")) v.loadUrl(secure(u))
                return true
            }
            override fun onPageStarted(v: WebView, u: String, icon: Bitmap?) {
                val start = u == "about:blank"
                v.setBackgroundColor(if (start) Color.TRANSPARENT else bg)
                if (v == web) address.setText(if (start) "" else u)
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                upload?.onReceiveValue(null)
                upload = cb
                return try { startActivityForResult(p.createIntent(), 1); true }
                catch (e: Exception) { upload = null; false }
            }
        }
        w.setDownloadListener { u, agent, disposition, mime, _ ->
            if (prefs.getBoolean("proxyOn", false)) {
                Toast.makeText(this, "Загрузки идут мимо прокси. Выключите его, чтобы скачать", Toast.LENGTH_LONG).show()
            } else if (u.startsWith("https://")) {
                val name = URLUtil.guessFileName(u, disposition, mime)
                val req = DownloadManager.Request(Uri.parse(u))
                    .setTitle(name)
                    .addRequestHeader("User-Agent", agent)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                CookieManager.getInstance().getCookie(u)?.let { req.addRequestHeader("Cookie", it) }
                req.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name)
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(this, "Скачиваю $name", Toast.LENGTH_SHORT).show()
            }
        }
        w.setBackgroundColor(Color.TRANSPARENT)
        tabs.add(w)
        w.loadUrl(url)
        show(tabs.size - 1)
    }

    private fun show(i: Int) {
        current = i
        holder.removeAllViews()
        holder.addView(web)
        address.setText(web.url?.takeIf { it != "about:blank" } ?: "")
        tabButton.text = "❐ ${tabs.size}"
    }

    private fun tabList() {
        val names = tabs.mapIndexed { i, w ->
            (if (i == current) "● " else "○ ") + (w.title?.ifEmpty { null } ?: w.url ?: "Вкладка")
        }
        menu("Вкладки", names + "➕ Новая вкладка" + "✕ Закрыть текущую") { i ->
            when (i) {
                in tabs.indices -> show(i)
                tabs.size -> newTab(home())
                else -> {
                    holder.removeAllViews()
                    tabs.removeAt(current).destroy()
                    if (tabs.isEmpty()) newTab(home()) else show(current.coerceAtMost(tabs.size - 1))
                }
            }
        }
    }

    private fun open(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        web.loadUrl(when {
            t.startsWith("https://") || t.startsWith("http://") -> secure(t)
            t.contains('.') && !t.contains(' ') -> "https://$t"
            else -> engine.second + Uri.encode(t)
        })
        address.clearFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(address.windowToken, 0)
    }

    private fun assistant() {
        val u = Uri.parse(web.url ?: "")
        val q = u.getQueryParameter("q")
        newTab(if (q == null) "https://google.com/ai"
               else "https://www.google.com/search?udm=50&q=" + Uri.encode(q))
    }

    private fun downloads() {
        val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        val files = mutableListOf<Pair<Long, String>>()
        dm.query(DownloadManager.Query()).use { c ->
            while (c.moveToNext()) files.add(
                c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)) to
                (c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "Файл"))
        }
        if (files.isEmpty()) return Toast.makeText(this, "Загрузок пока нет", Toast.LENGTH_SHORT).show()
        menu("Загрузки", files.map { it.second }) { i ->
            val id = files[i].first
            val uri = dm.getUriForDownloadedFile(id)
            try {
                startActivity(Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri!!, dm.getMimeTypeForDownloadedFile(id))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: Exception) {
                Toast.makeText(this, "Не удалось открыть файл", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun settings() {
        menu("Настройки", listOf(
            "🔎 Поисковик: ${engine.first}",
            if (dark) "☀️ Светлая тема" else "🌙 Тёмная тема",
            "${styles[style]}: сменить стиль и аватар",
            "🖼 Своя картинка на аватар",
            "🛡 Сервер (прокси)",
            "🌄 Обои",
            "⬇ Загрузки",
            "⟳ Обновить страницу",
            "⚡ Happ")) { i ->
            when (i) {
                0 -> menu("Поисковик", engines.map { it.first }) { prefs.edit().putInt("engine", it).apply(); hint() }
                1 -> { prefs.edit().putBoolean("dark", !dark).apply(); restart() }
                2 -> menu("Стиль", styles) {
                    File(filesDir, "avatar.png").delete()
                    prefs.edit().putInt("style", it).apply(); restart()
                }
                3 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 2)
                4 -> proxyDialog()
                5 -> wallpapers()
                6 -> downloads()
                7 -> web.reload()
                else -> happ()
            }
        }
    }

    private fun happ() = menu("Happ", listOf(
        "Открыть Happ",
        "Добавить подписку в Happ",
        "Вести браузер через Happ (режим прокси)",
        "Не использовать прокси")) { i ->
        when (i) {
            0 -> launch(packageManager.getLaunchIntentForPackage("com.happproxy"))
            1 -> {
                val field = EditText(this).apply { hint = "https://ссылка-подписки" }
                AlertDialog.Builder(this).setTitle("Подписка").setView(field)
                    .setPositiveButton("Добавить") { _, _ ->
                        launch(Intent(Intent.ACTION_VIEW, Uri.parse("happ://add/" + field.text.toString().trim())))
                    }.show()
            }
            else -> {
                val edit = prefs.edit().putBoolean("proxyOn", i == 2)
                if (i == 2) edit.putString("proxy", "socks://127.0.0.1:10808")
                edit.apply()
                applyProxy()
                web.reload()
            }
        }
    }

    private fun launch(intent: Intent?) {
        try { startActivity(intent!!) }
        catch (e: Exception) { Toast.makeText(this, "Happ не установлен", Toast.LENGTH_SHORT).show() }
    }

    private fun save() {
        prefs.edit().putString("tabs", tabs.mapNotNull { it.url }.joinToString("\n"))
            .putInt("current", current).apply()
    }
    private fun restart() { save(); recreate() }
    override fun onPause() { super.onPause(); save() }

    private fun proxyDialog() {
        val field = EditText(this).apply {
            hint = "https://адрес:порт или socks://адрес:порт"
            setSingleLine()
            setText(prefs.getString("proxy", ""))
        }
        val toggle = Switch(this).apply {
            text = "Включить"
            isChecked = prefs.getBoolean("proxyOn", false)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 16)
            addView(field)
            addView(toggle)
        }
        AlertDialog.Builder(this).setTitle("Сервер").setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit().putString("proxy", field.text.toString().trim())
                    .putBoolean("proxyOn", toggle.isChecked).apply()
                applyProxy()
                web.reload()
            }.show()
    }

    private fun applyProxy() {
        val on = prefs.getBoolean("proxyOn", false)
        val p = prefs.getString("proxy", "").orEmpty()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            if (on) Toast.makeText(this, "WebView не поддерживает прокси: идёт напрямую", Toast.LENGTH_LONG).show()
            return
        }
        try {
            if (!on || p.isEmpty()) ProxyController.getInstance().clearProxyOverride(mainExecutor) {}
            else ProxyController.getInstance().setProxyOverride(
                ProxyConfig.Builder().addProxyRule(p).build(), mainExecutor) {}
        } catch (e: IllegalArgumentException) {
            prefs.edit().putBoolean("proxyOn", false).apply()
            Toast.makeText(this, "Неверный адрес, прокси выключен", Toast.LENGTH_LONG).show()
        }
    }

    private val walls = listOf("Без обоев", "🐾 Лапки", "🦊 Лисы", "🐺 Волки", "🐱 Котики", "🎀 Фембой", "🖼 Свои с устройства")

    private fun wallpapers() = menu("Обои", walls) { i ->
        if (i == walls.lastIndex) startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 3)
        else {
            File(filesDir, "wall.png").delete()
            prefs.edit().putInt("wall", i).apply()
            restart()
        }
    }

    private fun wallpaper(): Bitmap {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(bg)
        val own = File(filesDir, "wall.png")
        if (own.exists()) BitmapFactory.decodeFile(own.path)?.let {
            val k = maxOf(w.toFloat() / it.width, h.toFloat() / it.height)
            val x = (w - it.width * k) / 2
            val y = (h - it.height * k) / 2
            c.drawBitmap(it, null, RectF(x, y, x + it.width * k, y + it.height * k), Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        }
        val i = prefs.getInt("wall", 1)
        if (i == 0) return out
        val icon = walls[i].substringBefore(' ')
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w / 10f; alpha = 70 }
        val step = w / 4
        for (row in 0..h / step) for (col in 0..4)
            c.drawText(icon, (col * step + (row % 2) * step / 2).toFloat(), (row * step + step / 2).toFloat(), paint)
        return out
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 1) {
            upload?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data))
            upload = null
        } else if (request == 2 || request == 3) {
            val uri = data?.data ?: return
            val bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
            } ?: return
            if (request == 3) {
                File(filesDir, "wall.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                return restart()
            }
            val side = minOf(bmp.width, bmp.height)
            val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            File(filesDir, "avatar.png").outputStream().use { square.compress(Bitmap.CompressFormat.PNG, 100, it) }
            restart()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { newTab(secure(it)) }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}

