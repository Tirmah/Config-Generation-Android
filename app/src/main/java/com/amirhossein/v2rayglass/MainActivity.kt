package com.amirhossein.v2rayglass

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import dev.dev7.lib.v2ray.V2rayController
import kotlinx.coroutines.*
import java.net.URL
import android.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class ServerConfig(val protocol: String, val uri: String, val id: Int, var ping: String = "در انتظار", var selected: Boolean = false)

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val configs = mutableListOf<ServerConfig>()
    private val pingValues = ConcurrentHashMap<String, String>()
    private val worker = Executors.newFixedThreadPool(4).asCoroutineDispatcher()
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var count: TextView
    private lateinit var protocol: Spinner
    private lateinit var fetch: Button
    private var roundJob: Job? = null
    private val protocols = listOf("VLESS", "VMess", "Trojan", "Shadowsocks", "ShadowsocksR")
    private val sourceFiles = mapOf("VLESS" to "vless.txt", "VMess" to "vmess.txt", "Trojan" to "trojan.txt", "Shadowsocks" to "ss.txt", "ShadowsocksR" to "ssr.txt")
    private val bg = Color.rgb(9, 13, 24)
    private val panel = Color.rgb(20, 28, 45)
    private val mint = Color.rgb(105, 229, 209)
    private val white = Color.rgb(238, 243, 250)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        try { V2rayController.init(this, R.drawable.ic_launcher, "V2RAY GLASS") }
        catch (e: Exception) { status.text = "موتور Xray آماده نشد: ${e.message}" }
        startPingLoop()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18); }
        scroll.addView(page)
        val title = TextView(this).apply {
            text = "V2RAY GLASS"; textSize = 27f; setTextColor(mint); typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setPadding(8, 22, 8, 4)
        }
        page.addView(title)
        page.addView(TextView(this).apply {
            text = "دریافت کانفیگ و سنجش پینگ واقعی با Xray"; textSize = 13f
            setTextColor(Color.LTGRAY); gravity = Gravity.CENTER; setPadding(4, 2, 4, 18)
        })
        protocol = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, protocols)
        }
        page.addView(protocol, matchWrap())
        fetch = makeButton("دریافت ۱۰۰ کانفیگ")
        fetch.setOnClickListener { fetchConfigs() }
        page.addView(fetch, matchWrap())
        status = TextView(this).apply { text = "آماده"; setTextColor(mint); textSize = 13f; setPadding(4, 12, 4, 6) }
        page.addView(status)
        count = TextView(this).apply { text = "انتخاب‌شده: ۰ از ۲۰"; setTextColor(white); textSize = 13f; setPadding(4, 4, 4, 10) }
        page.addView(count)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val copy = makeButton("کپی موارد انتخابی").apply { setOnClickListener { copySelected() } }
        val clear = makeButton("پاک‌کردن انتخاب").apply { setOnClickListener { configs.forEach { it.selected = false }; renderList() } }
        actions.addView(copy, LinearParams(0, -2, 1f)); actions.addView(clear, LinearParams(0, -2, 1f))
        page.addView(actions)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 12, 0, 12) }
        page.addView(list)
        page.addView(TextView(this).apply {
            text = "ساخته شده توسط امیرحسین.."; setTextColor(mint); textSize = 13f
            gravity = Gravity.CENTER; setPadding(8, 20, 8, 24)
        })
        setContentView(scroll)
    }

    private fun makeButton(label: String) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f
        setTextColor(Color.rgb(7, 18, 27)); setBackgroundColor(mint)
    }
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
    private fun LinearParams(w: Int, h: Int, weight: Float) = LinearLayout.LayoutParams(w, h, weight).apply { setMargins(3, 4, 3, 4) }

    private fun fetchConfigs() {
        val selectedProtocol = protocol.selectedItem.toString()
        val file = sourceFiles[selectedProtocol] ?: return
        fetch.isEnabled = false
        status.text = "در حال دریافت $selectedProtocol ..."
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    URL("https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Splitted-By-Protocol/$file")
                        .openConnection().apply { connectTimeout = 12000; readTimeout = 18000 }
                        .getInputStream().bufferedReader().use { it.readText() }
                }
                val parsed = parseConfigs(raw, selectedProtocol).take(100)
                configs.clear()
                configs.addAll(parsed)
                renderList()
                status.text = "دریافت شد: ${configs.size} کانفیگ. سنجش پینگ آغاز شد."
            } catch (e: Exception) {
                status.text = "خطا در دریافت: ${e.message ?: "اتصال برقرار نشد"}"
            } finally { fetch.isEnabled = true }
        }
    }

    private fun parseConfigs(raw: String, proto: String): List<ServerConfig> {
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        val direct = lines.filter { it.contains("://") }
        val candidates = if (direct.isNotEmpty()) direct else {
            try {
                val compact = raw.filterNot { it.isWhitespace() }
                val decoded = String(Base64.decode(compact, Base64.DEFAULT))
                decoded.lineSequence().map { it.trim() }.filter { it.contains("://") }.toList()
            } catch (_: Exception) { emptyList() }
        }
        val prefix = when (proto) { "Shadowsocks" -> "ss://"; "ShadowsocksR" -> "ssr://"; else -> proto.lowercase() + "://" }
        return candidates.filter { it.startsWith(prefix, true) }.distinct().mapIndexed { i, s -> ServerConfig(proto, s, i + 1) }
    }

    private fun renderList() {
        list.removeAllViews()
        configs.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(12)
                setBackgroundColor(panel); setOnClickListener {
                    if (!item.selected && configs.count { it.selected } >= 20) {
                        Toast.makeText(this@MainActivity, "حداکثر ۲۰ کانفیگ قابل انتخاب است", Toast.LENGTH_SHORT).show()
                    } else { item.selected = !item.selected; renderList() }
                }
            }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val check = CheckBox(this).apply { isChecked = item.selected; isClickable = false; buttonTintList = android.content.res.ColorStateList.valueOf(mint) }
            top.addView(check)
            val label = TextView(this).apply {
                text = "${item.protocol}  #${item.id}"; setTextColor(white); textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            }
            top.addView(label, LinearParams(0, -2, 1f))
            val ping = TextView(this).apply {
                text = item.ping; textSize = 13f
                setTextColor(if (item.ping.endsWith("ms") && item.ping.substringBefore("ms").toIntOrNull()?.let { it < 250 } == true) mint else Color.YELLOW)
            }
            top.addView(ping)
            card.addView(top)
            val uri = TextView(this).apply {
                text = item.uri.take(78) + if (item.uri.length > 78) "…" else ""
                setTextColor(Color.LTGRAY); textSize = 10f; setPadding(38, 3, 2, 2)
            }
            card.addView(uri)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 7 })
        }
        count.text = "انتخاب‌شده: ${configs.count { it.selected }} از ۲۰  |  کل: ${configs.size}"
    }

    private fun startPingLoop() {
        roundJob?.cancel()
        roundJob = scope.launch {
            while (isActive) {
                if (configs.isNotEmpty()) {
                    status.text = "در حال سنجش پینگ واقعی کانفیگ‌ها با Xray..."
                    val snapshot = configs.toList()
                    snapshot.chunked(4).forEach { batch ->
                        batch.map { cfg ->
                            async(worker) {
                                val result = try {
                                    val ms = V2rayController.getV2rayServerDelay(cfg.uri)
                                    if (ms > 0) "${ms}ms" else "Timeout"
                                } catch (_: Throwable) { "Timeout" }
                                cfg.ping = result
                            }
                        }.awaitAll()
                        withContext(Dispatchers.Main) { renderList() }
                    }
                    status.text = "آخرین سنجش تکمیل شد؛ تکرار هر ۲۰ ثانیه."
                }
                delay(20_000)
            }
        }
    }

    private fun copySelected() {
        val chosen = configs.filter { it.selected }
        if (chosen.isEmpty()) { Toast.makeText(this, "ابتدا کانفیگ انتخاب کن", Toast.LENGTH_SHORT).show(); return }
        val clip = android.content.ClipData.newPlainText("V2RAY GLASS", chosen.joinToString("\n") { it.uri })
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
        Toast.makeText(this, "${chosen.size} کانفیگ کپی شد", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        roundJob?.cancel(); scope.cancel(); worker.close()
        super.onDestroy()
    }
}
