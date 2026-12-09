package com.superflash.app

import java.io.OutputStream

/**
 * وضع الروت: يكتب مباشرة في عُقد الليد في الكيرنل (/sys/class/leds)
 * بدل المرور عبر نظام الكاميرا (HAL).
 *
 * في معالجات كوالكوم (جهازك Snapdragon "parrot") العُقد غالباً:
 *   led:torch_0 , led:torch_1   ← تيار الفلاش المستمر (القيمة ≈ ملي أمبير)
 *   led:switch_0               ← مفتاح التشغيل الفعلي
 * وفي أجهزة أخرى قد تكون: flashlight أو torch-light0 ...
 *
 * الكيرنل نفسه يمنع تجاوز max_brightness، لذلك هذا الوضع يعطيك أقصى
 * ما يسمح به تعريف الليد، وهو قد يكون أعلى مما يسمح به نظام الكاميرا،
 * ويمكنه تشغيل كل الليدات معاً بأقصى تيار.
 */
class RootTorch : FlashBackend {

    data class Node(val name: String, val max: Int)

    var torchNodes: List<Node> = emptyList(); private set
    var switchNodes: List<Node> = emptyList(); private set
    var allNodesReport: String = ""; private set

    /** تشغيل كل ليدات الفلاش معاً (إن وُجد أكثر من واحد) */
    var useAllLeds = true

    private var shell: Process? = null
    private var out: OutputStream? = null

    private val activeTorch: List<Node>
        get() = if (useAllLeds) torchNodes else torchNodes.take(1)

    override val maxLevel: Int
        get() = activeTorch.minOfOrNull { it.max }?.coerceAtLeast(1) ?: 1

    val usable: Boolean get() = torchNodes.isNotEmpty()

    /**
     * يطلب صلاحية الروت ويفحص عُقد الليد. يجب تشغيله في Thread منفصل
     * لأنه ينتظر موافقة Magisk/KernelSU.
     * يرجع false إذا رُفض الروت.
     */
    fun detect(): Boolean {
        val script = "for d in /sys/class/leds/*; do " +
            "echo \"\$(basename \$d)|\$(cat \$d/max_brightness 2>/dev/null)\"; done\n"
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", script))
            val text = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            if (code != 0 && text.isBlank()) return false

            val nodes = text.lines().mapNotNull { line ->
                val parts = line.trim().split("|")
                if (parts.size < 2 || parts[0].isBlank()) null
                else Node(parts[0], parts[1].trim().toIntOrNull() ?: 0)
            }
            allNodesReport = nodes.joinToString("\n") { "${it.name}  (max=${it.max})" }

            // كوالكوم (مثل Honor X9c): led:torch_0 / led:torch_1 (حتى 500mA لكل ليد)
            // نتجاهل torch-light0/1 لأنها واجهة جانبية بحد 255 فقط وقد تتعارض.
            // ونتجاهل led:flash_* (1500mA) لأنها للومضات القصيرة للكاميرا فقط.
            val qcomTorch = nodes.filter { it.name.startsWith("led:torch") && it.max > 0 }
            torchNodes = qcomTorch.ifEmpty {
                nodes.filter {
                    val n = it.name.lowercase()
                    (n.contains("torch") || n.contains("flashlight")) && it.max > 0
                }
            }
            val qcomSwitch = nodes.filter { it.name.startsWith("led:switch") }
            switchNodes = qcomSwitch.ifEmpty {
                nodes.filter { it.name.lowercase().contains("switch") }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** نُبقي shell روت واحد مفتوح ليكون الوميض سريعاً */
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
        // في كوالكوم: نطفئ المفتاح، نضبط التيار، ثم نشغّل المفتاح ليُطبَّق التيار الجديد
        switchNodes.forEach { sb.append("echo 0 > ${path(it)}\n") }
        torchNodes.forEach { n ->
            val v = if (n in activeTorch) level.coerceIn(1, n.max) else 0
            sb.append("echo $v > ${path(n)}\n")
        }
        switchNodes.forEach { sb.append("echo ${it.max.coerceAtLeast(1)} > ${path(it)}\n") }
        return write(sb.toString())
    }

    override fun off(): Boolean {
        val sb = StringBuilder()
        switchNodes.forEach { sb.append("echo 0 > ${path(it)}\n") }
        torchNodes.forEach { sb.append("echo 0 > ${path(it)}\n") }
        return write(sb.toString())
    }

    fun close() {
        try {
            off()
            out?.write("exit\n".toByteArray()); out?.flush()
        } catch (_: Exception) { }
        shell = null
    }
}
