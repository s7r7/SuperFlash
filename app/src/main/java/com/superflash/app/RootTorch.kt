package com.superflash.app

import android.content.SharedPreferences
import java.io.OutputStream

/**
 * وضع الروت: يكتب مباشرة في عُقد الليد في الكيرنل (/sys/class/leds).
 *
 * Honor X9c (كوالكوم):
 *   led:torch_0 , led:torch_1  ← تيار الإضاءة المستمرة (حتى 500mA لكل ليد)
 *   led:switch_0/1/2           ← مفاتيح التشغيل
 *
 * ⚠️ مهم جداً: نظام الكاميرا يتحكم بالليدات عبر "triggers" مثل torch0_trigger.
 * كتابة 0 في brightness تجعل الكيرنل يفصل الـ trigger، فيتوقف فلاش النظام
 * والكاميرا. لذلك نحفظ الـ triggers الأصلية ونعيدها عند كل إطفاء نهائي.
 */
class RootTorch(private val prefs: SharedPreferences) : FlashBackend {

    data class Node(val name: String, val max: Int)

    var torchNodes: List<Node> = emptyList(); private set
    var switchNodes: List<Node> = emptyList(); private set
    var allNodesReport: String = ""; private set

    /** اسم العقدة ← اسم الـ trigger الأصلي */
    private var triggers: Map<String, String> = emptyMap()
    private var triggersDetached = false

    var useAllLeds: Boolean
        get() = prefs.getBoolean(KEY_ALL, true)
        set(v) = prefs.edit().putBoolean(KEY_ALL, v).apply()

    private var shell: Process? = null
    private var out: OutputStream? = null

    private val activeTorch: List<Node>
        get() = if (useAllLeds) torchNodes else torchNodes.take(1)

    override val maxLevel: Int
        get() = activeTorch.minOfOrNull { it.max }?.coerceAtLeast(1) ?: 1

    val usable: Boolean get() = torchNodes.isNotEmpty()

    init { load() }

    // ---------------- الفحص والحفظ ----------------

    /**
     * يطلب الروت ويفحص العقد و الـ triggers. شغّله في Thread منفصل.
     * يرجع false إذا رُفض الروت.
     */
    fun detect(): Boolean {
        // لكل عقدة: الاسم | الحد الأقصى | قائمة الـ triggers (المفعّل بين [ ])
        val script = "for d in /sys/class/leds/*; do " +
            "echo \"\$(basename \$d)|\$(cat \$d/max_brightness 2>/dev/null)|\$(cat \$d/trigger 2>/dev/null)\"; done\n"
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", script))
            val text = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            if (code != 0 && text.isBlank()) return false

            data class Raw(val node: Node, val trig: String)
            val raws = text.lines().mapNotNull { line ->
                val parts = line.trim().split("|")
                if (parts.size < 2 || parts[0].isBlank()) null
                else Raw(Node(parts[0], parts[1].trim().toIntOrNull() ?: 0), parts.getOrElse(2) { "" })
            }
            val nodes = raws.map { it.node }

            val qcomTorch = nodes.filter { it.name.startsWith("led:torch") && it.max > 0 }
            torchNodes = qcomTorch.ifEmpty {
                nodes.filter {
                    val n = it.name.lowercase()
                    (n.contains("torch") || n.contains("flashlight")) && it.max > 0
                }
            }
            switchNodes = nodes.filter { it.name.startsWith("led:switch") }.ifEmpty {
                nodes.filter { it.name.lowercase().contains("switch") }
            }

            // نحدد الـ trigger الأصلي لكل عقدة نتحكم بها
            val used = (torchNodes + switchNodes).map { it.name }.toSet()
            val found = mutableMapOf<String, String>()
            raws.filter { it.node.name in used }.forEach { r ->
                val t = originalTrigger(r.node.name, r.trig)
                if (t != null) found[r.node.name] = t
            }
            // لا نستبدل triggers محفوظة سابقاً بقيم أسوأ
            triggers = loadTriggers() + found

            allNodesReport = raws.joinToString("\n") { r ->
                val active = Regex("\\[(.+?)]").find(r.trig)?.groupValues?.get(1) ?: "?"
                "${r.node.name}  max=${r.node.max}  trigger=$active"
            }
            save()
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * الـ trigger المفعّل يظهر بين [ ]. إذا كان [none] (لأنه فُصل سابقاً)
     * نستنتجه من الاسم: led:torch_0 ← torch0_trigger ، led:switch_2 ← switch2_trigger
     */
    private fun originalTrigger(node: String, list: String): String? {
        val active = Regex("\\[(.+?)]").find(list)?.groupValues?.get(1)
        if (active != null && active != "none") return active
        val m = Regex("led:(torch|switch|flash)_(\\d+)").find(node) ?: return null
        val guess = "${m.groupValues[1]}${m.groupValues[2]}_trigger"
        val available = list.replace("[", " ").replace("]", " ").split(Regex("\\s+"))
        return if (guess in available) guess else null
    }

    private fun save() {
        prefs.edit()
            .putString(KEY_TORCH, torchNodes.joinToString(";") { "${it.name}=${it.max}" })
            .putString(KEY_SWITCH, switchNodes.joinToString(";") { "${it.name}=${it.max}" })
            .putString(KEY_TRIG, triggers.entries.joinToString(";") { "${it.key}=${it.value}" })
            .putString(KEY_REPORT, allNodesReport)
            .apply()
    }

    private fun parseNodes(s: String?) = s.orEmpty().split(";").mapNotNull {
        val kv = it.split("=")
        if (kv.size == 2) Node(kv[0], kv[1].toIntOrNull() ?: 0) else null
    }

    private fun loadTriggers(): Map<String, String> =
        prefs.getString(KEY_TRIG, "").orEmpty().split(";").mapNotNull {
            val kv = it.split("=")
            if (kv.size == 2 && kv[1].isNotBlank()) kv[0] to kv[1] else null
        }.toMap()

    private fun load() {
        torchNodes = parseNodes(prefs.getString(KEY_TORCH, ""))
        switchNodes = parseNodes(prefs.getString(KEY_SWITCH, ""))
        triggers = loadTriggers()
        allNodesReport = prefs.getString(KEY_REPORT, "").orEmpty()
    }

    // ---------------- التنفيذ ----------------

    private fun write(cmd: String): Boolean {
        return try {
            if (shell == null || !isAlive(shell!!)) {
                shell = Runtime.getRuntime().exec("su")
                out = shell!!.outputStream
            }
            out!!.write(cmd.toByteArray())
            out!!.flush()
            true
        } catch (e: Exception) {
            shell = null
            false
        }
    }

    private fun isAlive(p: Process): Boolean = try {
        p.exitValue(); false
    } catch (e: IllegalThreadStateException) { true }

    private fun path(n: Node) = "/sys/class/leds/${n.name}/brightness"

    override fun on(level: Int): Boolean {
        if (!usable) return false
        val sb = StringBuilder()
        switchNodes.forEach { sb.append("echo 0 > ${path(it)}\n") }
        torchNodes.forEach { n ->
            val v = if (n in activeTorch) level.coerceIn(1, n.max) else 0
            sb.append("echo $v > ${path(n)}\n")
        }
        switchNodes.forEach { sb.append("echo 1 > ${path(it)}\n") }
        triggersDetached = true
        return write(sb.toString())
    }

    /**
     * يرفع فلاشاً شغّله النظام إلى أقصى تيار.
     * نكتب قيماً غير صفرية فقط، فلا تنفصل الـ triggers ويبقى النظام متحكماً.
     */
    fun boostSystemTorch(): Boolean {
        if (!usable) return false
        val sb = StringBuilder()
        torchNodes.forEach { sb.append("echo ${it.max} > ${path(it)}\n") }
        switchNodes.forEach { sb.append("echo 1 > ${path(it)}\n") }
        return write(sb.toString())
    }

    private fun zeros(): String {
        val sb = StringBuilder()
        switchNodes.forEach { sb.append("echo 0 > ${path(it)}\n") }
        torchNodes.forEach { sb.append("echo 0 > ${path(it)}\n") }
        return sb.toString()
    }

    override fun pulseOff(): Boolean = write(zeros())

    /** إطفاء نهائي + إعادة الـ triggers ليعود فلاش النظام والكاميرا للعمل */
    override fun off(): Boolean {
        val sb = StringBuilder(zeros())
        sb.append(restoreScript())
        triggersDetached = false
        return write(sb.toString())
    }

    private fun restoreScript(): String = triggers.entries.joinToString("") { (node, trig) ->
        "echo $trig > /sys/class/leds/$node/trigger 2>/dev/null\n"
    }

    /** إصلاح يدوي: يعيد كل الـ triggers (لو توقف فلاش النظام لأي سبب) */
    fun repairSystemFlash(): Boolean = write(zeros() + restoreScript())

    val knownTriggers: Map<String, String> get() = triggers

    fun close() {
        try {
            if (triggersDetached) off()
            out?.write("exit\n".toByteArray()); out?.flush()
        } catch (_: Exception) { }
        shell = null
    }

    companion object {
        private const val KEY_TORCH = "root_torch_nodes"
        private const val KEY_SWITCH = "root_switch_nodes"
        private const val KEY_TRIG = "root_triggers"
        private const val KEY_REPORT = "root_report"
        private const val KEY_ALL = "root_all_leds"
    }
}
